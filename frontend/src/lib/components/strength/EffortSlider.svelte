<script lang="ts">
  import { tick } from 'svelte';

  /** 1–10 perceived effort as a string; '' until the user picks one, which saves nothing. */
  let { value = $bindable() }: { value: string } = $props();

  const uid = $props.id();
  // Words for the 1–10 scale (after Borg CR10), shown beside the number so 7 reads as an effort, not a score.
  const words = ['很轻松', '轻松', '适中', '有点吃力', '吃力', '吃力', '很吃力', '很吃力', '接近力竭', '力竭'];
  let input = $state<HTMLInputElement>();
  const current = $derived(value ? Number(value) : 0);
  const reading = $derived(current ? `${current} / 10 · ${words[current - 1]}` : '未填写');

  async function settle(next: string) {
    value = next;
    await tick();
    // The glass knob follows `change`; a value set from code would otherwise leave it behind.
    input?.dispatchEvent(new Event('change', { bubbles: true }));
  }
  async function clear() {
    await settle('');
    input?.focus();
  }
  const nudge = (by: number) => void settle(String(Math.min(10, Math.max(1, (current || 5) + (current ? by : 0)))));
</script>

<div class="effort">
  <div class="effort-head">
    <span id={uid + '-label'} class="effort-label">主观强度</span>
    <span class="effort-reading">
      <output class="effort-value" class:set={!!current} for={uid + '-input'}>{reading}</output>
      {#if current}<button type="button" class="link-button" onclick={() => void clear()}>清除</button>{/if}
    </span>
  </div>
  <div class="effort-row">
    <button type="button" class="step" aria-label="降低主观强度" disabled={current === 1} onclick={() => nudge(-1)}
      >−</button
    >
    <!-- The loupe slider (liquid-glass-loupe-slider.ts) animates the track; the bubble follows its press spring. -->
    <span class="rn-slider rn-slider-loupe" class:unset={!current}>
      {#if current}<span class="readout" aria-hidden="true">{current} · {words[current - 1]}</span>{/if}
      <input
        bind:this={input}
        id={uid + '-input'}
        type="range"
        min="1"
        max="10"
        step="1"
        value={value || '5'}
        aria-labelledby={uid + '-label'}
        aria-valuetext={reading}
        oninput={(event) => (value = event.currentTarget.value)}
        onclick={(event) => (value = event.currentTarget.value)}
      />
    </span>
    <button type="button" class="step" aria-label="提高主观强度" disabled={current === 10} onclick={() => nudge(1)}
      >+</button
    >
  </div>
</div>

<style>
  .effort {
    display: grid;
    gap: var(--space-2);
  }
  .effort-head {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-3);
  }
  .effort-label {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .effort-reading {
    display: flex;
    align-items: baseline;
    gap: var(--space-3);
  }
  /* While held, the bubble over the knob carries the reading. */
  .effort-reading {
    transition: opacity var(--transition-control);
  }
  .effort:has(:global(.rn-slider-pressing):not(.unset)) .effort-reading {
    opacity: 0;
  }
  .effort-value {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .effort-value.set {
    color: var(--foreground);
    font-weight: var(--weight-semibold);
    font-variant-numeric: tabular-nums;
  }
  .link-button {
    color: var(--primary);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .link-button:focus-visible,
  .step:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }

  /* As on the Android treadmill controls: − and + either side of a thick track. */
  .effort-row {
    display: grid;
    grid-template-columns: 2.75rem minmax(0, 1fr) 2.75rem;
    align-items: center;
    gap: var(--space-2);
  }
  .step {
    display: grid;
    place-items: center;
    width: 2.75rem;
    height: 2.75rem;
    border: 1px solid var(--control-border);
    border-radius: var(--radius-control);
    background: color-mix(in srgb, var(--foreground) 4%, var(--surface));
    color: var(--foreground);
    font-size: var(--text-body);
    cursor: pointer;
    transition:
      transform var(--transition-control),
      border-color var(--transition-control);
  }
  .step:not(:disabled):active {
    transform: scale(0.94);
  }
  .step:disabled {
    cursor: default;
    opacity: 0.4;
  }
  @media (hover: hover) {
    .step:not(:disabled):hover {
      border-color: var(--control-hover-border);
    }
  }

  /* Nothing chosen yet: only the well and its step dots; fade the native fallback too. */
  .unset:not(:global(.rn-slider-ready)) {
    opacity: 0.45;
  }
  .unset :global(.rn-loupe-fill),
  .unset :global(.rn-loupe-grip) {
    opacity: 0;
  }
  .readout {
    position: absolute;
    bottom: calc(100% + var(--space-2));
    left: clamp(3rem, var(--loupe-x, 50%), calc(100% - 3rem));
    z-index: 5;
    padding: var(--space-1) var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-pill);
    background: color-mix(in srgb, var(--surface) 86%, transparent);
    box-shadow: var(--shadow-popover);
    backdrop-filter: blur(12px) saturate(1.4);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
    opacity: var(--loupe-press, 0);
    pointer-events: none;
    transform: translateX(-50%) translateY(calc((1 - var(--loupe-press, 0)) * 4px))
      scale(calc(0.9 + 0.1 * var(--loupe-press, 0)));
  }
</style>
