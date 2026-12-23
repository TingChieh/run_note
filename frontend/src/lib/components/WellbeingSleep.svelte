<script lang="ts">
  import WellbeingBar from './WellbeingBar.svelte';
  import WellbeingReading from './WellbeingReading.svelte';
  import WellbeingSleepRing from './WellbeingSleepRing.svelte';
  import WellbeingTile from './WellbeingTile.svelte';
  import { compactWidgets } from './wellbeing-compact.ts';
  import { MAX_SLEEP_HOURS, parseDuration } from './wellbeing-dial-math.ts';
  import { hoursText } from '#lib/api/wellbeing.ts';
  // Sleep duration as a widget: a double ring (hours outside, minutes inside), or on phones one bar for each.
  // Stored as decimal hours with two decimals, which keeps whole minutes exact.
  let { value = $bindable(null), disabled = false }: { value?: number | null; disabled?: boolean } = $props();
  const compact = $derived(compactWidgets.current);
  const total = $derived(value === null ? null : Math.round(value * 60));
  const hours = $derived(total === null ? null : Math.floor(total / 60));
  const minutes = $derived(total === null ? null : total % 60);
  const hourMax = $derived(Math.max(MAX_SLEEP_HOURS, hours ?? 0));
  const clock = $derived(value === null ? null : `${hours}:${String(minutes).padStart(2, '0')}`);
  const compose = (h: number, m: number) => Math.round((h + m / 60) * 100) / 100;
  const setHours = (next: number) => (value = compose(next, minutes ?? 0));
  const setMinutes = (next: number) => (value = compose(hours ?? 0, next));
  function type(typed: string) {
    const parsed = parseDuration(typed);
    if (parsed === null) return false;
    value = parsed;
    return true;
  }
</script>

{#snippet reading()}
  <WellbeingReading
    text={clock}
    start={clock ?? ''}
    label="直接输入睡眠时长"
    inputLabel="输入睡眠时长，如 7:25 或 7.5"
    inputmode="text"
    placeholder="7:25"
    {disabled}
    apply={type}
  />
{/snippet}

<WellbeingTile
  metric="sleep"
  title="睡眠时长"
  subtitle={compact ? '' : '外圈是小时，内圈是分钟'}
  {compact}
  clearLabel="清除睡眠时长"
  {disabled}
  testid="wellbeing-sleep"
  reading={compact ? reading : undefined}
  onclear={value === null ? null : () => (value = null)}
>
  {#if compact}
    <div class="bars">
      <span aria-hidden="true">时</span>
      <WellbeingBar
        label="睡眠小时"
        value={hours}
        min={0}
        max={hourMax}
        middle={7}
        valueText={`${hours} 小时`}
        {disabled}
        onvalue={setHours}
      />
      <span aria-hidden="true">分</span>
      <WellbeingBar
        label="睡眠分钟"
        value={minutes}
        min={0}
        max={59}
        middle={30}
        valueText={`${minutes} 分钟`}
        {disabled}
        onvalue={setMinutes}
      />
    </div>
  {:else}
    <WellbeingSleepRing
      {hours}
      {minutes}
      {hourMax}
      {disabled}
      sethours={setHours}
      setminutes={setMinutes}
      apply={type}
    />
  {/if}
  <span class="sr-only" role="status"
    >{#if value !== null}<span data-testid="scale-value">{hoursText(value)}</span>{/if}</span
  >
</WellbeingTile>

<style>
  .bars {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    align-items: center;
    gap: var(--space-1) var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
</style>
