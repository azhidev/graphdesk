//! Private recovery IO has its own mutex/connection: a busy graph must not block
//! capture into the independent store. Never log draft text or include it in errors.
use std::{path::PathBuf, sync::{Arc, Mutex}, time::{SystemTime, UNIX_EPOCH}};
use graph_core::recovery::{PendingJournalNote, RecoveryDraft, RecoveryStore};
use serde::{Deserialize, Serialize};
use tauri::{Manager, State};
use uuid::Uuid;

#[derive(Default)]
pub(crate) struct Access {
    pub session: Option<(Uuid, Uuid)>,
    pub root: Option<PathBuf>,
    pub store: Option<(Uuid, RecoveryStore)>,
}
#[derive(Clone, Default)]
pub(crate) struct RecoveryState(pub Arc<Mutex<Access>>);

#[derive(Debug, Serialize)]
pub(crate) struct RecoveryError { code: &'static str, message: &'static str }
fn failure(_: impl std::fmt::Display) -> RecoveryError {
    RecoveryError { code: "recovery", message: "Recovery storage unavailable; unsaved text is not protected. Keep the app open and retry." }
}
fn storage_error(error: graph_core::Error) -> RecoveryError {
    if matches!(error, graph_core::Error::Conflict(_)) {
        RecoveryError { code: "conflict", message: "The recovery draft changed. Refresh the list before discarding; no copy was removed." }
    } else { failure(error) }
}
fn now() -> i64 { SystemTime::now().duration_since(UNIX_EPOCH).unwrap_or_default().as_secs() as i64 }
fn check_directory(root: &std::path::Path) -> Result<(), RecoveryError> {
    let metadata = std::fs::symlink_metadata(root).map_err(failure)?;
    if !metadata.is_dir() || metadata.file_type().is_symlink() { return Err(failure("invalid recovery directory")); }
    #[cfg(unix)] {
        use std::os::unix::fs::PermissionsExt;
        if metadata.permissions().mode() & 0o077 != 0 { return Err(failure("recovery directory is not private")); }
    }
    Ok(())
}

async fn run<R: tauri::Runtime, T: Send + 'static>(app: tauri::AppHandle<R>, state: RecoveryState, session: Uuid,
    work: impl FnOnce(&mut RecoveryStore, Uuid) -> graph_core::Result<T> + Send + 'static) -> Result<T, RecoveryError> {
    tauri::async_runtime::spawn_blocking(move || {
        with_store(&app, &state, session, |store, graph| work(store, graph).map_err(storage_error))
    }).await.map_err(failure)?
}

fn with_store<R: tauri::Runtime, T, E: From<RecoveryError>>(app: &tauri::AppHandle<R>, state: &RecoveryState, session: Uuid,
    work: impl FnOnce(&mut RecoveryStore, Uuid) -> Result<T, E>) -> Result<T, E> {
    let mut access = state.0.lock().map_err(failure)?;
    let (token, graph) = access.session.ok_or(RecoveryError { code: "stale_session", message: "Open a graph before accessing recovery." })?;
    if token != session { return Err(RecoveryError { code: "stale_session", message: "The graph session changed. Reopen its recovery list." }.into()); }
    let root = match &access.root {
        Some(root) => root.clone(),
        None => {
            let root = app.path().app_local_data_dir().map_err(failure)?.join("recovery");
            access.root = Some(root.clone()); root
        }
    };
    let mut builder = std::fs::DirBuilder::new();
    builder.recursive(true);
    #[cfg(unix)] { use std::os::unix::fs::DirBuilderExt; builder.mode(0o700); }
    builder.create(&root).map_err(failure)?;
    check_directory(&root)?;
    if access.store.as_ref().map(|s| s.0) != Some(graph) {
        access.store = Some((graph, RecoveryStore::open(root.join(format!("{graph}.sqlite3"))).map_err(failure)?));
    }
    work(&mut access.store.as_mut().expect("opened store").1, graph)
}

impl From<RecoveryError> for crate::editor::EditorError {
    fn from(error: RecoveryError) -> Self { Self::new(error.code, error.message) }
}

#[derive(Deserialize)]
pub(crate) struct RecoveryChoice {
    graph_id: Uuid,
    page_id: Uuid,
    block_id: Uuid,
    snapshot_id: Uuid,
    expected: String,
    revision: i64,
}

#[derive(Debug, Serialize)]
pub(crate) struct RecoveryApplied { backup_id: Uuid, revision: i64 }

fn apply_choice(editor: &mut graph_core::Editor, store: &mut RecoveryStore, graph: Uuid, choice: RecoveryChoice,
    time: i64) -> Result<RecoveryApplied, crate::editor::EditorError> {
    use crate::editor::EditorError;
    if graph != choice.graph_id { return Err(EditorError::new("stale_session", "The graph session changed. Reopen its recovery list.")); }
    let source = store.version(graph, choice.snapshot_id, time).map_err(storage_error)?;
    if source.page_id != choice.page_id || source.block_id != choice.block_id || source.content == choice.expected {
        return Err(EditorError::new("conflict", "The recovery draft changed. Refresh the comparison before resolving."));
    }
    let mut backup = None;
    let result = editor.recover_text(choice.page_id, choice.block_id, choice.expected.clone(), choice.revision, source.content.clone(), || {
        backup = Some(store.retain(&source, &choice.expected, choice.revision, time)
            .map_err(|_| graph_core::Error::Invalid("Recovery storage unavailable; the persisted version was not replaced.".into()))?);
        Ok(())
    })?;
    let (Some(backup_id), Some(&revision)) = (backup, result.revisions.get(&choice.block_id)) else {
        return Err(EditorError::new("internal", "Recovery save was not confirmed. Copies are retained; refresh the comparison before trying again."));
    };
    // This is bookkeeping only. A failure or crash here leaves both the source
    // and the independently durable backup intact. Never issue an unsafe retry.
    if !source.retained {
        store.mark_applied(&source).map_err(|_| EditorError::new("recovery", "Recovery was saved but history could not be updated. Copies are retained; refresh the comparison."))?;
    }
    Ok(RecoveryApplied { backup_id, revision })
}

#[tauri::command]
pub(crate) async fn recovery_apply<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>,
    graph_state: State<'_, crate::AppState>, session: Uuid, choice: RecoveryChoice) -> Result<RecoveryApplied, crate::editor::EditorError> {
    use crate::editor::EditorError;
    let state = state.inner().clone();
    let graph_state = graph_state.inner().clone();
    crate::editor::blocking(move || {
        // Same lock order as graph activation. Capture itself remains independent.
        let mut guard = graph_state.0.lock().map_err(|_| EditorError::new("internal", "graph lock poisoned"))?;
        let active = guard.as_mut().filter(|active| active.token == session)
            .ok_or_else(|| EditorError::new("stale_session", "The graph session changed. Reopen its recovery list."))?;
        with_store(&app, &state, session, |store, graph| apply_choice(&mut active.editor, store, graph, choice, now()))
    }).await
}

#[tauri::command]
pub(crate) async fn recovery_put<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid,
    page_id: Uuid, block_id: Uuid, base: String, revision: i64, content: String, generation: i64) -> Result<RecoveryDraft, RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| {
        store.put_stream(graph, page_id, block_id, session, generation, &base, revision, &content, now())
    }).await
}

#[tauri::command]
pub(crate) async fn recovery_list<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, graph_state: State<'_, crate::AppState>,
    session: Uuid, reconcile: Option<bool>) -> Result<Vec<RecoveryDraft>, crate::editor::EditorError> {
    use crate::editor::EditorError;
    if !reconcile.unwrap_or(false) {
        return run(app, state.inner().clone(), session, |store, graph| store.list_with_history(graph, now())).await.map_err(Into::into);
    }
    let state = state.inner().clone();
    let graph_state = graph_state.inner().clone();
    crate::editor::blocking(move || {
        let mut guard = graph_state.0.lock().map_err(|_| EditorError::new("internal", "graph lock poisoned"))?;
        let active = guard.as_mut().filter(|active| active.token == session)
            .ok_or_else(|| EditorError::new("stale_session", "The graph session changed. Reopen its recovery list."))?;
        with_store(&app, &state, session, |store, graph| {
            let time = now();
            let mut drafts = store.list_with_history(graph, time).map_err(storage_error)?;
            if drafts.iter().any(|d| !d.retained && d.generation.is_some() && d.content != d.base) {
                let mut retired = std::collections::HashSet::new();
                active.editor.retire_recovery_echoes(&drafts, |block, ids| {
                    store.remove(graph, block, ids)
                        .map_err(|_| graph_core::Error::Invalid("Recovery cleanup failed — an older snapshot may appear on reopen.".into()))?;
                    retired.extend(ids.iter().copied());
                    Ok(())
                })?;
                drafts.retain(|draft| !retired.contains(&draft.id));
            }
            Ok(drafts)
        })
    }).await
}

#[tauri::command]
pub(crate) async fn recovery_remove<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid, block_id: Uuid, ids: Vec<Uuid>) -> Result<(), RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| store.remove(graph, block_id, &ids)).await
}

#[tauri::command]
pub(crate) async fn recovery_clear<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid, block_id: Uuid, generation: i64) -> Result<(), RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| store.clear(graph, block_id, session, generation)).await
}

#[tauri::command]
pub(crate) async fn recovery_note_put<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid,
    id: Uuid, block_id: Uuid, date: String, content: String) -> Result<PendingJournalNote, RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| store.note_put(graph, id, block_id, &date, &content, false, now())).await
}

#[tauri::command]
pub(crate) async fn recovery_notes<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid) -> Result<Vec<PendingJournalNote>, RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| store.notes(graph, now())).await
}

#[tauri::command]
pub(crate) async fn recovery_note_remove<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>, session: Uuid,
    id: Uuid, version: i64) -> Result<(), RecoveryError> {
    run(app, state.inner().clone(), session, move |store, graph| store.note_remove(graph, id, version)).await
}

/// Resolve (and cache) the private recovery directory. Shared with startup so
/// first-run detection can respect existing recovery data.
pub(crate) fn root<R: tauri::Runtime>(app: &tauri::AppHandle<R>, state: &RecoveryState) -> Result<PathBuf, RecoveryError> {
    let mut access = state.0.lock().map_err(failure)?;
    if access.root.is_none() { access.root = Some(app.path().app_local_data_dir().map_err(failure)?.join("recovery")); }
    Ok(access.root.as_ref().expect("resolved recovery directory").clone())
}

/// Any existing recovery directory (or inability to inspect it) is evidence of
/// prior use. Never read, expire, or repair drafts during first-run detection.
pub(crate) fn has_stores<R: tauri::Runtime>(app: &tauri::AppHandle<R>, state: &RecoveryState) -> bool {
    let Ok(root) = root(app, state) else { return true; };
    match std::fs::symlink_metadata(root) {
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => false,
        _ => true,
    }
}

#[tauri::command]
pub(crate) async fn recovery_inventory<R: tauri::Runtime>(app: tauri::AppHandle<R>, state: State<'_, RecoveryState>) -> Result<usize, RecoveryError> {
    let state = state.inner().clone();
    tauri::async_runtime::spawn_blocking(move || {
        let access = state.0.lock().map_err(failure)?;
        let root = match &access.root { Some(root) => root.clone(), None => app.path().app_local_data_dir().map_err(failure)?.join("recovery") };
        if !root.exists() { return Ok(0); }
        check_directory(&root)?;
        let mut count = 0;
        for entry in std::fs::read_dir(root).map_err(failure)? {
            let entry = entry.map_err(failure)?;
            if !entry.file_type().map_err(failure)?.is_file() { continue; }
            let path = entry.path();
            if path.extension().and_then(|s| s.to_str()) != Some("sqlite3") { continue; }
            let Some(graph) = path.file_stem().and_then(|s| s.to_str()).and_then(|s| Uuid::parse_str(s).ok()) else { continue; };
            let mut store = RecoveryStore::open(path).map_err(failure)?;
            let has_drafts = store.has_drafts(graph, now()).map_err(failure)?;
            let notes = store.notes(graph, now()).map_err(failure)?;
            if has_drafts || !notes.is_empty() { count += 1; }
        }
        Ok(count)
    }).await.map_err(failure)?
}
