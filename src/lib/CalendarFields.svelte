<script lang="ts">
  import { tr } from './preferences';
  export type CivilFieldsInput = { year: string; month: string; day: string };
  let { value = $bindable(), disabled = false }: { value: CivilFieldsInput; disabled?: boolean } = $props();
</script>

<div class="fields" dir="ltr">
  <label>{$tr('Year')}<input inputmode="numeric" bind:value={value.year} {disabled} /></label>
  <label>{$tr('Month')}<input inputmode="numeric" bind:value={value.month} {disabled} /></label>
  <label>{$tr('Day')}<input inputmode="numeric" bind:value={value.day} {disabled} /></label>
</div>

<style>
  .fields { display: grid; grid-template-columns: 2fr 1fr 1fr; gap: .3rem; }
  label { min-width: 0; font-size: .85rem; }
  input { width: 100%; box-sizing: border-box; font: inherit; padding: .4rem; }
</style>
