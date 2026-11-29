<script lang="ts">
  import type { Trends } from '#lib/api/statistics.ts';
  import { dashboardDistance } from '#lib/api/dashboard-format.ts';
  import ReceiptSurface from './ReceiptSurface.svelte';
  import Stamp from './Stamp.svelte';
  import { TREND_LABELS, trendText, type TrendMetric } from './trend-chart';
  import { buildPunchChartModel, type PunchColumn } from './punch-chart';

  let {
    trends,
    metric,
    today,
    year,
  }: {
    trends: Trends;
    metric: TrendMetric;
    today?: string;
    year?: number;
  } = $props();

  const model = $derived(buildPunchChartModel(trends, metric, { today, year }));
  const unit = $derived(trends.period === 'week' ? '周' : '月');

  let activeIndex = $state<number | null>(null);
  const inspected = $derived<PunchColumn | null>(
    activeIndex !== null && activeIndex >= 0 && activeIndex < model.columns.length ? model.columns[activeIndex] : null,
  );

  // Reset hovered/focused bucket when the underlying series changes.
  $effect(() => {
    trends;
    metric;
    activeIndex = null;
  });

  // For 52-week grids, label every 8th week plus the first and last week to avoid label collisions.
  const weekTickSet = $derived.by(() => {
    const n = model.columns.length;
    const ticks = new Set<number>();
    if (n <= 12) {
      for (let i = 0; i < n; i++) ticks.add(i);
      return ticks;
    }
    ticks.add(0);
    for (let i = 8; i < n - 4; i += 9) ticks.add(i);
    ticks.add(n - 1);
    return ticks;
  });

  const pacePath = $derived(model.pace?.path ?? '');
</script>

<div class="punch-chart-root" data-testid="punch-chart" data-period={trends.period} data-metric={metric}>
  <ReceiptSurface variant="well" class="punch-well">
    <div class="punch-status-bar">
      <div class="punch-readout" aria-live="polite">
        {#if inspected}
          <span class="readout-label"
            >{inspected.label}{inspected.isCurrent ? ' · 进行中' : ''}{inspected.isPartial ? '（部分）' : ''}</span
          >
          <strong class="readout-value">{inspected.readoutText}</strong>
          <span class="readout-sub">{inspected.activityCount} 次 · {inspected.distanceText}</span>
        {:else}
          <strong class="readout-summary">{model.peakSummary}</strong>
          <span class="readout-sub"
            >{model.activeCount}/{model.observedCount || model.columns.length}
            {trends.period === 'week' ? '周' : '个月'}活跃</span
          >
        {/if}
      </div>
      <div class="punch-badges">
        {#if model.isActiveYear}
          <Stamp variant="badge" tone="primary" value={model.activeYearLabel} />
        {/if}
      </div>
    </div>

    {#if metric === 'pace' && model.pace}
      <div class="pace-stage" role="group" aria-label={model.ariaLabel} data-testid="punch-pace-stage">
        {#if model.pace.validCount > 0}
          <div class="pace-frame">
            <div class="pace-axis-y" aria-hidden="true">
              <span>{model.pace.minText}</span>
              {#if model.pace.avgSec !== null}<span class="axis-avg">均 {model.pace.avgText.replace(/ \/km$/, '')}</span
                >{/if}
              <span>{model.pace.maxText}</span>
            </div>
            <div class="pace-plot">
              <svg class="pace-svg" viewBox="0 0 100 100" preserveAspectRatio="none" aria-hidden="true">
                <line x1="0" y1="14" x2="100" y2="14" class="pace-guide" />
                {#if model.pace.avgYPct !== null}
                  <line x1="0" y1={model.pace.avgYPct} x2="100" y2={model.pace.avgYPct} class="pace-avg-line" />
                {/if}
                <line x1="0" y1="86" x2="100" y2="86" class="pace-guide" />
                {#if pacePath}
                  <path
                    d={pacePath}
                    class="pace-line"
                    data-testid="punch-pace-line"
                    vector-effect="non-scaling-stroke"
                  />
                {/if}
              </svg>
              <div class="pace-nodes" style:--cols={model.columns.length}>
                {#each model.pace.points as pt (pt.column.start)}
                  <button
                    type="button"
                    data-date={pt.column.start}
                    data-state={pt.column.isEmpty ? 'empty' : pt.column.isMetricMissing ? 'missing' : 'value'}
                    class="pace-col-btn"
                    class:is-peak={pt.column.isFastest}
                    class:is-current={pt.column.isCurrent}
                    class:is-active={activeIndex === pt.index}
                    aria-label={pt.column.ariaLabel}
                    onmouseenter={() => (activeIndex = pt.index)}
                    onmouseleave={() => {
                      if (activeIndex === pt.index) activeIndex = null;
                    }}
                    onfocus={() => (activeIndex = pt.index)}
                    onblur={() => {
                      if (activeIndex === pt.index) activeIndex = null;
                    }}
                    onclick={() => (activeIndex = activeIndex === pt.index ? null : pt.index)}
                  >
                    {#if pt.yPct !== null}
                      <span class="pace-stem" style:top={`${pt.yPct}%`} aria-hidden="true"></span>
                      <span
                        class="pace-dot"
                        class:is-fastest={pt.column.isFastest}
                        style:top={`${pt.yPct}%`}
                        data-marker="value"
                        aria-hidden="true"
                      ></span>
                      {#if pt.column.isFastest}
                        <span class="pace-val-tag" style:top={`calc(${pt.yPct}% - 1.35rem)`} aria-hidden="true"
                          >{pt.column.bareValue}</span
                        >
                      {/if}
                    {:else if pt.column.isMetricMissing}
                      <span
                        class="pace-missing-mark"
                        class:is-current-mark={pt.column.isCurrent}
                        data-marker="missing"
                        aria-hidden="true"
                      ></span>
                    {:else}
                      <span class="pace-empty-tick" data-marker="empty" aria-hidden="true"></span>
                    {/if}
                  </button>
                {/each}
              </div>
              <div class="pace-axis-x" style:--cols={model.columns.length} aria-hidden="true">
                {#each model.columns as col (col.start)}
                  <span class:is-peak={col.isFastest} class:is-hidden-tick={!weekTickSet.has(col.index)}>
                    {trends.period === 'month' ? col.shortLabel : col.label}
                  </span>
                {/each}
              </div>
            </div>
          </div>
        {:else}
          <p class="pace-empty-copy">该年份暂无可计算可靠配速的记录。</p>
        {/if}
      </div>
    {:else}
      <div
        class="punch-stage"
        class:is-weekly={trends.period === 'week'}
        role="group"
        aria-label={model.ariaLabel}
        style:--cols={model.columns.length}
      >
        <div class="punch-columns">
          {#each model.columns as col (col.start)}
            <button
              type="button"
              data-date={col.start}
              class="punch-col"
              class:is-peak={col.isPeak}
              class:is-current={col.isCurrent}
              class:is-empty={col.isEmpty}
              class:is-active={activeIndex === col.index}
              data-testid="punch-column"
              data-state={col.isEmpty ? 'empty' : col.isMetricMissing ? 'missing' : col.isZeroValue ? 'zero' : 'value'}
              data-blocks={col.blocks}
              data-peak={col.isPeak ? 'true' : 'false'}
              data-current={col.isCurrent ? 'true' : 'false'}
              aria-label={col.ariaLabel}
              onmouseenter={() => (activeIndex = col.index)}
              onmouseleave={() => {
                if (activeIndex === col.index) activeIndex = null;
              }}
              onfocus={() => (activeIndex = col.index)}
              onblur={() => {
                if (activeIndex === col.index) activeIndex = null;
              }}
              onclick={() => (activeIndex = activeIndex === col.index ? null : col.index)}
            >
              <span class="col-val" class:is-peak-val={col.isPeak} aria-hidden="true">
                {#if col.isPeak}{col.formatted}{:else if col.hasActivity && !col.isMetricMissing && trends.period === 'month'}{col.bareValue}{/if}
              </span>
              <span class="punch-stack" aria-hidden="true">
                {#if col.blocks > 0}
                  {#each Array.from({ length: col.blocks }) as _, idx (idx)}
                    <i
                      class="punch-block"
                      class:is-peak-block={col.isPeak}
                      class:is-current-cap={col.isCurrent && idx === col.blocks - 1}
                    ></i>
                  {/each}
                {:else if col.isZeroValue}
                  <i class="punch-zero-mark" class:is-current-mark={col.isCurrent} data-marker="zero"></i>
                {:else if col.isMetricMissing}
                  <i class="punch-missing-mark" class:is-current-mark={col.isCurrent} data-marker="missing"></i>
                {:else}
                  <i class="punch-empty-slot" class:is-current-empty={col.isCurrent} data-marker="empty"></i>
                {/if}
              </span>
              <span
                class="col-label"
                class:is-peak-label={col.isPeak}
                class:is-current-label={col.isCurrent}
                class:is-hidden-tick={trends.period === 'week' && !weekTickSet.has(col.index)}
                aria-hidden="true"
              >
                <span class="lbl-full">{col.label}</span>
                <span class="lbl-short">{col.shortLabel}</span>
              </span>
            </button>
          {/each}
        </div>
      </div>
    {/if}

    <div class="punch-legend" data-testid="punch-legend" aria-hidden="true">
      <span class="legend-item" data-legend="recorded"><i class="swatch swatch-primary"></i>已记录</span>
      <span class="legend-item" data-legend="peak"
        ><i class="swatch swatch-peak"></i>{metric === 'pace' ? '最快' : '峰值'}</span
      >
      {#if model.isActiveYear}
        <span class="legend-item" data-legend="current"><i class="swatch swatch-current"></i>进行中</span>
      {/if}
      {#if model.hasZeroColumns}
        <span class="legend-item" data-legend="zero"><i class="swatch swatch-zero"></i>有活动 · 零值</span>
      {/if}
      {#if model.hasMissingColumns}
        <span class="legend-item" data-legend="missing"
          ><i class="swatch swatch-missing"></i>{metric === 'duration'
            ? '有活动 · 耗时未知'
            : metric === 'pace'
              ? '有活动 · 配速不可用'
              : '有活动 · 指标不可用'}</span
        >
      {/if}
      <span class="legend-item" data-legend="empty"><i class="swatch swatch-empty"></i>无记录</span>
    </div>
  </ReceiptSurface>

  <details class="data-table">
    <summary>查看每{unit}数据</summary>
    <div class="table-scroll">
      <table>
        <caption class="sr-only">每{unit}{TREND_LABELS[metric]}、活动次数、里程与覆盖量</caption>
        <thead>
          <tr>
            <th scope="col">开始日期</th>
            <th scope="col">{TREND_LABELS[metric]}</th>
            <th scope="col">活动次数</th>
            <th scope="col">里程</th>
            <th scope="col">已知/未知耗时</th>
            <th scope="col">配速有效</th>
          </tr>
        </thead>
        <tbody>
          {#each trends.buckets as bucket (bucket.bucket_start)}
            <tr>
              <th scope="row">{bucket.bucket_start}{bucket.is_partial ? '（部分）' : ''}</th>
              <td>{trendText(bucket, metric)}</td>
              <td>{bucket.activity_count} 次</td>
              <td>{dashboardDistance(bucket.distance_m)}</td>
              <td>{bucket.known_duration_count} / {bucket.missing_duration_count}</td>
              <td>{bucket.pace_eligible_count}</td>
            </tr>
          {/each}
        </tbody>
      </table>
      {#if model.hasMissingFallback}
        <p class="sr-only">表中“—”表示该周期没有已知耗时或可靠配速。</p>
      {/if}
    </div>
  </details>
</div>

<style>
  .punch-chart-root {
    margin-top: var(--space-3);
    container-type: inline-size;
    min-width: 0;
  }
  .punch-status-bar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-3);
    padding-bottom: var(--space-3);
    margin-bottom: var(--space-3);
    border-bottom: 1px dashed var(--perforation-line);
    min-width: 0;
  }
  .punch-readout {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: var(--space-1) var(--space-2);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    min-width: 0;
  }
  .readout-label {
    color: var(--primary);
    font-weight: var(--weight-bold);
  }
  .readout-value,
  .readout-summary {
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }
  .readout-sub {
    color: var(--muted-foreground);
  }
  .punch-badges {
    display: flex;
    align-items: center;
    gap: var(--space-2);
  }

  /* Monthly / weekly stacked punch-card matrix. */
  .punch-stage {
    min-width: 0;
  }
  .punch-columns {
    display: grid;
    grid-template-columns: repeat(var(--cols), minmax(0, 1fr));
    gap: clamp(0.1875rem, 1vw, 0.5rem);
    align-items: end;
    min-height: 12.25rem;
    padding-top: var(--space-2);
  }
  .punch-stage.is-weekly .punch-columns {
    gap: 2px;
    min-height: 11rem;
  }
  .punch-col {
    position: relative;
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    grid-template-rows: 1.25rem 1fr auto;
    align-items: end;
    justify-items: center;
    gap: 0.375rem;
    height: 100%;
    min-width: 0;
    min-height: 11.75rem;
    padding: 0;
    border: 0;
    border-radius: var(--radius-sheet);
    background: transparent;
    color: var(--foreground);
    cursor: pointer;
    transition: background-color var(--transition-control);
  }
  .punch-stage.is-weekly .punch-col {
    min-height: 10.5rem;
    grid-template-rows: 1.125rem 1fr 1.25rem;
  }
  .punch-col:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .punch-col.is-active {
    background: color-mix(in srgb, var(--primary) 8%, transparent);
  }
  .col-val {
    align-self: end;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-solid);
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
  .col-val.is-peak-val {
    position: relative;
    z-index: 2;
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }
  .punch-col:first-child .col-val.is-peak-val {
    justify-self: start;
  }
  .punch-col:last-child .col-val.is-peak-val {
    justify-self: end;
  }
  .punch-stack {
    display: flex;
    flex-direction: column-reverse;
    align-items: center;
    justify-content: flex-start;
    gap: 0.25rem;
    width: 100%;
    padding-bottom: var(--space-1);
    border-bottom: 1px solid var(--border);
  }
  .punch-stage.is-weekly .punch-stack {
    gap: 2px;
  }
  .punch-block {
    display: block;
    width: min(100%, 2rem);
    height: 0.5625rem;
    border-radius: 3px;
    background: var(--primary);
    opacity: 0.86;
    transition:
      opacity var(--transition-control),
      transform var(--transition-control);
  }
  .punch-stage.is-weekly .punch-block {
    width: 100%;
    height: 0.5rem;
    border-radius: 1.5px;
  }
  .punch-col.is-active .punch-block,
  .punch-col:hover .punch-block {
    opacity: 1;
  }
  /* Peak column in high-saturation receipt gold; light mode adds a 1px ink edge for WCAG non-text contrast (brand.md §12). */
  .punch-block.is-peak-block {
    background: var(--receipt-mark);
    opacity: 1;
    box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--foreground) 55%, transparent);
  }
  :global(:root[data-theme='dark']) .punch-block.is-peak-block {
    box-shadow: none;
  }
  .punch-block.is-current-cap {
    background: repeating-linear-gradient(
      -45deg,
      var(--primary),
      var(--primary) 3px,
      var(--receipt-well) 3px,
      var(--receipt-well) 6px
    );
    box-shadow: inset 0 0 0 1.5px var(--primary);
    opacity: 1;
  }
  .punch-block.is-peak-block.is-current-cap {
    background: repeating-linear-gradient(
      -45deg,
      var(--receipt-mark),
      var(--receipt-mark) 3px,
      var(--receipt-well) 3px,
      var(--receipt-well) 6px
    );
    box-shadow: inset 0 0 0 1.5px var(--foreground);
  }
  .punch-empty-slot {
    display: block;
    width: min(100%, 2rem);
    height: 0.5625rem;
    border: 1.5px dashed var(--perforation-line);
    border-radius: 3px;
    background: transparent;
  }
  .punch-stage.is-weekly .punch-empty-slot {
    width: 100%;
    height: 2px;
    border: 0;
    border-radius: 0;
    background: var(--perforation-line);
    opacity: 0.65;
  }
  .punch-empty-slot.is-current-empty {
    border-color: var(--primary);
  }
  /* Active zero-value period: solid baseline dot (reuses GoalOverview active-nodist vocabulary; never looks like a positive bar or empty slot). */
  .punch-zero-mark {
    display: block;
    width: 0.4375rem;
    height: 0.4375rem;
    border-radius: 50%;
    background: var(--primary);
  }
  /* Active period with missing metric (unknown duration / unavailable pace): hollow ring, clearly distinct from both solid dot and dashed empty slot. */
  .punch-missing-mark {
    display: block;
    width: 0.4375rem;
    height: 0.4375rem;
    border: 1.5px solid var(--muted-foreground);
    border-radius: 50%;
    background: transparent;
  }
  .punch-zero-mark.is-current-mark {
    outline: 1.5px solid var(--receipt-mark);
    outline-offset: 1px;
  }
  .punch-missing-mark.is-current-mark {
    border-color: var(--primary);
  }
  .punch-stage.is-weekly .punch-zero-mark,
  .punch-stage.is-weekly .punch-missing-mark {
    width: 0.3125rem;
    height: 0.3125rem;
  }
  .col-label {
    max-width: 100%;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-medium);
    line-height: var(--line-height-solid);
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
    text-align: center;
    white-space: nowrap;
  }
  .col-label.is-peak-label {
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }
  .col-label.is-current-label {
    color: var(--primary);
    font-weight: var(--weight-bold);
    border-bottom: 2px solid var(--primary);
    padding-bottom: 1px;
  }
  .col-label.is-hidden-tick {
    visibility: hidden;
  }
  .lbl-short {
    display: none;
  }

  /* Compact containers: switch month labels from "10月" to "10" and print only the peak value to prevent collisions. */
  @container (max-width: 34rem) {
    .col-val:not(.is-peak-val) {
      visibility: hidden;
    }
    .lbl-full {
      display: none;
    }
    .lbl-short {
      display: inline;
    }
    .punch-block,
    .punch-empty-slot {
      height: 0.4375rem;
    }
    .punch-stack {
      gap: 0.1875rem;
    }
  }
  @container (max-width: 22rem) {
    .punch-columns {
      gap: 0.125rem;
    }
  }

  /* Pace profile inside the same receipt paper well. */
  .pace-stage {
    min-height: 12.25rem;
    display: grid;
    align-items: center;
  }
  .pace-frame {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    gap: var(--space-2);
    align-items: stretch;
    min-width: 0;
  }
  .pace-axis-y {
    display: flex;
    flex-direction: column;
    justify-content: space-between;
    padding-block: 1.1rem 2rem;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    line-height: var(--line-height-solid);
    font-variant-numeric: tabular-nums;
    text-align: right;
  }
  .axis-avg {
    color: var(--primary);
    font-weight: var(--weight-semibold);
  }
  .pace-plot {
    position: relative;
    min-width: 0;
  }
  .pace-svg {
    display: block;
    width: 100%;
    height: 10.5rem;
  }
  .pace-guide {
    stroke: var(--border);
    stroke-width: 1;
    vector-effect: non-scaling-stroke;
  }
  .pace-avg-line {
    stroke: var(--primary);
    stroke-opacity: 0.55;
    stroke-width: 1;
    stroke-dasharray: 4 4;
    vector-effect: non-scaling-stroke;
  }
  .pace-line {
    fill: none;
    stroke: var(--primary);
    stroke-width: 2.25;
    stroke-linejoin: round;
    stroke-linecap: round;
  }
  .pace-nodes {
    position: absolute;
    inset: 0 0 1.75rem;
    display: grid;
    grid-template-columns: repeat(var(--cols), minmax(0, 1fr));
  }
  .pace-col-btn {
    position: relative;
    height: 100%;
    padding: 0;
    border: 0;
    background: transparent;
    cursor: pointer;
  }
  .pace-col-btn:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }
  .pace-col-btn.is-active {
    background: color-mix(in srgb, var(--primary) 8%, transparent);
  }
  .pace-stem {
    position: absolute;
    left: 50%;
    bottom: 14%;
    width: 1px;
    background: color-mix(in srgb, var(--primary) 26%, transparent);
    transform: translateX(-50%);
  }
  .pace-col-btn.is-peak .pace-stem {
    width: 2px;
    background: var(--receipt-mark);
  }
  .pace-dot {
    position: absolute;
    left: 50%;
    width: 0.5rem;
    height: 0.5rem;
    border: 2px solid var(--receipt-well);
    border-radius: 50%;
    background: var(--primary);
    transform: translate(-50%, -50%);
  }
  .pace-dot.is-fastest {
    width: 0.75rem;
    height: 0.75rem;
    border-color: var(--foreground);
    background: var(--receipt-mark);
  }
  .pace-val-tag {
    position: absolute;
    left: 50%;
    transform: translateX(-50%);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-solid);
    color: var(--foreground);
    white-space: nowrap;
  }
  .pace-empty-tick {
    position: absolute;
    left: 50%;
    bottom: 14%;
    width: 0.375rem;
    height: 2px;
    background: var(--perforation-line);
    transform: translateX(-50%);
  }
  .pace-missing-mark {
    position: absolute;
    left: 50%;
    bottom: 14%;
    width: 0.4375rem;
    height: 0.4375rem;
    border: 1.5px solid var(--muted-foreground);
    border-radius: 50%;
    background: var(--receipt-well);
    transform: translate(-50%, 50%);
  }
  .pace-missing-mark.is-current-mark {
    border-color: var(--primary);
  }
  .pace-axis-x {
    display: grid;
    grid-template-columns: repeat(var(--cols), minmax(0, 1fr));
    margin-top: var(--space-1);
    text-align: center;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
  }
  .pace-axis-x .is-peak {
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }
  .pace-axis-x .is-hidden-tick {
    visibility: hidden;
  }
  .pace-empty-copy {
    margin: 0;
    text-align: center;
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }

  .punch-legend {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-4);
    margin-top: var(--space-3);
    padding-top: var(--space-2);
    border-top: 1px solid var(--border);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
  }
  .legend-item {
    display: inline-flex;
    align-items: center;
    gap: 0.375rem;
  }
  .swatch {
    display: inline-block;
    width: 0.75rem;
    height: 0.4375rem;
    border-radius: 2px;
  }
  .swatch-primary {
    background: var(--primary);
  }
  .swatch-peak {
    background: var(--receipt-mark);
    box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--foreground) 55%, transparent);
  }
  .swatch-current {
    background: repeating-linear-gradient(
      -45deg,
      var(--primary),
      var(--primary) 2px,
      var(--receipt-well) 2px,
      var(--receipt-well) 4px
    );
    box-shadow: inset 0 0 0 1px var(--primary);
  }
  .swatch-empty {
    border: 1.5px dashed var(--perforation-line);
    background: transparent;
  }
  .swatch-zero {
    width: 0.4375rem;
    height: 0.4375rem;
    border-radius: 50%;
    background: var(--primary);
  }
  .swatch-missing {
    width: 0.4375rem;
    height: 0.4375rem;
    border: 1.5px solid var(--muted-foreground);
    border-radius: 50%;
    background: transparent;
  }

  /* Accessible full data table fallback. */
  .data-table {
    margin-top: var(--space-3);
    font-size: var(--text-small);
  }
  .data-table summary {
    cursor: pointer;
    color: var(--primary);
    font-weight: var(--weight-medium);
  }
  .table-scroll {
    position: relative;
    max-height: 20rem;
    margin-top: var(--space-3);
    overflow: auto;
  }
  table {
    width: 100%;
    border-collapse: collapse;
    text-align: left;
    font-variant-numeric: tabular-nums;
  }
  :is(th, td) {
    padding: var(--space-1) var(--space-3) var(--space-1) 0;
    border-top: 1px solid var(--border);
    white-space: nowrap;
  }
  thead th {
    border-top: 0;
    color: var(--muted-foreground);
    font-weight: var(--weight-medium);
  }
  tbody th {
    font-weight: var(--weight-medium);
  }

  @media (forced-colors: active) {
    .punch-block {
      forced-color-adjust: none;
      background: CanvasText;
    }
    .punch-block.is-peak-block {
      background: Highlight;
    }
    .punch-empty-slot {
      border-color: GrayText;
    }
    .punch-zero-mark,
    .swatch-zero {
      forced-color-adjust: none;
      background: CanvasText;
    }
    .punch-missing-mark,
    .pace-missing-mark,
    .swatch-missing {
      border-color: CanvasText;
    }
  }
</style>
