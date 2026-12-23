<script lang="ts">
  // The one way back to the parent page: chevron and the parent's name, above the title. Without `href` it is a button (a page that returns to where the visitor came from).
  let { label, href, onclick }: { label: string; href?: string; onclick?: (event: MouseEvent) => void } = $props();
</script>

{#snippet content()}
  <svg
    viewBox="0 0 24 24"
    width="16"
    height="16"
    fill="none"
    stroke="currentColor"
    stroke-width="2"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"><path d="m15 18-6-6 6-6" /></svg
  >{label}
{/snippet}

{#if href}
  <a class="back-link" {href} {onclick} aria-label={`返回${label}`}>{@render content()}</a>
{:else}
  <button type="button" class="back-link" {onclick}>{@render content()}</button>
{/if}

<style>
  /* Takes the colour of the header it sits in; the 44px target reaches into the padding above, so the title below keeps its place. */
  .back-link {
    display: inline-flex;
    align-items: center;
    gap: var(--space-1);
    min-height: 2.75rem;
    margin-block: -0.625rem -0.25rem;
    padding: 0 var(--space-2) 0 0;
    border: 0;
    border-radius: var(--radius-control);
    background: none;
    color: inherit;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    white-space: nowrap;
  }
  .back-link svg {
    flex: none;
    margin-inline-start: -0.25rem;
  }
  .back-link:focus-visible {
    outline: 2px solid currentColor;
    outline-offset: 2px;
  }
  @media (hover: hover) {
    .back-link:hover {
      text-decoration: underline;
      text-underline-offset: 0.2em;
    }
  }
</style>
