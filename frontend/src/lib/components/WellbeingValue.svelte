<script lang="ts">
  import WellbeingBar from './WellbeingBar.svelte';
  import WellbeingDial from './WellbeingDial.svelte';
  import WellbeingReading from './WellbeingReading.svelte';
  import WellbeingTile from './WellbeingTile.svelte';
  import { compactWidgets } from './wellbeing-compact.ts';
  import type { ToneKey } from './wellbeing-tones.ts';
  // One whole-number answer from 0 to `max` as a widget: a round dial, or on phones a bar with the value on the title row.
  let {
    metric,
    title,
    label = title,
    subtitle,
    low,
    high,
    max,
    middle,
    unit,
    clearLabel,
    testid,
    value = $bindable(null),
    disabled = false,
  }: {
    metric: ToneKey;
    title: string;
    label?: string;
    subtitle: string;
    low: string;
    high: string;
    max: number;
    middle: number;
    unit: string;
    clearLabel: string;
    testid?: string;
    value?: number | null;
    disabled?: boolean;
  } = $props();
  const compact = $derived(compactWidgets.current);
  function type(typed: string) {
    const next = Number(typed);
    if (!Number.isFinite(next)) return false;
    value = Math.min(max, Math.max(0, Math.round(next)));
    return true;
  }
</script>

{#snippet reading()}
  <WellbeingReading
    text={value === null ? null : String(value)}
    {unit}
    start={value === null ? '' : String(value)}
    label={`直接输入${label}`}
    inputLabel={`输入${label}（0 到 ${max}）`}
    {disabled}
    apply={type}
  />
{/snippet}

<WellbeingTile
  {metric}
  {title}
  {subtitle}
  {compact}
  {clearLabel}
  {disabled}
  {testid}
  reading={compact ? reading : undefined}
  onclear={value === null ? null : () => (value = null)}
>
  {#if compact}
    <WellbeingBar
      {label}
      {value}
      min={0}
      {max}
      {middle}
      valueText={`${value}${unit}`}
      {disabled}
      onvalue={(next) => (value = next)}
    />
  {:else}
    <WellbeingDial
      {label}
      {value}
      min={0}
      {max}
      {middle}
      unit={value === null ? '' : unit}
      {disabled}
      onvalue={(next) => (value = next)}
    />
  {/if}
  <p class="ends"><span>{low}</span><span>{high}</span></p>
  <span class="sr-only" data-testid="scale-value">{value ?? ''}</span>
</WellbeingTile>

<style>
  .ends {
    display: flex;
    justify-content: space-between;
    gap: var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-heading);
  }
</style>
