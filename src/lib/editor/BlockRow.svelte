<script lang="ts">
  import { tick, untrack } from 'svelte';
  import type { Row } from './outline';
  import { keyIntent } from './keyboard';
  import { needsReveal } from './scroll';
  import type { EditorController, Focus } from './controller';
  import type { Page } from './types';
  import { blockMenuShortcut } from './blockMenu';
  import { openReference, suggestions, insertReference } from '../references';
  import { tr } from '../preferences';
  import { busyControl } from '../busyControl';
  import { textDirection } from '../textDirection';
  import TaskStatus from './TaskStatus.svelte';
  let { row, editor, text, active, busy, composing, collapsed, focus, pages, provisional = false, readOnly = false, onActivate, onActions, contextId, contextExpanded = false }: {
    row: Row; editor: EditorController; text: string; active: boolean;
    busy: boolean; composing: boolean; collapsed: boolean; focus: Focus | null;
    pages: Page[]; provisional?: boolean; readOnly?: boolean; onActivate?: () => void;
    onActions?: (id: string, trigger: HTMLButtonElement, last?: boolean) => void; contextId?: string; contextExpanded?: boolean;
  } = $props();
  let input: HTMLTextAreaElement | undefined = $state();
  let appliedFocus = 0;
  const direction = textDirection();
  const listId = $props.id();
  let focused = $state(false);
  let cursor = $state({ start: 0, end: 0 });
  let dismissed = $state(false);
  let highlighted = $state<{ start: number; query: string; id: string } | null>(null);
  let list: HTMLDivElement | undefined = $state();
  let above = $state(false);
  let localText = $state(untrack(() => text));
  // A draft is local to its native input; acknowledged changes and activation
  // still reconcile against the controller's latest draft (including late saves).
  $effect(() => { text; active; localText = editor.text(row.block.id); });
  const match = $derived(active && focused && !dismissed && !busy && !readOnly && !composing ? openReference(localText, cursor.start, cursor.end) : null);
  // The existing graph-scoped page inventory is synchronous: no per-keystroke
  // IPC can race a later query, blur, or graph switch.
  const choices = $derived(match ? suggestions(pages, match.query) : []);
  const selected = $derived((match && highlighted?.start === match.start && highlighted.query === match.query
    ? choices.find(page => page.id === highlighted?.id) : undefined) ?? choices[0]);
  function complete(id: string) {
    if (!input || editor.working || editor.composing || readOnly || document.activeElement !== input) return;
    const current = openReference(input.value, input.selectionStart, input.selectionEnd);
    const page = choices.find(page => page.id === id);
    if (!current || !page || current.start !== match?.start || current.query !== match.query || input.value !== localText) return;
    const result = insertReference(input.value, input.selectionStart, page.title);
    dismiss();
    input.value = result.content;
    input.setSelectionRange(result.caret, result.caret);
    editor.setDraft(row.block.id, result.content);
    localText = result.content;
    remember(); resize();
  }
  function dismiss() { dismissed = true; highlighted = null; }
  function resize() { if (input) { input.style.height = 'auto'; input.style.height = `${input.scrollHeight}px`; } }
  function remember() {
    if (!input) return;
    const start = input.selectionStart, end = input.selectionEnd;
    if (cursor.start !== start || cursor.end !== end) cursor = { start, end };
    if (highlighted) {
      const current = openReference(input.value, start, end);
      if (!current || current.start !== highlighted.start || current.query !== highlighted.query) highlighted = null;
    }
    editor.remember(row.block.id, { start, end, direction: input.selectionDirection });
  }
  $effect(() => {
    if (!list || !selected || !input) return;
    const edge = input.getBoundingClientRect();
    const viewport = input.closest('.content')?.getBoundingClientRect();
    above = (viewport?.bottom ?? innerHeight) - edge.bottom < list.offsetHeight && edge.top - (viewport?.top ?? 0) > (viewport?.bottom ?? innerHeight) - edge.bottom;
    const option = list.querySelector<HTMLElement>('[aria-selected="true"]');
    if (option && option.offsetTop < list.scrollTop) list.scrollTop = option.offsetTop;
    else if (option && option.offsetTop + option.offsetHeight > list.scrollTop + list.clientHeight) {
      list.scrollTop = option.offsetTop + option.offsetHeight - list.clientHeight;
    }
  });
  function report(error: unknown) { /* Controller errors remain visible with retained drafts. */ console.warn('Editor operation failed', error); }
  let margin: HTMLDivElement;
  function openActions(last = false) {
    const trigger = margin.querySelector<HTMLButtonElement>('.block-actions');
    if (trigger && !busy && !editor.composing) onActions?.(row.block.id, trigger, last);
  }
  function contextKey(event: KeyboardEvent) {
    if (!event.isComposing && event.keyCode !== 229 && !editor.composing && blockMenuShortcut(event)) { event.preventDefault(); event.stopPropagation(); openActions(); }
  }
  function keydown(event: KeyboardEvent) {
    if (!input) return;
    remember();
    if (!event.isComposing && !editor.composing && event.keyCode !== 229 && !event.ctrlKey && !event.metaKey && !event.altKey && !event.shiftKey && match && selected) {
      if (event.key === 'Escape' || event.key === 'Enter' || event.key === 'ArrowUp' || event.key === 'ArrowDown') {
        event.preventDefault();
        if (event.key === 'Escape') dismiss();
        else if (event.key === 'Enter') { if (!event.repeat) { acceptedEnter = true; complete(selected.id); } }
        else {
          const index = choices.indexOf(selected) + (event.key === 'ArrowUp' ? -1 : 1);
          highlighted = { ...match, id: choices[Math.max(0, Math.min(choices.length - 1, index))].id };
        }
        return;
      }
    }
    const intent = keyIntent({ key: event.key, shiftKey: event.shiftKey, ctrlKey: event.ctrlKey,
      metaKey: event.metaKey, altKey: event.altKey, isComposing: event.isComposing || editor.composing,
      keyCode: event.keyCode, code: event.code, start: input.selectionStart, end: input.selectionEnd,
      length: input.value.length, nested: row.block.parent_id !== null, task: row.block.task_status !== null });
    if (!intent) return;
    if (provisional && intent !== 'split' && intent !== 'escape' && intent !== 'quick_task') return;
    event.preventDefault();
    if (intent === 'escape') { document.getElementById('editor-toolbar')?.focus(); return; }
    if (busy || editor.working || readOnly) return;
    if (intent === 'collapse' || intent === 'expand') {
      if (!event.repeat && !event.getModifierState('AltGraph') && !selected) void editor.toggle(row.block.id, intent === 'collapse').catch(report);
      return;
    }
    if (intent === 'quick_task') {
      if (!event.repeat && !event.getModifierState('AltGraph') && !provisional) void editor.quickTask(row.block.id).catch(report);
      return;
    }
    if (intent === 'up' || intent === 'down') { editor.navigate(row.block.id, intent === 'up' ? -1 : 1); return; }
    if (intent === 'remove_empty' || intent === 'remove_empty_forward') {
      void editor.deleteEmptyLeaf(row.block.id, intent === 'remove_empty_forward').catch(report); return;
    }
    // Holding Enter after accepting a reference must not split it on repeat.
    if (intent === 'split' && (event.repeat && acceptedEnter || provisional && !input.value.trim())) return;
    const selection = editor.selection(row.block.id);
    if (intent === 'split') void editor.action({ kind: 'split', id: row.block.id, start: selection.start, end: selection.end }).catch(report);
    else if (intent === 'undo' || intent === 'redo') void editor.action({ kind: intent }).catch(report);
    else if (intent === 'reorder_up' || intent === 'reorder_down') void editor.action({ kind: 'reorder', id: row.block.id, direction: intent === 'reorder_up' ? -1 : 1 }, selection).catch(report);
    else void editor.action({ kind: intent, id: row.block.id }, selection).catch(report);
  }
  let acceptedEnter = false;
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
        input.focus({ preventScroll: true }); input.setSelectionRange(request.start, request.end, request.direction); remember();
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
      title={`${$tr(collapsed ? 'Expand children' : 'Collapse children')} · Ctrl+Shift+${collapsed ? ']' : '['}`}
      use:busyControl={busy} onkeydown={contextKey} onclick={() => { if (!busy) void editor.toggle(row.block.id).catch(report); }}>{collapsed ? '▸' : '▾'}</button>
  {:else}<span class="bullet" aria-hidden="true"></span>{/if}
  {#if provisional}<span class="provisional-dot" aria-hidden="true">•</span>
  {:else}<TaskStatus status={row.block.task_status} busy={busy || composing} collapsed={row.hasChildren && collapsed} compact onOpen={(_, last) => openActions(last)} {contextId} {contextExpanded} />{/if}
  {#if active}
    <textarea bind:this={input} value={localText} {...direction} aria-label={$tr('Block text')} readonly={busy || readOnly} rows="1"
      placeholder={provisional ? $tr('Write a note…') : undefined} aria-keyshortcuts={provisional ? undefined : 'Control+Enter'}
      aria-autocomplete="list" aria-controls={selected ? listId : undefined} aria-activedescendant={selected ? `${listId}-${selected.id}` : undefined}
      oninput={() => { if (input) { dismissed = false; editor.setDraft(row.block.id, input.value); localText = input.value; remember(); resize(); } }}
      onkeydown={event => { if (event.key === 'Enter' && !event.repeat) acceptedEnter = false; contextKey(event); if (!event.defaultPrevented) keydown(event); }}
      onselect={remember} onclick={remember} onkeyup={remember} onpointerup={remember}
      onfocus={() => { focused = true; remember(); }}
      onblur={event => { focused = false; acceptedEnter = false; dismiss(); remember(); if (!(event.relatedTarget instanceof Element && event.relatedTarget.closest('.block-actions-menu,.page-actions-menu'))) editor.leave(row.block.id); }}
      oncompositionstart={() => { dismiss(); editor.composition(true); }}
      oncompositionend={() => { if (input) { editor.setDraft(row.block.id, input.value); localText = input.value; } dismissed = false; remember(); editor.composition(false); }}
      onbeforeinput={(event) => {
        if (!provisional && !event.isComposing && !editor.composing && ['historyUndo', 'historyRedo'].includes(event.inputType)) {
          event.preventDefault(); void editor.action({ kind: event.inputType === 'historyUndo' ? 'undo' : 'redo' }).catch(report);
        }
      }}></textarea>
    {#if selected}
      <div bind:this={list} class="reference-suggestions" class:above id={listId} role="listbox" aria-label={$tr('Page suggestions')}>
        {#each choices as page (page.id)}
          <div role="option" aria-selected={selected.id === page.id} id={`${listId}-${page.id}`}>
            <button type="button" tabindex="-1" onpointerdown={event => { if (event.button === 0) event.preventDefault(); }} onclick={() => complete(page.id)}><bdi>{page.title}</bdi></button>
          </div>
        {/each}
      </div>
    {/if}
  {:else}
    <!-- This button presents document text, not an unavailable mutation. Keep it
      readable/focusable during IPC; aria-disabled plus the click guard blocks
      activation without applying native disabled styling to the whole outline. -->
    <button class="block-content" class:empty={!localText} {...direction} aria-disabled={busy}
      onkeydown={contextKey}
      aria-label={localText ? undefined : $tr(provisional ? 'Write a note…' : 'Empty block — click to edit')}
      onclick={() => { if (!busy) { if (onActivate) onActivate(); else editor.activate(row.block.id); } }}>{localText}{#if !localText || localText.endsWith('\n')}{'\u200b'}{/if}</button>
  {/if}
</div>

<style>
  .block-row { position: relative; display: grid; grid-template-columns: 24px 28px minmax(0, 1fr); align-items: start; gap: 4px; min-width: 0;
    margin-inline-start: min(calc(var(--depth) * var(--editor-indent)), max(0px, calc(100% - 180px))); margin-block: 3px; }
  .block-row.nested::after { content: ''; position: absolute; inset-inline-start: -6px; top: 0; bottom: -3px; width: 1px; background: var(--line); pointer-events: none; }
  .bullet, .disclosure { width: 24px; height: 28px; text-align: center; line-height: var(--editor-line-height); color: var(--soft); padding: 2px 0; margin: 0; user-select: none; }
  .disclosure { background: transparent; border: 0; cursor: pointer; font: inherit; font-size: 13px; }
  :global(html[dir='rtl']) .disclosure[aria-expanded='false'] { transform: scaleX(-1); }
  /* Identical boxes on either side of the existing rest/input exchange. Integer
     line metrics match textarea scrollHeight without per-row rest measurements. */
  textarea, .block-content { display: block; width: 100%; min-width: 0; font: inherit; line-height: inherit; padding: 2px; margin: 0; border: 0; border-radius: 0;
    white-space: pre-wrap; overflow-wrap: anywhere; text-align: var(--editor-text-align, left); unicode-bidi: plaintext; background: transparent; color: var(--ink); }
  textarea { resize: none; overflow: hidden; border: 0; outline: 0; background: transparent; color: var(--ink); }
  .block-content { position: relative; cursor: text; }
  .block-content:hover:not(:disabled) { background: transparent; }
  .block-content.empty::after { content: attr(aria-label); position: absolute; inset-inline: 2px; top: 2px; overflow: hidden; white-space: nowrap; text-overflow: ellipsis; color: var(--muted); font-size: 12px; pointer-events: none; }
  textarea::placeholder { color: var(--muted); font-size: 12px; opacity: 1; }
  .provisional-dot { text-align: center; color: var(--muted); line-height: 28px; }
  :focus-visible { outline: 2px solid var(--focus); outline-offset: 2px; }
  textarea:focus-visible { outline: 1px solid var(--focus); outline-offset: 2px; border-radius: 3px; }
  .reference-suggestions { position: absolute; z-index: 2; inset-inline-start: 60px; inset-block-start: 100%; width: max-content;
    min-width: min(180px, calc(100% - 60px)); max-width: calc(100% - 60px); max-height: 12rem; overflow: auto;
    background: var(--surface); border: 1px solid var(--line); border-radius: var(--radius-control); padding: 3px; }
  .reference-suggestions.above { inset-block-start: auto; inset-block-end: 100%; }
  .reference-suggestions button { display: block; width: 100%; border: 0; padding: 3px 8px; font: inherit; text-align: start;
    background: transparent; color: var(--ink); overflow-wrap: anywhere; cursor: pointer; }
  .reference-suggestions [aria-selected='true'] button { background: var(--selected); color: var(--accent-ink); }
</style>
