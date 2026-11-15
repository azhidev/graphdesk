<script lang="ts">
  import BlockRow from './BlockRow.svelte';
  import BlockActions from './BlockActions.svelte';
  import type { BlockMenuItem } from './blockMenu';
  import type { EditorController } from './controller';
  import type { Page, DeletePreview, TaskState } from './types';
  import { tick } from 'svelte';
  import type { InlineReference } from '../references';
  import { preferences, tr } from '../preferences';
  import { statusText } from '../i18n';
  import ErrorNotice from '../ErrorNotice.svelte';
  import { busyControl } from '../busyControl';
  import { textDirection } from '../textDirection';
  let { editor, revision, rowsRevision, disabled = false, pages, references, referencesBusy = false, onReference }: {
    editor: EditorController; revision: number; rowsRevision: number; disabled?: boolean; pages: Page[];
    references: InlineReference[]; referencesBusy?: boolean; onReference: (reference: InlineReference) => void;
  } = $props();
  const view = $derived.by(() => { revision; return {
    busy: editor.working || disabled, status: editor.status, error: editor.error,
    canUndo: editor.canUndo || editor.dirty, canRedo: editor.canRedo,
    protection: editor.protection, protectionError: editor.protectionError, conflicts: editor.conflicts,
    dirty: editor.dirty,
    composing: editor.composing,
    session: editor.session, pageId: editor.pageId,
  }; });
  const rowsView = $derived.by(() => { rowsRevision; return {
    rows: editor.rows(), active: editor.activeId, focus: editor.focus,
    busy: editor.working || disabled,
  }; });
  const feedback = $derived(`${view.error ? $tr('Error — save failed') : statusText($preferences.language, view.status)}${view.dirty && !view.composing ? ` · ${$tr(view.protectionError ? 'Recovery failed' : view.protection.includes('stored locally') ? 'Recovery stored' : 'Recovery pending')}` : ''}`);
  let previousActive: string | null = null;
  $effect(() => {
    if (view.busy) return;
    if (previousActive && !rowsView.active) document.getElementById('editor-toolbar')?.focus();
    previousActive = rowsView.active;
  });
  function run(operation: Promise<void>) { void operation.catch(() => {}); }
  let confirmation: { count: number; resolve: (accepted: boolean) => void } | null = $state(null);
  let dialog: HTMLDialogElement;
  let actionsOpen = $state(false);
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
  function operate(kind: 'indent' | 'outdent' | 'reorder', direction = 0) {
    actionsOpen = false;
    if (rowsView.active) run(editor.action(kind === 'reorder' ? { kind, id: rowsView.active, direction } : { kind, id: rowsView.active }, editor.selection(rowsView.active)));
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
    if (menuRow.hasChildren) result.push({ key:'collapse', label:$tr(editor.collapsed.has(block.id) ? 'Expand children' : 'Collapse children'), separated:true });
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

<div id="editor-toolbar" tabindex="-1" role="group" aria-label={$tr('Block editor actions')}>
  <button disabled={!view.canUndo} use:busyControl={view.busy || view.composing} onclick={() => run(editor.action({ kind: 'undo' }))}>{$tr('Undo')}</button>
  <button disabled={!view.canRedo} use:busyControl={view.busy || view.composing} onclick={() => run(editor.action({ kind: 'redo' }))}>{$tr('Redo')}</button>
  <details class="more-actions" bind:open={actionsOpen}>
    <summary aria-label={$tr('More block actions')} title={$tr('More block actions')}>{$tr('More')} ···</summary>
    <div class="more-list">
      <button disabled={view.busy || !rowsView.active} onclick={() => operate('indent')}>{$tr('Indent')}</button>
      <button disabled={view.busy || !rowsView.active} onclick={() => operate('outdent')}>{$tr('Outdent')}</button>
      <button disabled={view.busy || !rowsView.active} onclick={() => operate('reorder', -1)}>{$tr('Move up')}</button>
      <button disabled={view.busy || !rowsView.active} onclick={() => operate('reorder', 1)}>{$tr('Move down')}</button>
      <button aria-label={$tr('Delete block and descendants')} disabled={view.busy || !rowsView.active} onclick={() => { actionsOpen = false; run(remove()); }}>{$tr('Delete…')}</button>
      <details class="editing-help"><summary>{$tr('Keyboard shortcuts')}</summary><p>{$tr('Enter: split · Shift+Enter: newline · Tab / Shift+Tab: nest · Alt+Shift+↑/↓: reorder · Escape: leave text editor. Changes autosave.')}</p></details>
    </div>
  </details>
  {#if view.dirty || view.error}<span role="status" class:problem={view.error} title={feedback}>{feedback}</span>{/if}
</div>
<BlockActions bind:this={blockMenu} id={contextId} items={menuItems} busy={view.busy || view.composing}
  onChoose={chooseAction} onClose={() => menuTarget = null} />
{#if view.protectionError}
  <div role="alert"><ErrorNotice message={view.protectionError} />
    <button disabled={view.busy} onclick={() => run(editor.capture())}>{$tr('Retry recovery snapshot')}</button>
  </div>
{/if}
{#each view.conflicts as conflict (conflict.block.id)}
  <section aria-label={$tr('Text save conflict')}>
    <p>{$tr('Persisted text changed. Replacing it requires your explicit choice.')}</p>
    <label>{$tr('Persisted version')}<textarea readonly value={conflict.block.content} {...textDirection()}></textarea></label>
    <label>{$tr('Your unsaved version')}<textarea readonly value={editor.text(conflict.block.id)} {...textDirection()}></textarea></label>
    <button disabled={view.busy} onclick={() => run(editor.resolveConflict(conflict.block.id))}>{$tr('Replace compared persisted text with my draft')}</button>
  </section>
{/each}
<dialog bind:this={dialog} aria-labelledby="delete-heading" oncancel={event => { event.preventDefault(); answer(false); }}>
  <h3 id="delete-heading">{$tr('Delete {count} block(s)?', { count: confirmation?.count ?? 0 })}</h3>
  <p>{$tr('The selected block and all descendants will be deleted. You can undo this during this graph session.')}</p>
  <button onclick={() => answer(false)}>{$tr('Cancel')}</button>
  <button onclick={() => answer(true)}>{$tr('Delete {count} block(s)', { count: confirmation?.count ?? 0 })}</button>
</dialog>
{#if view.error}
  <div role="alert">
    <ErrorNotice message={view.error} />
    <button disabled={view.busy} onclick={() => run(editor.retry())}>{$tr('Retry saves / clear error')}</button>
    <button disabled={view.busy} onclick={() => run(editor.discardAndReload())}>{$tr('Discard unsaved drafts and reload')}</button>
  </div>
{/if}
{#if !rowsView.rows.length}
  <button disabled={view.busy} onclick={() => run(editor.action({ kind: 'append' }))}>{$tr('Add first block')}</button>
{:else}
  <div class="outline" role="group" aria-label={$tr('Page blocks')} aria-busy={view.busy}>
    {#each rowsView.rows as row (row.block.id)}
      <BlockRow {row} {editor} {pages} text={editor.text(row.block.id)} active={rowsView.active === row.block.id}
        busy={rowsView.busy} composing={view.composing} collapsed={editor.collapsed.has(row.block.id)} focus={rowsView.focus}
        onActions={showActions} {contextId} contextExpanded={menuTarget?.id === row.block.id} />
      <div class="block-references" style:--depth={Math.min(row.depth, 20)}>
        {#each references.filter(r => r.source_block_id === row.block.id) as reference (reference.title_key)}
          <button use:busyControl={view.busy || view.dirty || referencesBusy} onclick={() => onReference(reference)}
            title={$tr(reference.target_page_id ? 'Open referenced page' : 'Create referenced page')}><bdi>[[{reference.label}]]</bdi>{#if reference.target_title && reference.target_title !== reference.label} → <bdi>{reference.target_title}</bdi>{/if}{reference.target_page_id ? '' : ` ${$tr('(create)')}`}</button>
        {/each}
      </div>
    {/each}
  </div>
{/if}

<style>
  #editor-toolbar { display: flex; flex-wrap: nowrap; gap: 5px; align-items: center; margin-block: 8px 12px; color: var(--ink); font-size: 12px; }
  #editor-toolbar > button { flex: none; border: 0; background: transparent; }
  #editor-toolbar > button:hover:not(:disabled) { background: var(--hover); }
  button { font: inherit; padding: 5px 8px; cursor: pointer; }
  /* Routine feedback must not wrap the toolbar on input. Full text remains in
     the status's accessible content/title; failures also have full alerts below. */
  [role='status'] { flex: 1; min-width: 0; margin-inline-start: auto; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; text-align: end; font-size: 12px; color: var(--muted); }
  .problem { color: var(--danger); }
  .more-actions { position: relative; flex: none; }
  .more-actions > summary { list-style: none; padding: 5px 8px; cursor: pointer; border-radius: var(--radius-control); }
  .more-actions > summary::-webkit-details-marker { display: none; }
  .more-actions > summary:hover { background: var(--hover); }
  .more-list { position: absolute; z-index: 3; inset-inline-start: 0; top: 30px; min-width: 165px; display: grid; padding: 5px; border: 1px solid var(--line); border-radius: var(--radius-control); background: var(--surface); box-shadow: 0 6px 20px #14251b20; }
  .more-list button { border: 0; background: transparent; text-align: start; }
  .more-list button:hover:not(:disabled) { background: var(--hover); }
  .editing-help { border-block-start: 1px solid var(--line); margin-block-start: 3px; padding-block-start: 3px; }
  .editing-help summary { cursor: pointer; padding: 5px 8px; }
  .editing-help p { max-width: 240px; margin: 0; padding: 5px 8px; line-height: 1.5; }
  .outline { --editor-text-align: left; --editor-indent: 24px; --editor-line-height: 26px; font-size: 16px; line-height: var(--editor-line-height); }
  .outline:dir(rtl) { --editor-text-align: right; }
  .block-references { margin-inline-start: calc(min(calc(var(--depth) * var(--editor-indent)), max(0px, calc(100% - 180px))) + 60px); min-width: 0; }
  .block-references button { max-width: 100%; overflow-wrap: anywhere; text-align: start; padding: 2px; border: 0; background: transparent; color: var(--accent-ink); font-size: 12px; }
  @media (max-width: 760px) { .outline { --editor-indent: 18px; --editor-line-height: 28px; } }
  [role='alert'] { color: var(--danger); border: 1px solid; padding: .5rem; margin-block: .5rem; }
</style>
