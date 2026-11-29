<script lang="ts">
  import type { Snippet } from 'svelte';

  let {
    chapter,
    code,
    title,
    headingId,
    headingLevel = 2,
    meta,
    actions,
    busy = false,
    ariaLabel,
    children,
    class: className = '',
    testId,
  }: {
    chapter?: string;
    code?: string;
    title: string;
    headingId?: string;
    headingLevel?: 2 | 3;
    meta?: string;
    actions?: Snippet;
    busy?: boolean;
    ariaLabel?: string;
    children: Snippet;
    class?: string;
    testId?: string;
  } = $props();

  const fallbackId = $props.id();
  const titleId = $derived(headingId ?? `${fallbackId}-title`);
  const kicker = $derived([chapter, code].filter(Boolean).join(' · '));
</script>

<section
  class={`receipt-section ${className}`.trim()}
  aria-label={ariaLabel}
  aria-labelledby={ariaLabel ? undefined : titleId}
  aria-busy={busy || undefined}
  data-testid={testId}
>
  <div class="receipt-section-head">
    <div class="receipt-section-title-group">
      {#if kicker}<p class="receipt-kicker">{kicker}</p>{/if}
      {#if headingLevel === 3}
        <h3 id={titleId}>{title}</h3>
      {:else}
        <h2 id={titleId}>{title}</h2>
      {/if}
    </div>
    {#if meta || actions}
      <div class="receipt-section-aside">
        {#if meta}<span class="receipt-section-meta">{meta}</span>{/if}
        {#if actions}{@render actions()}{/if}
      </div>
    {/if}
  </div>
  {@render children()}
</section>

<style>
  .receipt-section {
    min-width: 0;
  }
  .receipt-section-head {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    margin-bottom: var(--space-4);
  }
  .receipt-section-title-group {
    min-width: 0;
  }
  .receipt-kicker {
    margin: 0 0 var(--space-1);
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-title);
    letter-spacing: 0;
  }
  h3 {
    margin: 0;
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  .receipt-section-aside {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: flex-end;
    gap: var(--space-2) var(--space-4);
    min-width: 0;
  }
  .receipt-section-meta {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    font-variant-numeric: tabular-nums;
    line-height: var(--line-height-heading);
  }
</style>
