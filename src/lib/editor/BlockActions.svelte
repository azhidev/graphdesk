<script lang="ts">
  import { tick, onDestroy } from 'svelte';
  import { busyControl } from '../busyControl';
  import { tr } from '../preferences';
  import { textDirection } from '../textDirection';
  import { blockMenuPosition, blockSubmenuPosition, blockMenuShortcut, type BlockMenuItem } from './blockMenu';

  let { id, items, busy, onChoose, onClose, label, menuClass = 'block-actions-menu' }: {
    id: string; items: BlockMenuItem[]; busy: boolean;
    label?: string; menuClass?: string;
    onChoose: (key: string) => void; onClose: () => void;
  } = $props();
  let menu: HTMLDivElement;
  let taskMenu: HTMLDivElement;
  let opened = $state(false);
  let taskOpen = $state(false), narrow = $state(false);
  let left = $state(8), top = $state(8);
  let taskLeft = $state(8), taskTop = $state(8), availableWidth = $state(10000);
  let anchor: HTMLElement | null = null;
  let origin: HTMLElement | null = null;
  let selection: [number, number, 'forward' | 'backward' | 'none'] | null = null;
  let generation = 0;
  let subGeneration = 0;
  const taskId = $derived(`${id}-task`);
  const taskItems = $derived(items.find(item => item.children)?.children ?? []);
  const rtl = () => !!anchor && getComputedStyle(anchor).direction === 'rtl';
  function editorBounds() { return anchor?.closest('.content')?.getBoundingClientRect() ?? { left:0, right:innerWidth }; }

  function position() {
    if (!anchor?.isConnected || !opened) return;
    const bounds = editorBounds();
    availableWidth = Math.max(0, bounds.right - bounds.left - 16);
    const point = blockMenuPosition(anchor.getBoundingClientRect(), { width: menu.offsetWidth, height: menu.offsetHeight },
      { width: innerWidth, height: innerHeight }, rtl(), bounds);
    left = point.left; top = point.top;
  }
  function positionTask() {
    if (!opened || !taskOpen || narrow) return;
    const entry = menu.querySelector<HTMLButtonElement>('[aria-haspopup="menu"]');
    if (!entry) return;
    const point = blockSubmenuPosition(menu.getBoundingClientRect(), entry.getBoundingClientRect().top,
      { width:taskMenu.offsetWidth, height:taskMenu.offsetHeight }, { width:innerWidth, height:innerHeight }, rtl(), editorBounds());
    taskLeft = point.left; taskTop = point.top;
  }
  async function openTask() {
    if (!opened || busy) return;
    const current = ++subGeneration;
    taskOpen = true;
    await tick();
    if (!opened || !taskOpen || current !== subGeneration) return;
    position();
    if (!narrow) { taskMenu.showPopover(); positionTask(); await tick(); }
    else await tick();
    if (!opened || !taskOpen || current !== subGeneration) return;
    const activeMenu = narrow ? menu : taskMenu;
    (activeMenu.querySelector<HTMLButtonElement>('[aria-checked="true"]:not(:disabled)')
      ?? activeMenu.querySelector<HTMLButtonElement>('[role^="menuitem"]:not(:disabled)'))?.focus({ preventScroll:true });
  }
  async function backTask() {
    subGeneration++;
    taskOpen = false;
    if (taskMenu.matches(':popover-open')) taskMenu.hidePopover();
    await tick();
    if (opened) { position(); menu.querySelector<HTMLButtonElement>('[aria-haspopup="menu"]')?.focus({ preventScroll:true }); }
  }
  export function dismiss(restore = true, notify = true) {
    generation++; subGeneration++;
    if (!opened) return;
    opened = false; taskOpen = false;
    if (taskMenu.matches(':popover-open')) taskMenu.hidePopover();
    menu.hidePopover();
    if (restore && origin?.isConnected) {
      origin.focus({ preventScroll: true });
      if (origin instanceof HTMLTextAreaElement && selection) origin.setSelectionRange(...selection);
    }
    anchor = null; origin = null; selection = null;
    if (notify) onClose();
  }
  export async function show(trigger: HTMLElement, last = false) {
    const current = ++generation;
    anchor = trigger;
    narrow = innerWidth <= 760;
    availableWidth = Math.max(0, editorBounds().right - editorBounds().left - 16);
    origin = document.activeElement instanceof HTMLElement && document.activeElement.closest('.block-row') ? document.activeElement : trigger;
    selection = origin instanceof HTMLTextAreaElement ? [origin.selectionStart, origin.selectionEnd, origin.selectionDirection] : null;
    opened = true;
    await tick();
    if (current !== generation || !trigger.isConnected) return;
    menu.showPopover(); position();
    await tick();
    if (current !== generation) return;
    const buttons = menu.querySelectorAll<HTMLButtonElement>('[role^="menuitem"]:not(:disabled)');
    buttons[last ? buttons.length - 1 : 0]?.focus({ preventScroll: true });
  }
  function choose(item: BlockMenuItem) {
    if (!opened || busy || item.disabled) return;
    if (item.children) { void openTask(); return; }
    // Closing first restores the native selection; the caller owns all commands.
    dismiss(true, false); onChoose(item.key); onClose();
  }
  function keys(event: KeyboardEvent) {
    if (event.isComposing || event.keyCode === 229) return;
    if (event.key === 'Escape' || blockMenuShortcut(event)) {
      event.preventDefault(); event.stopPropagation();
      if (event.key === 'Escape' && taskOpen) void backTask(); else dismiss(true);
      return;
    }
    if (event.key === 'Tab') { dismiss(true); return; } // native Tab continues, no focus trap
    if (!taskOpen && event.key === (rtl() ? 'ArrowLeft' : 'ArrowRight') && document.activeElement?.getAttribute('aria-haspopup') === 'menu') {
      event.preventDefault(); void openTask(); return;
    }
    if (taskOpen && event.key === (rtl() ? 'ArrowRight' : 'ArrowLeft')) { event.preventDefault(); void backTask(); return; }
    const activeMenu = event.currentTarget as HTMLDivElement;
    const buttons = [...activeMenu.querySelectorAll<HTMLButtonElement>('[role^="menuitem"]:not(:disabled)')];
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    const next = event.key === 'Home' ? 0 : event.key === 'End' ? buttons.length - 1
      : event.key === 'ArrowDown' ? (index + 1) % buttons.length
      : event.key === 'ArrowUp' ? (index + buttons.length - 1) % buttons.length : -1;
    if (next >= 0) { event.preventDefault(); buttons[next]?.focus({ preventScroll: true }); }
  }
  $effect(() => {
    items; busy;
    if (opened) void tick().then(() => { position(); positionTask(); });
  });
  $effect(() => {
    if (!opened) return;
    const outside = (event: Event) => {
      if (event.target instanceof Node && !menu.contains(event.target) && !taskMenu.contains(event.target) && !anchor?.contains(event.target)) dismiss(false);
    };
    const reposition = () => {
      if (!anchor?.isConnected) { dismiss(false); return; }
      const clip = anchor.closest('.content')?.getBoundingClientRect(), rect = anchor.getBoundingClientRect();
      if (clip && (rect.bottom <= clip.top || rect.top >= clip.bottom)) { dismiss(false); return; }
      position(); positionTask();
      void tick().then(() => { position(); positionTask(); });
    };
    const resize = () => {
      if ((innerWidth <= 760) !== narrow && taskOpen) void backTask();
      narrow = innerWidth <= 760; reposition();
    };
    document.addEventListener('pointerdown', outside, true);
    document.addEventListener('focusin', outside);
    window.addEventListener('resize', resize);
    window.addEventListener('scroll', reposition, true);
    return () => {
      document.removeEventListener('pointerdown', outside, true);
      document.removeEventListener('focusin', outside);
      window.removeEventListener('resize', resize);
      window.removeEventListener('scroll', reposition, true);
    };
  });
  onDestroy(() => { generation++; subGeneration++; if (taskMenu?.matches(':popover-open')) taskMenu.hidePopover(); if (opened) menu?.hidePopover(); });
</script>

{#snippet entries(list: BlockMenuItem[])}
  {#each list as item (item.key)}
    <button type="button" role={item.checked === undefined ? 'menuitem' : 'menuitemradio'} aria-checked={item.checked}
      data-action={item.key} tabindex="-1" disabled={item.disabled} use:busyControl={busy}
      aria-haspopup={item.children ? 'menu' : undefined} aria-expanded={item.children ? taskOpen : undefined}
      aria-controls={item.children ? (narrow ? id : taskId) : undefined}
      class:danger={item.danger} class:separated={item.separated} onclick={() => choose(item)}>
      <span {...textDirection()}>{item.label}</span><span class="check" aria-hidden="true">{item.children ? (rtl() ? '‹' : '›') : item.checked ? '✓' : ''}</span>
    </button>
  {/each}
{/snippet}

<div bind:this={menu} {id} class={`${menuClass} action-menu`} popover="manual" role="menu" tabindex="-1"
  aria-label={taskOpen && narrow ? $tr('Task status') : label ?? $tr('Block actions')} aria-busy={busy}
  style:--menu-available={`${availableWidth}px`} style:left={`${left}px`} style:top={`${top}px`} onkeydown={keys}>
  {#if opened}
    {#if taskOpen && narrow}
      <button type="button" role="menuitem" tabindex="-1" data-action="task-back" onclick={() => void backTask()}>{$tr('Back')}</button>
      {@render entries(taskItems)}
    {:else}{@render entries(items)}{/if}
  {/if}
</div>
<div bind:this={taskMenu} id={taskId} class={`${menuClass === 'block-actions-menu' ? 'block-task-menu' : `${menuClass}-task`} action-menu`} popover="manual" role="menu" tabindex="-1"
  aria-label={$tr('Task status')} aria-busy={busy} style:--menu-available={`${availableWidth}px`}
  style:left={`${taskLeft}px`} style:top={`${taskTop}px`} onkeydown={keys}>
  {#if opened && taskOpen && !narrow}{@render entries(taskItems)}{/if}
</div>

<style>
  .action-menu { position: fixed; inset: auto; margin: 0; box-sizing: border-box; inline-size: min(216px, calc(100vw - 16px), var(--menu-available));
    max-block-size: calc(100dvh - 16px); overflow-y: auto; padding: 5px; border: 1px solid var(--line);
    border-radius: var(--radius-panel); background: var(--surface); color: var(--ink); box-shadow: 0 8px 26px #101a1430; }
  button { display: flex; align-items: center; gap: 8px; inline-size: 100%; padding: 6px 8px; border: 0;
    background: transparent; color: inherit; font: inherit; font-size: 12px; line-height: 18px; text-align: start; }
  button > span:first-child { min-width: 0; overflow-wrap: anywhere; }
  button:hover:not(:disabled), button:focus-visible { background: var(--hover); }
  button:focus-visible { outline: 2px solid var(--focus); outline-offset: -2px; }
  button[aria-checked='true'] { color: var(--accent-ink); }
  .danger { color: var(--danger); }
  .separated { border-block-start: 1px solid var(--line); margin-block-start: 3px; }
  .check { margin-inline-start: auto; flex: none; inline-size: 12px; }
  @media (max-width: 760px) { .action-menu { inline-size: min(320px, calc(100vw - 16px), var(--menu-available)); max-block-size: min(65dvh, calc(100dvh - 16px)); } }
</style>
