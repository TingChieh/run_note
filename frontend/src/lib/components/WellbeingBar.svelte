<script lang="ts">
  // One value as a horizontal bar: the phone form of WellbeingDial. The thick loupe slider (liquid-glass-loupe-slider.ts) draws it over a native
  // range, so keyboard and screen readers work as usual. `value === null` is "not answered": the track is empty and the first arrow key starts at `middle`.
  let {
    label,
    value,
    min,
    max,
    middle,
    valueText,
    disabled = false,
    onvalue,
  }: {
    label: string;
    value: number | null;
    min: number;
    max: number;
    middle: number;
    valueText: string;
    disabled?: boolean;
    onvalue: (next: number) => void;
  } = $props();
  let input = $state<HTMLInputElement>();
  // The drawn grip follows `change`; a value typed, cleared or loaded from outside would otherwise leave it behind.
  $effect(() => {
    void value;
    input?.dispatchEvent(new Event('change'));
  });
  function key(event: KeyboardEvent) {
    if (value !== null || !['ArrowLeft', 'ArrowRight', 'ArrowUp', 'ArrowDown'].includes(event.key)) return;
    event.preventDefault();
    onvalue(middle);
  }
  const pick = (event: Event & { currentTarget: HTMLInputElement }) => {
    const next = Number(event.currentTarget.value);
    if (next !== value) onvalue(next);
  };
</script>

<span class="rn-slider rn-slider-loupe" class:unset={value === null}>
  <!-- `click` covers a tap that lands on the value the empty bar already holds: that fires no `input`. -->
  <input
    bind:this={input}
    type="range"
    {min}
    {max}
    step="1"
    {disabled}
    value={value ?? middle}
    aria-label={label}
    aria-valuetext={value === null ? '未填写' : valueText}
    oninput={pick}
    onclick={pick}
    onkeydown={key}
  />
</span>

<style>
  .rn-slider-loupe {
    --loupe-tone: var(--tone);
  }
  .unset:not(:global(.rn-slider-ready)) {
    opacity: 0.45;
  }
  .unset :global(.rn-loupe-fill),
  .unset :global(.rn-loupe-grip) {
    opacity: 0;
  }
</style>
