<script lang="ts">
  import { onMount } from 'svelte';
  import { watchSystemTheme } from './system-theme';
  import ReceiptSurface from './ReceiptSurface.svelte';
  import { formatDuration, type Metric } from '#lib/api/activities.ts';
  import type { RouteRun } from '#lib/api/route-groups.ts';

  let { runs }: { runs: RouteRun[] } = $props();

  const ordered = $derived([...runs].sort((a, b) => a.activity_date.localeCompare(b.activity_date)));
  const validSeconds = $derived(
    ordered
      .map((run) => (run.duration_seconds === null ? null : Number(run.duration_seconds)))
      .filter((value): value is number => value !== null && Number.isFinite(value)),
  );
  const hasChartData = $derived(validSeconds.length > 0);
  const bestSeconds = $derived(validSeconds.length ? Math.min(...validSeconds) : null);
  const avgSeconds = $derived(
    validSeconds.length >= 2
      ? Math.round(validSeconds.reduce((sum, value) => sum + value, 0) / validSeconds.length)
      : null,
  );
  const minutes = (value: Metric) => (value === null ? null : Number(value) / 60);

  let container = $state<HTMLDivElement | null>(null);
  let message = $state('');
  let chart: import('echarts/core').ECharts | undefined;
  let runtime: typeof import('./trend-chart-runtime') | undefined;
  let disposed = false;

  function draw() {
    if (!chart || !container || !hasChartData) return;
    const style = getComputedStyle(container);
    const color = (name: string) => style.getPropertyValue(name).trim();
    const foreground = color('--foreground') || '#202d23';
    const muted = color('--muted-foreground') || '#5c695e';
    const border = color('--border') || '#e0e6da';
    const gridLine = color('--perforation-line') || border;
    const primary = color('--primary') || '#17745c';
    const mark = color('--receipt-mark') || '#e0ab00';
    const surface = color('--surface') || '#ffffff';
    const isDark = document.documentElement.dataset.theme === 'dark';
    const mono = 'ui-monospace, SFMono-Regular, Menlo, Consolas, monospace';

    let markedBest = false;
    const seriesData = ordered.map((run) => {
      const sec = run.duration_seconds === null ? null : Number(run.duration_seconds);
      const val = minutes(run.duration_seconds);
      const isBest =
        !markedBest && validSeconds.length >= 2 && bestSeconds !== null && sec !== null && sec === bestSeconds;
      if (isBest) {
        markedBest = true;
        return {
          value: val,
          symbolSize: 8,
          itemStyle: {
            color: mark,
            borderColor: isDark ? mark : foreground,
            borderWidth: isDark ? 0 : 1.5,
          },
        };
      }
      return {
        value: val,
        symbolSize: 5,
        itemStyle: { color: primary },
      };
    });

    chart.setOption(
      {
        animation: !window.matchMedia('(prefers-reduced-motion: reduce)').matches,
        textStyle: { color: foreground },
        tooltip: {
          trigger: 'axis',
          renderMode: 'richText',
          backgroundColor: surface,
          borderColor: border,
          textStyle: { color: foreground, fontFamily: mono, fontSize: 12 },
          valueFormatter: (value: number | null) => (value === null ? '—' : formatDuration(value * 60)),
        },
        grid: { left: 52, right: 16, top: 28, bottom: 44 },
        xAxis: {
          type: 'category',
          data: ordered.map((run) => run.activity_date),
          axisLine: { lineStyle: { color: border } },
          axisTick: { show: false },
          axisLabel: {
            color: muted,
            fontFamily: mono,
            fontSize: 11,
          },
        },
        yAxis: {
          type: 'value',
          name: '用时（分钟）',
          scale: true,
          nameTextStyle: { color: muted, fontSize: 11 },
          axisLabel: {
            color: muted,
            fontFamily: mono,
            fontSize: 11,
          },
          splitLine: { lineStyle: { color: gridLine, type: 'dashed', opacity: 0.6 } },
        },
        series: [
          {
            name: '用时',
            type: 'line',
            connectNulls: false,
            data: seriesData,
            itemStyle: { color: primary },
            lineStyle: { color: primary, width: 2 },
            ...(avgSeconds !== null
              ? {
                  markLine: {
                    silent: true,
                    symbol: 'none',
                    lineStyle: { color: muted, type: 'dashed', width: 1 },
                    label: {
                      show: true,
                      position: 'insideEndTop',
                      color: muted,
                      fontFamily: mono,
                      fontSize: 11,
                      formatter: `均 ${formatDuration(avgSeconds)}`,
                    },
                    data: [{ yAxis: avgSeconds / 60 }],
                  },
                }
              : {}),
          },
        ],
      },
      { notMerge: true },
    );
  }

  async function ensureChart(node: HTMLDivElement) {
    if (chart && chart.getDom() === node) {
      draw();
      return;
    }
    chart?.dispose();
    chart = undefined;
    try {
      runtime ??= await import('./trend-chart-runtime');
      if (disposed || container !== node) return;
      chart = runtime.init(node);
      message = '';
      draw();
    } catch {
      if (!disposed) message = '图表暂时无法显示，下方数据表仍可查看。';
    }
  }

  $effect(() => {
    const node = container;
    void ordered;
    if (node && hasChartData) {
      void ensureChart(node);
      const observer = new ResizeObserver(() => chart?.resize());
      observer.observe(node);
      return () => observer.disconnect();
    }
    chart?.dispose();
    chart = undefined;
  });

  onMount(() => {
    const stopTheme = watchSystemTheme(() => draw());
    return () => {
      disposed = true;
      stopTheme();
      chart?.dispose();
      chart = undefined;
    };
  });
</script>

{#if message}<p class="status-strip" role="status">{message}</p>{/if}
<ReceiptSurface variant="well" class="trend-well">
  {#if hasChartData}
    <div
      bind:this={container}
      class="trend-canvas"
      role="img"
      aria-label={`历次用时趋势，共 ${ordered.length} 次记录，下方提供完整数据表`}
      data-testid="route-trend-chart"
    ></div>
  {:else}
    <p class="trend-empty">历次记录缺少有效用时，暂无法绘制趋势曲线。</p>
  {/if}
</ReceiptSurface>
<details class="trend-details">
  <summary>查看趋势数据</summary>
  <div class="table-scroll" role="region" aria-label="历次用时趋势数据表">
    <table>
      <caption class="sr-only">常跑路线历次用时趋势数据</caption>
      <thead>
        <tr>
          <th scope="col">日期</th>
          <th scope="col" class="num">用时</th>
        </tr>
      </thead>
      <tbody>
        {#each ordered as run (run.activity_id)}
          <tr>
            <td class="mono">{run.activity_date}</td>
            <td class="num">
              {run.duration_seconds === null
                ? '—'
                : formatDuration(run.duration_seconds)}{#if run.duration_seconds === null}<span class="sr-only"
                  >未记录用时</span
                >{/if}
            </td>
          </tr>
        {/each}
      </tbody>
    </table>
  </div>
</details>

<style>
  :global(.trend-well) {
    margin-top: var(--space-4);
    padding: var(--space-3);
  }
  .trend-canvas {
    width: 100%;
    height: 17.5rem;
  }
  .trend-empty {
    margin: 0;
    padding: var(--space-4) var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .trend-details {
    margin-top: var(--space-3);
    font-size: var(--text-small);
  }
  .trend-details > summary {
    display: list-item;
    box-sizing: border-box;
    min-height: 2.75rem;
    padding-block: var(--space-3);
    color: var(--primary);
    font-weight: var(--weight-semibold);
    cursor: pointer;
  }
  .table-scroll {
    max-height: 20rem;
    margin-top: var(--space-2);
    overflow: auto;
  }
  table {
    width: 100%;
    border-collapse: collapse;
    text-align: left;
    font-variant-numeric: tabular-nums;
  }
  th,
  td {
    padding: var(--space-2) var(--space-3) var(--space-2) 0;
    border-top: 1px solid var(--border);
  }
  thead th {
    border-top: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    font-weight: var(--weight-medium);
  }
  .mono {
    font-family: var(--font-mono);
    color: var(--muted-foreground);
  }
  .num {
    text-align: right;
    white-space: nowrap;
  }
  thead th.num,
  tbody td.num {
    padding-right: 0;
  }
</style>
