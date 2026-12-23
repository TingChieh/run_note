<script lang="ts">
  import type { Snippet } from 'svelte';
  import AnchoredPanel from './AnchoredPanel.svelte';
  // The "⋯" menu for a header's secondary actions. Children are `.rn-menu-option` buttons or links.
  let { children, class: className = '' }: { children: Snippet; class?: string } = $props();
  let panel = $state<AnchoredPanel>();
  let host: HTMLDivElement;
  export function close() {
    panel?.close();
  }
  export function focus() {
    host.querySelector<HTMLButtonElement>('.anchored-trigger')?.focus();
  }
</script>

<div bind:this={host} class={`more-menu-host ${className}`.trim()}>
  <AnchoredPanel bind:this={panel} label="更多" panelLabel="更多操作">
    {#snippet trigger()}
      <svg
        width="18"
        height="18"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
        aria-hidden="true"
        ><circle cx="5" cy="12" r="1" /><circle cx="12" cy="12" r="1" /><circle cx="19" cy="12" r="1" /></svg
      >
    {/snippet}
    <div class="more-menu">{@render children()}</div>
  </AnchoredPanel>
</div>

<style>
  .more-menu-host {
    display: inline-flex;
  }
  .more-menu {
    display: grid;
    gap: var(--space-1);
  }
</style>
