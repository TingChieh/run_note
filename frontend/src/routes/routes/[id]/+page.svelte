<script lang="ts">
  import { onMount } from 'svelte';
  import { afterNextPaint, warmChartLibrary, warmMapLibrary } from '#lib/library-warmup.ts';
  import { page } from '$app/state';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import RouteMap from '#lib/components/RouteMap.svelte';
  import RouteGroupTrend from '#lib/components/RouteGroupTrend.svelte';
  import { formatDistance, formatDuration, formatPace } from '#lib/api/activities.ts';
  import { splitFigure } from '#lib/api/activity-splits.ts';
  import {
    readRouteGroup as scoped_readRouteGroup,
    shapeRoute,
    RouteGroupError,
    type RouteGroupDetail,
  } from '#lib/api/route-groups.ts';

  const view = useViewContext();
  const readRouteGroup = view.bind(scoped_readRouteGroup, 2);

  let data = $state<RouteGroupDetail | null>(null),
    loading = $state(true),
    message = $state('');
  let requestId = 0,
    disposed = false,
    controller: AbortController | undefined;

  const route = $derived(data ? shapeRoute(data.shape) : null);
  const distance = $derived(data ? splitFigure(formatDistance(data.median_distance_m)) : { number: '—', unit: '' });
  const bestPace = $derived(data ? splitFigure(formatPace(data.best_pace_seconds_per_km)) : { number: '—', unit: '' });
  const avgPace = $derived(data ? splitFigure(formatPace(data.avg_pace_seconds_per_km)) : { number: '—', unit: '' });

  async function load() {
    const id = ++requestId;
    controller?.abort();
    controller = new AbortController();
    loading = true;
    message = '';
    try {
      const result = await readRouteGroup(page.params.id ?? '', controller.signal);
      if (disposed || id !== requestId) return;
      data = result;
      afterNextPaint(() => {
        warmMapLibrary();
        warmChartLibrary();
      });
    } catch (cause) {
      if (disposed || id !== requestId || controller.signal.aborted) return;
      if (cause instanceof RouteGroupError && cause.status === 401) {
        data = null;
        window.location.replace('/admin?reason=changed');
        return;
      }
      data = null;
      message = cause instanceof Error ? cause.message : '无法读取路线，请重试';
    } finally {
      if (!disposed && id === requestId) loading = false;
    }
  }

  onMount(() => {
    disposed = false;
    void load();
    return () => {
      disposed = true;
      ++requestId;
      controller?.abort();
    };
  });
</script>

<svelte:head><title>{pageTitle('常跑路线详情', page.data.site)}</title></svelte:head>
{#snippet colophonFooter()}
  {#if data && route}
    <div class="receipt-colophon" data-testid="route-detail-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>常跑路线档案</span>
        <span
          >约 {formatDistance(data.median_distance_m)} · {data.first_date} – {data.last_date} · 共 {data.run_count} 次</span
        >
      </div>
    </div>
  {/if}
{/snippet}

<!-- Receipt-first Frequent Route Detail archive: desk -> continuous receipt sheet -> flush ticket cap -> stub + 4px map -> trend well -> run log -> colophon & serrated edge. -->
<div class="editorial-page route-detail-shell receipt-route-detail">
  <ReceiptSurface
    variant="sheet"
    serrated
    punched
    testId="route-detail-receipt"
    footer={data && route ? colophonFooter : undefined}
  >
    {#snippet header()}
      <PageHeader
        title={data ? `约 ${formatDistance(data.median_distance_m)} 路线` : '常跑路线'}
        meta={data ? `${data.first_date} – ${data.last_date} · 共 ${data.run_count} 次` : undefined}
      >
        {#snippet actions()}
          <a class="button-secondary" href={view.href('/routes')}>返回常跑路线</a>
        {/snippet}
      </PageHeader>
    {/snippet}

    <div class="detail">
      {#if loading}<div class="page-loading"><PageSkeleton title="正在读取路线…" /></div>{/if}
      {#if message}
        <div data-testid="route-detail-error">
          <FeedbackState kind="error" title={message}>
            <button type="button" class="button-secondary" onclick={load}>重新读取</button>
          </FeedbackState>
        </div>
      {/if}
      {#if data && route}
        <div data-testid="route-detail-ready" class="stack">
          <div class="detail-workspace">
            <section class="route-stub section-rule" aria-label="路线指标">
              <p class="section-eyebrow" aria-hidden="true">ROUTE LEDGER · 路线账目</p>
              <div class="stub-hero-row">
                <p class="stub-distance">
                  <span class="stub-prefix">约</span>
                  <span class="stub-distance-num">{distance.number}</span>{#if distance.unit}{' '}<span
                      class="figure-unit stub-distance-unit">{distance.unit}</span
                    >{/if}{#if distance.number === '—'}<span class="sr-only">（缺失或无法可靠计算）</span>{/if}
                </p>
                <Stamp variant="badge" tone="primary" value={`共 ${data.run_count} 次`} tilted={false} />
              </div>
              <p class="stub-dates">{data.first_date} – {data.last_date}</p>
              <ul class="stub-leaders">
                <LedgerRow
                  as="li"
                  label="最佳用时"
                  value={formatDuration(data.best_duration_seconds)}
                  missing={data.best_duration_seconds === null}
                  emphasis
                />
                <LedgerRow
                  as="li"
                  label="平均用时"
                  value={formatDuration(data.avg_duration_seconds)}
                  missing={data.avg_duration_seconds === null}
                />
                <LedgerRow
                  as="li"
                  label="最佳配速"
                  value={bestPace.number}
                  unit={bestPace.unit}
                  missing={data.best_pace_seconds_per_km === null}
                  emphasis
                />
                <LedgerRow
                  as="li"
                  label="平均配速"
                  value={avgPace.number}
                  unit={avgPace.unit}
                  missing={data.avg_pace_seconds_per_km === null}
                />
              </ul>
            </section>
            <div class="route-panel">
              <RouteMap {route} appearance="sheet" />
            </div>
          </div>

          <PerforatedDivider variant="notched" />

          <section class="trend-section" aria-labelledby="trend-title">
            <p class="section-eyebrow" aria-hidden="true">DURATION TREND · 历次用时</p>
            <div class="section-head">
              <h2 id="trend-title">历次用时</h2>
              <span class="section-meta">{data.runs.length} 次记录</span>
            </div>
            <RouteGroupTrend runs={data.runs} />
          </section>

          <PerforatedDivider variant="notched" />

          <section class="runs-section" aria-labelledby="runs-title">
            <p class="section-eyebrow" aria-hidden="true">RUN LOG · 历次成绩</p>
            <div class="section-head">
              <h2 id="runs-title">成绩列表</h2>
              <span class="section-meta">按日期倒序</span>
            </div>
            <div class="table-wrap" role="region" aria-label="常跑路线历次成绩表">
              <table>
                <colgroup>
                  <col class="col-date" />
                  <col class="col-title" />
                  <col class="col-distance" />
                  <col class="col-duration" />
                  <col class="col-pace" />
                </colgroup>
                <thead>
                  <tr>
                    <th scope="col">日期</th>
                    <th scope="col">标题</th>
                    <th scope="col" class="num">距离</th>
                    <th scope="col" class="num">用时</th>
                    <th scope="col" class="num">配速</th>
                  </tr>
                </thead>
                <tbody>
                  {#each data.runs as run (run.activity_id)}
                    <tr data-testid="route-run-row">
                      <td class="mono">{run.activity_date}</td>
                      <td class="title-cell">
                        <a class="run-link" href={view.href(`/activities/${run.activity_id}`)}>
                          {run.title || '未命名活动'}
                        </a>
                      </td>
                      <td class="num">{formatDistance(run.distance_m)}</td>
                      <td class="num">
                        {run.duration_seconds === null
                          ? '—'
                          : formatDuration(run.duration_seconds)}{#if run.duration_seconds === null}<span
                            class="sr-only">未记录用时</span
                          >{/if}
                      </td>
                      <td class="num">
                        {run.avg_pace_seconds_per_km === null
                          ? '—'
                          : formatPace(run.avg_pace_seconds_per_km)}{#if run.avg_pace_seconds_per_km === null}<span
                            class="sr-only">未记录配速</span
                          >{/if}
                      </td>
                    </tr>
                  {/each}
                </tbody>
              </table>
            </div>
          </section>
        </div>
      {/if}
    </div>
  </ReceiptSurface>
</div>

<style>
  .route-detail-shell {
    min-width: 0;
  }
  .route-detail-shell :global(.receipt-body) {
    padding-top: clamp(1.25rem, 2.4vw, 2rem);
  }
  .detail,
  .stack {
    display: grid;
    gap: 0;
    min-width: 0;
  }
  .detail-workspace {
    display: grid;
    grid-template-columns: 22.5rem minmax(0, 1fr);
    gap: 0 var(--space-6);
    align-items: start;
    min-width: 0;
  }
  .route-stub {
    min-width: 0;
  }
  @media (min-width: 1024px) {
    .route-stub {
      padding-right: var(--space-6);
      border-right: 1px dashed var(--perforation-line);
    }
  }
  .route-panel {
    min-width: 0;
    --route-map-height: 30rem;
  }
  .route-panel :global(.route-privacy-details > summary) {
    display: list-item;
    box-sizing: border-box;
    min-height: 2.75rem;
    padding-block: var(--space-3);
    cursor: pointer;
  }
  .section-eyebrow {
    margin: 0 0 var(--space-1);
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  .stub-hero-row {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2) var(--space-3);
    margin-top: var(--space-3);
  }
  .stub-distance {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 0.35rem;
    margin: 0;
    font-variant-numeric: tabular-nums;
  }
  .stub-prefix {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .stub-distance-num {
    color: var(--foreground);
    font-size: var(--text-figure);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-solid);
    letter-spacing: var(--tracking-tight);
    overflow-wrap: anywhere;
  }
  .stub-distance-unit {
    font-size: var(--text-section);
  }
  .stub-dates {
    margin-top: var(--space-2);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
  }
  .stub-leaders {
    list-style: none;
    margin: var(--space-4) 0 0;
    padding: var(--space-3) 0 0;
    border-top: 1px solid var(--border);
    min-width: 0;
  }
  .trend-section,
  .runs-section {
    min-width: 0;
  }
  .table-wrap {
    margin-top: var(--space-4);
    overflow-x: auto;
  }
  /* Fixed table layout keeps long titles wrapping in place instead of pushing numeric columns off screen. */
  table {
    width: 100%;
    table-layout: fixed;
    border-collapse: collapse;
    text-align: left;
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .col-date {
    width: 14%;
  }
  .col-title {
    width: auto;
  }
  .col-distance {
    width: 14%;
  }
  .col-duration {
    width: 13%;
  }
  .col-pace {
    width: 15%;
  }
  thead th {
    padding: var(--space-2) var(--space-3) var(--space-2) 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    font-weight: var(--weight-medium);
    white-space: nowrap;
  }
  tbody td {
    padding: var(--space-3) var(--space-3) var(--space-3) 0;
    border-top: 1px solid var(--border);
    vertical-align: top;
  }
  .num {
    text-align: right;
    white-space: nowrap;
  }
  thead th.num,
  tbody td.num {
    padding-right: 0;
    padding-left: var(--space-3);
  }
  .title-cell,
  .title-cell .run-link,
  .mono {
    overflow-wrap: anywhere;
  }
  .title-cell {
    white-space: normal;
  }
  .mono {
    font-family: var(--font-mono);
    color: var(--muted-foreground);
    white-space: normal;
  }
  .run-link {
    color: var(--foreground);
    font-weight: var(--weight-semibold);
  }
  @media (hover: hover) {
    .run-link:hover {
      color: var(--primary);
      text-decoration: underline;
      text-underline-offset: 0.2em;
    }
  }
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
    min-width: 0;
  }
  .receipt-colophon :global(.colophon-rule) {
    margin-block: 0;
  }
  .colophon-meta {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-1) var(--space-4);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    font-variant-numeric: tabular-nums;
  }
  @media (max-width: 1199px) {
    .detail-workspace {
      grid-template-columns: 20.5rem minmax(0, 1fr);
    }
    .route-panel {
      --route-map-height: 27rem;
    }
  }
  @media (max-width: 1023px) {
    .detail-workspace {
      grid-template-columns: minmax(0, 1fr);
      gap: var(--space-6);
    }
    .route-panel {
      --route-map-height: 24rem;
    }
  }
  @media (max-width: 799px) {
    .route-panel {
      --route-map-height: clamp(17.5rem, 42svh, 21rem);
    }
    .col-date {
      width: 18%;
    }
    .col-distance {
      width: 20%;
    }
    .col-duration {
      width: 18%;
    }
    .col-pace {
      width: 21%;
    }
  }
  @media (max-width: 479px) {
    .stub-distance-num {
      font-size: var(--text-title);
    }
    table {
      font-size: var(--text-caption);
    }
    .col-date {
      width: 20%;
    }
    .col-distance {
      width: 22%;
    }
    .col-duration {
      width: 20%;
    }
    .col-pace {
      width: 22%;
    }
    thead th {
      padding: var(--space-2) var(--space-1) var(--space-2) 0;
    }
    tbody td {
      padding: var(--space-3) var(--space-1) var(--space-3) 0;
    }
    thead th.num,
    tbody td.num {
      padding-left: var(--space-1);
    }
  }
  @media (forced-colors: active) {
    .route-stub {
      border-right-color: CanvasText;
    }
  }
</style>
