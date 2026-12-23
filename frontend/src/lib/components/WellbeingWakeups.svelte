<script lang="ts">
  import WellbeingValue from './WellbeingValue.svelte';
  import { WAKEUPS_MAX } from '#lib/api/wellbeing.ts';
  // How many times the person woke up during the night, on the same dial or bar as the 0–10 measures. Until it is turned the answer is "未填写" (saved as empty, never 0);
  // 0 is a real answer ("整晚没有醒").
  let { value = $bindable(null), disabled = false }: { value?: number | null; disabled?: boolean } = $props();
</script>
<WellbeingValue metric="wakeups" title="夜间醒来" label="夜间醒来次数" subtitle="睡着之后中途醒来的次数，越少越好" low="整晚没醒" high="醒来很多次" max={WAKEUPS_MAX} middle={2} unit="次" clearLabel="清除夜间醒来次数" testid="wellbeing-wakeups" bind:value {disabled} />
