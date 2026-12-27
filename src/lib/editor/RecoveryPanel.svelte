<script lang="ts">
  import type { RecoveryDraft } from './types';
  import { recoveryDifference, type RecoveryGroup } from './recoveryReview';
  import { errorMessage } from './controller';
  import { tick } from 'svelte';
  import type { PendingNote } from '../firstNote';
  import { tr } from '../preferences';
  import ErrorNotice from '../ErrorNotice.svelte';
  import { textDirection } from '../textDirection';
  import { busyControl } from '../busyControl';

  let { groups, history, notes, disabled, onChanged, onResolve, dateLabel, onRestoreNote, unsavedVersion = () => null }: {
    groups: RecoveryGroup[]; history: RecoveryGroup[]; notes: PendingNote[]; disabled: boolean;
    onChanged: () => Promise<void>;
    onResolve: (group: RecoveryGroup, draft: RecoveryDraft | null) => Promise<void>;
    dateLabel: (date: string) => string;
    onRestoreNote: (note: PendingNote) => void | Promise<void>;
    unsavedVersion?: (draft: RecoveryDraft) => { content: string | null } | null;
  } = $props();
  let groupId = $state(''), draftId = $state('');
  let reviewingHistory = $state(false);
  const listing = $derived(reviewingHistory ? history : groups);
  const group = $derived(listing.find(g => g.blockId === groupId) ?? listing[0]);
  const draft = $derived(group?.choices.find(d => d.id === draftId) ?? group?.choices[0]);
  const unsaved = $derived(draft ? unsavedVersion(draft) : null);
  const diff = $derived(group?.block && draft ? recoveryDifference(group.block.content, draft.content) : null);
  let busy = $state(false), error = $state('');
  let review: HTMLDialogElement, confirm: HTMLDialogElement;
  let confirmation = $state<RecoveryGroup | null>(null);
  let returnFocus: HTMLElement | null = null;
  function focusHeading() { document.getElementById('recovery-heading')?.focus(); }
  export async function show(showHistory = false) {
    if (!(showHistory ? history.length : groups.length || notes.length) || review.open || disabled) return;
    reviewingHistory = showHistory; groupId = ''; draftId = '';
    returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    review.showModal(); await tick(); focusHeading();
    await refresh();
  }
  function later() {
    if (confirm.open || busy) return;
    review.close();
    if (returnFocus?.isConnected && returnFocus !== document.body && returnFocus.getClientRects().length) returnFocus.focus();
    else document.getElementById('page-heading')?.focus();
  }
  function ask() {
    if (disabled || busy || !group?.block || group.revision === null) return;
    confirmation = group; confirm.showModal();
  }
  function cancelConfirm() { confirm.close(); confirmation = null; }
  async function resolve(choice: RecoveryGroup, version: RecoveryDraft | null) {
    if (disabled || busy) return;
    if (confirm.open) cancelConfirm();
    busy = true;
    try {
      await onResolve(choice, version);
      error = '';
      await onChanged(); await tick();
      busy = false;
      if (version || (!listing.length && (reviewingHistory || !notes.length))) later(); else focusHeading();
    } catch (e) { error = errorMessage(e); }
    finally { busy = false; }
  }
  async function refresh() {
    if (disabled || busy) return;
    busy = true;
    try { await onChanged(); } finally { busy = false; }
  }
</script>

<dialog bind:this={review} class="recovery-review" aria-labelledby="recovery-heading" oncancel={event => { event.preventDefault(); later(); }}>
  <div class="review-heading"><h2 id="recovery-heading" tabindex="-1">{$tr(reviewingHistory ? 'Recovery history' : 'Recoverable text drafts')}</h2>
    <button aria-label={$tr('Close recovery review')} use:busyControl={busy} onclick={later}>×</button></div>
  {#if listing.length > 1}
    <label>{$tr('Block')} <select value={group?.blockId} onchange={e => { groupId = e.currentTarget.value; draftId = ''; }}>
      {#each listing as item (item.blockId)}<option value={item.blockId}>{item.blockId.slice(0, 8)} · {item.choices.length}</option>{/each}
    </select></label>
  {/if}
  {#if group && draft}
    <section class="comparison" aria-label={$tr('Compare recovery draft')}>
      <div class="versions">
        <label>{$tr('Persisted version')}
          <textarea readonly {...textDirection()} value={group.block?.content ?? $tr('Original block unavailable')}></textarea>
        </label>
        <label>{$tr('Recovery version')}
          <textarea readonly {...textDirection()} value={draft.content}></textarea>
        </label>
      </div>
      {#if diff}
        <div class="difference" aria-label={$tr('Changed text')}>
          {#if diff[0]}<p>{$tr('Only in persisted span')}: <del dir="auto">{diff[0]}</del></p>{/if}
          {#if diff[1]}<p>{$tr('Only in recovery span')}: <ins dir="auto">{diff[1]}</ins></p>{/if}
        </div>
      {/if}
      {#if unsaved}
        {#if unsaved.content !== null}<label class="unsaved-version">{$tr('Your unsaved version')}<textarea readonly {...textDirection()} value={unsaved.content}></textarea></label>
        {:else}<p class="hint unsaved-note">{$tr('Unsaved text on the open page is separate from this snapshot.')}</p>{/if}
      {/if}
      {#if group.choices.length > 1}
        {#key group.blockId}<details class="earlier"><summary>{$tr('Earlier snapshots')} (<bdi>{group.choices.length - 1}</bdi>)</summary>
          {#each group.choices as copy, index (copy.id)}
            <button aria-pressed={copy.id === draft.id} onclick={() => draftId = copy.id}>
              <bdi>{index + 1} · {new Date(copy.updated_at * 1000).toLocaleString()}</bdi>
            </button>
          {/each}
        </details>{/key}
      {/if}
    </section>
  {/if}
  {#if !reviewingHistory && notes.length}
    <section aria-label={$tr('Pending journal notes')}>
      <h3>{$tr('Pending journal notes')}</h3>
      <p class="hint">{$tr('Restore never submits automatically. Compare persisted content before submitting again.')}</p>
      {#each notes as note (note.id)}
        <p><bdi>{dateLabel(note.journal_date)}</bdi> <button use:busyControl={busy || disabled} onclick={() => { later(); void onRestoreNote(note); }}>{$tr('Restore first-note form')}</button></p>
      {/each}
    </section>
  {/if}
  <details class="recovery-details"><summary>{$tr('Recovery details')}</summary>
    <p>{$tr('Stored only on this computer, outside your graph. Unresolved snapshots expire after 14 days. Compare before recovering; no structure is replayed.')}</p>
    <p>{$tr('Applied and displaced versions stay in Recovery history until explicitly discarded.')}</p>
    {#if draft && group}<p>{$tr('Block')} <bdi>{group.blockId.slice(0, 8)}</bdi> · {$tr('Captured at')} <bdi>{new Date(draft.updated_at * 1000).toLocaleString()}</bdi> · {$tr('Base revision')} <bdi>{draft.revision}</bdi></p>{/if}
    {#if group}<button disabled={!group.block || group.revision === null} use:busyControl={disabled || busy} onclick={ask}>{$tr(reviewingHistory ? 'Discard reviewed copies' : 'Keep current version')}</button>{/if}
  </details>
  {#if error}<ErrorNotice message={error} />{/if}
  <div class="comparison-actions">
    {#if group && draft}
      <button class="safe-action" disabled={!group.block || group.revision === null || draft.content === group.block.content} use:busyControl={disabled || busy} onclick={() => void resolve(group!, draft!)}>{$tr('Restore selected recovery version')}</button>
    {/if}
    <button use:busyControl={disabled || busy} onclick={refresh}>{$tr('Refresh comparison')}</button>
  </div>
</dialog>
<dialog bind:this={confirm} aria-labelledby="confirm-recovery-heading" oncancel={() => confirmation = null}>
  <h3 id="confirm-recovery-heading">{$tr('Discard the reviewed recovery copies?')}</h3>
  <p>{$tr('This permanently removes the reviewed recovery copies for this block, including earlier versions. Other blocks are not affected.')}</p>
  <button onclick={cancelConfirm}>{$tr('Cancel')}</button>
  <button class="danger" use:busyControl={disabled || busy} onclick={() => { if (confirmation) void resolve(confirmation, null); }}>{$tr('Confirm keep')}</button>
</dialog>

<style>
  button { font:inherit; padding:5px 9px; }
  .recovery-review { box-sizing:border-box; width:min(680px, calc(100vw - 24px)); max-height:calc(100vh - 32px); overflow:auto; padding:20px; }
  .review-heading { display:flex; justify-content:space-between; align-items:center; gap:8px; }
  .review-heading h2 { margin:0; font-size:20px; }
  .hint, .recovery-details, .earlier, .difference { color:var(--muted); font-size:12px; }
  details { margin-block:10px; } summary { cursor:pointer; }
  .earlier button { margin:5px; } .earlier button[aria-pressed="true"] { border-color:var(--accent-ink); }
  label { display:grid; gap:5px; margin-block:8px; font-size:13px; font-weight:630; }
  .versions { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:12px; }
  textarea { display:block; box-sizing:border-box; width:100%; block-size:120px; min-height:80px; max-height:30vh; overflow:auto; padding:8px; font:inherit; font-weight:400; line-height:1.6; }
  .difference p { margin-block:4px; overflow-wrap:anywhere; }
  del, ins { white-space:pre-wrap; unicode-bidi:isolate; } del { color:var(--danger); } ins { color:var(--accent-ink); }
  .unsaved-version { border-inline-start:2px solid var(--warning); padding-inline-start:10px; }
  .comparison-actions { display:flex; flex-wrap:wrap; gap:8px; margin-block-start:12px; }
  .safe-action { background:var(--selected); color:var(--accent-ink); font-weight:600; } .danger { color:var(--danger); }
  @media(max-width:600px) {
    .recovery-review { padding:14px; } .versions { grid-template-columns:minmax(0,1fr); gap:0; }
    .review-heading h2 { font-size:17px; } textarea { block-size:88px; }
  }
</style>
