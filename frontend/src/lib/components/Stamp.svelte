<script lang="ts">
  let {
    variant = 'seal',
    tone = 'primary',
    top,
    value,
    bottom,
    tilted,
    ariaLabel,
    testId,
  }: {
    variant?: 'seal' | 'badge';
    tone?: 'primary' | 'mark' | 'muted' | 'warning' | 'error';
    top?: string;
    value: string;
    bottom?: string;
    tilted?: boolean;
    ariaLabel?: string;
    testId?: string;
  } = $props();

  const isTilted = $derived(tilted ?? variant === 'seal');
</script>

{#if variant === 'badge'}
  <span
    class="receipt-stamp badge"
    class:is-tilted={isTilted}
    data-tone={tone}
    aria-label={ariaLabel}
    data-testid={testId}
  >
    {#if top}<span class="badge-prefix">{top}</span>{/if}
    <span>{value}</span>
  </span>
{:else}
  <div
    class="receipt-stamp seal"
    class:is-tilted={isTilted}
    data-tone={tone}
    role={ariaLabel ? 'img' : undefined}
    aria-label={ariaLabel}
    data-testid={testId}
  >
    <span class="seal-ring" aria-hidden="true">
      {#if top}<span class="seal-sub">{top}</span>{/if}
      <strong class="seal-value">{value}</strong>
      {#if bottom}<span class="seal-sub">{bottom}</span>{/if}
    </span>
  </div>
{/if}

<style>
  .receipt-stamp {
    --stamp-color: var(--primary);
    color: var(--stamp-color);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
    user-select: none;
  }
  .receipt-stamp[data-tone='mark'] {
    --stamp-color: var(--foreground);
  }
  .receipt-stamp[data-tone='muted'] {
    --stamp-color: var(--muted-foreground);
  }
  .receipt-stamp[data-tone='warning'] {
    --stamp-color: var(--warning);
  }
  .receipt-stamp[data-tone='error'] {
    --stamp-color: var(--error);
  }

  /* Circular double-ring completion seal echoing drawReceipt(). */
  .seal {
    display: inline-grid;
    place-items: center;
    flex-shrink: 0;
    width: 7.5rem;
    height: 7.5rem;
    padding: 0.3125rem;
    border: 2px dashed var(--stamp-color);
    border-radius: 50%;
    background: color-mix(in srgb, var(--stamp-color) 6%, transparent);
  }
  .seal.is-tilted {
    transform: rotate(-8deg);
  }
  .seal-ring {
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 0.1875rem;
    width: 100%;
    height: 100%;
    padding: 0.375rem;
    border: 1px solid var(--stamp-color);
    border-radius: 50%;
    text-align: center;
  }
  .seal-sub {
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: 0;
    line-height: var(--line-height-solid);
    white-space: nowrap;
    max-width: 100%;
    overflow: hidden;
    text-overflow: ellipsis;
  }
  .seal-value {
    font-family: var(--font-body);
    font-size: var(--text-section);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-tight);
    line-height: var(--line-height-solid);
    white-space: nowrap;
  }

  /* Compact inline rectangular ink stamp for status/verified rows. */
  .badge {
    display: inline-flex;
    align-items: center;
    gap: 0.25rem;
    padding: 0.125rem 0.4375rem;
    border: 1.5px solid var(--stamp-color);
    border-radius: var(--radius-sheet);
    background: color-mix(in srgb, var(--stamp-color) 7%, transparent);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-heading);
    white-space: nowrap;
  }
  .badge[data-tone='mark'] {
    background: color-mix(in srgb, var(--receipt-mark) 26%, transparent);
    border-color: var(--foreground);
  }
  .badge.is-tilted {
    transform: rotate(-2deg);
  }
  .badge-prefix {
    opacity: 0.78;
  }

  @media (max-width: 639px) {
    .seal {
      width: 6.5rem;
      height: 6.5rem;
    }
    .seal-value {
      font-size: var(--text-card);
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .seal.is-tilted,
    .badge.is-tilted {
      transform: none;
    }
  }
  @media (forced-colors: active) {
    .seal,
    .seal-ring,
    .badge {
      border-color: CanvasText;
      color: CanvasText;
      background: Canvas;
    }
  }
</style>
