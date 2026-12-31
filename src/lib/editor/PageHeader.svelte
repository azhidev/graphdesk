<script lang="ts">
  import { tick, untrack } from 'svelte';
  import CalendarPicker from '../CalendarPicker.svelte';
  import { adjacentDay, localDate, dateLabel, calendarFields } from '../dates';
  import { preferences, tr } from '../preferences';
  import { busyControl } from '../busyControl';
  import { textDirection } from '../textDirection';
  import BlockActions from './BlockActions.svelte';
  import type { BlockMenuItem } from './blockMenu';
  let { title, day = null, busy, items = [], onAction = () => {}, onJournal = () => {}, context = '' }: {
    title: string; day?: string | null; busy: boolean; items?: BlockMenuItem[];
    onAction?: (key: string) => void; onJournal?: (day: string) => void;
    context?: string;
  } = $props();
  const id = $props.id();
  let actions: BlockActions;
  let actionTrigger = $state<HTMLButtonElement>(null!);
  let opened = $state(false), dateOpen = $state(false), dateComposing = $state(false);
  let dateMenu = $state<HTMLDialogElement>(null!);
  let dateSheet = $state(false);
  let dateTrigger = $state<HTMLButtonElement>(null!);
  let left = $state(8), top = $state(8);
  let origin: HTMLElement | null = null;
  let selection: [number, number, 'forward' | 'backward' | 'none'] | null = null;
  const dateTitle = $derived.by(() => { try { return day ? dateLabel(day, $preferences.calendar, $preferences.language) : ''; } catch { return day ?? ''; } });
  const unsupported = $derived.by(() => { try { if(day) calendarFields(day,$preferences.calendar); return false; } catch { return true; } });
  function closeDate(restore = true) {
    if (dateComposing) return;
    if (dateMenu?.open) dateMenu.close();
    else dateMenu?.hidePopover();
    dateOpen = false;
    if (restore && origin?.isConnected) { origin.focus({preventScroll:true}); if (origin instanceof HTMLTextAreaElement && selection) origin.setSelectionRange(...selection); }
  }
  function navigate(value: string) { if (!busy && !dateComposing) { closeDate(false); onJournal(value); } }
  function dateKeys(event: KeyboardEvent) {
    if (event.isComposing || event.keyCode === 229) return;
    if (event.key === 'Escape') { event.preventDefault(); event.stopPropagation(); closeDate(); }
    if (dateSheet && !dateComposing && event.key === 'Tab') {
      // Match the existing narrow-navigation focus boundary. WebKit can focus
      // the document body after the final control even in a native modal.
      const controls = [...dateMenu.querySelectorAll<HTMLElement>('button:not(:disabled), input:not(:disabled)')].filter(el=>el.getClientRects().length);
      const first = controls[0], last = controls.at(-1);
      if (first && last && ((event.shiftKey && document.activeElement === first) || (!event.shiftKey && document.activeElement === last))) {
        event.preventDefault(); (event.shiftKey ? last : first).focus({preventScroll:true});
      }
    }
  }
  function positionDate() {
    if (dateSheet) return;
    const r=dateTrigger.getBoundingClientRect(),width=dateMenu.offsetWidth,height=dateMenu.offsetHeight;
    left=Math.max(8,Math.min(r.right-width,innerWidth-width-8));
    top=Math.max(8,Math.min(r.bottom+6,innerHeight-height-8));
  }
  async function showDate() {
    if (busy) return;
    if (dateOpen) { closeDate(); return; }
    origin=document.activeElement instanceof HTMLElement && document.activeElement.closest('.block-row') ? document.activeElement : dateTrigger;
    selection=origin instanceof HTMLTextAreaElement ? [origin.selectionStart,origin.selectionEnd,origin.selectionDirection] : null;
    dateSheet = innerWidth <= 760;
    await tick();
    if (dateSheet) dateMenu.showModal(); else dateMenu.showPopover();
    dateOpen = true;
    await tick(); positionDate(); await tick(); dateMenu.querySelector('input')?.focus({preventScroll:true});
  }
  function showActions(last = false) {
    if (busy) return;
    if (opened) { actions.dismiss(); return; }
    opened=true; void actions.show(actionTrigger,last);
  }
  $effect(() => {
    title; day; context;
    untrack(() => { if (opened) { actions?.dismiss(false); opened=false; } if (dateOpen) closeDate(false); });
  });
  $effect(() => {
    if (!dateOpen) return;
    const resize = () => { if ((innerWidth <= 760) !== dateSheet) closeDate(); else positionDate(); };
    window.addEventListener('resize',resize);window.addEventListener('scroll',positionDate,true);
    return () => {window.removeEventListener('resize',resize);window.removeEventListener('scroll',positionDate,true);};
  });
</script>

<div id="editor-toolbar" class="page-header" role="group" aria-label={$tr('Page orientation and actions')} tabindex="-1">
  <div class="heading-copy"><span class="page-kind">{$tr(day ? 'Journal' : 'Page')}{#if day} · {$tr($preferences.calendar === 'jalali' ? 'Jalali' : 'Gregorian')}{/if}</span>
    <h2 id="page-heading" class="workspace-heading" tabindex="-1" {...textDirection()}>{title}</h2>
  </div>
  <div class="page-controls">
    {#if day}
      <nav class="journal-nav" aria-label={$tr('Journal navigation')}>
        <button class="day-prev" aria-label={$tr('Previous day')} title={$tr('Previous day')} disabled={day === '0000-01-01'} use:busyControl={busy || dateComposing} onclick={() => !busy && !dateComposing && onJournal(adjacentDay(day!, -1))}>‹</button>
        <button bind:this={dateTrigger} aria-label={$tr('Journal date')} title={`${$tr('Journal date')}: ${dateTitle}`} aria-haspopup="dialog" aria-expanded={dateOpen} aria-controls={`${id}-date`}
          use:busyControl={busy} onpointerdown={e => e.preventDefault()} onclick={showDate}>▦</button>
        <button class="day-next" aria-label={$tr('Next day')} title={$tr('Next day')} disabled={day === '9999-12-31'} use:busyControl={busy || dateComposing} onclick={() => !busy && !dateComposing && onJournal(adjacentDay(day!, 1))}>›</button>
      </nav>
    {/if}
    {#if items.length}<button bind:this={actionTrigger} class="page-actions" aria-label={$tr('Page actions')} title={$tr('Page actions')} aria-haspopup="menu" aria-expanded={opened} aria-controls={id} use:busyControl={busy}
      onpointerdown={e => {if(e.button===0)e.preventDefault();}} onclick={() => showActions()}
      onkeydown={e => {if(!e.isComposing&&e.keyCode!==229&&['ArrowDown','ArrowUp'].includes(e.key)){e.preventDefault();showActions(e.key==='ArrowUp');}}}>⋯</button>{/if}
  </div>
</div>
{#if unsupported}<p role="alert">{$tr('This date cannot be used in Jalali. Its Gregorian identity is unchanged.')}</p>{/if}
<BlockActions bind:this={actions} {id} {items} {busy} menuClass="page-actions-menu" label={$tr('Page actions')}
  onChoose={onAction} onClose={() => opened=false} />
{#if day}
  <dialog bind:this={dateMenu} id={`${id}-date`} class="journal-date-menu" class:date-sheet={dateSheet} popover="auto" tabindex="-1" aria-label={$tr('Journal date')}
    style:left={dateSheet ? undefined : `${left}px`} style:top={dateSheet ? undefined : `${top}px`} ontoggle={e => dateOpen=e.newState==='open'}
    oncancel={e => {e.preventDefault();closeDate();}}
    oncompositionstart={() => dateComposing=true} oncompositionend={() => dateComposing=false}
    onkeydown={dateKeys}>
    {#if dateSheet}<div class="date-sheet-heading"><strong>{$tr('Journal date')}</strong><button aria-label={$tr('Close journal date')} use:busyControl={dateComposing} onclick={()=>closeDate()}>×</button></div>{/if}
    <CalendarPicker {day} calendar={$preferences.calendar} {busy} onOpen={navigate} />
    <button class="date-today" use:busyControl={busy || dateComposing} onclick={() => navigate(localDate())}>{$tr('Today')}</button>
  </dialog>
{/if}

<style>
  .page-header { --page-title-align:left; display:flex; align-items:center; gap:12px; margin-block:0 18px; min-width:0; }
  .page-header:dir(rtl) { --page-title-align:right; }
  .heading-copy { flex:1; min-width:0; }.page-kind { color:var(--muted); font-size:10px; letter-spacing:.06em; }
  h2 { margin:3px 0 0; font-size:24px; line-height:1.35; font-weight:550; overflow-wrap:anywhere; text-align:var(--page-title-align); }
  .page-controls,.journal-nav { display:flex; flex:none; align-items:center; gap:2px; }
  .page-controls button { inline-size:28px; block-size:30px; padding:0; border:0; background:transparent; color:var(--muted); font-size:20px; }
  .page-controls button:hover:not(:disabled) { background:var(--hover); }
  .journal-nav:dir(rtl) .day-prev,.journal-nav:dir(rtl) .day-next { transform:scaleX(-1); }
  .journal-date-menu { position:fixed; inset:auto; margin:0; inline-size:min(280px,calc(100vw - 16px)); max-block-size:calc(100dvh - 16px); overflow:auto; padding:12px; border:1px solid var(--line); border-radius:var(--radius-panel); background:var(--surface); color:var(--ink); box-shadow:0 8px 26px #101a1430; }
  .journal-date-menu > button { font:inherit; padding:5px 9px; }
  .journal-date-menu:not(.date-sheet)::backdrop { background:transparent; }
  .journal-date-menu.date-sheet { inset:auto 8px 8px; margin-inline:auto; inline-size:min(420px,calc(100vw - 16px)); max-inline-size:calc(100vw - 16px); max-block-size:calc(100dvh - 16px); padding:16px; }
  .date-sheet-heading { display:flex; align-items:center; justify-content:space-between; gap:12px; margin-block-end:12px; }
  .date-sheet-heading button { border:0; background:transparent; font:inherit; font-size:22px; padding:0 6px; }
  @media(max-width:760px) {
    .page-header { display:grid; grid-template-columns:minmax(0,1fr) auto; gap:4px 8px; }
    .heading-copy { display:contents; }.page-kind { grid-column:1; grid-row:1; }
    .page-controls { grid-column:2; grid-row:1; }.page-controls button { inline-size:26px; }
    h2 { grid-column:1 / -1; grid-row:2; margin:0; font-size:clamp(22px,5.5vw,24px); line-height:1.4; text-wrap:pretty; }
  }
</style>
