<script lang="ts">
  import BlockRow from './BlockRow.svelte';
  import BlockActions from './BlockActions.svelte';
  import PageHeader from './PageHeader.svelte';
  import type { BlockMenuItem } from './blockMenu';
  import type { Row } from './outline';
  import type { EditorController } from './controller';
  import type { Page, DeletePreview, TaskState } from './types';
  import { tick } from 'svelte';
  import type { InlineReference } from '../references';
  import { tr } from '../preferences';
  import ErrorNotice from '../ErrorNotice.svelte';
  import { busyControl } from '../busyControl';
  import { textDirection } from '../textDirection';
  let { editor, revision, rowsRevision, disabled = false, pages, references, referencesBusy = false, onReference,
    title = 'Page', journalDay = null, onJournal, onRename, recoveryCount = 0, onRecovery }: {
    editor: EditorController; revision: number; rowsRevision: number; disabled?: boolean; pages: Page[];
    references: InlineReference[]; referencesBusy?: boolean; onReference: (reference: InlineReference) => void;
    title?: string; journalDay?: string | null; onJournal?: (day: string) => void; onRename?: () => void; recoveryCount?: number; onRecovery?: () => void;
  } = $props();
  const view = $derived.by(() => { revision; return {
    busy: editor.working || disabled, status: editor.status, error: editor.error,
    canUndo: !editor.pendingNote && (editor.canUndo || editor.dirty), canRedo: !editor.pendingNote && editor.canRedo,
    protection: editor.protection, protectionError: editor.protectionError, conflicts: editor.conflicts,
    dirty: editor.dirty,
    composing: editor.composing, pending: editor.pendingNote,
    readOnly: editor.awaitingQuickTask || !!editor.pendingNote?.submitted,
    session: editor.session, pageId: editor.pageId,
  }; });
  const rowsView = $derived.by(() => { rowsRevision; return {
    rows: editor.rows(), active: editor.activeId, focus: editor.focus,
    busy: editor.working || disabled,
  }; });
  const emptyPage: Row = { block: { id:'empty-page', page_id:'', parent_id:null, position:0, content:'', task_status:null }, depth:0, hasChildren:false };
  let previousActive: string | null = null;
  $effect(() => {
    if (view.busy) return;
    if (previousActive && !rowsView.active) document.getElementById('editor-toolbar')?.focus();
    previousActive = rowsView.active;
  });
  function run(operation: Promise<void>) { void operation.catch(() => {}); }
  let confirmation: { count: number; resolve: (accepted: boolean) => void } | null = $state(null);
  let dialog: HTMLDialogElement;
  let shortcuts: HTMLDialogElement;
  let discardDrafts: HTMLDialogElement;
  function confirmDeletion(preview: DeletePreview): Promise<boolean> {
    return new Promise((resolve, reject) => {
      confirmation = { count: preview.count, resolve };
      void tick().then(() => dialog.showModal()).catch(error => { confirmation = null; reject(error); });
    });
  }
  function answer(accepted: boolean) {
    const pending = confirmation;
    dialog.close(); confirmation = null; pending?.resolve(accepted);
  }
  async function remove(id = rowsView.active) {
    if (!id) return;
    await editor.deleteSubtree(id, confirmDeletion);
    if (!editor.activeId) document.getElementById('editor-toolbar')?.focus();
  }
  const pageItems = $derived.by((): BlockMenuItem[] => {
    const items: BlockMenuItem[] = [
      {key:'rename',label:$tr('Rename page'),disabled:!onRename},
      {key:'undo',label:`${$tr('Undo')} · Ctrl/Cmd Z`,disabled:!view.canUndo},
      {key:'redo',label:`${$tr('Redo')} · Ctrl/Cmd Shift Z`,disabled:!view.canRedo},
    ];
    if (recoveryCount) items.push({key:'recovery',label:`${$tr('Review recovery drafts')} (${recoveryCount})`});
    items.push({key:'shortcuts',label:$tr('Keyboard shortcuts'),separated:true});
    return items;
  });
  function pageAction(key: string) {
    const item = pageItems.find(item=>item.key===key);
    if (!item || item.disabled || disabled || editor.working || editor.composing) return;
    if (key==='undo'||key==='redo') run(editor.action({kind:key}));
    else if(key==='rename') onRename?.();
    else if(key==='recovery') onRecovery?.();
    else if(key==='shortcuts') shortcuts.showModal();
  }
  const contextId = $props.id();
  let blockMenu: BlockActions;
  let menuTarget: { id: string; session: string | null; pageId: string | null } | null = $state(null);
  const menuRow = $derived(rowsView.rows.find(row => row.block.id === menuTarget?.id));
  const menuItems = $derived.by((): BlockMenuItem[] => {
    if (!menuRow) return [];
    const block = menuRow.block;
    const siblings = rowsView.rows.filter(row => row.block.parent_id === block.parent_id);
    const index = siblings.findIndex(row => row.block.id === block.id);
    const taskItems: BlockMenuItem[] = ([null, 'todo', 'doing', 'done'] as const).map(status => ({
      key: `task:${status ?? 'none'}`, label: $tr(status === null ? 'No task' : status === 'todo' ? 'TODO' : status === 'doing' ? 'DOING' : 'DONE'),
      checked: block.task_status === status,
    }));
    if (block.task_status === 'cancelled') taskItems.push({ key:'legacy', label:$tr('CANCELLED'), checked:true, disabled:true });
    const current = taskItems.find(item => item.checked)!.label;
    const result: BlockMenuItem[] = [{ key:'task-status', label:`${$tr('Task status')}: ${current}`, children:taskItems }];
    if (menuRow.hasChildren) {
      const collapsed = editor.collapsed.has(block.id);
      result.push({ key:'collapse', label:`${$tr(collapsed ? 'Expand children' : 'Collapse children')} · Ctrl+Shift+${collapsed ? ']' : '['}`, separated:true });
    }
    result.push(
      { key:'indent', label:$tr('Indent'), disabled:index <= 0, separated:true },
      { key:'outdent', label:$tr('Outdent'), disabled:!block.parent_id },
      { key:'up', label:$tr('Move up'), disabled:index <= 0 },
      { key:'down', label:$tr('Move down'), disabled:index === siblings.length - 1 },
    );
    for (const reference of references.filter(r => r.source_block_id === block.id)) result.push({
      key:`reference:${reference.title_key}`, label:`${$tr(reference.target_page_id ? 'Open referenced page' : 'Create referenced page')} [[${reference.label}]]`,
      disabled:view.dirty || referencesBusy,
    });
    result.push({ key:'delete', label:$tr('Delete…'), danger:true, separated:true });
    return result;
  });
  function showActions(id: string, trigger: HTMLButtonElement, last = false) {
    if (view.busy || view.composing || editor.composing || editor.working) return;
    if (menuTarget) { blockMenu.dismiss(true); return; }
    menuTarget = { id, session:editor.session, pageId:editor.pageId };
    void blockMenu.show(trigger, last);
  }
  function chooseAction(key: string) {
    const target = menuTarget;
    if (!target || view.busy || editor.working || editor.composing || target.session !== editor.session || target.pageId !== editor.pageId) return;
    const row = rowsView.rows.find(row => row.block.id === target.id);
    const item = menuItems.flatMap(item => item.children ?? [item]).find(item => item.key === key);
    if (!row || !item || item.disabled) return;
    const id = target.id, selection = editor.selection(id);
    if (key.startsWith('task:')) {
      const status = (key.slice(5) === 'none' ? null : key.slice(5)) as TaskState | null;
      if (status !== row.block.task_status) run(editor.action({ kind:'task', id, expected:row.block.task_status, status }, selection));
    } else if (key === 'collapse') run(editor.toggle(id));
    else if (key === 'delete') run(remove(id));
    else if (key === 'indent' || key === 'outdent') run(editor.action({ kind:key, id }, selection));
    else if (key === 'up' || key === 'down') run(editor.action({ kind:'reorder', id, direction:key === 'up' ? -1 : 1 }, selection));
    else if (key.startsWith('reference:') && !view.dirty && !referencesBusy) {
      const reference = references.find(r => r.source_block_id === id && `reference:${r.title_key}` === key);
      if (reference) onReference(reference);
    }
  }
  $effect(() => {
    if (menuTarget && (menuTarget.session !== view.session || menuTarget.pageId !== view.pageId || !menuRow)) blockMenu?.dismiss(false);
  });
</script>

<PageHeader {title} day={journalDay} context={`${view.session}:${view.pageId}`} busy={view.busy || view.composing} items={pageItems} onAction={pageAction} {onJournal} />
<dialog bind:this={shortcuts} aria-label={$tr('Keyboard shortcuts')}><h3>{$tr('Keyboard shortcuts')}</h3><p>{$tr('Enter: split · Shift+Enter: newline · Tab / Shift+Tab: nest · Alt+Shift+↑/↓: reorder · Escape: leave text editor. Changes autosave.')}</p><button onclick={()=>shortcuts.close()}>{$tr('Done')}</button></dialog>
<BlockActions bind:this={blockMenu} id={contextId} items={menuItems} busy={view.busy || view.composing}
  onChoose={chooseAction} onClose={() => menuTarget = null} />
{#if view.error || view.protectionError || view.conflicts.length}
<section class="editor-problems" aria-label={$tr('Writing needs attention')}>
  <h3>{$tr('Writing needs attention')}</h3>
  {#if view.error}<section class="save-problem" aria-label={$tr('Current save')}>
    <ErrorNotice message={view.error} />
    <button class="safe-action" use:busyControl={view.busy || view.composing} onclick={() => run(editor.retry())}>{$tr('Retry saves / clear error')}</button>
    {#if !view.readOnly && !view.pending}<details><summary>{$tr('Destructive actions')}</summary><button class="danger" use:busyControl={view.busy || view.composing} onclick={() => discardDrafts.showModal()}>{$tr('Discard unsaved drafts and reload')}</button></details>{/if}
  </section>{/if}
  {#if view.protectionError}<section aria-label={$tr('Recovery failed')}>
    <ErrorNotice message={view.protectionError} />
    <button class="safe-action" use:busyControl={view.busy || view.composing} onclick={() => run(editor.retryRecovery())}>{$tr('Retry recovery snapshot')}</button>
  </section>{/if}
{#each view.conflicts as conflict (conflict.block.id)}
  <section aria-label={$tr('Text save conflict')}>
    <p>{$tr('Persisted text changed. Replacing it requires your explicit choice.')}</p>
    <label>{$tr('Persisted version')}<textarea readonly value={conflict.block.content} {...textDirection()}></textarea></label>
    <label>{$tr('Your unsaved version')}<textarea readonly value={editor.text(conflict.block.id)} {...textDirection()}></textarea></label>
    <button disabled={view.busy} onclick={() => run(editor.resolveConflict(conflict.block.id))}>{$tr('Replace compared persisted text with my draft')}</button>
  </section>
{/each}
</section>
{/if}
<dialog bind:this={discardDrafts} aria-labelledby="discard-unsaved-heading"><h3 id="discard-unsaved-heading">{$tr('Discard unsaved drafts and reload')}?</h3>
  <p>{$tr('Unsaved text will be discarded only after a successful reload. This choice cannot be undone.')}</p>
  <button onclick={()=>discardDrafts.close()}>{$tr('Cancel')}</button>
  <button class="danger" use:busyControl={view.busy || view.composing} onclick={()=>{discardDrafts.close();run(editor.discardAndReload());}}>{$tr('Discard unsaved drafts and reload')}</button>
</dialog>
<dialog bind:this={dialog} aria-labelledby="delete-heading" oncancel={event => { event.preventDefault(); answer(false); }}>
  <h3 id="delete-heading">{$tr('Delete {count} block(s)?', { count: confirmation?.count ?? 0 })}</h3>
  <p>{$tr('The selected block and all descendants will be deleted. You can undo this during this graph session.')}</p>
  <button onclick={() => answer(false)}>{$tr('Cancel')}</button>
  <button onclick={() => answer(true)}>{$tr('Delete {count} block(s)', { count: confirmation?.count ?? 0 })}</button>
</dialog>
  <div class="outline" role="group" aria-label={$tr('Page blocks')} aria-busy={view.busy}>
    {#if !rowsView.rows.length}
      <BlockRow row={emptyPage} {editor} {pages} text="" active={false} busy={view.busy} composing={view.composing} collapsed={false} focus={null}
        provisional onActivate={() => run(editor.action({ kind:'append' }))} />
    {/if}
    {#each rowsView.rows as row (row.block.id)}
      <BlockRow {row} {editor} {pages} text={editor.text(row.block.id)} active={rowsView.active === row.block.id}
        busy={rowsView.busy} composing={view.composing} collapsed={editor.collapsed.has(row.block.id)} focus={rowsView.focus}
        provisional={view.pending?.blockId === row.block.id} readOnly={view.readOnly}
        onActions={showActions} {contextId} contextExpanded={menuTarget?.id === row.block.id} />
      <div class="block-references" style:--depth={Math.min(row.depth, 20)}>
        {#each references.filter(r => r.source_block_id === row.block.id) as reference (reference.title_key)}
          <button use:busyControl={view.busy || view.dirty || referencesBusy} onclick={() => onReference(reference)}
            title={$tr(reference.target_page_id ? 'Open referenced page' : 'Create referenced page')}><bdi>[[{reference.label}]]</bdi>{#if reference.target_title && reference.target_title !== reference.label} → <bdi>{reference.target_title}</bdi>{/if}{reference.target_page_id ? '' : ` ${$tr('(create)')}`}</button>
        {/each}
      </div>
    {/each}
  </div>

<style>
  button { font: inherit; padding: 5px 8px; cursor: pointer; }
  .editor-problems { border:1px solid var(--danger); border-inline-start-width:3px; padding:12px; margin-block:12px; }
  .editor-problems h3 { margin:0 0 8px; font-size:13px; }.editor-problems > section + section { border-block-start:1px solid var(--line); margin-block-start:10px; padding-block-start:10px; }
  .editor-problems details { margin-block-start:8px; font-size:12px; }.safe-action { margin-block-start:8px; background:var(--selected); color:var(--accent-ink); }
  .danger { color:var(--danger); }.editor-problems textarea { display:block; width:100%; min-height:90px; max-height:220px; font:inherit; padding:8px; }
  .outline { --editor-text-align: left; --editor-indent: 24px; --editor-line-height: 26px; font-size: 16px; line-height: var(--editor-line-height); }
  .outline:dir(rtl) { --editor-text-align: right; }
  .block-references { margin-inline-start: calc(min(calc(var(--depth) * var(--editor-indent)), max(0px, calc(100% - 180px))) + 60px); min-width: 0; }
  .block-references button { max-width: 100%; overflow-wrap: anywhere; text-align: start; padding: 2px; border: 0; background: transparent; color: var(--accent-ink); font-size: 12px; }
  @media (max-width: 760px) { .outline { --editor-indent: 18px; --editor-line-height: 28px; } }
</style>
