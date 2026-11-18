<script lang="ts">
  import { tick, untrack } from 'svelte';
  import type { Row } from './outline';
  import { keyIntent } from './keyboard';
  import { needsReveal } from './scroll';
  import type { EditorController, Focus } from './controller';
  import type { Page } from './types';
  import { blockMenuShortcut } from './blockMenu';
  import { completion, suggestions, insertReference } from '../references';
  import { tr } from '../preferences';
  import { busyControl } from '../busyControl';
  import { textDirection } from '../textDirection';
  import TaskStatus from './TaskStatus.svelte';
  let { row, editor, text, active, busy, composing, collapsed, focus, pages, onActions, contextId, contextExpanded = false }: {
    row: Row; editor: EditorController; text: string; active: boolean;
    busy: boolean; composing: boolean; collapsed: boolean; focus: Focus | null;
    pages: Page[];
    onActions?: (id: string, trigger: HTMLButtonElement, last?: boolean) => void; contextId?: string; contextExpanded?: boolean;
  } = $props();
  let input: HTMLTextAreaElement | undefined = $state();
  let appliedFocus = 0;
  const direction = textDirection();
  let caret = $state(0);
  let localText = $state(untrack(() => text));
  // A draft is local to its native input; acknowledged changes and activation
  // still reconcile against the controller's latest draft (including late saves).
  $effect(() => { text; active; localText = editor.text(row.block.id); });
  const match = $derived(active && !editor.composing ? completion(localText, caret) : null);
  const choices = $derived(match ? suggestions(pages, match.query) : []);
  function complete(title: string) {
    if (!input || editor.composing) return;
    const result = insertReference(input.value, caret, title);
    editor.setDraft(row.block.id, result.content);
    localText = result.content;
    editor.activate(row.block.id, { start: result.caret, end: result.caret });
  }
  function resize() { if (input) { input.style.height = 'auto'; input.style.height = `${input.scrollHeight}px`; } }
  function remember() {
    if (input) caret = input.selectionStart;
    if (input) editor.remember(row.block.id, { start: input.selectionStart, end: input.selectionEnd, direction: input.selectionDirection });
  }
  function report(error: unknown) { /* Controller errors remain visible with retained drafts. */ console.warn('Editor operation failed', error); }
  let margin: HTMLDivElement;
  function openActions(last = false) {
    const trigger = margin.querySelector<HTMLButtonElement>('.block-actions');
    if (trigger && !busy && !editor.composing) onActions?.(row.block.id, trigger, last);
  }
  function contextKey(event: KeyboardEvent) {
    if (!editor.composing && blockMenuShortcut(event)) { event.preventDefault(); event.stopPropagation(); openActions(); }
  }
  function keydown(event: KeyboardEvent) {
    if (!input) return;
    remember();
    const intent = keyIntent({ key: event.key, shiftKey: event.shiftKey, ctrlKey: event.ctrlKey,
      metaKey: event.metaKey, altKey: event.altKey, isComposing: event.isComposing || editor.composing,
      keyCode: event.keyCode, code: event.code, start: input.selectionStart, end: input.selectionEnd,
      length: input.value.length, nested: row.block.parent_id !== null });
    if (!intent) return;
    event.preventDefault();
    if (intent === 'escape') { document.getElementById('editor-toolbar')?.focus(); return; }
    if (intent === 'up' || intent === 'down') { editor.navigate(row.block.id, intent === 'up' ? -1 : 1); return; }
    if (intent === 'remove_empty' && editor.blocks.length === 1) return;
    const selection = editor.selection(row.block.id);
    if (intent === 'split') void editor.action({ kind: 'split', id: row.block.id, start: selection.start, end: selection.end }).catch(report);
    else if (intent === 'undo' || intent === 'redo') void editor.action({ kind: intent }).catch(report);
    else if (intent === 'reorder_up' || intent === 'reorder_down') void editor.action({ kind: 'reorder', id: row.block.id, direction: intent === 'reorder_up' ? -1 : 1 }, selection).catch(report);
    else void editor.action({ kind: intent, id: row.block.id }, selection).catch(report);
  }
  $effect(() => { text; active; if (input) resize(); });
  $effect(() => {
    if (!input) return;
    // Only the mounted active textarea needs observation. A viewport/sidebar
    // width change must rewrap it before a later activation exchanges it with
    // resting text. Ignore height-only notifications from our own resize.
    const element = input;
    let width = element.clientWidth;
    let frame: number | undefined;
    const observer = new ResizeObserver(() => {
      if (element.clientWidth !== width) {
        width = element.clientWidth;
        if (frame !== undefined) cancelAnimationFrame(frame);
        // Do not change an observed box during ResizeObserver delivery.
        frame = requestAnimationFrame(() => { frame = undefined; resize(); });
      }
    });
    observer.observe(element);
    return () => { observer.disconnect(); if (frame !== undefined) cancelAnimationFrame(frame); };
  });
  $effect(() => {
    if (active && input && focus?.id === row.block.id && focus.serial !== appliedFocus) {
      const request = focus; appliedFocus = request.serial;
      void tick().then(() => {
        if (!input || editor.focus?.serial !== request.serial) return;
        input.focus({ preventScroll: true }); input.setSelectionRange(request.start, request.end, request.direction);
        resize();
        const viewport = input.closest<HTMLElement>('.content');
        if (viewport && needsReveal(input.getBoundingClientRect(), viewport.getBoundingClientRect())) {
          input.scrollIntoView({ block: 'nearest' });
        }
      });
    }
  });
</script>

<div bind:this={margin} class="block-row" class:editing={active} class:nested={row.depth > 1} style:--depth={Math.min(row.depth, 20)} data-block-id={row.block.id}>
  {#if row.hasChildren}
    <button class="disclosure" aria-label={$tr(collapsed ? 'Expand children' : 'Collapse children')} aria-expanded={!collapsed}
      use:busyControl={busy} onkeydown={contextKey} onclick={() => { if (!busy) void editor.toggle(row.block.id).catch(report); }}>{collapsed ? '▸' : '▾'}</button>
  {:else}<span class="bullet" aria-hidden="true"></span>{/if}
  <TaskStatus status={row.block.task_status} busy={busy || composing} compact onOpen={(_, last) => openActions(last)} {contextId} {contextExpanded} />
  {#if active}
    <textarea bind:this={input} value={localText} {...direction} aria-label={$tr('Block text')} readonly={busy} rows="1"
      oninput={() => { if (input) { editor.setDraft(row.block.id, input.value); localText = input.value; remember(); resize(); } }}
      onkeydown={event => { contextKey(event); if (!event.defaultPrevented) keydown(event); }} onselect={remember} onclick={remember} onkeyup={remember}
      onblur={event => { remember(); if (!(event.relatedTarget instanceof Element && event.relatedTarget.closest('.block-actions-menu,.page-actions-menu'))) editor.leave(row.block.id); }}
      oncompositionstart={() => editor.composition(true)}
      oncompositionend={() => { if (input) { editor.setDraft(row.block.id, input.value); localText = input.value; } editor.composition(false); }}
      onbeforeinput={(event) => {
        if (!event.isComposing && !editor.composing && ['historyUndo', 'historyRedo'].includes(event.inputType)) {
          event.preventDefault(); void editor.action({ kind: event.inputType === 'historyUndo' ? 'undo' : 'redo' }).catch(report);
        }
      }}></textarea>
  {:else}
    <!-- This button presents document text, not an unavailable mutation. Keep it
      readable/focusable during IPC; aria-disabled plus the click guard blocks
      activation without applying native disabled styling to the whole outline. -->
    <button class="block-content" class:empty={!localText} {...direction} aria-disabled={busy}
      onkeydown={contextKey}
      aria-label={localText ? undefined : $tr('Empty block — click to edit')}
      onclick={() => { if (!busy) editor.activate(row.block.id); }}>{localText}{#if !localText || localText.endsWith('\n')}{'\u200b'}{/if}</button>
  {/if}
</div>
{#if match && choices.length}
  <div role="group" aria-label={$tr('Page suggestions')}>
    {#each choices as page (page.id)}
      <button disabled={busy} onmousedown={e => e.preventDefault()} onclick={() => complete(page.title)}><bdi>{page.title}</bdi></button>
    {/each}
  </div>
{/if}

<style>
  .block-row { position: relative; display: grid; grid-template-columns: 24px 28px minmax(0, 1fr); align-items: start; gap: 4px; min-width: 0;
    margin-inline-start: min(calc(var(--depth) * var(--editor-indent)), max(0px, calc(100% - 180px))); margin-block: 3px; }
  .block-row.nested::after { content: ''; position: absolute; inset-inline-start: -6px; top: 0; bottom: -3px; width: 1px; background: var(--line); pointer-events: none; }
  .block-row:focus-within::before { content: ''; position: absolute; inset-inline-start: 58px; top: 7px; width: 2px; height: 16px; background: var(--focus); pointer-events: none; }
  .bullet, .disclosure { width: 24px; height: 28px; text-align: center; line-height: var(--editor-line-height); color: var(--soft); padding: 2px 0; margin: 0; user-select: none; }
  .disclosure { background: transparent; border: 0; cursor: pointer; font: inherit; font-size: 13px; }
  :global(html[dir='rtl']) .disclosure[aria-expanded='false'] { transform: scaleX(-1); }
  /* Identical boxes on either side of the existing rest/input exchange. Integer
     line metrics match textarea scrollHeight without per-row rest measurements. */
  textarea, .block-content { display: block; width: 100%; min-width: 0; font: inherit; line-height: inherit; padding: 2px; margin: 0; border: 0; border-radius: 0;
    white-space: pre-wrap; overflow-wrap: anywhere; text-align: var(--editor-text-align, left); unicode-bidi: plaintext; background: transparent; color: var(--ink); }
  textarea { resize: none; overflow: hidden; border: 0; outline: 0; background: transparent; color: var(--ink); }
  textarea:focus-visible { outline: none; }
  .block-content { position: relative; cursor: text; }
  .block-content:hover:not(:disabled) { background: transparent; }
  .block-content:focus-visible { outline: none; }
  .block-content.empty::after { content: attr(aria-label); position: absolute; inset-inline: 2px; top: 2px; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; color: var(--muted); font-size: 12px; pointer-events: none; }
  :focus-visible { outline: 2px solid var(--focus); outline-offset: 2px; }
</style>
