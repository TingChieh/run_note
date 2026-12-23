<script lang="ts">
  import type { Snippet } from 'svelte';
  import BackLink from './BackLink.svelte';
  // back: the parent page, above the title. meta: one mono line under the title (period · as-of date · counts); description stays optional and is omitted by default.
  let {
    title,
    back,
    meta,
    metaLive = false,
    description,
    actions,
    footer,
  }: {
    title: string;
    back?: { href: string; label: string };
    meta?: string;
    metaLive?: boolean;
    description?: string;
    actions?: Snippet;
    footer?: Snippet;
  } = $props();
</script>

<div class="page-header">
  <div class="min-w-0">
    {#if back}<BackLink {...back} />{/if}
    <h1>{title}</h1>
    {#if metaLive}
      <p class="page-meta" data-testid="page-meta" aria-live="polite" aria-atomic="true">{meta ?? ''}</p>
    {:else if meta}
      <p class="page-meta" data-testid="page-meta">{meta}</p>
    {/if}
    {#if description}<p class="page-description">{description}</p>{/if}
  </div>
  {#if actions}<div class="page-actions">{@render actions()}</div>{/if}
  {#if footer}<div class="page-header-footer">{@render footer()}</div>{/if}
</div>

<style>
  /* Keep the live region mounted for screen readers without occupying vertical space while empty. */
  .page-meta:empty {
    margin-top: 0;
  }
</style>
