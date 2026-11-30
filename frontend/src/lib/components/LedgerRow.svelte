<script lang="ts">
  let {
    label,
    value,
    unit = '',
    sublabel = '',
    emphasis = false,
    missing = false,
    missingLabel = '（缺失或无法可靠计算）',
    testId,
    rowTestId,
    wrap = false,
    as = 'div',
  }: {
    label: string;
    value: string;
    unit?: string;
    sublabel?: string;
    emphasis?: boolean;
    missing?: boolean;
    missingLabel?: string;
    testId?: string;
    rowTestId?: string;
    wrap?: boolean;
    as?: 'div' | 'li' | 'dl';
  } = $props();

  const isMissing = $derived(missing || value === '—');
</script>

{#snippet inner()}
  {#if as === 'dl'}
    <dt class="ledger-label">
      <span>{label}</span>
      {#if sublabel}<span class="ledger-sub">{sublabel}</span>{/if}
    </dt>
    <dd class="ledger-value" class:is-emphasis={emphasis} class:is-wrap={wrap} data-testid={testId}>
      {value}{#if unit}{' '}<span class="figure-unit">{unit}</span>{/if}{#if isMissing}<span class="sr-only"
          >{missingLabel}</span
        >{/if}
    </dd>
  {:else}
    <span class="ledger-label">
      <span>{label}</span>
      {#if sublabel}<span class="ledger-sub">{sublabel}</span>{/if}
    </span>
    <span class="ledger-dots" aria-hidden="true"></span>
    <span class="ledger-value" class:is-emphasis={emphasis} class:is-wrap={wrap} data-testid={testId}>
      {value}{#if unit}{' '}<span class="figure-unit">{unit}</span>{/if}{#if isMissing}<span class="sr-only"
          >{missingLabel}</span
        >{/if}
    </span>
  {/if}
{/snippet}

{#if as === 'li'}
  <li class="ledger-row" data-testid={rowTestId}>
    {@render inner()}
  </li>
{:else}
  <div class="ledger-row" class:is-dl-row={as === 'dl'} data-testid={rowTestId}>
    {@render inner()}
  </div>
{/if}

<style>
  .ledger-row {
    display: grid;
    grid-template-columns: auto minmax(1rem, 1fr) auto;
    align-items: baseline;
    gap: var(--space-2);
    min-width: 0;
    padding-block: 0.375rem;
  }
  .ledger-row:has(.is-wrap) {
    grid-template-columns: max-content minmax(0.75rem, 1fr) minmax(0, auto);
  }
  .ledger-label {
    grid-column: 1;
    display: inline-flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 0.375rem;
    min-width: 0;
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-heading);
  }
  .ledger-sub {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
  }
  .ledger-dots,
  .ledger-row.is-dl-row::after {
    grid-column: 2;
    min-width: 0.75rem;
    border-bottom: 2px dotted var(--leader-line);
    transform: translateY(-0.22rem);
  }
  .ledger-row.is-dl-row::after {
    content: '';
  }
  .ledger-value {
    grid-column: 3;
    min-width: 0;
    margin: 0;
    color: var(--foreground);
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    font-variant-numeric: tabular-nums;
    text-align: right;
    white-space: nowrap;
  }
  .ledger-value.is-wrap {
    white-space: normal;
    overflow-wrap: anywhere;
  }
  .ledger-value.is-emphasis {
    font-size: var(--text-section);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-tight);
  }
  .ledger-value .figure-unit {
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
  }
  @media (max-width: 380px) {
    .ledger-row {
      grid-template-columns: max-content minmax(0.5rem, 1fr) minmax(0, auto);
    }
    .ledger-value {
      white-space: normal;
      overflow-wrap: anywhere;
    }
  }
</style>
