<script lang="ts">
  import type { Block, RecoveryDraft } from './types';
  import { editorApi, recoveryApi } from '../api';
  import { errorMessage } from './controller';
  import { tick } from 'svelte';
  import { tr } from '../preferences';
  import ErrorNotice from '../ErrorNotice.svelte';
  import { textDirection } from '../textDirection';
  import { busyControl } from '../busyControl';
  let { session, records, disabled, onChanged, onRecover, unsavedVersion = () => null }: {
    session: string; records: RecoveryDraft[]; disabled: boolean;
    onChanged: () => Promise<void>;
    onRecover: (draft: RecoveryDraft, block: Block, revision: number) => Promise<void>;
    unsavedVersion?: (draft: RecoveryDraft) => { content: string | null } | null;
  } = $props();
  let comparison: { draft: RecoveryDraft; block: Block | null; revision: number } | null = $state(null);
  const unsaved = $derived.by(() => comparison ? unsavedVersion(comparison.draft) : null);
  let busy = $state(false), error = $state('');
  let review: HTMLDialogElement;
  let returnFocus: HTMLElement | null = null;
  let dismissed = $state(false);
  let previousRecords: RecoveryDraft[] = [];
  $effect(() => {
    if (records.some(record => !previousRecords.some(previous => previous.id === record.id && previous.updated_at === record.updated_at && previous.content === record.content))) dismissed = false;
    previousRecords = records;
  });
  export async function show() {
    if (!records.length || review.open) return;
    returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    review.showModal(); await tick(); document.getElementById('recovery-heading')?.focus();
  }
  function closeReview() {
    if (discard.open || busy) return;
    review.close(); comparison = null;
    if (returnFocus?.isConnected) returnFocus.focus();
    else (document.getElementById('review-recovery') ?? document.getElementById('page-heading'))?.focus();
  }
  let discard: HTMLDialogElement;
  let discarding: RecoveryDraft | null = $state(null);
  async function compare(draft: RecoveryDraft) {
    if(disabled || busy)return;
    busy = true; error = '';
    try {
      const page = await editorApi.page(session, draft.page_id);
      comparison = { draft, block: page.blocks.find(b => b.id === draft.block_id) ?? null, revision: page.revisions[draft.block_id] ?? 0 };
    } catch { comparison = { draft, block: null, revision: 0 }; error = 'Cannot read the original block. Its draft remains available to select and copy; no structure will be recreated.'; }
    finally { busy = false; await tick(); document.getElementById(`recovery-compare-${draft.id}`)?.focus(); }
  }
  async function closeComparison() {
    const id = comparison?.draft.id; comparison = null;
    await tick(); document.getElementById(`recovery-compare-${id}`)?.focus();
  }
  async function recover() {
    if (!comparison?.block || disabled || busy) return;
    busy = true; error = '';
    try { await onRecover(comparison.draft, comparison.block, comparison.revision); comparison = null; await onChanged(); await tick(); if (!records.length) { busy = false; closeReview(); } else document.querySelector<HTMLElement>('.recovery-list button')?.focus(); }
    catch (e) { error = errorMessage(e); }
    finally { busy = false; }
  }
  async function remove() {
    if(disabled || busy)return;
    const draft = discarding;
    discard.close(); discarding = null;
    if (!draft) return;
    busy = true; error = '';
    try { await recoveryApi.remove(session, draft.id, draft.content, draft.updated_at); comparison = null; await onChanged(); await tick(); if (!records.length) { busy = false; closeReview(); } else document.querySelector<HTMLElement>('.recovery-list button')?.focus(); }
    catch (e) { error = errorMessage(e); }
    finally { busy = false; }
  }
</script>

{#if records.length}
  {#if !dismissed || error}<div class="recovery-notice" role="status"><span>{$tr(error ? 'Recovery needs attention' : 'Older recovery snapshots')} (<bdi>{records.length}</bdi>)</span>
    <button onclick={show}>{$tr('Review drafts')}</button><button aria-label={$tr('Dismiss recovery notice')} onclick={() => dismissed = true}>×</button>
  </div>{/if}
{/if}
<dialog bind:this={review} class="recovery-review" aria-labelledby="recovery-heading" oncancel={event => { event.preventDefault(); closeReview(); }}>
  <div class="review-heading"><h2 id="recovery-heading" tabindex="-1">{$tr('Recoverable text drafts')} (<bdi>{records.length}</bdi>)</h2><button aria-label={$tr('Close recovery review')} use:busyControl={busy} onclick={closeReview}>×</button></div>
  <details class="recovery-details"><summary>{$tr('Recovery details')}</summary>
    <p>{$tr('Older local snapshots — separate from current save status')}</p>
    <p>{$tr('Stored only on this computer, outside your graph. Unresolved snapshots expire after 14 days. Compare before recovering; no structure is replayed.')}</p>
    <p>{$tr('Recover replaces only the displayed block text, if its revision has not changed. Both versions remain available until you resolve this choice.')}</p>
  </details>
  {#if records.length}
    <div class="recovery-list">{#each records as draft (draft.id)}
      <div class="draft-row">
        <span>{$tr('Block')} <bdi dir="ltr">{draft.block_id.slice(0, 8)}</bdi> · <bdi>{new Date(draft.updated_at * 1000).toLocaleString()}</bdi></span>
        <button id={`recovery-compare-${draft.id}`} use:busyControl={disabled || busy} onclick={() => compare(draft)}>{$tr('Compare / Recover')}</button>
        <details class="discard-actions"><summary>{$tr('Destructive actions')}</summary><button class="danger" use:busyControl={disabled || busy} onclick={() => { if(!disabled&&!busy){discarding = draft; discard.showModal();} }}>{$tr('Discard recovery draft…')}</button></details>
      </div>
    {/each}</div>
    {#if comparison}
      <section class="comparison" aria-label={$tr('Compare recovery draft')}>
        <p class="comparison-hint">{$tr('Compare before recovering.')}</p>
        <div class="versions"><label>{$tr('Persisted version')}<textarea readonly {...textDirection()} value={comparison.block?.content ?? $tr('Original block unavailable')}></textarea></label>
        <label>{$tr('Recovery version')}<textarea readonly {...textDirection()} value={comparison.draft.content}></textarea></label></div>
        {#if unsaved}
          {#if unsaved.content !== null}<label class="unsaved-version">{$tr('Your unsaved version')}<textarea readonly {...textDirection()} value={unsaved.content}></textarea></label>
          {:else}<p class="unsaved-note">{$tr('Unsaved text on the open page is separate from this snapshot.')}</p>{/if}
        {/if}
        <div class="comparison-actions"><button class="safe-action" disabled={!comparison.block} use:busyControl={disabled || busy} onclick={recover}>{$tr('Recover this text')}</button>
        <button use:busyControl={busy} onclick={closeComparison}>{$tr('Close comparison')}</button></div>
      </section>
    {/if}
  {/if}
  {#if error}<ErrorNotice message={error} />{/if}
</dialog>
<dialog bind:this={discard} aria-labelledby="discard-recovery-heading" oncancel={() => discarding = null}>
  <h3 id="discard-recovery-heading">{$tr('Discard this recovery draft?')}</h3>
  <p>{$tr('This permanently removes the selected recovery copy, not the persisted block. It cannot be undone.')}</p>
  <button onclick={() => { discard.close(); discarding = null; }}>{$tr('Cancel')}</button>
  <button class="danger" use:busyControl={disabled || busy} onclick={remove}>{$tr('Discard recovery draft')}</button>
</dialog>

<style>
  .recovery-notice { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; max-width: 780px; margin-inline: auto; padding: 5px 12px; border-inline-start: 2px solid var(--warning); color: var(--muted); font-size: 12px; }
  .recovery-notice span { flex: 1; min-width: 180px; }
  button { font: inherit; padding: 5px 9px; }
  .recovery-notice button:last-child { border: 0; background: transparent; font-size: 18px; line-height: 1; }
  .recovery-review { width: min(680px, calc(100vw - 32px)); max-height: calc(100vh - 48px); overflow-y: auto; padding: 24px; }
  .review-heading { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
  .review-heading h2 { margin: 0; font-size: 20px; }
  .review-heading button { border: 0; background: transparent; font-size: 22px; }
  .recovery-details, .comparison p { color: var(--muted); font-size: 12px; }
  .recovery-details { margin-block:12px; }.recovery-details summary { cursor:pointer; }
  .recovery-list { max-height: 26vh; overflow-y: auto; }
  .draft-row { display: flex; gap: 5px 12px; flex-wrap: wrap; align-items: center; padding-block: 10px; border-block-end: 1px solid var(--line); }
  .draft-row span { flex: 1; min-width: 180px; color: var(--muted); font-size: 12px; }
  .discard-actions { flex-basis:100%; color:var(--muted); font-size:12px; }
  .discard-actions summary { cursor:pointer; }.discard-actions button { margin-block-start:8px; }
  .comparison { border-block-start: 1px solid var(--line); margin-block-start: 16px; padding-block-start: 14px; }
  label { display: grid; gap: 5px; margin-block: 10px; font-size: 12px; font-weight: 630; }
  .versions { display:grid; grid-template-columns:minmax(0,1fr) minmax(0,1fr); gap:12px; }.versions label { min-width:0; }
  textarea { display:block; box-sizing:border-box; width:100%; block-size:160px; min-height:100px; max-height:30vh; overflow:auto; padding:8px; font:inherit; font-weight:400; line-height:1.6; }
  .unsaved-version, .unsaved-note { border-inline-start:2px solid var(--warning); padding-inline-start:10px; }
  .comparison-actions { display:flex; flex-wrap:wrap; gap:8px; margin-block-start:12px; }.safe-action { background:var(--selected); color:var(--accent-ink); font-weight:600; }.danger { color:var(--danger); }
  @media(max-width:600px) {
    .recovery-review { padding:16px; }.versions { grid-template-columns:minmax(0,1fr); gap:0; }.review-heading h2 { font-size:17px; }
    textarea { block-size:120px; }.comparison { margin-block-start:12px; padding-block-start:8px; }
    .comparison-hint { margin-block:0 8px; }.comparison-actions { position:sticky; bottom:0; padding-block:10px 0; background:var(--surface); }
  }
</style>
