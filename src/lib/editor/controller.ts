import type { Block, EditAction, EditResult, EditorTransport, DeletePreview, RecoveryTransport } from './types.ts';
import { visibleRows, type Row } from './outline.ts';
import { FirstNoteController, type NoteTransport } from '../firstNote.ts';
import type { Page, Outline } from './types.ts';

interface Draft { content: string; generation: number; firstAt: number; group: string }
export interface Selection { start: number; end: number; direction?: 'forward' | 'backward' | 'none' }
export interface Focus extends Selection { id: string; serial: number }
export function errorMessage(error: unknown): string {
  if (typeof error === 'object' && error && 'message' in error) return String(error.message);
  return String(error);
}

/** UI-independent draft/IO coordinator. This is not an authoritative document model.
 * Blocks are acknowledged SQLite DTOs; drafts survive failed saves until explicitly discarded.
 */
export class EditorController {
  session: string | null = null;
  pageId: string | null = null;
  blocks: Block[] = [];
  collapsed = new Set<string>();
  activeId: string | null = null;
  focus: Focus | null = null;
  working = false;
  saving = false;
  composing = false;
  private compositionEpoch = 0;
  error = '';
  canUndo = false;
  canRedo = false;
  revisions: Record<string, number> = {};
  private captureFailures = new Map<string, number>();
  // Conditional cleanup is scoped to the original session, block and acknowledged
  // generation. A capture (including a successful put) cannot resolve this failure.
  private cleanupFailures = new Map<string, [string, string, number]>();
  get protectionError(): string {
    return this.pendingNote?.error || (this.captureFailures.size
      ? 'Recovery storage failed — unsaved text is not protected. Keep the app open and retry recovery.' : '') || (this.cleanupFailures.size
      ? 'Recovery cleanup failed — an older snapshot may appear on reopen.' : '');
  }
  conflicts: { block: Block; revision: number }[] = [];
  private uncertain = new Map<string, { content: string; revision: number; generation: number }>();
  private captured = new Map<string, number>();
  private capturing = new Set<string>();
  private captureTimer?: ReturnType<typeof setTimeout>;
  private captureTail = Promise.resolve();
  private recovery?: RecoveryTransport;
  private drafts = new Map<string, Draft>();
  private timers = new Map<string, ReturnType<typeof setTimeout>>();
  private groups = new Map<string, { id: string; at: number }>();
  private selections = new Map<string, Selection>();
  private tail = Promise.resolve();
  private generation = 0;
  private focusSerial = 0;
  private cachedRows: Row[] | null = null;
  private indexedBlocks: Block[] | null = null;
  private blocksById = new Map<string, Block>();
  pendingNote: FirstNoteController | null = null;
  private inlineRow: Row | null = null;
  private noteTimer?: ReturnType<typeof setTimeout>;
  private noteFirstAt: number | null = null;
  private noteCommit?: Promise<void>;
  private noteInstalled?: (page: Page) => void;
  private quickTaskUncertain: { id: string; page: string; session: string } | null = null;

  private transport: EditorTransport;
  private changed: (scope?: 'draft') => void;
  private timing: { debounce: number; maxWait: number; groupGap: number; ackTimeout?: number };
  constructor(transport: EditorTransport, changed: (scope?: 'draft') => void = () => {},
    timing: { debounce: number; maxWait: number; groupGap: number; ackTimeout?: number } = { debounce: 300, maxWait: 1000, groupGap: 1000 }, recovery?: RecoveryTransport) {
    this.transport = transport; this.changed = changed; this.timing = timing;
    this.recovery = recovery;
  }

  get dirty(): boolean { return this.drafts.size > 0 || !!this.pendingNote?.content || !!this.pendingNote?.submitted; }
  /** Presentation only: a failed request still requires the existing Retry reconciliation. */
  get needsReconciliation(): boolean { return !!this.error && (this.uncertain.size > 0 || !!this.pendingNote?.submitted || !!this.quickTaskUncertain); }
  get awaitingQuickTask(): boolean { return !!this.quickTaskUncertain; }
  /** Graph handoff also guards a complete composition cycle during candidate IO. */
  departureStamp(): string { return JSON.stringify([this.session, this.compositionEpoch, this.generation]); }
  assertDeparture(stamp: string): void {
    this.guardComposition();
    if (stamp !== this.departureStamp() || this.dirty || this.saving || this.working) throw new Error('Editor input changed during graph opening. Try again after saving.');
  }
  get status(): string { return this.error ? 'Error — unsaved changes may remain' : this.composing ? 'Composing — finish input before leaving' : this.saving ? 'Saving…' : this.dirty ? 'Unsaved' : 'Saved'; }
  get protection(): string {
    if (this.protectionError) return this.protectionError;
    if (this.composing) return 'Composition is not recovery-protected until finalized';
    if (!this.dirty) return 'No pending text drafts';
    return [...this.drafts].every(([id, d]) => this.captured.get(id) === d.generation) ? 'Draft recovery snapshot stored locally' : 'Recovery snapshot pending';
  }
  rows(): Row[] { return this.inlineRow ? [this.inlineRow] : (this.cachedRows ??= visibleRows(this.blocks, this.collapsed)); }
  previewNote(date: string, transport: NoteTransport, installed: (page: Page) => void): void {
    if (!this.session || this.blocks.length || this.pendingNote) return;
    const note = new FirstNoteController(this.session, date, transport, () => this.changed('draft'), undefined, 700, this.timing.ackTimeout);
    this.pendingNote = note;
    this.inlineRow = { block: { id: note.blockId, page_id: this.pageId ?? '', parent_id: null, position: 0, content: '', task_status: null }, depth: 0, hasChildren: false };
    this.noteInstalled = installed;
    this.changed();
  }
  private stopNoteTimer() { if (this.noteTimer) clearTimeout(this.noteTimer); this.noteTimer = undefined; }
  private clearNotePreview() {
    this.stopNoteTimer(); this.noteFirstAt = null; this.pendingNote = null; this.inlineRow = null; this.noteInstalled = undefined;
  }
  private scheduleNote() {
    this.stopNoteTimer();
    if (!this.pendingNote?.content.trim() || this.composing || this.error) { this.noteFirstAt = null; return; }
    this.noteFirstAt ??= Date.now();
    this.noteTimer = setTimeout(() => {
      this.noteTimer = undefined;
      void this.savePendingNote().catch(() => {});
    }, Math.max(0, Math.min(this.timing.debounce, this.timing.maxWait - (Date.now() - this.noteFirstAt))));
  }
  private savePendingNote(): Promise<void> {
    if (this.noteCommit) return this.noteCommit;
    const note = this.pendingNote;
    if (!note) return Promise.resolve();
    if (note.stamp === '0:0' && !note.submitted && !this.error) return Promise.resolve();
    const wasWorking = this.working;
    this.working = true; this.changed();
    const work = async () => {
      try {
        this.guardComposition(); this.stopNoteTimer(); this.noteFirstAt = null;
        if (this.error) throw new Error(this.error);
        if (!note.content.trim() && !note.submitted) {
          if (note.stamp !== '0:0') await note.discard();
          return;
        }
        let outline: Outline | undefined;
        const result = await note.submit(async receipt => {
          if (this.session !== note.session || this.pendingNote !== note) throw new Error('The graph session changed. Reopen its recovery list.');
          const loaded = await this.transport.page(note.session, receipt.page.id);
          const block = loaded.blocks.find(b => b.id === note.blockId);
          if (!block || block.content !== receipt.block.content || loaded.revisions?.[block.id] !== receipt.revision) {
            throw new Error('The persisted note differs. Copy the retained text if needed; it will not be overwritten.');
          }
          outline = loaded;
        });
        const loaded = outline!;
        this.pageId = result.page.id; this.blocks = loaded.blocks; this.revisions = loaded.revisions;
        this.canUndo = loaded.can_undo; this.canRedo = loaded.can_redo; this.cachedRows = null;
        const installed = this.noteInstalled;
        // Preserve the virtual row key, current native selection and focus serial.
        this.clearNotePreview(); installed?.(result.page);
      } catch (error) { this.error = errorMessage(error); throw error; }
      finally { this.noteCommit = undefined; if (!wasWorking) this.working = false; this.changed(); }
    };
    return this.noteCommit = Promise.resolve().then(work);
  }
  /** All acknowledged block changes replace the array; drafts never invalidate this index. */
  private block(id: string): Block | undefined {
    if (this.indexedBlocks !== this.blocks) {
      this.blocksById = new Map(this.blocks.map(block => [block.id, block]));
      this.indexedBlocks = this.blocks;
    }
    return this.blocksById.get(id);
  }
  text(id: string): string { return id === this.pendingNote?.blockId ? this.pendingNote.content : this.drafts.get(id)?.content ?? this.block(id)?.content ?? ''; }
  selection(id: string): Selection { return this.selections.get(id) ?? { start: this.text(id).length, end: this.text(id).length }; }
  remember(id: string, selection: Selection): void { this.selections.set(id, selection); }
  activate(id: string, selection = this.selection(id)): void {
    if (this.composing && id !== this.activeId) return;
    this.activeId = id;
    this.focus = { id, ...selection, serial: ++this.focusSerial };
    this.changed();
  }

  reveal(id: string): void {
    if (!this.blocks.some(b => b.id === id)) throw new Error('Matching block no longer exists');
    let parent = this.blocks.find(b => b.id === id)?.parent_id;
    const seen = new Set<string>();
    while (parent && !seen.has(parent)) {
      seen.add(parent); this.collapsed.delete(parent);
      parent = this.blocks.find(b => b.id === parent)?.parent_id;
    }
    this.cachedRows = null; this.activate(id, { start: 0, end: 0 });
  }

  reset(session: string): void {
    if (this.dirty || this.saving || this.working || this.composing) throw new Error('Flush before changing graph');
    this.clearTimers(); this.clearNotePreview(); this.groups.clear(); this.selections.clear();
    this.session = session; this.pageId = null; this.blocks = []; this.collapsed.clear();
    this.activeId = null; this.focus = null; this.canUndo = false; this.canRedo = false;
    this.error = ''; this.cachedRows = null; this.changed();
    this.revisions = {}; this.uncertain.clear(); this.conflicts = []; this.captured.clear();
  }

  private guardComposition(epoch?: number): void {
    if (this.composing || (epoch !== undefined && epoch !== this.compositionEpoch)) throw new Error('Finish text composition before leaving the editor');
  }

  async load(pageId: string): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.working) throw new Error('Wait for the current editor operation');
    this.working = true; this.changed();
    try {
      await this.flush();
      this.guardComposition(epoch);
      if (!this.session) throw new Error('Open a graph first');
      const result = await this.transport.page(this.session, pageId);
      this.guardComposition(epoch);
      this.clearNotePreview(); this.pageId = pageId; this.blocks = result.blocks;
      this.revisions = result.revisions ?? {}; this.conflicts = []; this.uncertain.clear();
      this.canUndo = result.can_undo; this.canRedo = result.can_redo;
      this.activeId = null; this.focus = null; this.groups.clear(); this.cachedRows = null;
    } finally { this.working = false; this.changed(); }
  }

  /** Detach an acknowledged page for a date-only journal preview. No graph writes. */
  async unload(): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.working) throw new Error('Wait for the current editor operation');
    this.working = true; this.changed();
    try {
      await this.flush(); this.guardComposition(epoch);
      this.clearNotePreview(); this.pageId = null; this.blocks = []; this.revisions = {};
      this.activeId = null; this.focus = null; this.canUndo = false; this.canRedo = false;
      this.cachedRows = null; this.groups.clear();
    } finally { this.working = false; this.changed(); }
  }

  setDraft(id: string, content: string): void {
    if (id === this.pendingNote?.blockId) {
      if (((this.working || this.pendingNote.submitted) && !this.composing) || this.pendingNote.content === content) return;
      this.generation++; this.pendingNote.input(content); this.scheduleNote(); return;
    }
    if (((this.working || this.awaitingQuickTask) && !this.composing) || !this.block(id)) return;
    const now = Date.now();
    let group = this.groups.get(id);
    if (!group || now - group.at > this.timing.groupGap) group = { id: crypto.randomUUID(), at: now };
    group.at = now; this.groups.set(id, group);
    this.drafts.set(id, { content, generation: ++this.generation, firstAt: this.drafts.get(id)?.firstAt ?? now, group: group.id });
    this.schedule(id); this.scheduleCapture(); this.changed('draft');
  }

  composition(active: boolean): void {
    if (active && !this.composing) this.compositionEpoch++;
    this.composing = active;
    if (this.pendingNote && this.activeId === this.pendingNote.blockId) this.pendingNote.composition(active);
    if (active) { this.clearTimers(); this.stopNoteTimer(); }
    else { for (const id of this.drafts.keys()) this.schedule(id); this.scheduleCapture(); this.scheduleNote(); }
    this.changed();
  }

  leave(id: string): void {
    if (id === this.pendingNote?.blockId) return;
    this.groups.delete(id);
    if (!this.composing) void this.save(id).catch(() => {});
  }

  private schedule(id: string): void {
    const timer = this.timers.get(id); if (timer) clearTimeout(timer);
    if (this.error || this.composing) return;
    const elapsed = Date.now() - (this.drafts.get(id)?.firstAt ?? Date.now());
    this.timers.set(id, setTimeout(() => { this.timers.delete(id); void this.save(id).catch(() => {}); },
      Math.max(0, Math.min(this.timing.debounce, this.timing.maxWait - elapsed))));
  }
  private clearTimers(): void { for (const timer of this.timers.values()) clearTimeout(timer); this.timers.clear(); }
  private scheduleCapture(): void {
    if (!this.recovery || this.composing || this.captureTimer) return;
    this.captureTimer = setTimeout(() => { this.captureTimer = undefined; void this.capture().catch(() => {}); }, 700);
  }
  async capture(): Promise<void> {
    if (this.captureTimer) clearTimeout(this.captureTimer);
    this.captureTimer = undefined;
    if (!this.recovery || this.composing) return;
    const work = this.captureTail.then(async () => {
      if (this.composing) return;
      for (const [id, draft] of [...this.drafts]) {
        if (this.composing) return;
        if (this.drafts.get(id)?.generation !== draft.generation) continue;
        if (this.captured.get(id) === draft.generation) continue;
        const block = this.block(id);
        if (!block) continue;
        if (block.content === draft.content && !this.uncertain.has(id)) continue;
        const key = JSON.stringify([this.session, id]);
        this.capturing.add(key);
        try {
          await this.recovery!.put(...this.context(), id, block.content, this.revisions[id] ?? 0, draft.content, draft.generation);
          this.captured.set(id, draft.generation); this.captureFailures.delete(key);
        } catch { this.captureFailures.set(key, draft.generation); throw new Error(this.protectionError); }
        finally { this.capturing.delete(key); this.changed(); }
      }
    });
    this.captureTail = work.catch(() => {}); return work;
  }
  private clearRecovery(id: string, generation: number): void {
    if (!this.recovery) return;
    const session = this.session!;
    this.captureTail = this.captureTail.then(() => this.cleanup(session, id, generation));
  }
  private async cleanup(session: string, id: string, generation: number): Promise<void> {
    const key = JSON.stringify([session, id]);
    if ((this.captureFailures.get(key) ?? Infinity) <= generation) this.captureFailures.delete(key);
    try {
      await this.recovery!.clear(session, id, generation);
      if ((this.cleanupFailures.get(key)?.[2] ?? 0) <= generation) this.cleanupFailures.delete(key);
      if (this.session === session && (this.captured.get(id) ?? Infinity) <= generation) this.captured.delete(id);
    } catch {
      if ((this.cleanupFailures.get(key)?.[2] ?? 0) <= generation) this.cleanupFailures.set(key, [session, id, generation]);
    }
    finally { this.changed(); }
  }
  /** Explicit UI retry only; scheduled/no-op captures never retry cleanup.
   * Keep original session tokens: a stale token must fail, never target a new graph.
   */
  async retryRecovery(): Promise<void> {
    this.guardComposition();
    if (this.pendingNote) { await this.pendingNote.flush(); return; }
    await this.capture();
    this.guardComposition();
    const work = this.captureTail.then(async () => {
      for (const args of [...this.cleanupFailures.values()]) await this.cleanup(...args);
    });
    this.captureTail = work.catch(() => {});
    await work;
  }
  private enqueue<T>(work: () => Promise<T>): Promise<T> {
    const next = this.tail.then(work);
    this.tail = next.then(() => {}, () => {});
    return next;
  }
  private async acknowledge<T>(request: Promise<T>, message = 'Text save acknowledgement timed out. Draft retained; Retry compares persisted state.'): Promise<T> {
    let timer: ReturnType<typeof setTimeout> | undefined;
    try {
      return await Promise.race([request, new Promise<never>((_, reject) => {
        timer = setTimeout(() => reject(new Error(message)), this.timing.ackTimeout ?? 10000);
      })]);
    } finally { if (timer) clearTimeout(timer); }
  }
  private context(): [string, string] {
    if (!this.session || !this.pageId) throw new Error('Select a page first');
    return [this.session, this.pageId];
  }
  private apply(result: EditResult): void {
    const removed = new Set(result.removed);
    const updates = new Map(result.changed.map(b => [b.id, b]));
    this.blocks = this.blocks.filter(b => !removed.has(b.id)).map(b => {
      const updated = updates.get(b.id); updates.delete(b.id); return updated ?? b;
    }).concat([...updates.values()]);
    for (const id of removed) { this.drafts.delete(id); this.selections.delete(id); this.collapsed.delete(id); }
    this.canUndo = result.can_undo; this.canRedo = result.can_redo; this.cachedRows = null;
    Object.assign(this.revisions, result.revisions ?? {});
  }

  private save(id: string): Promise<void> {
    return this.enqueue(async () => {
      if (this.error) throw new Error(this.error);
      if (this.composing) return;
      const draft = this.drafts.get(id);
      if (!draft) return;
      const block = this.block(id);
      if (!block) throw new Error('Draft block is missing; reload explicitly to discard');
      // A local equality check must not authorize dropping an older snapshot.
      // If a capture exists (or its write is uncertain), validate even a revert
      // with the same revision-guarded no-op used for other canonical saves.
      const key = JSON.stringify([this.session, id]);
      if (block.content === draft.content && !this.captured.has(id) && !this.captureFailures.has(key) && !this.capturing.has(key)) {
        this.drafts.delete(id); this.changed(); return;
      }
      this.saving = true; this.changed();
      try {
        const revision = this.revisions[id] ?? 0;
        this.uncertain.set(id, { content: draft.content, revision, generation: draft.generation });
        const result = await this.acknowledge(this.transport.apply(...this.context(), { kind: 'save_text', id, expected: block.content, revision, content: draft.content }, draft.group));
        this.apply(result);
        this.uncertain.delete(id); this.clearRecovery(id, draft.generation);
        if (this.drafts.get(id)?.generation === draft.generation) this.drafts.delete(id);
      } catch (error) { this.error = errorMessage(error); throw error; }
      finally { this.saving = false; this.changed(); }
    });
  }

  async flush(): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.pendingNote) { await this.savePendingNote(); this.guardComposition(epoch); }
    this.clearTimers();
    await this.tail;
    this.guardComposition(epoch);
    await this.capture().catch(() => {}); // A working canonical save is still safer than keeping text only in RAM.
    this.guardComposition(epoch);
    if (this.error) throw new Error(this.error);
    while (this.drafts.size) {
      this.guardComposition(epoch);
      for (const id of [...this.drafts.keys()]) { this.guardComposition(epoch); await this.save(id); }
    }
    this.clearTimers();
    await this.captureTail;
    this.guardComposition(epoch);
  }

  async retry(): Promise<void> {
    this.guardComposition();
    if (this.working) return;
    if (this.pendingNote) { this.error = ''; await this.flush(); return; }
    if (this.quickTaskUncertain) { await this.reconcileQuickTask(); return; }
    await this.tail;
    this.guardComposition();
    if (this.uncertain.size) {
      const remote = await this.transport.page(...this.context());
      this.guardComposition();
      this.conflicts = [];
      for (const [id, sent] of this.uncertain) {
        const stored = remote.blocks.find(b => b.id === id);
        const old = this.blocks.find(b => b.id === id);
        const revision = remote.revisions?.[id] ?? 0;
        if (stored && ((stored.content === sent.content && revision === sent.revision + 1)
            || (stored.content === old?.content && revision === sent.revision))) {
          if (stored.content === sent.content && revision === sent.revision + 1) this.clearRecovery(id, sent.generation);
          this.blocks = this.blocks.map(b => b.id === id ? stored : b); this.revisions[id] = revision; this.cachedRows = null;
          this.uncertain.delete(id);
        } else if (stored) this.conflicts.push({ block: stored, revision });
        else { this.error = 'The edited block was deleted. Your text remains in the draft/recovery store; compare or copy it before discarding.'; this.changed(); throw new Error(this.error); }
      }
      if (this.conflicts.length) { this.error = 'Persisted text changed. Compare both versions below before replacing it.'; this.changed(); throw new Error(this.error); }
    }
    this.error = ''; this.changed(); await this.flush();
  }

  async resolveConflict(id: string): Promise<void> {
    this.guardComposition();
    if (this.working) return;
    const conflict = this.conflicts.find(c => c.block.id === id);
    if (!conflict) return;
    this.blocks = this.blocks.map(b => b.id === id ? conflict.block : b);
    this.revisions[id] = conflict.revision; this.uncertain.delete(id);
    this.conflicts = this.conflicts.filter(c => c.block.id !== id);
    if (!this.conflicts.length) { this.error = ''; await this.flush(); }
    this.changed();
  }

  async deleteSubtree(id: string, confirm: (preview: DeletePreview) => Promise<boolean>): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.working) return;
    this.working = true; this.changed();
    try {
      await this.flush();
      const preview = await this.enqueue(() => this.transport.prepareDelete(...this.context(), id));
      this.guardComposition(epoch);
      if (preview.requires_confirmation && !await confirm(preview)) { this.activate(id); return; }
      const result = await this.enqueue(() => { this.guardComposition(epoch); return this.transport.apply(...this.context(), { kind: 'delete', id, token: preview.token }, null); });
      this.apply(result); this.groups.clear();
      if (result.focus_id) this.reveal(result.focus_id);
      else { this.activeId = null; this.focus = null; }
    } catch (error) { this.error = errorMessage(error); throw error; }
    finally { this.working = false; this.changed(); }
  }

  async discardAndReload(): Promise<void> {
    this.guardComposition();
    if (this.pendingNote || this.quickTaskUncertain) return;
    const epoch = this.compositionEpoch;
    await this.tail;
    this.guardComposition(epoch);
    if (this.working || !this.pageId || !this.session) return;
    this.working = true; this.changed();
    try {
      const result = await this.transport.page(this.session, this.pageId);
      this.guardComposition(epoch);
      this.clearTimers(); this.drafts.clear(); this.groups.clear(); this.error = '';
      this.blocks = result.blocks; this.canUndo = result.can_undo; this.canRedo = result.can_redo;
      this.revisions = result.revisions ?? {}; this.uncertain.clear(); this.conflicts = [];
      this.activeId = null; this.focus = null; this.cachedRows = null;
    } finally { this.working = false; this.changed(); }
  }

  async deleteEmptyLeaf(id: string, forward: boolean): Promise<void> {
    if (this.working || this.composing || this.activeId !== id || this.text(id) || this.blocks.length <= 1) return;
    const rows = this.rows();
    const index = rows.findIndex(row => row.block.id === id);
    const row = rows[index];
    if (!row || row.hasChildren) return;
    if (forward && (!rows[index + 1] || rows[index + 1].block.parent_id !== row.block.parent_id)) return;
    await this.action({ kind: 'delete_empty_leaf', id, forward, expected_task: row.block.task_status });
  }

  async moveSibling(id: string, direction: -1 | 1, selection = this.selection(id)): Promise<void> {
    if (this.working || this.composing || this.error || this.pendingNote) return;
    const block = this.block(id);
    if (!block) return;
    const siblings = this.rows().filter(row => row.block.parent_id === block.parent_id);
    const index = siblings.findIndex(row => row.block.id === id);
    if (index < 0 || !siblings[index + direction]) return;
    await this.action({ kind: 'reorder', id, direction }, selection);
  }

  async quickTask(id: string): Promise<void> {
    if (this.working || this.composing || this.error || this.activeId !== id || this.pendingNote) return;
    const current = this.block(id)?.task_status;
    // Legacy CANCELLED remains readable and explicitly changeable through the menu.
    if (current === undefined || current === 'cancelled') return;
    const next = current === null ? 'todo' : current === 'todo' ? 'doing' : current === 'doing' ? 'done' : null;
    await this.action({ kind: 'task', id, expected: current, status: next }, this.selection(id), true);
  }

  private async reconcileQuickTask(): Promise<void> {
    const attempted = this.quickTaskUncertain;
    if (!attempted || this.working || this.session !== attempted.session || this.pageId !== attempted.page) return;
    const epoch = this.compositionEpoch;
    this.working = true; this.changed();
    try {
      const outline = await this.transport.page(attempted.session, attempted.page);
      this.guardComposition(epoch);
      this.blocks = outline.blocks; this.revisions = outline.revisions;
      this.canUndo = outline.can_undo; this.canRedo = outline.can_redo; this.cachedRows = null;
      if (!this.block(attempted.id) && this.activeId === attempted.id) { this.activeId = null; this.focus = null; }
      this.quickTaskUncertain = null; this.error = '';
    } finally { this.working = false; this.changed(); }
  }

  async action(action: EditAction | { kind: 'undo' | 'redo' }, selection?: Selection, quickTask = false): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.working) return;
    this.working = true; this.changed();
    try {
      await this.flush();
      const result = await this.enqueue(async () => {
        this.guardComposition(epoch);
        if (action.kind === 'undo' || action.kind === 'redo') return this.transport.history(...this.context(), action.kind === 'redo');
        const [session, page] = this.context();
        const write = this.transport.apply(session, page, action as EditAction, null);
        if (!quickTask || action.kind !== 'task') return write;
        try { return await this.acknowledge(write, 'Task change acknowledgement timed out. Retry checks the persisted task without repeating the change.'); }
        catch (error) {
          // Typed validation/storage errors are acknowledged rejections. A
          // transport failure may be a committed mutation; never replay it.
          if (!(typeof error === 'object' && error && 'code' in error && ['invalid', 'stale_session', 'busy', 'storage'].includes(String(error.code)))) {
            this.quickTaskUncertain = { session, page, id: action.id };
          }
          throw error;
        }
      });
      this.apply(result); this.groups.clear();
      if (result.focus_id) {
        // History/moves may reveal a node inside a collapsed subtree.
        let parent = this.blocks.find(b => b.id === result.focus_id)?.parent_id;
        const seen = new Set<string>();
        while (parent && !seen.has(parent)) { seen.add(parent); this.collapsed.delete(parent); parent = this.blocks.find(b => b.id === parent)?.parent_id; }
        this.cachedRows = null;
        const caret = action.kind === 'split' || action.kind === 'append' || action.kind === 'delete_empty_leaf' ? { start: 0, end: 0 }
          : selection ?? this.selection(result.focus_id);
        if (!quickTask) this.activate(result.focus_id, caret);
      } else if (this.activeId && !this.blocks.some(b => b.id === this.activeId)) { this.activeId = null; this.focus = null; }
    } catch (error) { this.error = errorMessage(error); throw error; }
    finally { this.working = false; this.changed(); }
  }

  async toggle(id: string, collapse = !this.collapsed.has(id)): Promise<void> {
    this.guardComposition();
    const epoch = this.compositionEpoch;
    if (this.working || this.collapsed.has(id) === collapse || !this.rows().some(row => row.block.id === id && row.hasChildren)) return;
    this.working = true; this.changed();
    try {
      await this.flush();
      this.guardComposition(epoch);
      if (collapse) this.collapsed.add(id); else this.collapsed.delete(id);
      this.cachedRows = null;
      if (this.activeId && !this.rows().some(row => row.block.id === this.activeId)) this.activate(id);
    } finally { this.working = false; this.changed(); }
  }

  navigate(id: string, direction: -1 | 1): void {
    const rows = this.rows(); const index = rows.findIndex(row => row.block.id === id);
    const target = rows[index + direction];
    if (target) { this.leave(id); const at = direction === -1 ? this.text(target.block.id).length : 0; this.activate(target.block.id, { start: at, end: at }); }
  }
}
