<script lang="ts">
  import type { Activity } from '#lib/api/activities.ts';
  import ReceiptSection from './ReceiptSection.svelte';

  let { metrics, appearance = 'default' }: { metrics: Partial<Activity>; appearance?: 'default' | 'ledger' } = $props();
  const items = $derived([
    {label:'最高心率',value:metrics.max_heart_rate_bpm,unit:'bpm'},
    {label:'最低心率',value:metrics.min_heart_rate_bpm,unit:'bpm'},
    {label:'平均步频',value:metrics.avg_cadence_spm,unit:'步/分钟'},
    {label:'最大步频',value:metrics.max_cadence_spm,unit:'步/分钟'},
    {label:'最大摄氧量',value:metrics.vo2_max_ml_kg_min,unit:'ml/kg/min',note:'设备估计'},
    {label:'训练负荷',value:metrics.training_load,unit:'',note:'小米评分'},
    {label:'有氧训练效果',value:metrics.aerobic_training_effect,unit:'',note:'小米评分（0–5）'},
    {label:'无氧训练效果',value:metrics.anaerobic_training_effect,unit:'',note:'小米评分（0–5）'}
  ].filter(item=>item.value!==undefined&&item.value!==null));
</script>
{#if items.length}
  {#if appearance === 'ledger'}
    <ReceiptSection code="DEVICE METRICS" title="设备指标" ariaLabel="设备指标" class="device-metrics device-metrics-ledger">
      <dl class="device-ledger-grid">
        {#each items as item}
          <div class="device-ledger-item">
            <div class="leader-row"><dt>{item.label}</dt><dd>{item.value}{#if item.unit}{' '}<span class="figure-unit">{item.unit}</span>{/if}</dd></div>
            {#if item.note}<p class="device-note">{item.note}</p>{/if}
          </div>
        {/each}
      </dl>
    </ReceiptSection>
  {:else}
    <section class="device-metrics" aria-label="设备指标">
      <h3>设备指标</h3>
      <dl>{#each items as item}<div><dt>{item.label}</dt><dd>{item.value} <span>{item.unit}</span></dd>{#if item.note}<p>{item.note}</p>{/if}</div>{/each}</dl>
    </section>
  {/if}
{/if}
<style>
  .device-metrics{margin-top:var(--space-4);min-width:0;}
  h3{font-size: var(--text-card);font-weight: var(--weight-semibold);}
  dl{display:grid;grid-template-columns:repeat(auto-fit,minmax(min(100%,8rem),1fr));gap:var(--space-3);margin-top:var(--space-3);}
  dt,p,dd span{color:var(--muted-foreground);font-size: var(--text-caption);}
  dd{font-variant-numeric:tabular-nums;font-weight: var(--weight-semibold);overflow-wrap:anywhere;}
  p{margin-top:var(--space-1);}
  :global(.device-metrics-ledger){margin-top:0;min-width:0;}
  .device-ledger-grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:var(--space-2) var(--space-8);margin-top:0;}
  .device-ledger-item{min-width:0;}
  .device-ledger-item .leader-row{padding:0.375rem 0;}
  .device-ledger-item .leader-row::before{border-bottom-color:var(--leader-line);}
  .device-ledger-item dt{color:var(--muted-foreground);font-size:var(--text-small);}
  .device-ledger-item dd{margin:0;color:var(--foreground);font-size:var(--text-body);font-weight:var(--weight-semibold);font-variant-numeric:tabular-nums;text-align:right;white-space:nowrap;}
  .device-ledger-item dd .figure-unit{color:var(--primary);font-size:var(--text-caption);font-weight:var(--weight-semibold);}
  .device-note{margin:0;padding-bottom:var(--space-1);color:var(--muted-foreground);font-family:var(--font-mono);font-size:var(--text-caption);line-height:var(--line-height-heading);}
  @media (max-width:767px){.device-ledger-grid{grid-template-columns:minmax(0,1fr);}}
</style>
