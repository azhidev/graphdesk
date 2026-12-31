<script lang="ts">
  import { onMount, tick, type Snippet } from 'svelte';
  import { tr } from '../preferences';
  import { anchoredPosition, compactSurfaceFits } from './position';
  let { title, compact = false, anchor, onCancel, onExpand, guardOutside = true, cancelDisabled = false, children }: {
    title: string; compact?: boolean; anchor: HTMLElement | null;
    onCancel: () => void; onExpand: () => void; guardOutside?: boolean; cancelDisabled?: boolean; children: Snippet;
  } = $props();
  let surface: HTMLDialogElement;
  let lastField: HTMLElement | null = null;
  let narrow = $state(false), left = $state(8), top = $state(64), confirmationOpen = $state(false);
  let measured = $state(false);
  let anchorX = $state(0), anchorY = $state(0), beside = $state(false), anchorOnRight = $state(true);
  const floating = $derived(compact && !narrow);
  async function expandFromControl() {
    const target = lastField;
    onExpand(); await tick();
    if (surface?.isConnected && document.activeElement === document.body) {
      (target?.isConnected ? target : surface.querySelector<HTMLElement>('.surface-body input, .surface-body select'))?.focus({ preventScroll: true });
    }
  }
  onMount(() => {
    let live = true, scheduled = false;
    function reveal() {
      if (measured) return;
      // Settle promotion/layout before the first visible paint and initial focus.
      void tick().then(async () => {
        if (!live || measured) return;
        measured = true; await tick();
        if (live) (surface.querySelector<HTMLElement>('.surface-body input, .surface-body select, .surface-body [tabindex]') ?? surface.querySelector<HTMLElement>('button'))?.focus();
      });
    }
    function measure() {
      if (!live || !surface?.open) return;
      confirmationOpen = !!document.querySelector('.discard-guard[open]');
      const nextNarrow = innerWidth <= 760;
      if (nextNarrow !== narrow) {
        // Do not decide that a compact form no longer fits using the previous
        // breakpoint's full-width sheet geometry.
        narrow = nextNarrow; void tick().then(schedule); return;
      }
      if (compact && !narrow) {
        const body = surface.querySelector<HTMLElement>('.surface-body');
        const header = surface.querySelector<HTMLElement>('.surface-header');
        // Measure required content, not the viewport-clamped dialog height.
        const height = (body?.scrollHeight ?? 0) + (header?.offsetHeight ?? 0) + 5;
        if (!compactSurfaceFits({ width: surface.offsetWidth, height }, { width: innerWidth, height: innerHeight })) {
          onExpand(); reveal(); return;
        }
      }
      if (compact && (!anchor?.isConnected || !anchor.getClientRects().length)) onExpand();
      if (anchor?.isConnected && surface) {
        const rect = anchor.getBoundingClientRect();
        if (compact && (rect.bottom <= 0 || rect.top >= innerHeight || rect.right <= 0 || rect.left >= innerWidth)) onExpand();
        const position = anchoredPosition(rect, { width: surface.offsetWidth, height: surface.offsetHeight },
          { width: innerWidth, height: innerHeight }, getComputedStyle(surface).direction === 'rtl');
        // Tall single-instant forms keep every safeguard. If vertical placement
        // would cover their trigger, use available lateral space instead.
        beside = false;
        if (compact && rect.bottom > position.top && rect.top < position.top + surface.offsetHeight) {
          const before = rect.left - surface.offsetWidth - 8, after = rect.right + 8;
          const rtl = getComputedStyle(surface).direction === 'rtl';
          if (rtl && after + surface.offsetWidth <= innerWidth - 8) { position.left = after; beside = true; anchorOnRight = false; }
          else if (before >= 8) { position.left = before; beside = true; anchorOnRight = true; }
          else if (after + surface.offsetWidth <= innerWidth - 8) { position.left = after; beside = true; anchorOnRight = false; }
          else if (!narrow) { onExpand(); }
        }
        left = position.left; top = position.top;
        anchorX = Math.max(12, Math.min(surface.offsetWidth - 12, rect.left + rect.width / 2 - left));
        anchorY = Math.max(12, Math.min(surface.offsetHeight - 12, rect.top + rect.height / 2 - top));
      }
      reveal();
    }
    function schedule() {
      if (scheduled) return;
      scheduled = true;
      requestAnimationFrame(() => { scheduled = false; measure(); });
    }
    function outside(event: PointerEvent) {
      if (guardOutside && !narrow && surface.open && !surface.contains(event.target as Node)) {
        // A form never dismisses implicitly. Stop the underlying row/filter action
        // until the existing discard/reconciliation guard has been resolved.
        event.preventDefault(); event.stopPropagation(); onCancel();
      }
    }
    measure();
    const observer = new ResizeObserver(schedule); observer.observe(surface);
    const mutations = new MutationObserver(schedule);
    mutations.observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ['open'] });
    window.addEventListener('resize', schedule);
    document.addEventListener('scroll', schedule, true);
    document.addEventListener('pointerdown', outside, true);
    void tick().then(() => { if (live) measure(); });
    return () => { live = false; observer.disconnect(); mutations.disconnect(); window.removeEventListener('resize', schedule); document.removeEventListener('scroll', schedule, true); document.removeEventListener('pointerdown', outside, true); };
  });
  $effect(() => {
    const modal = narrow;
    // Never reopen the underlying surface above a blocking confirmation when
    // crossing breakpoints. Apply the new modality once that guard is closed.
    if (!surface || confirmationOpen) return;
    // Change modality on the SAME dialog and component tree. Preserve the exact
    // active field, selection and scroll; no draft/ID/conversion is recreated.
    const active = document.activeElement as HTMLInputElement | null;
    const inside = !!active && surface.contains(active);
    const selection = inside && typeof active.selectionStart === 'number' ? [active.selectionStart, active.selectionEnd] : null;
    const body = surface.querySelector('.surface-body');
    const scroll = body?.scrollTop ?? 0;
    if (surface.open) surface.close();
    if (modal) surface.showModal(); else surface.show();
    if (inside) {
      active.focus({ preventScroll: true });
      if (selection) active.setSelectionRange(selection[0], selection[1]);
    }
    if (body) body.scrollTop = scroll;
  });
</script>

<dialog bind:this={surface} id="habit-workflow" class="habit-surface" class:measuring={!measured} class:compact={floating} class:narrow class:beside class:anchorOnRight aria-label={title}
  aria-modal={narrow ? 'true' : undefined} style:--surface-left={`${left}px`} style:--surface-top={`${top}px`} style:--anchor-x={`${anchorX}px`} style:--anchor-y={`${anchorY}px`}
  oncancel={e => { e.preventDefault(); onCancel(); }}
  onfocusin={e => { if (e.target instanceof HTMLElement && e.target.matches('input,select,textarea')) lastField = e.target; }}
  onkeydown={e => { if (e.key === 'Escape' && !e.isComposing) { e.preventDefault(); e.stopPropagation(); onCancel(); } }}>
  <div class="surface-header"><h2>{title}</h2><div class="surface-actions">
    {#if floating}<button type="button" onclick={expandFromControl}>{$tr('Expand entry')}</button>{/if}
    <button type="button" disabled={cancelDisabled} onclick={onCancel}>{$tr('Cancel')}</button>
  </div></div>
  <div class="surface-body">{@render children()}</div>
</dialog>

<style>
  .habit-surface { position: fixed; inset: 54px 0 0 auto; margin: 0; width: min(520px, 48vw); max-width: none; height: calc(100dvh - 54px); max-height: none; padding: 0; border-radius: 0; box-shadow: -8px 0 32px #101a1420; z-index: 20; overflow: hidden; }
  .habit-surface[open] { display: flex; flex-direction: column; }
  .measuring { visibility: hidden; }
  :global([dir='rtl']) .habit-surface { inset-inline: auto 0; }
  .surface-header { display: flex; align-items: start; justify-content: space-between; gap: 12px; padding: 20px; border-block-end: 1px solid var(--line); flex: none; }
  h2 { font-size: 20px; margin: 0; } .surface-actions { display: flex; gap: 8px; flex-wrap: wrap; } button { padding: 7px 12px; }
  .surface-body { padding: 20px; overflow-y: auto; min-height: 0; overscroll-behavior: contain; }
  .compact { inset: var(--surface-top) auto auto var(--surface-left); width: 440px; max-width: calc(100vw - 16px); height: auto; max-height: calc(100dvh - 16px); border-radius: var(--radius-panel); box-shadow: 0 8px 32px #101a1438; }
  :global([dir='rtl']) .compact { inset: var(--surface-top) auto auto var(--surface-left); }
  .compact::before { content: ''; flex: none; width: 24px; height: 3px; margin-inline-start: var(--anchor-x); background: var(--accent); }
  .compact.beside::before { position: absolute; top: var(--anchor-y); left: 0; width: 3px; height: 24px; margin: 0; }
  .compact.beside.anchorOnRight::before { left: auto; right: 0; }
  .compact .surface-header, .compact .surface-body { padding: 14px; }
  .narrow { inset: 0; width: 100vw; height: 100dvh; border: 0; }
  :global([dir='rtl']) .narrow { inset: 0; }
</style>
