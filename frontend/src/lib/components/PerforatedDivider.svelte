<script lang="ts">
  let {
    variant = 'notched',
    ground,
    label,
    class: className = '',
  }: {
    variant?: 'notched' | 'plain';
    ground?: string;
    label?: string;
    class?: string;
  } = $props();
</script>

<div
  class={`perforated-divider ${className}`.trim()}
  class:is-notched={variant === 'notched'}
  style:--perforation-ground={ground}
  role="separator"
  aria-orientation="horizontal"
  aria-hidden={label ? undefined : true}
>
  <span class="perforated-line" aria-hidden="true"></span>
  {#if label}<span class="perforated-label">{label}</span>{/if}
</div>

<style>
  .perforated-divider {
    position: relative;
    display: flex;
    align-items: center;
    justify-content: center;
    min-height: 0.25rem;
    margin-block: var(--space-8);
    min-width: 0;
  }
  .perforated-line {
    position: absolute;
    inset: 50% 0 auto;
    height: 0;
    border-top: 2px dashed var(--perforation-line);
    transform: translateY(-50%);
  }
  /* Between sections the sheet tears; inside one, `plain` is the ordinary hairline. */
  .perforated-divider:not(.is-notched) .perforated-line {
    border-top: 1px solid var(--border);
  }
  .perforated-label {
    position: relative;
    z-index: 1;
    padding-inline: var(--space-3);
    background: var(--paper);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  .perforated-divider.is-notched::before,
  .perforated-divider.is-notched::after {
    content: '';
    position: absolute;
    top: 50%;
    width: var(--perforation-notch);
    height: var(--perforation-notch);
    border: 1px solid var(--receipt-edge);
    border-radius: 50%;
    background: var(--perforation-ground, var(--desk));
    transform: translateY(-50%);
    pointer-events: none;
  }
  .perforated-divider.is-notched::before {
    left: calc(-1 * var(--receipt-sheet-pad, 1.5rem) - var(--perforation-notch) / 2 - 1px);
  }
  .perforated-divider.is-notched::after {
    right: calc(-1 * var(--receipt-sheet-pad, 1.5rem) - var(--perforation-notch) / 2 - 1px);
  }
  @media (max-width: 767px) {
    .perforated-divider {
      margin-block: var(--space-6);
    }
  }
  @media (forced-colors: active) {
    .perforated-line {
      border-top-color: CanvasText;
    }
    .perforated-divider.is-notched::before,
    .perforated-divider.is-notched::after {
      border-color: CanvasText;
      background: Canvas;
    }
  }
</style>
