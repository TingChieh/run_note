<script lang="ts">
  import type { Snippet } from 'svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';

  // The strength pages share the private-page shell of 跑步记录 and 身心健康: desk -> receipt sheet whose
  // ticket cap is the PageHeader -> page body -> one-line archive colophon.
  // `narrow`: one workout (its entry form and its record) is a short column, so it prints on a narrow slip
  // centred on the desk instead of stretching across the page.
  let {
    header,
    meta,
    narrow = false,
    testId,
    children,
  }: { header: Snippet; meta?: string; narrow?: boolean; testId?: string; children: Snippet } = $props();
</script>

{#snippet colophon()}
  <div class="receipt-colophon" data-testid="strength-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <div class="colophon-meta">
      <span>力量训练档案</span>
      <span>{meta ?? '仅本人可见'}</span>
    </div>
  </div>
{/snippet}

<!-- receipt-activities: a sub-page of 跑步记录, so it takes that page's yellow ticket cap and desk. -->
<div class="editorial-page strength-sheet receipt-activities" class:narrow>
  <ReceiptSurface variant="sheet" serrated punched {testId} {header} footer={colophon}>
    {@render children()}
  </ReceiptSurface>
</div>

<style>
  .strength-sheet {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    min-width: 0;
  }
  .strength-sheet.narrow {
    width: 100%;
    max-width: 46rem;
    margin-inline: auto;
  }
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .receipt-colophon :global(.colophon-rule) {
    margin-block: 0;
  }
  .colophon-meta {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-1) var(--space-4);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    font-variant-numeric: tabular-nums;
  }
</style>
