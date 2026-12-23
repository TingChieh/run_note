<script lang="ts">
  import WellbeingValue from './WellbeingValue.svelte';
  import type { ToneKey } from './wellbeing-tones.ts';
  // One 0–10 measure as a widget: icon, name and direction, a round dial (a bar on phones) in the measure's colour, and what the two ends mean.
  // Until it is turned the answer is "未填写" (saved as empty, never 0).
  let { metric, label, hint, low, high, value = $bindable(null), disabled = false }: { metric: ToneKey; label: string; hint: string; low: string; high: string; value?: number | null; disabled?: boolean } = $props();
</script>
<WellbeingValue {metric} title={label} subtitle={hint} {low} {high} max={10} middle={5} unit="/10" clearLabel={`清除${label}`} bind:value {disabled} />
