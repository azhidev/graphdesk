<script>
  // Infrastructure-only short form probe. Not a new production event operation.
  import WorkflowSurface from '../../src/lib/habits/WorkflowSurface.svelte';
  let anchor=$state(), expanded=$state(false), text=$state('short draft'), opened=$state(false);
  const id=crypto.randomUUID();
  window.shortProbe={open(){expanded=false;opened=true;},get id(){return id;},get text(){return text;},get expanded(){return expanded;}};
</script>
<button bind:this={anchor} style="position:fixed;left:min(650px, calc(100vw - 150px));top:min(200px, calc(100vh - 60px))" onclick={() => opened=true}>Short-form probe</button>
{#if opened}<WorkflowSurface title="Short-form infrastructure probe" compact={!expanded} {anchor} onExpand={() => expanded=true} onCancel={() => opened=false}>
  <form onsubmit={e => e.preventDefault()}><label>Draft<input bind:value={text} /></label><button>Save probe</button></form>
</WorkflowSurface>{/if}
