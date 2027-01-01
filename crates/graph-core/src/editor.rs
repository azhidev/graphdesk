//! Single-writer editor. SQLite remains authoritative; history stores only scoped
//! row deltas, including timestamp/metadata guards, never a second persistent model.
use std::collections::{BTreeMap, HashMap, HashSet, VecDeque};

use rusqlite::{params, Connection, OptionalExtension, TransactionBehavior};
use serde::{Deserialize, Serialize};
use uuid::Uuid;

use crate::{decode_block, move_block, parse_id, read_block, require_page,
    sibling_ids, Block, Error, Graph, Result};

const MAX_ENTRIES: usize = 100;
const MAX_BYTES: usize = 8 * 1024 * 1024;

#[derive(Debug, Deserialize)]
#[serde(tag = "kind", rename_all = "snake_case")]
pub enum EditAction {
    Append,
    InsertAfter { id: Uuid },
    InsertBefore { id: Uuid },
    Save { id: Uuid, expected: String, content: String },
    SaveText { id: Uuid, expected: String, revision: i64, content: String },
    Task { id: Uuid, expected: Option<crate::TaskStatus>, status: Option<crate::TaskStatus> },
    TaskWithDate { id: Uuid, expected: Option<crate::TaskStatus>, status: Option<crate::TaskStatus>, date: Option<String> },
    #[serde(skip)]
    SetTaskPriority { id: Uuid, priority: Option<crate::TaskPriority> },
    Split { id: Uuid, start: usize, end: usize },
    Indent { id: Uuid },
    Outdent { id: Uuid },
    #[serde(skip)]
    ChangeIndent { ids: Vec<Uuid>, increase: bool },
    Reorder { id: Uuid, direction: i32 },
    #[serde(skip)]
    ReorderSiblings { ids: Vec<Uuid>, before: Option<Uuid> },
    #[serde(skip)]
    MoveSubtrees { ids: Vec<Uuid>, target: Uuid, placement: SubtreePlacement },
    RemoveEmpty { id: Uuid },
    DeleteEmptyLeaf { id: Uuid, forward: bool, expected_task: Option<crate::TaskStatus> },
    Delete { id: Uuid, token: Uuid },
}

#[derive(Debug, Clone, Copy)]
pub enum SubtreePlacement { Before, AfterSubtree, Inside }

#[derive(Debug, Serialize)]
pub struct DeletePreview { pub token: Uuid, pub count: usize, pub requires_confirmation: bool }

struct DeletePlan { token: Uuid, page: Uuid, id: Uuid, before: Snapshot }

#[derive(Debug, Serialize)]
pub struct EditResult {
    pub changed: Vec<Block>,
    pub removed: Vec<Uuid>,
    pub focus_id: Option<Uuid>,
    pub can_undo: bool,
    pub can_redo: bool,
    pub revisions: BTreeMap<Uuid, i64>,
}

#[derive(Debug, Serialize)]
pub struct SubmittedNote { pub page: crate::Page, pub block: Block, pub revision: i64 }

#[derive(Debug, Serialize)]
pub struct NoteState { pub block: Option<Block>, pub revision: Option<i64>, pub deleted: bool }

/// Only committed user input belongs here. Focus, navigation, composing text
/// and blank Enter must stay local to the preview.
#[derive(Debug, Clone, Copy)]
pub enum TemplateTarget {
    Edit { node_id: u32 },
    Capture { todo: bool },
}

#[derive(Debug, Clone, Copy)]
pub struct TemplateFirstInput<'a> {
    pub request_id: Uuid,
    pub date: &'a str,
    pub expected_page: Option<Uuid>,
    pub expected_config_revision: i64,
    pub target: TemplateTarget,
    pub content: &'a str,
}

#[derive(Debug, Serialize)]
pub struct TemplateFirstResult {
    pub page: crate::Page,
    pub block: Block,
    /// Full real page (including seed rows), focus and all text revisions.
    pub edit: EditResult,
}

fn stale_input() -> Error {
    Error::Conflict("template request or persisted target changed; refresh before editing".into())
}

impl TemplateFirstInput<'_> {
    fn identity(&self) -> (&'static str, Option<u32>) {
        match self.target {
            TemplateTarget::Edit { node_id } => ("edit", Some(node_id)),
            TemplateTarget::Capture { .. } => ("capture", None),
        }
    }

    // Look up by request alone. A mismatched duplicate must never fall
    // through to materialization, even when the new date is eligible.
    fn retry(&self, conn: &Connection) -> Result<Option<(crate::Page, Uuid)>> {
        let (kind, node) = self.identity();
        let receipt = conn.query_row(
            "SELECT r.page_id,r.block_id,
                    r.date=?2 AND r.expected_page_id IS ?3 AND r.config_revision=?4
                    AND r.kind=?5 AND r.node_id IS ?6 AND r.stale=0
                    AND b.content IS ?7 AND b.task_status IS r.task_status
                    AND v.revision IS r.revision
                    AND (r.kind='edit' OR r.task_status IS ?8)
             FROM journal_template_receipts r
             LEFT JOIN blocks b ON b.id=r.block_id AND b.page_id=r.page_id
             LEFT JOIN block_revisions v ON v.block_id=b.id
             WHERE r.request_id=?1",
            params![self.request_id.to_string(), self.date, self.expected_page.map(|p| p.to_string()),
                self.expected_config_revision, kind, node, self.content,
                matches!(self.target, TemplateTarget::Capture { todo: true })
                    .then_some(crate::TaskStatus::Todo.as_str())],
            |r| Ok((r.get::<_, String>(0)?, r.get::<_, String>(1)?, r.get::<_, bool>(2)?)),
        ).optional()?;
        let Some((page_id, block_id, matches)) = receipt else { return Ok(None); };
        if !matches { return Err(stale_input()); }
        let page = crate::lookup_journal(conn, self.date)?.ok_or_else(stale_input)?;
        if page.id.to_string() != page_id { return Err(stale_input()); }
        Ok(Some((page, parse_id(&block_id)?)))
    }

    fn record(&self, conn: &Connection, block: &Block, revision: i64) -> Result<()> {
        let (kind, node) = self.identity();
        crate::changed(conn.execute(
            "INSERT INTO journal_template_receipts
             (request_id,date,expected_page_id,config_revision,kind,node_id,page_id,block_id,revision,task_status)
             VALUES(?1,?2,?3,?4,?5,?6,?7,?8,?9,?10)",
            params![self.request_id.to_string(), self.date, self.expected_page.map(|p| p.to_string()),
                self.expected_config_revision, kind, node, block.page_id.to_string(),
                block.id.to_string(), revision, block.task_status],
        )?)
    }
}

/// History is in-memory, page-scoped and bounded across the entire editor by
/// 100 entries / 8 MiB (conservative retained-allocation accounting). Oversized
/// ordinary edits persist and clear that page's history. First template input
/// requires a retainable entry and fails before commit if it exceeds the budget.
pub struct Editor {
    graph: Graph,
    history: History,
    deletion: Option<DeletePlan>,
}

impl Editor {
    pub fn new(graph: Graph) -> Self {
        let history = History { version: data_version(&graph.conn).ok(), ..History::default() };
        Self { graph, history, deletion: None }
    }

    pub fn graph(&self) -> &Graph { &self.graph }

    pub fn daily_template(&self) -> Result<crate::DailyTemplateConfig> { self.graph.daily_template() }

    pub fn set_daily_template(&mut self, expected_revision: i64, enabled: bool, today: &str, nodes: Vec<crate::DailyTemplateNode>) -> Result<crate::DailyTemplateConfig> {
        self.graph.set_daily_template(expected_revision, enabled, today, nodes)
    }

    /// Extension-only mutations cannot touch block replay preconditions. Do not
    /// expose general mutable graph access here: graph_mut intentionally clears undo.
    pub fn extension_configure(&mut self, id: &str, enabled: bool) -> Result<()> {
        self.graph.extension_configure(id, enabled)
    }

    pub fn extension_write(&mut self, id: &str, expected_revision: i64, value: serde_json::Value) -> Result<crate::ExtensionDocument> {
        self.graph.extension_write(id, expected_revision, value)
    }

    // Habit-only writes preserve block undo and pending deletion preconditions.
    pub fn habit_create(&mut self, input: crate::habits::HabitCreate) -> Result<crate::habits::Habit> {
        self.graph.habit_create(input)
    }
    pub fn habit_update(&mut self, id: Uuid, revision: i64, definition: crate::habits::HabitDefinition) -> Result<crate::habits::Habit> {
        self.graph.habit_update(id, revision, definition)
    }
    pub fn habit_record(&mut self, input: crate::habits::EventInput, recorded_at: i64) -> Result<crate::habits::HabitEvent> {
        self.graph.habit_record(input, recorded_at)
    }
    pub fn habit_correct(&mut self, id: Uuid, revision: i64, voided: bool) -> Result<crate::habits::HabitEvent> {
        self.graph.habit_correct(id, revision, voided)
    }
    pub fn habit_set_timeliness(&mut self, input: crate::habits::analytics::TimelinessInput) -> Result<crate::habits::analytics::TimelinessReceipt> {
        self.graph.habit_set_timeliness(input)
    }
    pub fn habit_snooze(&mut self, request: crate::habits::SnoozeMutation, now: i64) -> Result<crate::habits::SnoozeReceipt> {
        self.graph.habit_snooze(request, now)
    }
    pub fn habit_claim_notifications(&mut self, attempt: Uuid, now: i64, include_name: bool, still_allowed: impl FnOnce() -> bool) -> Result<(usize, Option<String>)> {
        self.graph.habit_claim_notifications(attempt, now, include_name, still_allowed)
    }
    pub fn habit_notification_api_result(&mut self, attempt: Uuid, queued: bool) -> Result<()> {
        self.graph.habit_notification_api_result(attempt, queued)
    }

    pub fn prepare_delete(&mut self, page: Uuid, id: Uuid) -> Result<DeletePreview> {
        self.deletion = None;
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        let before = snapshot(&tx, page)?;
        let root = before.get(&id).ok_or(Error::NotFound)?;
        let count = subtree_ids(&before, id)?.len();
        let requires_confirmation = count > 1 || !root.block.content.is_empty()
            || root.block.task_status.is_some() || !root.properties.is_empty()
            || !root.references.is_empty() || !root.inline.is_empty();
        tx.commit()?;
        let token = Uuid::new_v4();
        self.deletion = Some(DeletePlan { token, page, id, before });
        Ok(DeletePreview { token, count, requires_confirmation })
    }

    /// Creating an unrelated empty page (and missing path ancestors) cannot
    /// invalidate block history; unresolved history entries gain the new target.
    pub fn create_page(&mut self, title: &str) -> Result<crate::Page> {
        let report = self.graph.create_page_report(title)?;
        for page in &report.created { self.resolve_history(page); }
        Ok(report.page)
    }

    /// Materialize missing legacy slash-path ancestors only when the user asks
    /// to open that path. Existing pages are returned unchanged and repeated
    /// complete paths perform no writes.
    pub fn ensure_page_path(&mut self, title: &str) -> Result<crate::Page> {
        let report = self.graph.ensure_page_path_report(title)?;
        for page in &report.created { self.resolve_history(page); }
        Ok(report.page)
    }

    /// Subtree rename and parsed reference rewrites happen atomically in core.
    /// Retained history is rebased onto the renamed title keys so undo/redo
    /// cannot resurrect old references while preserving unrelated edits.
    pub fn rename_page(&mut self, id: Uuid, title: &str) -> Result<crate::Page> {
        let report = self.graph.rename_page_report(id, title)?;
        self.deletion = None;
        self.rebase_history_after_rename(&report);
        for page in &report.renamed_pages { self.resolve_history(page); }
        self.history.last_save = None;
        Ok(report.page)
    }

    fn rebase_history_after_rename(&mut self, report: &crate::RenamePageReport) {
        if report.title_changes.is_empty() { return; }
        let replacements: HashMap<String, String> = report.title_changes.iter()
            .map(|change| (change.old_key.clone(), change.new_title.clone())).collect();
        let key_changes: HashMap<String, (String, String, String)> = report.title_changes.iter()
            .map(|change| (
                change.old_key.clone(),
                (change.new_key.clone(), change.new_title.clone(), change.page_id.to_string()),
            )).collect();
        for history in self.history.pages.values_mut() {
            for entry in history.undo.iter_mut().chain(history.redo.iter_mut()) {
                for delta in &mut entry.delta {
                    for record in delta.before.iter_mut().chain(delta.after.iter_mut()) {
                        if let Some(content) = crate::references::rewrite_inline_titles(
                            &record.block.content, &replacements,
                        ) {
                            record.block.content = content;
                        }
                        for (key, label, target) in &mut record.inline {
                            if let Some((new_key, new_title, page_id)) = key_changes.get(key) {
                                *key = new_key.clone();
                                *label = new_title.clone();
                                *target = Some(page_id.clone());
                            }
                        }
                        record.inline.sort_by(|a, b| {
                            a.0.cmp(&b.0).then_with(|| a.2.is_none().cmp(&b.2.is_none()))
                        });
                        record.inline.dedup_by(|a, b| a.0 == b.0);
                    }
                }
            }
        }
        // Current persisted rows are the latest undo `after` / next redo
        // `before` for each rewritten block; align content and timestamps so
        // existing replay guards accept the rename boundary.
        for rewritten in &report.rewritten_blocks {
            for history in self.history.pages.values_mut() {
                if let Some(entry) = history.undo.iter_mut().rev()
                    .find(|entry| entry.delta.iter().any(|delta| delta.id == rewritten.id))
                {
                    if let Some(record) = entry.delta.iter_mut()
                        .find(|delta| delta.id == rewritten.id)
                        .and_then(|delta| delta.after.as_mut())
                    {
                        record.block.content = rewritten.content.clone();
                        record.updated_at = rewritten.updated_at;
                    }
                }
                if let Some(entry) = history.redo.iter_mut().rev()
                    .find(|entry| entry.delta.iter().any(|delta| delta.id == rewritten.id))
                {
                    if let Some(record) = entry.delta.iter_mut()
                        .find(|delta| delta.id == rewritten.id)
                        .and_then(|delta| delta.before.as_mut())
                    {
                        record.block.content = rewritten.content.clone();
                        record.updated_at = rewritten.updated_at;
                    }
                }
            }
        }
    }

    pub fn journal(&mut self, date: &str) -> Result<crate::Page> {
        let page = self.graph.create_journal(date)?;
        self.resolve_history(&page);
        Ok(page)
    }

    pub fn find_journal(&self, date: &str) -> Result<Option<crate::Page>> {
        self.graph.lookup_journal(date)
    }

    /// Explicit recovery comparison includes revision tombstones for absent rows.
    pub fn note_state(&self, id: Uuid) -> Result<NoteState> {
        let tx = self.graph.conn.unchecked_transaction()?;
        let block = tx.query_row("SELECT id,page_id,parent_id,position,content,task_status FROM blocks WHERE id=?1",
            [id.to_string()], read_block).optional()?.map(decode_block).transpose()?;
        let revision = tx.query_row("SELECT revision FROM block_revisions WHERE block_id=?1", [id.to_string()], |r| r.get(0)).optional()?;
        let deleted = block.is_none() && revision.is_some();
        tx.commit()?;
        Ok(NoteState { block, revision, deleted })
    }

    /// Accept final nonblank text once against an automatic preview. Reuse
    /// the entire input on retry, including the original preview identity.
    pub fn accept_template_input(&mut self, input: TemplateFirstInput<'_>) -> Result<TemplateFirstResult> {
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        self.history.check_version(&tx)?;
        let (page, id, baseline) = if let Some((page, id)) = input.retry(&tx)? {
            (page, id, None)
        } else {
            if input.content.trim().is_empty() {
                return Err(Error::Invalid("template input cannot be blank".into()));
            }
            let (page, ids) = crate::daily_template::materialize_preview(
                &tx, input.date, input.expected_page, input.expected_config_revision,
            )?;
            let seeded = snapshot(&tx, page.id)?;
            if seeded.len() != ids.len() { return Err(stale_input()); }
            let id = match input.target {
                TemplateTarget::Edit { node_id } => {
                    let id = *ids.get(&node_id).ok_or_else(stale_input)?;
                    let original = seeded.get(&id).ok_or_else(stale_input)?;
                    if original.block.content == input.content {
                        return Err(Error::Invalid("template text is unchanged".into()));
                    }
                    apply_action(&tx, page.id, &seeded, EditAction::Save {
                        id, expected: original.block.content.clone(), content: input.content.to_owned(),
                    })?;
                    crate::references::sync(&tx, id, input.content, Some(&original.inline))?;
                    id
                }
                TemplateTarget::Capture { todo } => {
                    let id = Uuid::new_v4();
                    insert_note(&tx, page.id, id, input.content, todo)?;
                    id
                }
            };
            (page, id, Some(seeded))
        };

        let after = snapshot(&tx, page.id)?;
        let block = block(&after, id)?.clone();
        let mut edit = result_diff(&Snapshot::new(), &after, Some(id));
        edit.revisions = crate::text_revisions(&tx, page.id)?;
        if edit.revisions.len() != after.len() || block.content != input.content {
            return Err(stale_input());
        }
        let entry = if let Some(before) = baseline {
            let entry = Entry {
                delta: differences(&before, &after),
                focus_before: before.contains_key(&id).then_some(id),
                focus_after: Some(id),
                serial: 0,
            };
            if entry.delta.len() != 1 || entry.delta[0].id != id {
                return Err(stale_input());
            }
            if entry.bytes() + self.history.container_bytes() + 8192 > MAX_BYTES {
                return Err(Error::Invalid("template input exceeds the session undo budget".into()));
            }
            // Fresh seed rows start at revision zero. Only the selected
            // text save advances one, and neither path converts a task.
            let (revision, task) = match input.target {
                TemplateTarget::Edit { .. } => (1, before[&id].block.task_status.as_deref()),
                TemplateTarget::Capture { todo } => (0, todo.then_some(crate::TaskStatus::Todo.as_str())),
            };
            if edit.revisions.get(&id) != Some(&revision) || block.task_status.as_deref() != task {
                return Err(stale_input());
            }
            input.record(&tx, &block, revision)?;
            Some(entry)
        } else {
            None
        };
        tx.commit()?;
        if let Some(entry) = entry {
            self.resolve_history(&page);
            self.history.push(page.id, entry, None);
        }
        (edit.can_undo, edit.can_redo) = self.history.state(page.id);
        Ok(TemplateFirstResult { page, block, edit })
    }

    /// Retry only the identical intended UUID/content at its initial revision.
    /// A tombstone or content ABA is a conflict, never permission to recreate.
    pub fn submit_note(&mut self, date: &str, id: Uuid, content: &str) -> Result<SubmittedNote> {
        self.submit_note_with_todo(date, id, content, false)
    }

    /// Create or resume a journal note and its Todo intent in one transaction.
    /// Exact retries either confirm the intended Todo state or return a conflict.
    pub fn submit_note_with_todo(&mut self, date: &str, id: Uuid, content: &str, todo: bool) -> Result<SubmittedNote> {
        if content.trim().is_empty() { return Err(Error::Invalid("note content cannot be empty".into())); }
        self.submit_note_inner(LineTarget::Journal(date), id, content, todo)
    }

    /// Materialize a new root block when the inline journal editor gets focus.
    pub fn start_journal_block(&mut self, date: &str, id: Uuid) -> Result<SubmittedNote> {
        self.submit_note_inner(LineTarget::Journal(date), id, "", false)
    }

    /// Same retry/tombstone contract as a journal line, but never create a page.
    pub fn start_page_block(&mut self, page: Uuid, id: Uuid) -> Result<SubmittedNote> {
        self.submit_note_inner(LineTarget::Page(page), id, "", false)
    }

    fn submit_note_inner(&mut self, target: LineTarget<'_>, id: Uuid, content: &str, todo: bool) -> Result<SubmittedNote> {
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        self.history.check_version(&tx)?;
        let destination = match target {
            LineTarget::Journal(date) => {
                crate::validate_journal_date(date)?;
                crate::lookup_journal(&tx, date)?
            }
            LineTarget::Page(page) => Some(crate::lookup_page(&tx, page)?
                .filter(|p| p.journal_date.is_none()).ok_or(Error::NotFound)?),
        };
        // Todo captures have no explicit local civil conversion date here.
        // The owning journal date is not a conversion date; leave the field
        // NULL until a caller supplies an actual explicit date.
        let revision: Option<i64> = tx.query_row("SELECT revision FROM block_revisions WHERE block_id=?1", [id.to_string()], |r| r.get(0)).optional()?;
        let existing = tx.query_row("SELECT id,page_id,parent_id,position,content,task_status FROM blocks WHERE id=?1",
            [id.to_string()], read_block).optional()?.map(decode_block).transpose()?;
        if revision.is_some() || existing.is_some() {
            if let (Some(0), Some(mut block), Some(page)) = (revision, existing, destination) {
                if block.page_id == page.id && block.content == content {
                    if todo {
                        match block.task_status.as_deref() {
                            Some(status) if status == crate::TaskStatus::Todo.as_str() => {}
                            None => {
                                tx.execute("UPDATE blocks SET task_status=?2,todo_conversion_date=NULL,updated_at=unixepoch() WHERE id=?1",
                                    params![id.to_string(), crate::TaskStatus::Todo.as_str()])?;
                                block = tx.query_row("SELECT id,page_id,parent_id,position,content,task_status FROM blocks WHERE id=?1",
                                    [id.to_string()], read_block).optional()?.map(decode_block).transpose()?
                                    .ok_or(Error::NotFound)?;
                            }
                            Some(_) => return Err(Error::Conflict("intended note task state changed; compare persisted state".into())),
                        }
                    }
                    tx.commit()?;
                    return Ok(SubmittedNote { page, block, revision: 0 });
                }
            }
            return Err(Error::Conflict("intended note changed or was deleted; compare persisted state".into()));
        }
        let page = match destination {
            Some(page) => page,
            None => {
                let LineTarget::Journal(date) = target else { return Err(Error::NotFound); };
                crate::insert_journal_page(&tx, date)?
            }
        };
        if matches!(target, LineTarget::Journal(_)) { crate::references::resolve(&tx)?; }
        crate::daily_template::initialize(&tx, page.id)?;
        insert_note(&tx, page.id, id, content, todo)?;
        let after = snapshot_scope(&tx, page.id, Some(id))?;
        let block = after[&id].block.clone();
        let entry = Entry { delta: differences(&Snapshot::new(), &after), focus_before: None, focus_after: Some(id), serial: 0 };
        tx.commit()?;
        if matches!(target, LineTarget::Journal(_)) { self.resolve_history(&page); }
        // Creation is nondestructive: like ordinary text saves, an oversized
        // entry persists safely and clears this page's unretainable history.
        self.history.push(page.id, entry, None);
        Ok(SubmittedNote { page, block, revision: 0 })
    }

    fn resolve_history(&mut self, page: &crate::Page) {
        let Ok((_, key)) = crate::title_parts(&page.title) else { return; };
        for history in self.history.pages.values_mut() {
            for entry in history.undo.iter_mut().chain(history.redo.iter_mut()) {
                for delta in &mut entry.delta {
                    for record in delta.before.iter_mut().chain(delta.after.iter_mut()) {
                        for (label_key, label, target) in &mut record.inline {
                            if target.is_some() { continue; }
                            let matches = match crate::journal_dates::classify_journal_date_label(label) {
                                crate::journal_dates::JournalDateLabel::Date(date) =>
                                    page.journal_date.as_deref() == Some(date.as_str()),
                                crate::journal_dates::JournalDateLabel::InvalidDateLike => false,
                                crate::journal_dates::JournalDateLabel::NotDate => *label_key == key,
                            };
                            if matches { *target = Some(page.id.to_string()); }
                        }
                    }
                }
            }
        }
        self.history.enforce_limits();
    }

    /// Any non-editor mutation may invalidate replay preconditions.
    pub fn graph_mut(&mut self) -> &mut Graph {
        self.history.clear();
        &mut self.graph
    }

    /// Time tracking only changes tracker tables, so note undo remains valid.
    pub fn write_time_tracking(
        &mut self, request: Uuid, change: crate::time_tracking::TimeTrackingChange,
    ) -> std::result::Result<crate::time_tracking::TimeTrackingSnapshot, crate::time_tracking::TimeTrackingError> {
        self.graph.write_time_tracking(request, change)
    }

    pub fn history_state(&self, page_id: Uuid) -> (bool, bool) {
        // Read-only callers cannot clear history, but never advertise stale entries.
        if data_version(&self.graph.conn).ok() != self.history.version { return (false, false); }
        self.history.state(page_id)
    }

    pub fn apply(&mut self, page_id: Uuid, action: EditAction, group: Option<Uuid>) -> Result<EditResult> {
        self.apply_with_preservation(page_id, action, group, || Ok(()))
    }

    pub fn apply_tracked_task_with_date(
        &mut self, page_id: Uuid, id: Uuid, expected: Option<crate::TaskStatus>,
        status: Option<crate::TaskStatus>, date: String,
    ) -> Result<(EditResult, Option<u64>)> {
        let previous = self.history.serial;
        let result = self.apply(page_id, EditAction::TaskWithDate {
            id, expected, status, date: Some(date),
        }, None)?;
        let serial = self.history.pages.get(&page_id).and_then(|h| h.undo.back())
            .filter(|entry| entry.serial > previous && entry.serial == self.history.serial
                && entry.is_task_transition(page_id, id))
            .map(|entry| entry.serial);
        Ok((result, serial))
    }

    /// Recovery must commit its independent private backup before the graph can
    /// commit. A failed graph commit can leave an extra backup, never lost text.
    pub fn recover_text(&mut self, page: Uuid, id: Uuid, expected: String, revision: i64,
        content: String, preserve: impl FnOnce() -> Result<()>) -> Result<EditResult> {
        self.apply_with_preservation(page, EditAction::SaveText { id, expected, revision, content }, None, preserve)
    }

    /// Recheck a capture whose exact text appears to be durably committed at
    /// the next revision. A graph writer cannot race the private cleanup.
    pub fn retire_recovery_echoes(&mut self, drafts: &[crate::recovery::RecoveryDraft],
        mut retire: impl FnMut(Uuid, &[Uuid]) -> Result<()>) -> Result<()> {
        let graph = self.graph.id()?;
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        {
            let mut committed = tx.prepare(
                "SELECT EXISTS(SELECT 1 FROM blocks b JOIN block_revisions r ON r.block_id=b.id
                 WHERE b.id=?1 AND b.page_id=?2 AND r.revision=?3 AND b.content=?4)")?;
            let mut redundant = BTreeMap::<Uuid, Vec<Uuid>>::new();
            for draft in drafts.iter().filter(|d| d.graph_id == graph && !d.retained && d.generation.is_some() && d.content != d.base) {
                let Some(revision) = draft.revision.checked_add(1) else { continue; };
                if committed.query_row(params![draft.block_id.to_string(), draft.page_id.to_string(), revision, draft.content], |r| r.get::<_, bool>(0))? {
                    redundant.entry(draft.block_id).or_default().push(draft.id);
                }
            }
            for (block, ids) in redundant { retire(block, &ids)?; }
        }
        // No graph data was written.
        tx.commit()?;
        Ok(())
    }

    fn apply_with_preservation(&mut self, page_id: Uuid, action: EditAction, group: Option<Uuid>,
        preserve: impl FnOnce() -> Result<()>) -> Result<EditResult> {
        self.apply_with_capture(page_id, action, group, preserve, crate::transaction_capture::NoCapture)
    }

    /// Internal, opt-in capture boundary for this transaction family only.
    /// The public editor path still uses NoCapture. Undo/redo, journal first
    /// input and other Core writers have their own transaction boundaries.
    pub(crate) fn apply_with_capture(&mut self, page_id: Uuid, action: EditAction, group: Option<Uuid>,
        preserve: impl FnOnce() -> Result<()>,
        mut capture: impl crate::transaction_capture::TransactionCapture) -> Result<EditResult> {
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        self.history.check_version(&tx)?;
        capture.before(&tx)?;
        let action = if let EditAction::SaveText { id, expected, revision, content } = action {
            let current: Option<i64> = tx.query_row("SELECT r.revision FROM block_revisions r JOIN blocks b ON b.id=r.block_id WHERE b.id=?1 AND b.page_id=?2",
                params![id.to_string(), page_id.to_string()], |r| r.get(0)).optional()?;
            if current != Some(revision) { return Err(Error::Conflict("text revision changed; compare persisted text before recovering".into())); }
            EditAction::Save { id, expected, content }
        } else { action };
        // Debounced text saves read/retain only the touched row and its metadata.
        // Structural actions may need the complete page to compute ordering deltas.
        let scope = match &action { EditAction::Save { id, .. } | EditAction::Task { id, .. }
            | EditAction::TaskWithDate { id, .. } | EditAction::SetTaskPriority { id, .. } => Some(*id), _ => None };
        let mut before = snapshot_scope(&tx, page_id, scope)?;
        // Only structural actions can remove rows. Capture whole-page occupancy
        // before initialization can replace the undo baseline with seeded rows.
        let was_occupied = scope.is_none() && !before.is_empty();
        let visible_before_seed = if matches!(&action, EditAction::Append) && crate::daily_template::initialize(&tx, page_id)? {
            Some(std::mem::replace(&mut before, snapshot_scope(&tx, page_id, scope)?))
        } else { None };
        if let EditAction::Delete { id, token } = &action {
            let plan = self.deletion.take().ok_or_else(|| Error::Conflict("prepare deletion again".into()))?;
            if plan.token != *token || plan.page != page_id || plan.id != *id || plan.before != before {
                return Err(Error::Conflict("outline changed since deletion preview; review it again".into()));
            }
        }
        let save_group = match &action {
            EditAction::Save { id, .. } => group.map(|g| (page_id, *id, g)),
            _ => None,
        };
        let split_bindings = match &action {
            EditAction::Split { id, .. } => before.get(id).map(|r| r.inline.clone()),
            _ => None,
        };
        let (focus_before, focus_after) = apply_action(&tx, page_id, &before, action)?;
        let interim = snapshot_scope(&tx, page_id, scope)?;
        for (id, record) in &interim {
            if before.get(id).map(|r| &r.block.content) != Some(&record.block.content) {
                let saved = before.get(id).map(|r| r.inline.as_slice()).or(split_bindings.as_deref());
                crate::references::sync(&tx, *id, &record.block.content, saved)?;
            }
        }
        let after = snapshot_scope(&tx, page_id, scope)?;
        let delta = differences(&before, &after);
        let visible_before = visible_before_seed.as_ref().unwrap_or(&before);
        let mut result = result_diff(visible_before, &after, focus_after);
        for record in after.values() {
            if scope.is_some() || visible_before.get(&record.block.id) != Some(record) {
                result.revisions.insert(record.block.id, tx.query_row("SELECT revision FROM block_revisions WHERE block_id=?1", [record.block.id.to_string()], |r| r.get(0))?);
            }
        }
        let entry = Entry { delta, focus_before, focus_after, serial: 0 };
        // A destructive action must never commit without a retainable undo entry.
        if before.len() > after.len() && entry.bytes()
            + self.history.container_bytes() + 8192 > MAX_BYTES {
            return Err(Error::Invalid("deletion exceeds the session undo budget; delete a smaller subtree".into()));
        }
        if !entry.delta.is_empty() { preserve()?; }
        if was_occupied && after.is_empty() {
            crate::daily_template::record_clear_if_empty(&tx, page_id)?;
        }
        capture.after(&tx)?;
        tx.commit()?;
        // History changes only after commit, including coalescing and redo invalidation.
        if !entry.delta.is_empty() {
            self.history.push(page_id, entry, save_group);
        } else if self.history.last_save != save_group {
            self.history.last_save = None;
        }
        (result.can_undo, result.can_redo) = self.history.state(page_id);
        Ok(result)
    }

    pub fn history(&mut self, page_id: Uuid, redo: bool) -> Result<EditResult> {
        self.history_checked(page_id, redo, None)
    }

    pub fn undo_task_change(&mut self, page_id: Uuid, id: Uuid, serial: u64) -> Result<EditResult> {
        self.history_checked(page_id, false, Some((id, serial)))
    }

    fn history_checked(&mut self, page_id: Uuid, redo: bool,
        task: Option<(Uuid, u64)>) -> Result<EditResult> {
        let tx = self.graph.conn.transaction_with_behavior(TransactionBehavior::Immediate)?;
        self.history.check_version(&tx)?;
        let entry = self.history.pages.get(&page_id).and_then(|h| {
            if redo { h.redo.last() } else { h.undo.back() }
        });
        if let Some((id, serial)) = task {
            if !entry.is_some_and(|e| !redo && e.serial == serial && e.is_task_transition(page_id, id)) {
                return Err(Error::Conflict("task change is no longer the latest undo entry".into()));
            }
        }
        let before = snapshot(&tx, page_id)?;
        let Some(entry) = entry else {
            tx.commit()?;
            let (can_undo, can_redo) = self.history.state(page_id);
            return Ok(EditResult { changed: vec![], removed: vec![], focus_id: None, can_undo, can_redo, revisions: BTreeMap::new() });
        };
        replay(&tx, &before, entry, redo)?;
        let after = snapshot(&tx, page_id)?;
        let focus = if redo { entry.focus_after } else { entry.focus_before };
        let mut result = result_diff(&before, &after, focus);
        result.revisions = crate::text_revisions(&tx, page_id)?;
        if !before.is_empty() && after.is_empty() {
            crate::daily_template::record_clear_if_empty(&tx, page_id)?;
        }
        tx.commit()?;
        let history = self.history.pages.get_mut(&page_id).expect("entry has page history");
        if redo {
            history.undo.push_back(history.redo.pop().expect("entry exists"));
        } else {
            history.redo.push(history.undo.pop_back().expect("entry exists"));
        }
        self.history.last_save = None;
        // Moving entries between stacks can grow their retained capacities too.
        self.history.enforce_limits();
        (result.can_undo, result.can_redo) = self.history.state(page_id);
        Ok(result)
    }
}

#[derive(Clone, Debug, PartialEq, Eq)]
struct Record {
    block: Block,
    created_at: i64,
    updated_at: i64,
    todo_conversion_date: Option<String>,
    properties: Vec<(String, String)>,
    references: Vec<String>,
    inline: Vec<(String, String, Option<String>)>,
}

type Snapshot = BTreeMap<Uuid, Record>;

// Snapshot reads are transient. Only differing rows are retained in history.
fn snapshot(conn: &Connection, page: Uuid) -> Result<Snapshot> {
    snapshot_scope(conn, page, None)
}

fn snapshot_scope(conn: &Connection, page: Uuid, only: Option<Uuid>) -> Result<Snapshot> {
    require_page(conn, page)?;
    let mut records = BTreeMap::new();
    // Both variants use two bindings; the single-row variant can use the UUID index.
    let filter = if only.is_some() { "b.page_id=?1 AND b.id=?2" } else { "b.page_id=?1 AND ?2 IS NULL" };
    let page = page.to_string();
    let only = only.map(|id| id.to_string());
    let mut stmt = conn.prepare(&format!("SELECT b.id,b.page_id,b.parent_id,b.position,b.content,b.task_status,b.created_at,b.updated_at,b.todo_conversion_date
        FROM blocks b WHERE {filter}"))?;
    let rows = stmt.query_map(params![page, only], |r| Ok((read_block(r)?, r.get(6)?, r.get(7)?, r.get(8)?)))?;
    for row in rows {
        let (raw, created_at, updated_at, todo_conversion_date) = row?;
        let block = decode_block(raw)?;
        let inline = crate::references::bindings(conn, block.id)?;
        records.insert(block.id, Record { block, created_at, updated_at, todo_conversion_date, properties: vec![], references: vec![], inline });
    }
    let mut stmt = conn.prepare(&format!("SELECT p.block_id,p.key,p.value_json FROM block_properties p
        JOIN blocks b ON b.id=p.block_id WHERE {filter} ORDER BY p.block_id,p.key"))?;
    let rows = stmt.query_map(params![page, only], |r| Ok((r.get::<_, String>(0)?, r.get(1)?, r.get(2)?)))?;
    for row in rows {
        let (id, key, value) = row?;
        records.get_mut(&parse_id(&id)?).expect("joined block").properties.push((key, value));
    }
    let mut stmt = conn.prepare(&format!("SELECT r.source_block_id,r.target_page_id FROM page_references r
        JOIN blocks b ON b.id=r.source_block_id WHERE {filter} ORDER BY r.source_block_id,r.target_page_id"))?;
    let rows = stmt.query_map(params![page, only], |r| Ok((r.get::<_, String>(0)?, r.get(1)?)))?;
    for row in rows {
        let (id, target) = row?;
        records.get_mut(&parse_id(&id)?).expect("joined block").references.push(target);
    }
    Ok(records)
}

fn block(records: &Snapshot, id: Uuid) -> Result<&Block> {
    // A block from a different page is intentionally indistinguishable from missing.
    records.get(&id).map(|r| &r.block).ok_or(Error::NotFound)
}

// Iterative parent-first traversal; no Rust call-stack depth limit.
fn subtree_ids(records: &Snapshot, root: Uuid) -> Result<Vec<Uuid>> {
    block(records, root)?;
    let mut children: HashMap<Uuid, Vec<Uuid>> = HashMap::new();
    for record in records.values() {
        if let Some(parent) = record.block.parent_id { children.entry(parent).or_default().push(record.block.id); }
    }
    let mut result = vec![];
    let mut seen = std::collections::HashSet::new();
    let mut stack = vec![root];
    while let Some(id) = stack.pop() {
        if !seen.insert(id) { return Err(Error::Invalid("cyclic outline".into())); }
        result.push(id);
        stack.extend(children.get(&id).into_iter().flatten().copied());
    }
    Ok(result)
}

fn delete_rows(conn: &Connection, records: &Snapshot, ids: &[Uuid]) -> Result<()> {
    let selected: std::collections::HashSet<_> = ids.iter().copied().collect();
    if records.values().any(|r| r.block.parent_id.is_some_and(|p| selected.contains(&p)) && !selected.contains(&r.block.id)) {
        return Err(Error::Conflict("history deletion would remove unexpected children".into()));
    }
    // Leaf-first avoids recursive FK cascades even for very deep outlines.
    let mut ordered = vec![];
    for id in ids {
        if records.get(id).is_some_and(|r| r.block.parent_id.is_none_or(|p| !selected.contains(&p))) {
            ordered.extend(subtree_ids(records, *id)?);
        }
    }
    if ordered.len() != ids.len() { return Err(Error::Invalid("invalid deletion topology".into())); }
    for id in ordered.into_iter().rev() { conn.execute("DELETE FROM blocks WHERE id=?1", [id.to_string()])?; }
    Ok(())
}

fn siblings(conn: &Connection, page: Uuid, parent: Option<Uuid>) -> Result<Vec<String>> {
    sibling_ids(conn, &page.to_string(), parent.map(|p| p.to_string()).as_deref())
}

fn insert_note(conn: &Connection, page: Uuid, id: Uuid, content: &str, todo: bool) -> Result<()> {
    conn.execute("INSERT INTO blocks(id,page_id,position,content,task_status)
        SELECT ?1,?2,coalesce(max(position)+1,0),?3,?4 FROM blocks WHERE page_id=?2 AND parent_id IS NULL",
        params![id.to_string(), page.to_string(), content, todo.then_some(crate::TaskStatus::Todo.as_str())])?;
    crate::references::sync(conn, id, content, None)
}

fn insert(conn: &Connection, page: Uuid, parent: Option<Uuid>, content: &str) -> Result<Uuid> {
    let id = Uuid::new_v4();
    conn.execute("INSERT INTO blocks(id,page_id,parent_id,position,content)
        SELECT ?1,?2,?3,coalesce(max(position)+1,0),?4 FROM blocks WHERE page_id=?2 AND parent_id IS ?3",
        params![id.to_string(), page.to_string(), parent.map(|p| p.to_string()), content])?;
    Ok(id)
}

/// Move siblings as one group, in their current order. The destination is a
/// remaining sibling, or the end when absent. Editor::apply owns the transaction.
fn reorder_siblings(
    conn: &Connection, page: Uuid, records: &Snapshot, ids: &[Uuid], before: Option<Uuid>,
) -> Result<(Option<Uuid>, Option<Uuid>)> {
    let first = *ids.first().ok_or_else(|| Error::Invalid("select at least one block".into()))?;
    let parent = block(records, first)?.parent_id;
    let mut selected = std::collections::HashSet::new();
    for &id in ids {
        if block(records, id)?.parent_id != parent || !selected.insert(id.to_string()) {
            return Err(Error::Invalid("move requires distinct siblings".into()));
        }
    }
    let original = siblings(conn, page, parent)?;
    let (group, mut remaining): (Vec<_>, Vec<_>) =
        original.iter().cloned().partition(|id| selected.contains(id));
    let target = match before {
        Some(id) => {
            let id = id.to_string();
            remaining.iter().position(|s| *s == id)
                .ok_or_else(|| Error::Invalid("destination must be an unselected sibling".into()))?
        }
        None => remaining.len(),
    };
    remaining.splice(target..target, group);
    if remaining != original {
        crate::park(conn, &original)?;
        crate::order(conn, &remaining)?;
    }
    Ok((Some(first), Some(first)))
}

/// Move the selected roots in page order. Only root parents and affected sibling positions change.
fn move_subtrees(
    conn: &Connection, records: &Snapshot, ids: &[Uuid], target: Uuid, placement: SubtreePlacement,
) -> Result<(Option<Uuid>, Option<Uuid>)> {
    let target_block = block(records, target)?;
    for &id in ids { block(records, id)?; }
    let selected: HashSet<_> = ids.iter().copied().collect();
    let mut groups = BTreeMap::<Option<Uuid>, Vec<&Block>>::new();
    for record in records.values() {
        groups.entry(record.block.parent_id).or_default().push(&record.block);
    }
    for group in groups.values_mut() { group.sort_unstable_by_key(|row| row.position); }

    let mut stack: Vec<_> = groups.get(&None).into_iter().flatten().rev().copied().collect();
    let mut roots = vec![];
    let mut target_outside_selection = false;
    while let Some(row) = stack.pop() {
        if selected.contains(&row.id) {
            roots.push(row);
            continue; // Selecting an ancestor already moves all of its descendants.
        }
        target_outside_selection |= row.id == target;
        stack.extend(groups.get(&Some(row.id)).into_iter().flatten().rev().copied());
    }
    let first = roots.first().ok_or_else(|| Error::Invalid("select at least one block".into()))?.id;
    if !target_outside_selection {
        return Err(Error::Invalid("cannot drop into the moved blocks or their descendants".into()));
    }

    let destination = match placement {
        SubtreePlacement::Before | SubtreePlacement::AfterSubtree => target_block.parent_id,
        SubtreePlacement::Inside => Some(target),
    };
    let moved_ids: HashSet<_> = roots.iter().map(|row| row.id).collect();
    let remaining = |parent| groups.get(&parent).into_iter().flatten()
        .filter(|row| !moved_ids.contains(&row.id)).map(|row| row.id.to_string()).collect::<Vec<_>>();
    let mut destination_rows = remaining(destination);
    let insert_at = match placement {
        SubtreePlacement::Inside => destination_rows.len(),
        SubtreePlacement::Before | SubtreePlacement::AfterSubtree => {
            let target = target.to_string();
            let index = destination_rows.iter().position(|id| id == &target).ok_or(Error::NotFound)?;
            index + usize::from(matches!(placement, SubtreePlacement::AfterSubtree))
        }
    };
    let moving: Vec<_> = roots.iter().map(|row| row.id.to_string()).collect();
    let sources: std::collections::BTreeSet<_> = roots.iter().map(|row| row.parent_id)
        .filter(|parent| *parent != destination).collect();
    if sources.is_empty() {
        let final_order = destination_rows[..insert_at].iter().chain(&moving).chain(&destination_rows[insert_at..]);
        let original = groups.get(&destination).into_iter().flatten().map(|row| row.id.to_string());
        if final_order.map(String::as_str).eq(original) {
            return Ok((Some(first), Some(first)));
        }
    }

    // Reserve unique positions across parent groups before attaching any moved root.
    for (offset, id) in moving.iter().enumerate() {
        conn.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![id, i64::MIN + offset as i64])?;
    }
    crate::park(conn, &destination_rows)?;
    for parent in sources { crate::order(conn, &remaining(parent))?; }
    let parent_id = destination.map(|id| id.to_string());
    for (row, id) in roots.iter().zip(&moving) {
        if row.parent_id != destination {
            conn.execute("UPDATE blocks SET parent_id=?2,updated_at=unixepoch() WHERE id=?1", params![id, parent_id])?;
        }
    }
    destination_rows.splice(insert_at..insert_at, moving);
    crate::order(conn, &destination_rows)?;
    Ok((Some(first), Some(first)))
}

fn apply_action(conn: &Connection, page: Uuid, records: &Snapshot, action: EditAction)
    -> Result<(Option<Uuid>, Option<Uuid>)>
{
    if let EditAction::Append = action {
        let previous = siblings(conn, page, None)?.last().map(|s| parse_id(s)).transpose()?;
        return Ok((previous, Some(insert(conn, page, None, "")?)));
    }
    if let EditAction::ChangeIndent { ids, increase } = action {
        return change_indent(conn, page, records, &ids, increase);
    }
    if let EditAction::ReorderSiblings { ids, before } = action {
        return reorder_siblings(conn, page, records, &ids, before);
    }
    if let EditAction::MoveSubtrees { ids, target, placement } = action {
        return move_subtrees(conn, records, &ids, target, placement);
    }
    if let EditAction::DeleteEmptyLeaf { id, forward, expected_task } = &action {
        let id = *id;
        // Keyboard deletion never authorizes a subtree or arbitrary metadata
        // removal. Properties include Android's task priority metadata.
        let unchanged = Ok((None, None));
        let Some(record) = records.get(&id) else { return unchanged; };
        let block = &record.block;
        if !block.content.is_empty() || block.task_status.as_deref() != expected_task.map(crate::TaskStatus::as_str)
            || !record.properties.is_empty() || !record.references.is_empty() || !record.inline.is_empty()
            || records.values().any(|r| r.block.parent_id == Some(id)) || records.len() <= 1
            || (!forward && block.parent_id.is_some() && expected_task.is_none())
        {
            return unchanged;
        }
        let ids = siblings(conn, page, block.parent_id)?;
        let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
        let target = if *forward { ids.get(index + 1) }
            else { index.checked_sub(1).and_then(|i| ids.get(i)).or_else(|| {
                if block.parent_id.is_none() { ids.get(index + 1) } else { None }
            }) };
        let focus = target.map(|s| parse_id(s)).transpose()?.or(if *forward { None } else { block.parent_id });
        let Some(focus) = focus else { return unchanged; };
        delete_rows(conn, records, &[id])?;
        return Ok((Some(id), Some(focus)));
    }
    let id = match &action {
        EditAction::Append | EditAction::SaveText { .. } | EditAction::ChangeIndent { .. } | EditAction::ReorderSiblings { .. }
        | EditAction::MoveSubtrees { .. } | EditAction::DeleteEmptyLeaf { .. } => unreachable!(),
        EditAction::Save { id, .. } | EditAction::Task { id, .. } | EditAction::TaskWithDate { id, .. }
        | EditAction::SetTaskPriority { id, .. } | EditAction::Split { id, .. } | EditAction::Indent { id }
        | EditAction::Outdent { id } | EditAction::InsertAfter { id } | EditAction::InsertBefore { id }
        | EditAction::Reorder { id, .. } | EditAction::RemoveEmpty { id } | EditAction::Delete { id, .. } => *id,
    };
    let original = block(records, id)?;
    let mut focus = id;
    match action {
        EditAction::Append | EditAction::SaveText { .. } | EditAction::ChangeIndent { .. } | EditAction::ReorderSiblings { .. }
        | EditAction::MoveSubtrees { .. } | EditAction::DeleteEmptyLeaf { .. } => unreachable!(),
        EditAction::Delete { .. } => {
            let ids = subtree_ids(records, id)?;
            let roots = siblings(conn, page, original.parent_id)?;
            let index = roots.iter().position(|s| s == &id.to_string()).expect("original sibling");
            let next = index.checked_sub(1).and_then(|i| roots.get(i)).or_else(|| roots.get(index + 1));
            let focus = next.map(|s| parse_id(s)).transpose()?.or(original.parent_id);
            delete_rows(conn, records, &ids)?;
            return Ok((Some(id), focus));
        }
        EditAction::Task { expected, status, .. } => {
            crate::update_task_status(conn, id, Some(expected), status, None, false)?;
        }
        EditAction::TaskWithDate { expected, status, date, .. } => {
            crate::update_task_status(conn, id, Some(expected), status, date.as_deref(), true)?;
        }
        EditAction::SetTaskPriority { priority, .. } => {
            if original.task_status.is_none() {
                return Err(Error::Invalid("priority requires a task".into()));
            }
            if let Some(priority) = priority {
                let json = serde_json::to_string(&priority).expect("task priority enum always serializes");
                conn.execute(
                    "INSERT INTO block_properties(block_id,key,value_json) VALUES (?1,'priority',?2)
                     ON CONFLICT(block_id,key) DO UPDATE SET value_json=excluded.value_json",
                    params![id.to_string(), json],
                )?;
            } else {
                conn.execute("DELETE FROM block_properties WHERE block_id=?1 AND key='priority'", [id.to_string()])?;
            }
        }
        EditAction::Save { expected, content, .. } => {
            if original.content != expected { return Err(Error::Conflict("block content changed".into())); }
            if content != expected {
                conn.execute("UPDATE blocks SET content=?2,updated_at=unixepoch() WHERE id=?1", params![id.to_string(), content])?;
            }
        }
        EditAction::InsertAfter { .. } => {
            let ids = siblings(conn, page, original.parent_id)?;
            let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
            focus = insert(conn, page, original.parent_id, "")?;
            move_block(conn, focus, original.parent_id, index + 1)?;
        }
        EditAction::InsertBefore { .. } => {
            let ids = siblings(conn, page, original.parent_id)?;
            let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
            focus = insert(conn, page, original.parent_id, "")?;
            move_block(conn, focus, original.parent_id, index)?;
        }
        EditAction::Split { start, end, .. } => {
            if start > end { return Err(Error::Invalid("split range is reversed".into())); }
            let start = utf16_boundary(&original.content, start)?;
            let end = utf16_boundary(&original.content, end)?;
            conn.execute("UPDATE blocks SET content=?2,updated_at=unixepoch() WHERE id=?1",
                params![id.to_string(), &original.content[..start]])?;
            focus = insert(conn, page, original.parent_id, &original.content[end..])?;
            let ids = siblings(conn, page, original.parent_id)?;
            let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
            move_block(conn, focus, original.parent_id, index + 1)?;
        }
        EditAction::Indent { .. } => {
            let ids = siblings(conn, page, original.parent_id)?;
            let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
            if index > 0 {
                let parent = parse_id(&ids[index - 1])?;
                move_block(conn, id, Some(parent), siblings(conn, page, Some(parent))?.len())?;
            }
        }
        EditAction::Outdent { .. } => {
            if let Some(parent) = original.parent_id {
                let grandparent = block(records, parent)?.parent_id;
                let ids = siblings(conn, page, grandparent)?;
                let index = ids.iter().position(|s| s == &parent.to_string()).expect("parent sibling");
                move_block(conn, id, grandparent, index + 1)?;
            }
        }
        EditAction::Reorder { direction, .. } => {
            if ![-1, 1].contains(&direction) { return Err(Error::Invalid("direction must be -1 or 1".into())); }
            let ids = siblings(conn, page, original.parent_id)?;
            let index = ids.iter().position(|s| s == &id.to_string()).expect("original sibling");
            if let Some(target) = index.checked_add_signed(direction as isize).filter(|i| *i < ids.len()) {
                move_block(conn, id, original.parent_id, target)?;
            }
        }
        EditAction::RemoveEmpty { .. } => {
            let record = &records[&id];
            let is_todo = original.task_status.as_deref() == Some(crate::TaskStatus::Todo.as_str());
            let removable = original.content.is_empty()
                && (original.task_status.is_none() || is_todo)
                && record.properties.is_empty() && record.references.is_empty()
                && record.inline.is_empty()
                && !records.values().any(|r| r.block.parent_id == Some(id));
            if !removable {
                return Err(Error::Invalid("only an empty, metadata-free leaf can be removed".into()));
            }
            if records.len() <= 1 {
                if is_todo {
                    // The sole empty TODO has no sibling to focus; turn it back into
                    // an ordinary empty bullet in place so undo also restores its task
                    // status without changing the block ID or focus.
                    conn.execute("UPDATE blocks SET task_status=NULL,todo_conversion_date=NULL,updated_at=unixepoch() WHERE id=?1", [id.to_string()])?;
                    return Ok((Some(id), Some(id)));
                }
                return Err(Error::Invalid("cannot remove the only block".into()));
            }
            let parent = original.parent_id;
            let peers = siblings(conn, page, parent)?;
            let index = peers.iter().position(|s| s == &id.to_string()).expect("original sibling");
            focus = peers.get(index.wrapping_sub(1)).or_else(|| peers.get(index + 1))
                .map(|s| parse_id(s)).transpose()?
                .or(parent)
                .ok_or(Error::Invalid("cannot focus a removed only block".into()))?;
            conn.execute("DELETE FROM blocks WHERE id=?1", [id.to_string()])?;
            // Keep existing positions (harmless gaps); undo restores the exact position.
        }
    }
    Ok((Some(id), Some(focus)))
}

fn change_indent(conn: &Connection, page: Uuid, records: &Snapshot, ids: &[Uuid], increase: bool)
    -> Result<(Option<Uuid>, Option<Uuid>)>
{
    let first = *ids.first().ok_or_else(|| Error::Invalid("select at least one block".into()))?;
    let parent = block(records, first)?.parent_id;
    let mut group = siblings(conn, page, parent)?;
    let first_index = group.iter().position(|id| id == &first.to_string()).expect("original sibling");
    if !group.iter().skip(first_index).take(ids.len()).map(String::as_str).eq(ids.iter().map(Uuid::to_string)) {
        return Err(Error::Conflict("select consecutive siblings in outline order".into()));
    }

    let (destination, position) = if increase {
        let before = first_index.checked_sub(1).ok_or_else(|| Error::Invalid("no preceding sibling".into()))?;
        let destination = Some(parse_id(&group[before])?);
        (destination, siblings(conn, page, destination)?.len())
    } else {
        let parent = parent.ok_or_else(|| Error::Invalid("root blocks cannot be outdented".into()))?;
        let destination = block(records, parent)?.parent_id;
        let peers = siblings(conn, page, destination)?;
        let index = peers.iter().position(|id| id == &parent.to_string()).expect("parent sibling");
        (destination, index + 1)
    };

    let moving: Vec<_> = group.drain(first_index..first_index + ids.len()).collect();
    let mut destination_group = siblings(conn, page, destination)?;
    let destination = destination.map(|id| id.to_string());
    // Reserve unique positions across both groups until their final order is assigned.
    for (offset, id) in moving.iter().enumerate() {
        conn.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![id, i64::MIN + offset as i64])?;
    }
    crate::park(conn, &group)?;
    crate::park(conn, &destination_group)?;
    for id in &moving {
        conn.execute("UPDATE blocks SET parent_id=?2,updated_at=unixepoch() WHERE id=?1", params![id, destination])?;
    }
    destination_group.splice(position..position, moving);
    crate::order(conn, &group)?;
    crate::order(conn, &destination_group)?;
    Ok((Some(first), Some(first)))
}

fn utf16_boundary(text: &str, offset: usize) -> Result<usize> {
    let mut units = 0;
    for (byte, ch) in text.char_indices() {
        if units == offset { return Ok(byte); }
        units += ch.len_utf16();
        if units > offset { break; }
    }
    if units == offset { return Ok(text.len()); }
    Err(Error::Invalid("split offset is outside text or inside a UTF-16 surrogate pair".into()))
}

#[derive(Debug)]
struct Delta { id: Uuid, before: Option<Record>, after: Option<Record> }

struct Entry {
    delta: Vec<Delta>,
    focus_before: Option<Uuid>,
    focus_after: Option<Uuid>,
    serial: u64,
}

fn differences(before: &Snapshot, after: &Snapshot) -> Vec<Delta> {
    let mut ids: Vec<_> = before.keys().chain(after.keys()).copied().collect();
    ids.sort_unstable();
    ids.dedup();
    ids.into_iter().filter(|id| before.get(id) != after.get(id))
        .map(|id| Delta { id, before: before.get(&id).cloned(), after: after.get(&id).cloned() }).collect()
}

fn result_diff(before: &Snapshot, after: &Snapshot, focus_id: Option<Uuid>) -> EditResult {
    let mut changed: Vec<_> = after.iter().filter(|(id, r)| before.get(id).map(|b| &b.block) != Some(&r.block))
        .map(|(_, r)| r.block.clone()).collect();
    changed.sort_by_key(|b| (b.parent_id, b.position, b.id));
    let removed = before.keys().filter(|id| !after.contains_key(id)).copied().collect();
    EditResult { changed, removed, focus_id, can_undo: false, can_redo: false, revisions: BTreeMap::new() }
}

fn replay(conn: &Connection, current: &Snapshot, entry: &Entry, redo: bool) -> Result<()> {
    for delta in &entry.delta {
        let expected = if redo { &delta.before } else { &delta.after };
        // Late resolution is derived metadata, not a conflicting external text edit.
        let equivalent = match (current.get(&delta.id), expected.as_ref()) {
            (Some(a), Some(b)) => a.block == b.block && a.created_at == b.created_at
                && a.updated_at == b.updated_at && a.todo_conversion_date == b.todo_conversion_date
                && a.properties == b.properties && a.references == b.references,
            (None, None) => true,
            _ => false,
        };
        if !equivalent {
            return Err(Error::Conflict("history row or metadata changed".into()));
        }
    }
    // Park only touched rows at distinct positions before restoring their ordering.
    // A supported graph has nonnegative positions; any collision fails atomically.
    for (i, delta) in entry.delta.iter().enumerate() {
        if current.contains_key(&delta.id) {
            conn.execute("UPDATE blocks SET position=?2 WHERE id=?1", params![delta.id.to_string(), i64::MIN + i as i64])?;
        }
    }
    let deleting: Vec<_> = entry.delta.iter().filter(|d| (if redo { &d.after } else { &d.before }).is_none() && current.contains_key(&d.id)).map(|d| d.id).collect();
    delete_rows(conn, current, &deleting)?;
    // Restore missing parents before their children, independent of UUID ordering.
    let mut pending: Vec<_> = entry.delta.iter().collect();
    let mut existing: std::collections::HashSet<_> = current.keys().filter(|id| !deleting.contains(id)).copied().collect();
    while !pending.is_empty() {
      let previous = pending.len();
      let mut remaining = vec![];
      for delta in pending {
        let target = if redo { &delta.after } else { &delta.before };
        if let Some(record) = target {
            let b = &record.block;
            if b.parent_id.is_some_and(|p| !existing.contains(&p)) { remaining.push(delta); continue; }
            if current.contains_key(&delta.id) {
                conn.execute("UPDATE blocks SET parent_id=?2,position=?3,content=?4,task_status=?5,todo_conversion_date=?6,created_at=?7,updated_at=?8 WHERE id=?1",
                    params![b.id.to_string(), b.parent_id.map(|p| p.to_string()), b.position, b.content, b.task_status, record.todo_conversion_date, record.created_at, record.updated_at])?;
            } else {
                conn.execute("INSERT INTO blocks(id,page_id,parent_id,position,content,task_status,todo_conversion_date,created_at,updated_at) VALUES (?1,?2,?3,?4,?5,?6,?7,?8,?9)",
                    params![b.id.to_string(), b.page_id.to_string(), b.parent_id.map(|p| p.to_string()), b.position, b.content, b.task_status, record.todo_conversion_date, record.created_at, record.updated_at])?;
                for (key, value) in &record.properties {
                    conn.execute("INSERT INTO block_properties(block_id,key,value_json) VALUES (?1,?2,?3)", params![b.id.to_string(), key, value])?;
                }
                for target in &record.references {
                    conn.execute("INSERT INTO page_references(source_block_id,target_page_id) VALUES (?1,?2)", params![b.id.to_string(), target])?;
                }
            }
            if let Some(previous) = current.get(&delta.id) {
                if previous.properties != record.properties {
                    conn.execute("DELETE FROM block_properties WHERE block_id=?1", [b.id.to_string()])?;
                    for (key, value) in &record.properties {
                        conn.execute("INSERT INTO block_properties(block_id,key,value_json) VALUES (?1,?2,?3)",
                            params![b.id.to_string(), key, value])?;
                    }
                }
            }
            crate::references::sync(conn, b.id, &b.content, Some(&record.inline))?;
            existing.insert(b.id);
        }
      }
      if remaining.len() == previous { return Err(Error::Conflict("history parents are missing or cyclic".into())); }
      pending = remaining;
    }
    Ok(())
}

#[derive(Default)]
struct PageHistory { undo: VecDeque<Entry>, redo: Vec<Entry> }

#[derive(Clone, Copy)]
enum LineTarget<'a> { Journal(&'a str), Page(Uuid) }

#[derive(Default)]
struct History {
    pages: HashMap<Uuid, PageHistory>,
    last_save: Option<(Uuid, Uuid, Uuid)>,
    version: Option<i64>,
    serial: u64,
}

impl History {
    fn container_bytes(&self) -> usize {
        self.pages.capacity() * (std::mem::size_of::<(Uuid, PageHistory)>() + 32)
            + self.pages.values().map(|h| (h.undo.capacity() + h.redo.capacity()) * std::mem::size_of::<Entry>()).sum::<usize>()
    }
    fn clear(&mut self) { self.pages.clear(); self.last_save = None; }

    fn check_version(&mut self, conn: &Connection) -> Result<()> {
        let version = data_version(conn)?;
        if self.version != Some(version) { self.clear(); self.version = Some(version); }
        Ok(())
    }

    fn state(&self, page: Uuid) -> (bool, bool) {
        self.pages.get(&page).map(|h| (!h.undo.is_empty(), !h.redo.is_empty())).unwrap_or_default()
    }

    fn push(&mut self, page: Uuid, mut entry: Entry, group: Option<(Uuid, Uuid, Uuid)>) {
        self.serial += 1;
        entry.serial = self.serial;
        let h = self.pages.entry(page).or_default();
        h.redo.clear();
        let merge = group.is_some() && self.last_save == group && h.undo.back().is_some_and(|previous| {
            previous.delta.len() == 1 && entry.delta.len() == 1
                && previous.delta[0].id == entry.delta[0].id && previous.delta[0].after == entry.delta[0].before
        });
        if merge {
            let previous = h.undo.back_mut().expect("merge entry");
            previous.delta[0].after = entry.delta.pop().expect("one save row").after;
            previous.focus_after = entry.focus_after;
            previous.serial = entry.serial;
        } else {
            h.undo.push_back(entry);
        }
        self.last_save = group;
        if h.undo.back().is_some_and(|e| e.bytes() > MAX_BYTES) {
            // No older undo may jump across an unrecorded edit.
            self.pages.remove(&page);
            self.last_save = None;
        }
        self.enforce_limits();
    }

    fn enforce_limits(&mut self) {
        loop {
            let entries: Vec<_> = self.pages.iter().flat_map(|(page, h)|
                h.undo.iter().map(move |e| (*page, false, e.serial, e.bytes()))
                    .chain(h.redo.iter().map(move |e| (*page, true, e.serial, e.bytes())))).collect();
            let containers = self.container_bytes();
            if entries.is_empty() || (entries.len() <= MAX_ENTRIES && containers + entries.iter().map(|e| e.3).sum::<usize>() <= MAX_BYTES) { break; }
            let (page, redo, _, _) = *entries.iter().min_by_key(|e| e.2).expect("over limit");
            let h = self.pages.get_mut(&page).expect("history page");
            if redo {
                // Dropping the next redo invalidates the rest of that redo chain.
                h.redo.clear();
            } else {
                h.undo.pop_front();
            }
        }
        self.pages.retain(|_, h| !h.undo.is_empty() || !h.redo.is_empty());
    }
}

impl Entry {
    fn is_task_transition(&self, page: Uuid, id: Uuid) -> bool {
        let [delta] = self.delta.as_slice() else { return false; };
        let (Some(before), Some(after)) = (&delta.before, &delta.after) else { return false; };
        delta.id == id && before.block.id == id && after.block.id == id
            && before.block.page_id == page && after.block.page_id == page
            && before.block.task_status != after.block.task_status
    }

    fn bytes(&self) -> usize {
        // Includes allocation capacities, fixed row/entry storage and a conservative
        // allowance for allocator and per-page container overhead.
        1024 + self.delta.capacity() * std::mem::size_of::<Delta>() + self.delta.iter().map(|d|
            d.before.iter().chain(d.after.iter()).map(|r|
                r.block.content.capacity() + r.block.task_status.as_ref().map_or(0, String::capacity)
                + r.properties.capacity() * std::mem::size_of::<(String, String)>()
                + r.properties.iter().map(|(k, v)| k.capacity() + v.capacity() + 64).sum::<usize>()
                + r.references.capacity() * std::mem::size_of::<String>()
                + r.references.iter().map(|s| s.capacity() + 32).sum::<usize>()
                + r.inline.capacity() * std::mem::size_of::<(String, String, Option<String>)>()
                + r.inline.iter().map(|(k,l,t)| k.capacity() + l.capacity() + t.as_ref().map_or(0, String::capacity) + 64).sum::<usize>()
            ).sum::<usize>()
        ).sum::<usize>()
    }
}

fn data_version(conn: &Connection) -> Result<i64> {
    Ok(conn.query_row("PRAGMA data_version", [], |r| r.get(0))?)
}

#[cfg(test)]
mod tests;
#[cfg(test)]
mod template_first_edit_tests;
