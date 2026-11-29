<script lang="ts">
  import type { Snippet } from 'svelte';

  let {
    variant = 'sheet',
    serrated = false,
    punched = false,
    header,
    footer,
    children,
    class: className = '',
    testId,
  }: {
    variant?: 'sheet' | 'well';
    serrated?: boolean;
    punched?: boolean;
    header?: Snippet;
    footer?: Snippet;
    children: Snippet;
    class?: string;
    testId?: string;
  } = $props();

  const uid = $props.id();
  const patternId = $derived(`${uid}-teeth`);
</script>

{#if variant === 'well'}
  <div class={`receipt-well-surface ${className}`.trim()} data-testid={testId}>
    {@render children()}
  </div>
{:else}
  <div class={`receipt-document ${className}`.trim()} class:is-serrated={serrated} data-testid={testId}>
    <div class="receipt-paper" class:has-header={!!header} class:is-punched={punched}>
      {#if punched}
        <div class="binder-holes" aria-hidden="true">
          {#each [0, 1, 2, 3, 4] as hole (hole)}
            <span class="binder-hole"></span>
          {/each}
        </div>
      {/if}
      {#if header}
        <div class="receipt-cap-slot">
          {@render header()}
        </div>
      {/if}
      <div class="receipt-body">
        {@render children()}
      </div>
      {#if footer}
        <div class="receipt-footer-slot">
          {@render footer()}
        </div>
      {/if}
    </div>
    {#if serrated}
      <svg class="serrated-edge" width="100%" height="10" aria-hidden="true" focusable="false">
        <defs>
          <pattern id={patternId} width="18" height="10" patternUnits="userSpaceOnUse">
            <path d="M0 0 L9 9 L18 0 Z" class="tooth-fill" />
            <path d="M0 0 L9 9 L18 0" class="tooth-stroke" />
          </pattern>
        </defs>
        <rect x="0" y="0" width="100%" height="10" fill={`url(#${patternId})`} />
      </svg>
    {/if}
  </div>
{/if}

<style>
  .receipt-document {
    --receipt-sheet-pad: clamp(1rem, 2.8vw, 2.5rem);
    position: relative;
    min-width: 0;
  }
  .receipt-paper {
    position: relative;
    min-width: 0;
    border: 0;
    border-radius: var(--radius-receipt-sheet);
    background: var(--paper);
    box-shadow:
      0 0 0 1px var(--receipt-edge),
      var(--shadow-sheet);
    overflow-x: clip;
  }
  .receipt-document.is-serrated .receipt-paper {
    border-radius: var(--radius-receipt-sheet) var(--radius-receipt-sheet) 0 0;
  }
  .receipt-cap-slot {
    min-width: 0;
  }
  .receipt-body {
    padding: var(--receipt-sheet-pad);
    min-width: 0;
  }
  .receipt-footer-slot {
    padding: 0 var(--receipt-sheet-pad) var(--receipt-sheet-pad);
    min-width: 0;
  }
  .serrated-edge {
    position: relative;
    z-index: 1;
    display: block;
    width: 100%;
    height: var(--receipt-tooth-h);
    margin-top: -1px;
    overflow: visible;
    pointer-events: none;
  }
  .tooth-fill {
    fill: var(--paper);
  }
  .tooth-stroke {
    fill: none;
    stroke: var(--receipt-edge);
    stroke-width: 1;
    stroke-linejoin: miter;
  }

  /* Subtle archival binder punches along the outer left edge on wide desktop layouts. */
  .binder-holes {
    display: none;
  }
  @media (min-width: 1280px) {
    .receipt-paper.is-punched {
      --receipt-sheet-pad: 2.5rem;
    }
    .binder-holes {
      position: absolute;
      top: 7.5rem;
      bottom: 4rem;
      left: 0.75rem;
      display: flex;
      flex-direction: column;
      justify-content: space-between;
      overflow-anchor: none;
      pointer-events: none;
      z-index: 1;
    }
    .binder-hole {
      width: 0.625rem;
      height: 0.625rem;
      border: 1px solid var(--receipt-edge);
      border-radius: 50%;
      background: var(--desk);
      opacity: 0.85;
    }
  }

  .receipt-well-surface {
    min-width: 0;
    padding: clamp(0.875rem, 2vw, 1.25rem);
    border: 1px solid var(--border);
    border-radius: var(--radius-well);
    background: var(--receipt-well);
  }

  @media (max-width: 639px) {
    .receipt-document {
      --receipt-sheet-pad: 1rem;
      --radius-receipt-sheet: 0.75rem;
      --perforation-notch: 1.125rem;
    }
  }
  @media (forced-colors: active) {
    .receipt-paper {
      border: 1px solid CanvasText;
      box-shadow: none;
    }
    .receipt-well-surface {
      border-color: CanvasText;
      box-shadow: none;
    }
    .tooth-fill {
      fill: Canvas;
    }
    .tooth-stroke {
      stroke: CanvasText;
    }
  }
</style>
