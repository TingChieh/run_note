<script lang="ts">
  import { scrub, scrubbed, type ScrubRange } from './scrub.ts';

  let {
    id,
    value = $bindable(),
    label,
    range,
    base,
    invalid = false,
    muted = false,
    inputmode = 'numeric',
  }: {
    id: string;
    value: string;
    label: string;
    range: ScrubRange;
    /** The value an empty field scrubs from, such as the set above. */
    base: () => string;
    invalid?: boolean;
    /** A warm-up or a planned set not yet done prints lighter. */
    muted?: boolean;
    inputmode?: 'numeric' | 'decimal';
  } = $props();

  let active = $state(false);
  let direction = $state(1);
  // Normalise empty/unparseable values through `scrubbed(..., 0)` so the front card and stack always agree.
  const current = $derived(scrubbed(value, base(), 0, range));
  // While dragging, the neighbouring steps stand behind the value like a stack of cards.
  const stack = $derived(
    active
      ? [2, 1, -1, -2]
          .map((offset) => ({ offset, text: scrubbed(value, base(), offset, range) }))
          .filter(
            (card, index, all) => card.text !== current && all.findIndex((other) => other.text === card.text) === index,
          )
      : [],
  );

  const still = () => matchMedia('(prefers-reduced-motion: reduce)').matches;
  /** Where a card rests: ±1 peeks out at 82% of a row, ±2 at 148% and smaller (kept in step with the CSS). */
  const rest = (offset: number) =>
    Math.abs(offset) === 2 ? { y: -Math.sign(offset) * 148, scale: 0.72 } : { y: -Math.sign(offset) * 82, scale: 0.86 };
  /** The stack fans out from behind the value when a drag starts, and folds back into it on release. */
  function fan(_node: Element, { offset }: { offset: number }) {
    const { y, scale } = rest(offset);
    return {
      duration: still() ? 0 : 220,
      delay: still() ? 0 : (Math.abs(offset) - 1) * 40,
      easing: (t: number) => 1 - Math.pow(1 - t, 3),
      css: (t: number) => `transform: translateY(${y * t}%) scale(${1 - (1 - scale) * t}); opacity: ${t}`,
    };
  }
  /** The front card lifts off the well with a little overshoot. */
  function lift(_node: Element) {
    return {
      duration: still() ? 0 : 200,
      css: (t: number) => {
        const eased = 1 + 2.2 * Math.pow(t - 1, 3) + 1.2 * Math.pow(t - 1, 2);
        return `transform: scale(${1 + 0.06 * eased}); box-shadow: 0 ${12 * t}px ${40 * t}px var(--shadow-popover-color)`;
      },
    };
  }
  function roll(_node: Element, { from }: { from: number }) {
    return {
      duration: still() ? 0 : 140,
      css: (t: number) => `transform: translateY(${(1 - t) * from * 70}%); opacity: ${t}`,
    };
  }
</script>

<span class="field" class:active>
  <input
    {id}
    class="text-field set-input"
    class:muted
    bind:value
    enterkeyhint="done"
    onkeydown={(event) => {
      // Finish this cell without implicitly submitting the whole workout.
      if (event.key !== 'Enter' || event.isComposing || event.keyCode === 229) return;
      event.preventDefault();
      event.currentTarget.blur();
    }}
    use:scrub={{
      ...range,
      base,
      set: (next, delta) => {
        direction = delta >= 0 ? 1 : -1;
        value = next;
      },
      onscrub: (on) => (active = on),
    }}
    {inputmode}
    aria-label={label}
    aria-invalid={invalid}
  />
  {#if active}
    {#each stack as card (card.offset)}<span
        class="card behind"
        class:far={Math.abs(card.offset) === 2}
        style:--direction={-Math.sign(card.offset)}
        transition:fan={{ offset: card.offset }}
        aria-hidden="true"
        >{#key card.text}<span class="digits" in:roll={{ from: direction }}>{card.text}</span>{/key}</span
      >{/each}
    <span class="card front" transition:lift aria-hidden="true"
      >{#key current}<span class="digits" in:roll={{ from: direction }}>{current}</span>{/key}</span
    >
  {/if}
</span>

<style>
  .field {
    position: relative;
    display: block;
    min-width: 0;
  }
  .set-input {
    width: 100%;
    /* Allow normal vertical scrolling; touch scrubbing activates only after a brief hold (scrub.ts). */
    touch-action: pan-y;
    border-color: transparent;
    background: var(--receipt-well);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
    text-align: center;
  }
  .set-input.muted {
    color: var(--muted-foreground);
  }
  @media (hover: hover) {
    .set-input:not(:focus) {
      cursor: ns-resize;
    }
  }
  .active .set-input {
    color: transparent;
  }
  .card {
    position: absolute;
    inset: 0;
    display: grid;
    place-items: center;
    overflow: hidden;
    border: 1px solid var(--border);
    border-radius: var(--radius-control);
    background: var(--surface);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
    pointer-events: none;
  }
  .front {
    z-index: 3;
    border-color: var(--primary);
    box-shadow: var(--shadow-popover);
    color: var(--foreground);
    font-weight: var(--weight-semibold);
    transform: scale(1.06);
  }
  /*
   * ±1 peeks out above and below the value, ±2 further back and smaller: opaque cards, so the rows underneath
   * never show through, with depth carried by size, shadow and lighter figures.
   */
  .behind {
    z-index: 2;
    background: color-mix(in srgb, var(--foreground) 3%, var(--surface));
    color: var(--muted-foreground);
    box-shadow: var(--shadow-sheet);
    font-size: var(--text-small);
    transform: translateY(calc(var(--direction) * 82%)) scale(0.86);
    transition: transform var(--transition-control);
  }
  .behind.far {
    z-index: 1;
    background: color-mix(in srgb, var(--foreground) 6%, var(--surface));
    color: color-mix(in srgb, var(--muted-foreground) 60%, transparent);
    transform: translateY(calc(var(--direction) * 148%)) scale(0.72);
  }
  .digits {
    display: block;
  }
</style>
