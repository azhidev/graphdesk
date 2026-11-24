<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import type { ExtensionAPI } from '../extensions/contracts';
  import type { HabitEvent, TimelinessAnswer } from '../extensions/habits-contracts';
  import { tr } from '../preferences';
  import { TimelinessEditor, type TimelinessView } from './timeliness';
  import { instantInput } from './time';
  let { client, event, prompt, disabled, onClose, onSaved }: {
    client: ExtensionAPI['habits']; event: HabitEvent; prompt?: { habitName: string; completionTime: string }; disabled: boolean; onClose: () => void; onSaved: () => void;
  } = $props();
  let view = $state.raw<TimelinessView>({ state: 'loading' });
  let attempted = $state(false);
  const editor = untrack(() => new TimelinessEditor(client, event, value => view = value, () => onSaved()));
  const answerLabel = (answer: TimelinessAnswer) => answer === 'on_time' ? 'On time' : answer === 'late' ? 'Late' : 'Unknown';
  let group = $state<HTMLElement>();
  function act(action: () => Promise<void>) {
    if (disabled) return;
    if (group?.contains(document.activeElement)) group.focus({ preventScroll: true });
    void action();
  }
  function answer(value: TimelinessAnswer) { attempted = true; act(() => editor.save(value)); }
  onMount(() => { void editor.read(); return () => editor.dispose(); });
</script>

{#if !prompt || ('value' in view && view.value.eligible && (view.value.revision === 0 || attempted)) || (attempted && (view.state === 'loading' || view.state === 'read_error' || view.state === 'changed'))}
  <div bind:this={group} tabindex="-1" class="timeliness-control" class:prompt role="group" aria-label={$tr('Completion timeliness')}>
    {#if prompt}<p class="completion-context"><strong><bdi dir="auto">{prompt.habitName}</bdi></strong> · {$tr('Completed at')}: <time datetime={instantInput(event.occurred_at)} dir="ltr">{prompt.completionTime}</time></p>{/if}
    {#if view.state === 'loading'}<p role="status">{$tr('Loading timeliness…')}</p>
    {:else if view.state === 'changed'}<p role="alert">{$tr('This event changed. Reload its history before editing.')}</p>
    {:else if view.state === 'read_error'}
      <p role="alert">{$tr('Could not load timeliness.')}</p><button type="button" {disabled} onclick={() => act(() => editor.read())}>{$tr('Retry')}</button>
    {:else if 'value' in view}
      {@const value = view.value}
      {#if prompt && view.state === 'ready' && value.revision === 0}<p role="status"><strong>{$tr('Was this completed on time?')}</strong></p>
      {:else if view.state === 'unconfirmed'}<p><strong>{$tr('Last confirmed answer')}:</strong> {$tr(answerLabel(value.answer))}</p>
      {:else}<p><strong>{$tr('Completion timeliness')}:</strong> {$tr(value.eligible || value.revision > 0 ? answerLabel(value.answer) : 'Not applicable')}</p>{/if}
      {#if !value.eligible && value.revision > 0}<p>{$tr('The saved answer does not count while this event is voided.')}</p>{/if}
      {#if view.state === 'saving'}<p role="status">{$tr('Saving…')}</p>
      {:else if view.state === 'unconfirmed'}
        <p role="alert"><strong>{$tr('Unconfirmed attempt')}:</strong> {$tr(answerLabel(view.attemptedAnswer))}. {$tr('Reload the saved answer before trying again.')}</p>
        <button type="button" {disabled} onclick={() => act(() => editor.read())}>{$tr('Reload answer')}</button>
      {:else if view.state === 'saved' && prompt}<p role="status">{$tr('Timeliness answer saved.')}</p>
      {:else if value.eligible && (!prompt || value.revision === 0)}
        <div class="actions">
          <button type="button" {disabled} onclick={() => answer('on_time')}>{$tr('On time')}</button>
          <button type="button" {disabled} onclick={() => answer('late')}>{$tr('Late')}</button>
          {#if !prompt}<button type="button" {disabled} onclick={() => answer('unknown')}>{$tr('Set Unknown')}</button>{/if}
        </div>
      {/if}
    {/if}
    {#if prompt}<button type="button" class="ui-quiet" onclick={onClose}>{$tr(view.state === 'ready' && view.value.revision === 0 ? 'Skip' : 'Close')}</button>{/if}
  </div>
{/if}

<style>
  .timeliness-control { border-inline-start: 2px solid var(--line); padding-inline-start: 10px; margin-block: 6px; }
  .prompt { margin-block: 12px; padding-block: 4px; }
  .completion-context { overflow-wrap: anywhere; }
  time { unicode-bidi: isolate; }
  p { margin-block: 4px; font-size: .825rem; }
  .actions { display: inline-flex; flex-wrap: wrap; gap: 6px; }
  button { padding: 5px 9px; }
  [role='alert'] { color: var(--danger); }
</style>
