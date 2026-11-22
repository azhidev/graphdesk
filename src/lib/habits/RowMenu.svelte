<script lang="ts">
  import { tick } from 'svelte';
  import type { Habit } from '../extensions/habits-contracts';
  import { preferences, tr } from '../preferences';
  import { anchoredPosition } from './position';

  type Action = 'edit' | 'history' | 'archive' | 'event' | 'snooze' | 'cancel-snooze';
  let { habit, disabled, canSnooze = false, snoozed = false, onAction }: {
    habit: Habit;
    disabled: boolean;
    canSnooze?: boolean;
    snoozed?: boolean;
    onAction: (action: Action, trigger: HTMLButtonElement) => void;
  } = $props();
  const id = $props.id();
  let trigger: HTMLButtonElement;
  let menu = $state<HTMLDivElement>();
  let open = $state(false);
  let position = $state({ left: 8, top: 8 });
  let ready = $state(false);
  const label = $derived(`${$tr('Edit habit')} / ${$tr('History')}: ${habit.definition.name}`);

  function dismiss(restore = true) {
    open = false;
    ready = false;
    if (restore && trigger?.isConnected && !trigger.disabled) trigger.focus({ preventScroll: true });
  }

  function reposition() {
    if (!open || !trigger || !menu) return;
    const rect = trigger.getBoundingClientRect();
    const viewport = { width: document.documentElement.clientWidth, height: window.innerHeight };
    if (!trigger.isConnected || !rect.width || !rect.height || rect.bottom <= 0 || rect.top >= viewport.height || rect.right <= 0 || rect.left >= viewport.width) {
      dismiss(false);
      return;
    }
    const size = menu.getBoundingClientRect();
    position = anchoredPosition(rect, size, viewport, getComputedStyle(trigger).direction === 'rtl');
    ready = true;
  }

  function items() {
    return Array.from(menu?.querySelectorAll<HTMLButtonElement>('[role="menuitem"]:not(:disabled)') ?? []);
  }

  async function show(last = false) {
    if (disabled) return;
    open = true;
    await tick();
    if (!open) return;
    reposition();
    await tick();
    if (open) (last ? items().at(-1) : items()[0])?.focus({ preventScroll: true });
  }

  function triggerKey(event: KeyboardEvent) {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      void show(event.key === 'ArrowUp');
    } else if (event.key === 'Escape' && open) {
      event.preventDefault();
      event.stopPropagation();
      dismiss();
    }
  }

  function menuKey(event: KeyboardEvent) {
    if (event.key === 'Escape') {
      event.preventDefault();
      event.stopPropagation();
      dismiss();
      return;
    }
    // Tab's native default moves focus first. The focusin listener then closes
    // the menu without redirecting focus; a deferred fallback covers window exit.
    if (event.key === 'Tab') return;
    const buttons = items();
    const index = buttons.indexOf(document.activeElement as HTMLButtonElement);
    let next: number;
    switch (event.key) {
      case 'ArrowDown': next = (index + 1) % buttons.length; break;
      case 'ArrowUp': next = (index - 1 + buttons.length) % buttons.length; break;
      case 'Home': next = 0; break;
      case 'End': next = buttons.length - 1; break;
      default: return;
    }
    event.preventDefault();
    buttons[next]?.focus();
  }

  async function select(action: Action) {
    if (disabled || !trigger?.isConnected) return;
    const source = trigger;
    dismiss();
    await tick();
    if (source.isConnected && !disabled) onAction(action, source);
  }

  $effect(() => { if (disabled && open) dismiss(false); });
  $effect(() => {
    // Recompute direction and translated menu dimensions when preferences change.
    $preferences.language;
    if (open) void tick().then(reposition);
  });
  $effect(() => {
    if (!open) return;
    let tabTimer: ReturnType<typeof setTimeout> | undefined;
    const inside = (target: EventTarget | null) => target instanceof Node && (menu?.contains(target) || trigger?.contains(target));
    const outside = (event: Event) => { if (!inside(event.target)) dismiss(false); };
    const tab = (event: KeyboardEvent) => {
      if (event.key === 'Tab') tabTimer = setTimeout(() => dismiss(false), 0);
    };
    document.addEventListener('pointerdown', outside, true);
    document.addEventListener('focusin', outside);
    menu?.addEventListener('keydown', tab);
    window.addEventListener('scroll', reposition, true);
    window.addEventListener('resize', reposition);
    const resize = new ResizeObserver(reposition);
    resize.observe(trigger);
    if (menu) resize.observe(menu);
    const visibility = new IntersectionObserver(entries => {
      if (entries.some(entry => !entry.isIntersecting)) dismiss(false);
    });
    visibility.observe(trigger);
    return () => {
      clearTimeout(tabTimer);
      document.removeEventListener('pointerdown', outside, true);
      document.removeEventListener('focusin', outside);
      menu?.removeEventListener('keydown', tab);
      window.removeEventListener('scroll', reposition, true);
      window.removeEventListener('resize', reposition);
      resize.disconnect();
      visibility.disconnect();
    };
  });
</script>

<button
  bind:this={trigger}
  id={`${id}-trigger`}
  type="button"
  class="row-menu-trigger ui-quiet"
  {disabled}
  aria-label={label}
  title={label}
  aria-haspopup="menu"
  aria-expanded={open}
  aria-controls={`${id}-menu`}
  onkeydown={triggerKey}
  onclick={() => open ? dismiss() : show()}
><span aria-hidden="true">⋯</span></button>

{#if open}
  <div
    bind:this={menu}
    id={`${id}-menu`}
    class="row-menu"
    role="menu"
    aria-labelledby={`${id}-trigger`}
    tabindex="-1"
    style:left={`${position.left}px`}
    style:top={`${position.top}px`}
    style:visibility={ready ? 'visible' : 'hidden'}
    onkeydown={menuKey}
  >
    <button type="button" role="menuitem" tabindex="-1" {disabled} onclick={() => select('edit')}>{$tr('Edit habit')}</button>
    <button type="button" role="menuitem" tabindex="-1" {disabled} onclick={() => select('history')}>{$tr('History')}</button>
    <button type="button" role="menuitem" tabindex="-1" {disabled} onclick={() => select('archive')}>{$tr(habit.definition.archived ? 'Unarchive' : 'Archive')}</button>
    {#if !habit.definition.archived}
      <button type="button" role="menuitem" tabindex="-1" {disabled} onclick={() => select('event')}>{$tr('Record event')}</button>
      {#if canSnooze}<button type="button" role="menuitem" tabindex="-1" {disabled} onclick={() => select(snoozed ? 'cancel-snooze' : 'snooze')}>{$tr(snoozed ? 'Cancel Snooze' : 'Snooze')}</button>{/if}
    {/if}
  </div>
{/if}

<style>
  .row-menu-trigger { flex: 0 0 auto; min-width: 36px; min-height: 36px; padding: var(--space-1) var(--space-2); font-size: 20px; line-height: 1; }
  .row-menu { position: fixed; z-index: 30; display: flex; flex-direction: column; gap: var(--space-1); width: max-content; min-width: min(180px, calc(100vw - 16px)); max-width: calc(100vw - 16px); max-height: calc(100dvh - 16px); overflow-y: auto; padding: var(--space-1); color: var(--ink); background: var(--surface); border: 1px solid var(--control-line); border-radius: var(--radius-panel); }
  .row-menu button { flex-shrink: 0; min-height: 36px; padding: var(--space-2) var(--space-3); border-color: transparent; text-align: start; overflow-wrap: anywhere; }
  .row-menu button:focus-visible { outline-offset: -2px; background: var(--hover); }
</style>
