<script lang="ts">
  import { untrack } from 'svelte';
  import HabitsView from '../../src/lib/habits/HabitsView.svelte';
  import type { ExtensionAPI } from '../../src/lib/extensions/contracts';
  let { clients, initiallyLocked }: { clients: Record<string, ExtensionAPI['habits']>; initiallyLocked: boolean } = $props();
  let locked = $state(untrack(() => initiallyLocked)), visible = $state(true), graph = $state('A');
  export function lock(value: boolean) { locked = value; }
  export function show(value: boolean) { visible = value; }
  export function switchGraph(value: string) { graph = value; }
</script>

{#key graph}
  {#if visible}<HabitsView client={clients[graph]} disabled={locked} onGuard={() => {}} />{/if}
{/key}
