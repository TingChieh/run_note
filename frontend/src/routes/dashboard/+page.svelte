<script lang="ts">
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  const view = useViewContext();
  const fetch = view.fetch;
  const readActivities = view.bind(scoped_readActivities, 0);
  const readSummary = view.bind(scoped_readSummary, 1);
  const readCalendar = view.bind(scoped_readCalendar, 2);
  const readTrends = view.bind(scoped_readTrends, 2);

  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import { dashboardDistance } from '#lib/api/dashboard-format.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSection from '#lib/components/ReceiptSection.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import PunchChart from '#lib/components/PunchChart.svelte';
  import { onMount } from 'svelte';
  import { slide } from 'svelte/transition';
  import { cubicOut } from 'svelte/easing';
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { dashboardSelection } from '#lib/api/dashboard-query.ts';
  import {
    ActivityError,
    readActivities as scoped_readActivities,
    formatDuration,
    activityDuration,
    formatPace,
    qualityLabel,
    type ActivityList,
  } from '#lib/api/activities.ts';
  import {
    currentYear,
    readSummary as scoped_readSummary,
    readCalendar as scoped_readCalendar,
    readTrends as scoped_readTrends,
    type Summary,
    type Calendar,
    type Trends,
    type CalendarMetric,
  } from '#lib/api/statistics.ts';
  import CalendarGrid from '#lib/components/CalendarGrid.svelte';
  import type { TrendMetric } from '#lib/components/trend-chart.ts';
  import GoalOverview from '#lib/components/GoalOverview.svelte';
  import ProvinceMap from '#lib/components/ProvinceMap.svelte';
  import ActivityExplorer from '#lib/components/ActivityExplorer.svelte';
  import RecordsBannerLoader from '#lib/components/RecordsBannerLoader.svelte';
  import {
    buildCacheNamespace,
    clearPrivateOfflineCache,
    readCalendarCache,
    readSummaryCache,
    readTrendsCache,
    saveCalendarCache,
    saveSummaryCache,
    saveTrendsCache,
  } from '#lib/offline-cache.ts';
  const cacheNamespace = $derived(buildCacheNamespace(page.data.user?.id, view.manage ? 'owner' : view.href('/')));
  let showingCachedData = $state(false);
  let cachedSavedAt = $state<number | null>(null);
  const isNetworkFailure = (cause: unknown) =>
    (typeof navigator !== 'undefined' && navigator.onLine === false) ||
    (cause instanceof ActivityError && cause.code === 'NETWORK_ERROR');
  let year = $state(2026),
    yearInput = $state('2026'),
    calendarMetric = $state<CalendarMetric>('distance'),
    period = $state<Trends['period']>('month'),
    trendMetric = $state<'distance' | 'count' | 'duration' | 'pace'>('distance');
  let annual = $state<Summary | null>(null),
    cumulative = $state<Summary | null>(null),
    calendar = $state<Calendar | null>(null),
    trends = $state<Trends | null>(null),
    records = $state<ActivityList | null>(null);
  let shownDate = $state<string | null>(null),
    selectedDate = $state<string | null>(null),
    loading = $state(true),
    dayLoading = $state(false),
    trendLoading = $state(false),
    message = $state(''),
    cumulativeMessage = $state(''),
    yearMessage = $state(''),
    dayMessage = $state(''),
    trendMessage = $state('');
  const motionMs = (ms: number) =>
    typeof window !== 'undefined' && window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : ms;
  // Animate the card height when the day's content changes size (switching days, paging).
  function smoothHeight(node: HTMLElement) {
    const inner = node.firstElementChild as HTMLElement;
    // border-box height must include the node's own padding, and use the fractional content height so the last card's border is never clipped.
    const fit = () => {
      const style = getComputedStyle(node);
      const padding =
        style.boxSizing === 'border-box' ? parseFloat(style.paddingTop) + parseFloat(style.paddingBottom) : 0;
      node.style.height = `${inner.getBoundingClientRect().height + padding}px`;
    };
    const observer = new ResizeObserver(fit);
    observer.observe(inner);
    return { destroy: () => observer.disconnect() };
  }
  let disposed = false,
    yearRequest = 0,
    dayRequest = 0,
    trendRequest = 0;
  function fail(cause: unknown): string {
    if (cause instanceof ActivityError && cause.status === 401) {
      disposed = true;
      annual = null;
      cumulative = null;
      calendar = null;
      trends = null;
      records = null;
      selectedDate = null;
      yearRequest++;
      dayRequest++;
      trendRequest++;
      void clearPrivateOfflineCache();
      window.location.replace('/admin?reason=expired&next=%2Fdashboard');
      return '';
    }
    return cause instanceof Error ? cause.message : '读取失败，请稍后重试';
  }
  async function loadYear(restoreDay: string | null = null) {
    const token = ++yearRequest,
      requestedYear = year;
    ++dayRequest;
    ++trendRequest;
    loading = true;
    annual = null;
    calendar = null;
    trends = null;
    records = null;
    selectedDate = null;
    message = '';
    dayMessage = '';
    trendMessage = '';
    showingCachedData = false;
    cachedSavedAt = null;
    const ns = cacheNamespace;
    // Observe every request rejection, including an expired session in a sibling request.
    const results = await Promise.allSettled([readSummary(requestedYear), readCalendar(requestedYear, calendarMetric)]);
    if (disposed) return;
    for (const result of results)
      if (result.status === 'rejected' && result.reason instanceof ActivityError && result.reason.status === 401) {
        fail(result.reason);
        return;
      }
    if (token !== yearRequest) return;
    if (results[0].status === 'fulfilled') {
      annual = results[0].value;
      void saveSummaryCache(ns, requestedYear, results[0].value);
    } else if (isNetworkFailure(results[0].reason)) {
      const cached = await readSummaryCache(ns, requestedYear);
      if (disposed || token !== yearRequest) return;
      if (cached) {
        annual = cached.value;
        showingCachedData = true;
        cachedSavedAt = cached.savedAt;
      } else {
        message = fail(results[0].reason);
      }
    } else {
      message = fail(results[0].reason);
    }
    if (results[1].status === 'fulfilled') {
      calendar = results[1].value;
      void saveCalendarCache(ns, requestedYear, calendarMetric, results[1].value);
    } else if (isNetworkFailure(results[1].reason)) {
      const cached = await readCalendarCache(ns, requestedYear, calendarMetric);
      if (disposed || token !== yearRequest) return;
      if (cached) {
        calendar = cached.value;
        showingCachedData = true;
        cachedSavedAt = cachedSavedAt ?? cached.savedAt;
      } else if (!showingCachedData) {
        message = fail(results[1].reason);
      }
    } else {
      message = fail(results[1].reason);
    }
    loading = false;
    void loadTrend();
    if (restoreDay && calendar && token === yearRequest) void selectDay(restoreDay);
  }
  async function loadCumulative() {
    cumulativeMessage = '';
    const ns = cacheNamespace;
    try {
      const data = await readSummary();
      if (!disposed) {
        cumulative = data;
        void saveSummaryCache(ns, 'all', data);
      }
    } catch (cause) {
      if (disposed) return;
      if (isNetworkFailure(cause)) {
        const cached = await readSummaryCache(ns, 'all');
        if (disposed) return;
        if (cached) {
          cumulative = cached.value;
          showingCachedData = true;
          cachedSavedAt = cachedSavedAt ?? cached.savedAt;
          return;
        }
      }
      cumulativeMessage = fail(cause);
    }
  }
  async function loadTrend() {
    const token = ++trendRequest;
    trendLoading = true;
    trends = null;
    trendMessage = '';
    const ns = cacheNamespace;
    try {
      const result = await readTrends(year, period);
      if (!disposed && token === trendRequest) {
        trends = result;
        void saveTrendsCache(ns, year, period, result);
      }
    } catch (cause) {
      if (disposed) return;
      if (token === trendRequest && isNetworkFailure(cause)) {
        const cached = await readTrendsCache(ns, year, period);
        if (disposed || token !== trendRequest) return;
        if (cached) {
          trends = cached.value;
          showingCachedData = true;
          cachedSavedAt = cachedSavedAt ?? cached.savedAt;
          return;
        }
      }
      if (!disposed && (token === trendRequest || (cause instanceof ActivityError && cause.status === 401)))
        trendMessage = fail(cause);
    } finally {
      if (!disposed && token === trendRequest) trendLoading = false;
    }
  }
  async function selectDay(date: string, offset = 0) {
    const token = ++dayRequest;
    if (!selectedDate) {
      records = null;
      shownDate = null;
    }
    selectedDate = date;
    dayLoading = true;
    dayMessage = '';
    try {
      const result = await readActivities(fetch, offset, date);
      if (!disposed && token === dayRequest) {
        records = result;
        shownDate = date;
      }
    } catch (cause) {
      if (!disposed && (token === dayRequest || (cause instanceof ActivityError && cause.status === 401))) {
        dayMessage = fail(cause);
        records = null;
      }
    } finally {
      if (!disposed && token === dayRequest) dayLoading = false;
    }
  }
  function setYear(next: number) {
    if (next < 1900 || next > 2100) return;
    yearMessage = '';
    year = next;
    yearInput = String(next);
    selectedDate = null;
    void loadYear();
  }
  function changeYear(value: string) {
    yearInput = value;
    const next = Number(value);
    if (!/^\d{4}$/.test(value) || next < 1900 || next > 2100) {
      yearMessage = '请输入 1900–2100 年';
      return;
    }
    yearMessage = '';
    if (next !== year) setYear(next);
  }
  // Number and unit printed apart: the unit in lower-case mono (brand.md §4); "—" has no unit.
  const figure = (value: string) => {
    const match = /^(.*\d)\s+(\S+)$/.exec(value);
    return match ? { number: match[1], unit: match[2] } : { number: value, unit: '' };
  };
  const today = $derived(
    new Intl.DateTimeFormat('sv-SE', {
      timeZone: page.data.showcase?.timezone ?? 'UTC',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
    }).format(new Date()),
  );
  const currentYearNum = $derived(Number(today.slice(0, 4)));
  const isCurrentYear = $derived(year === currentYearNum);
  const isFutureYear = $derived(year > currentYearNum);

  // Header meta: issue code, period/cutoff, and offline cache state.
  const headerMeta = $derived(
    [
      `ANNUAL RECEIPT · ${year}`,
      isCurrentYear ? `截至 ${today.slice(5, 7)}.${today.slice(8, 10)}` : isFutureYear ? '未开始' : '全年',
      showingCachedData ? '离线缓存' : '',
    ]
      .filter(Boolean)
      .join(' · '),
  );

  // Derived annual facts (strictly from server-aggregated annual distance & count, zero fabricated values).
  const annualSubfacts = $derived.by(() => {
    if (!annual) return '';
    const distM = Number(annual.distance_m);
    if (!Number.isFinite(distM) || distM <= 0 || annual.activity_count <= 0) return '';
    const parts: string[] = [];
    const marathons = distM / 42195;
    if (marathons >= 0.1) {
      parts.push(`等效 ${marathons >= 100 ? Math.round(marathons).toLocaleString('zh-CN') : marathons.toFixed(1)} 场全马`);
    }
    const avgKm = distM / annual.activity_count / 1000;
    parts.push(`单次均距 ${avgKm.toLocaleString('zh-CN', { maximumFractionDigits: 1 })} km`);
    return parts.join(' · ');
  });

  // Circular completion stamp driven by real annual/trend data.
  const completionSeal = $derived.by(() => {
    if (showingCachedData) {
      return {
        top: 'OFFLINE',
        value: 'CACHED',
        bottom: String(year),
        tone: 'warning' as const,
        ariaLabel: `${year} 年离线缓存数据`,
      };
    }
    if (!annual) return null;
    if (annual.activity_count === 0) {
      return {
        top: isFutureYear ? 'UPCOMING' : 'OPEN',
        value: '0 RUNS',
        bottom: String(year),
        tone: 'muted' as const,
        ariaLabel: `${year} 年暂无运动记录`,
      };
    }
    if (trends && trends.period === 'month' && trends.buckets.length > 0) {
      const observed = trends.buckets.filter((b) => !today || b.bucket_start <= today);
      const active = observed.filter((b) => b.activity_count > 0 || Number(b.distance_m) > 0);
      const denom = observed.length || trends.buckets.length;
      return {
        top: isCurrentYear ? 'IN PROGRESS' : 'SEALED',
        value: `${active.length}/${denom}`,
        bottom: 'ACTIVE MOS',
        tone: 'primary' as const,
        ariaLabel: `${year} 年${isCurrentYear ? '进行中' : '已封存'}，${denom} 个月中活跃 ${active.length} 个月`,
      };
    }
    return {
      top: isCurrentYear ? 'IN PROGRESS' : 'SEALED',
      value: `${annual.activity_days} D`,
      bottom: `${annual.activity_count} RUNS`,
      tone: 'primary' as const,
      ariaLabel: `${year} 年${isCurrentYear ? '进行中' : '已封存'}，活动 ${annual.activity_days} 天，共 ${annual.activity_count} 次`,
    };
  });

  // Decorative mileage-proportion fingerprint bars driven by real trends buckets (zero personal metadata).
  const fingerprintBars = $derived.by(() => {
    const count = 36;
    if (!trends || !trends.buckets.length) {
      return Array.from({ length: count }, (_, i) => ({
        heightPct: 26 + ((i * 7) % 12),
        weight: 0.42,
        empty: true,
      }));
    }
    const distances = trends.buckets.map((b) => Math.max(0, Number(b.distance_m) || 0));
    const maxD = Math.max(0, ...distances);
    if (maxD <= 0) {
      return Array.from({ length: count }, () => ({ heightPct: 22, weight: 0.35, empty: true }));
    }
    return Array.from({ length: count }, (_, i) => {
      const d = distances[i % distances.length];
      const ratio = d / maxD;
      return {
        heightPct: Math.round(24 + ratio * 76),
        weight: 0.4 + ratio * 0.6,
        empty: false,
      };
    });
  });

  let hasTrendActivities = $derived(trends?.buckets.some((bucket) => bucket.activity_count > 0) ?? false);
  onMount(() => {
    const url = new URL(window.location.href);
    const selection = dashboardSelection(url.searchParams, currentYear(page.data.showcase?.timezone ?? 'UTC'));
    if (url.search) {
      void goto(url.pathname, { state: page.state, shallow: true, replace: true }).catch(() => {});
    }
    year = selection.year;
    calendarMetric = selection.metric;
    period = selection.period;
    yearInput = String(year);
    selectedDate = selection.day;
    void loadYear(selection.day);
    void loadCumulative();
    return () => {
      disposed = true;
      yearRequest++;
      dayRequest++;
      trendRequest++;
      annual = null;
      cumulative = null;
      calendar = null;
      trends = null;
      records = null;
    };
  });
</script>

<svelte:head><title>{pageTitle('数据汇总', page.data.site)}</title></svelte:head>
<!-- Receipt-first Data Summary: a tactile running ledger resting on the desk with perforated sections,
     completion stamp, punch-card monthly rhythm, dotted-leader bill rows, and serrated bottom edge. -->
<div class="editorial-page dashboard-page receipt-dashboard">
  <ReceiptSurface variant="sheet" serrated punched testId="dashboard-receipt">
    {#snippet header()}
      <PageHeader title="数据汇总" meta={headerMeta}>
        {#snippet actions()}
          <div class="year-controls" role="group" aria-label="切换年份">
            <button
              type="button"
              class="year-arrow"
              aria-label="上一年"
              disabled={year <= 1900}
              onclick={() => setYear(year - 1)}>‹</button
            >
            <label class="sr-only" for="calendar-year">年份</label><input
              id="calendar-year"
              aria-describedby={yearMessage ? 'year-error' : undefined}
              aria-invalid={yearMessage ? true : undefined}
              type="text"
              inputmode="numeric"
              maxlength="4"
              value={yearInput}
              oninput={(event) => changeYear(event.currentTarget.value)}
            />
            <button
              type="button"
              class="year-arrow"
              aria-label="下一年"
              disabled={year >= 2100}
              onclick={() => setYear(year + 1)}>›</button
            >
          </div>
        {/snippet}
      </PageHeader>
    {/snippet}

    <div class="dashboard">
      {#if yearMessage}<p id="year-error" role="alert" class="status-strip" data-tone="error">{yearMessage}</p>{/if}
      {#if showingCachedData}<div data-testid="dashboard-offline-cache-notice">
          <FeedbackState
            kind="empty"
            title={`当前显示离线缓存数据${cachedSavedAt ? `（更新于 ${new Intl.DateTimeFormat('zh-CN', { timeZone: page.data.showcase?.timezone ?? 'Asia/Shanghai', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' }).format(new Date(cachedSavedAt))}）` : ''}`}
          >
            <button
              type="button"
              class="button-secondary mt-3"
              onclick={() => {
                void loadYear(selectedDate);
                void loadCumulative();
              }}>重新同步统计</button
            >
          </FeedbackState>
        </div>{/if}
      {#if cumulativeMessage}<FeedbackState kind="error" title={cumulativeMessage}
          ><button
            class="button-secondary"
            onclick={() => {
              void loadCumulative();
            }}>重试累计统计</button
          ></FeedbackState
        >{/if}
      {#if message}<FeedbackState kind="error" title={message}
          ><button
            class="button-secondary"
            onclick={() => {
              void loadYear(selectedDate);
            }}>重新读取统计</button
          ></FeedbackState
        >{/if}

      <!-- Stub 01: Primary Annual Mileage + Completion Stamp + Dotted-Leader Summary, then Target Ledger. -->
      <div class="milestone-section">
        <div class="hero">
          {#if annual}
            {@const distance = figure(dashboardDistance(annual.distance_m))}
            {@const countVal = figure(`${annual.activity_count.toLocaleString('zh-CN')} 次`)}
            {@const daysVal = figure(`${annual.activity_days.toLocaleString('zh-CN')} 天`)}
            {@const paceVal = figure(formatPace(annual.avg_pace_seconds_per_km))}
            <div class="hero-masthead content-reveal" aria-label={`${year} 年运动摘要`}>
              <div class="annual-primary">
                <p class="hero-kicker">01 · TOTAL MILEAGE · 核销里程</p>
                <p class="hero-label">{year} 年度距离</p>
                <p class="hero-figure" data-testid="annual-distance">
                  {distance.number}{#if distance.unit}{' '}<span class="figure-unit">{distance.unit}</span
                    >{/if}{#if distance.number === '—'}<span class="sr-only">（缺失或无法可靠计算）</span>{/if}
                </p>
                <p class="hero-subfacts" class:is-empty={!annualSubfacts}>
                  {annualSubfacts || '本年度尚未产生有效里程'}
                </p>
              </div>
              {#if completionSeal}
                <div class="hero-seal">
                  <Stamp
                    variant="seal"
                    tone={completionSeal.tone}
                    top={completionSeal.top}
                    value={completionSeal.value}
                    bottom={completionSeal.bottom}
                    ariaLabel={completionSeal.ariaLabel}
                    testId="annual-completion-stamp"
                  />
                </div>
              {/if}
            </div>
            <div class="annual-ledger content-reveal">
              <LedgerRow label="运动次数" value={countVal.number} unit={countVal.unit} emphasis testId="annual-count" />
              <LedgerRow label="活动天数" value={daysVal.number} unit={daysVal.unit} emphasis testId="annual-days" />
              <LedgerRow label="可靠平均配速" value={paceVal.number} unit={paceVal.unit} emphasis testId="annual-pace" />
            </div>
          {:else if !message}
            <!-- Reserved placeholder preserving exact geometry so goals below never shift when summary arrives. -->
            <div class="hero-masthead loading-stub" aria-hidden="true">
              <div class="annual-primary">
                <p class="hero-kicker">01 · TOTAL MILEAGE · 核销里程</p>
                <p class="hero-label">{year} 年度距离</p>
                <p class="hero-figure">— <span class="figure-unit">km</span></p>
                <p class="hero-subfacts">正在读取年度核销数据…</p>
              </div>
              <div class="hero-seal">
                <Stamp variant="seal" tone="muted" top="SYNCING" value="—" bottom={String(year)} />
              </div>
            </div>
            <div class="annual-ledger loading-stub" aria-hidden="true">
              <LedgerRow label="运动次数" value="—" emphasis />
              <LedgerRow label="活动天数" value="—" emphasis />
              <LedgerRow label="可靠平均配速" value="—" emphasis />
            </div>
          {/if}

          {#if cumulative}
            <p class="cumulative">
              <span class="cumulative-code" aria-hidden="true">ALL-TIME</span>
              <span>累计 <strong>{dashboardDistance(cumulative.distance_m)}</strong></span>
              <span class="cumulative-counts"
                >{cumulative.activity_count.toLocaleString('zh-CN')} 次活动 · {cumulative.activity_days.toLocaleString(
                  'zh-CN',
                )} 个活动日</span
              >
            </p>
          {:else if !cumulativeMessage}
            <!-- Holds the line's height until the totals arrive, so the blocks below do not jump. -->
            <p class="cumulative loading-stub" aria-hidden="true">
              <span class="cumulative-code">ALL-TIME</span>
              <span>累计 <strong>—</strong></span>
              <span class="cumulative-counts">正在读取累计账目…</span>
            </p>
          {/if}
        </div>
        {#if page.data.showcase}<GoalOverview user={page.data.showcase} readonly={!view.manage} {calendar} calendarYear={year} />{/if}
      </div>

      <PerforatedDivider />

      <!-- Stub 03: Punch-Card Rhythm (7fr) + Global Footprint Atlas (5fr) side-by-side on wide sheets. -->
      <div class="analysis-row">
        <ReceiptSection
          chapter="03A"
          code="PUNCH-CARD RHYTHM"
          title="运动趋势"
          headingId="trend-title"
          busy={trendLoading}
          class="trend-section"
        >
          {#snippet actions()}
            <div class="trend-controls">
              <div class="underline-tabs" role="group" aria-label="趋势周期">
                {#each [['week', '周'], ['month', '月']] as [value, text] (value)}<button
                    type="button"
                    aria-pressed={period === value}
                    onclick={() => {
                      if (period === value) return;
                      period = value as Trends['period'];
                      void loadTrend();
                    }}>{text}</button
                  >{/each}
              </div>
              <div class="underline-tabs" role="group" aria-label="趋势指标">
                {#each [['distance', '距离'], ['count', '次数'], ['duration', '耗时'], ['pace', '配速']] as [value, text] (value)}<button
                    type="button"
                    aria-pressed={trendMetric === value}
                    onclick={() => {
                      trendMetric = value as TrendMetric;
                    }}>{text}</button
                  >{/each}
              </div>
            </div>
          {/snippet}
          <div class="trend-body">
            {#if trendLoading}<FeedbackState kind="loading" title="正在读取趋势…" />{:else if trendMessage}<FeedbackState
                kind="error"
                title={trendMessage}
                ><button
                  onclick={() => {
                    void loadTrend();
                  }}
                  class="button-secondary">重新读取趋势</button
                ></FeedbackState
              >{:else if trends}
              {#if hasTrendActivities}
                <PunchChart {trends} metric={trendMetric} {today} {year} />
              {:else}
                <div data-testid="trend-empty">
                  <FeedbackState title="记录一次跑步，让趋势开始生长"
                    ><a href={view.href('/activities')} class="button-primary">查看跑步记录</a></FeedbackState
                  >
                </div>
              {/if}
            {/if}
          </div>
        </ReceiptSection>
        <ProvinceMap appearance="receipt" />
      </div>

      <PerforatedDivider class="calendar-divider" />

      <!-- Stub 04: Annual Activity Calendar -->
      <ReceiptSection
        chapter="04"
        code="ACTIVITY CALENDAR"
        title={`${year} 年运动日历`}
        headingId="calendar-title"
        busy={loading}
        class="calendar-card"
      >
        {#snippet actions()}
          <div class="calendar-toolbar">
            <label
              >日历维度 <select aria-label="日历维度" bind:value={calendarMetric}
                ><option value="distance">距离</option><option value="count">次数</option></select
              ></label
            >
            <p class="section-meta">选择日期查看记录<span class="keyboard-hint"> · 方向键移动</span></p>
          </div>
        {/snippet}
        {#if loading}
          <PageSkeleton title={`正在读取 ${year} 年统计…`} />
        {:else if calendar}
          <ReceiptSurface variant="well" class="calendar-well">
            <div class="content-reveal calendar-body">
              <CalendarGrid
                {calendar}
                metric={calendarMetric}
                selected={selectedDate}
                enhanced
                onselect={(date) => {
                  void selectDay(date);
                }}
              />
            </div>
          </ReceiptSurface>
          {#if calendar.activity_count === 0}<div class="mt-4">
              <FeedbackState title="这一年还没有运动记录"
                ><a href={view.href('/activities')} class="text-primary underline">查看跑步记录</a
                >，也可以切换年份查看历史。</FeedbackState
              >
            </div>{/if}
        {:else}
          <p class="mt-4 text-muted-foreground">日历未能加载，请重新读取统计。</p>
        {/if}

        {#if selectedDate}<div class="day-drawer" transition:slide={{ duration: motionMs(320), easing: cubicOut }}>
            <section class="day-panel" aria-labelledby="day-title" aria-busy={dayLoading}>
              <div class="section-head">
                <h3 id="day-title" class="day-title">
                  {shownDate ?? selectedDate} 的活动{records ? `（${records.total}）` : ''}
                </h3>
                <button
                  class="button-text"
                  onclick={() => {
                    ++dayRequest;
                    selectedDate = null;
                    shownDate = null;
                    records = null;
                    dayLoading = false;
                    dayMessage = '';
                  }}>收起当天记录</button
                >
              </div>
              <div class="day-height" use:smoothHeight>
                <div>
                  {#if dayLoading && !records}<FeedbackState
                      kind="loading"
                      title="正在读取当天活动…"
                    />{:else if dayMessage}<FeedbackState kind="error" title={dayMessage}
                      ><button
                        onclick={() => {
                          void selectDay(selectedDate!);
                        }}
                        class="button-secondary">重试当天活动</button
                      ></FeedbackState
                    >{:else if records}{#key records}<div class="day-fade" class:stale={dayLoading}>
                        {#if records.items.length === 0}<FeedbackState title="当天没有活动记录"
                            >选择其他日期，或<a href={view.href('/activities')} class="text-primary underline"
                              >查看跑步记录</a
                            >。</FeedbackState
                          >{:else}
                          <ul class="day-list">
                            {#each records.items as activity (activity.id)}<li>
                                <a href={view.href(`/activities/${activity.id}`)} class="day-activity"
                                  ><div class="day-activity-row">
                                    <h4 class="font-semibold">{activity.title || '未命名活动'}</h4>
                                    <span class="day-activity-dots" aria-hidden="true"></span>
                                    <strong>{dashboardDistance(activity.distance_m)}</strong>
                                  </div>
                                  <p class="mt-1 text-sm text-muted-foreground">
                                    用时 {formatDuration(activityDuration(activity))} · 配速 {formatPace(
                                      activity.avg_pace_seconds_per_km,
                                    )} · {qualityLabel(activity.temporal_quality)}
                                  </p></a
                                >
                              </li>{/each}
                          </ul>
                        {/if}
                        {#if records.total > 20}<div class="mt-4 flex flex-wrap items-center gap-3">
                            <button
                              disabled={records.offset === 0}
                              onclick={() => {
                                void selectDay(selectedDate!, Math.max(0, records!.offset - 20));
                              }}
                              class="button-secondary">上一页</button
                            ><span class="text-sm">第 {Math.floor(records.offset / 20) + 1} 页</span><button
                              disabled={records.offset + records.items.length >= records.total}
                              onclick={() => {
                                void selectDay(selectedDate!, records!.offset + 20);
                              }}
                              class="button-secondary">下一页</button
                            >
                          </div>{/if}
                      </div>{/key}{/if}
                </div>
              </div>
            </section>
          </div>{/if}
      </ReceiptSection>

      <PerforatedDivider />

      <!-- Stub 05: Verified Personal Records -->
      <RecordsBannerLoader appearance="receipt" />

      <PerforatedDivider />

      <!-- Stub 06: Recent Route Archive -->
      <ActivityExplorer />
    </div>

    {#snippet footer()}
      <div class="receipt-colophon">
        <PerforatedDivider variant="plain" class="colophon-rule" />
        <details class="statistics-notes">
          <summary>统计口径与数据质量</summary>
          <div class="notes-content">
            <p>仅统计你自己的活动。历史日期按活动保存时的当地日期归属，不随当前时区改变。</p>
            <p>
              目标的当前周期截至今天，同期按相同日历进度比较；进度条上的竖线是按日期此刻应完成的位置。连续记录按活动当地日期计算，今日/本周尚未结束时保留昨日/上周延续。
            </p>
            {#if annual}<p>
                年度已知耗时合计 {formatDuration(annual.duration_sum_seconds)}；已知 {annual.known_duration_count} 次，未知 {annual.missing_duration_count}
                次。配速按 {annual.pace_eligible_count} 次可靠活动的总耗时 / 总距离计算，覆盖 {dashboardDistance(
                  annual.pace_eligible_distance_m,
                )}。含质量提示 {annual.quality_warning_count} 次。
              </p>{/if}
            {#if cumulative}<p>
                累计已知耗时 {formatDuration(cumulative.duration_sum_seconds)}（已知 {cumulative.known_duration_count} 次 / 未知
                {cumulative.missing_duration_count} 次）；累计可靠配速 {formatPace(
                  cumulative.avg_pace_seconds_per_km,
                )}（有效 {cumulative.pace_eligible_count}
                次，覆盖 {dashboardDistance(cumulative.pace_eligible_distance_m)}）；累计含质量提示 {cumulative.quality_warning_count}
                次。
              </p>{/if}
            <p>
              日历按本年最大值分为四档；零距离活动用浅绿，灰色为无记录。自然周从周一开始；范围不足完整周期时标记“部分”。趋势图的黄色方块为本年最高的周期，斜线为尚未结束的周期。未知耗时与配速留空。距离显示保留最多一位小数，不改变统计计算精度。
            </p>
          </div>
        </details>

        <div class="mileage-fingerprint" aria-hidden="true" data-testid="mileage-fingerprint">
          {#each fingerprintBars as bar, i (i)}
            <span
              class="fp-bar"
              class:is-empty={bar.empty}
              style:height={`${bar.heightPct}%`}
              style:opacity={bar.empty ? 0.25 : 0.78}
            ></span>
          {/each}
        </div>
        <div class="colophon-meta">
          <span>MILEAGE FINGERPRINT · {year} LEDGER</span>
          <span>
            {#if annual}
              {annual.activity_count.toLocaleString('zh-CN')} RUNS · {annual.activity_days.toLocaleString('zh-CN')} DAYS
            {:else}
              VERIFIED LEDGER
            {/if}
          </span>
        </div>
      </div>
    {/snippet}
  </ReceiptSurface>
</div>

<style>
  .dashboard {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
    min-width: 0;
  }
  .dashboard > :global(.feedback),
  .dashboard > [data-testid='dashboard-offline-cache-notice'],
  .dashboard > .status-strip {
    margin-bottom: var(--space-4);
  }
  .loading-stub {
    opacity: 0.45;
  }
  /* ‹ 2026 › printed inside the yellow/carbon ticket cap: crisp ink frame, 44px targets. */
  .year-controls {
    display: inline-flex;
    align-items: stretch;
    border: 1.5px solid color-mix(in srgb, var(--receipt-cap-ink) 38%, transparent);
    border-radius: var(--radius-control);
    background: color-mix(in srgb, var(--paper) 26%, transparent);
    overflow: hidden;
  }
  :global(:root[data-theme='dark']) .year-controls {
    border-color: var(--control-border);
    background: color-mix(in srgb, var(--paper) 55%, transparent);
  }
  .year-arrow {
    display: grid;
    place-items: center;
    min-width: 2.75rem;
    min-height: 2.75rem;
    padding: 0;
    border: 0;
    background: none;
    color: var(--receipt-cap-ink);
    font-size: var(--text-section);
    line-height: var(--line-height-solid);
    transition: background-color var(--transition-control);
  }
  @media (hover: hover) {
    .year-arrow:not(:disabled):hover {
      background: color-mix(in srgb, var(--receipt-cap-ink) 10%, transparent);
    }
  }
  .year-arrow:disabled {
    opacity: 0.4;
    cursor: not-allowed;
  }
  .year-arrow:focus-visible,
  .year-controls input:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }
  .year-controls input {
    width: 4.5rem;
    min-height: 2.75rem;
    padding: 0 0.25rem;
    border: 0;
    border-inline: 1px solid color-mix(in srgb, var(--receipt-cap-ink) 30%, transparent);
    border-radius: 0;
    background: none;
    color: var(--receipt-cap-ink);
    text-align: center;
    font-family: var(--font-mono);
    font-size: var(--text-body);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
  }

  /* Stub 01: Primary mileage hero + completion seal + bill-style dotted ledger rows. */
  .milestone-section {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-6);
    min-width: 0;
  }
  .hero {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .hero-masthead {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-4) var(--space-6);
    min-width: 0;
  }
  .annual-primary {
    min-width: 0;
  }
  .hero-kicker {
    margin: 0 0 var(--space-1);
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  .hero-label {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-heading);
  }
  .hero-figure {
    margin: var(--space-1) 0 0;
    font-size: var(--text-period-hero);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-solid);
    letter-spacing: var(--tracking-tight);
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  .hero-figure .figure-unit {
    font-size: var(--text-recap-unit);
    font-weight: var(--weight-bold);
  }
  .hero-subfacts {
    margin: var(--space-2) 0 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .hero-subfacts.is-empty {
    opacity: 0.72;
  }
  .hero-seal {
    display: flex;
    justify-content: flex-end;
    padding-right: var(--space-2);
  }
  .annual-ledger {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
    gap: var(--space-1) var(--space-8);
    padding-top: var(--space-3);
    border-top: 1px solid var(--border);
    min-width: 0;
  }
  .cumulative {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: 0.25rem 0.625rem;
    padding: var(--space-2) var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
    background: var(--receipt-well);
    font-size: var(--text-small);
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
  }
  .cumulative-counts {
    overflow-wrap: anywhere;
  }
  .cumulative-code {
    margin-right: 0.25rem;
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
  }
  .cumulative strong {
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }

  /* Stub 03: PunchChart (7fr) beside ProvinceMap (5fr) on wide receipt sheets. */
  .analysis-row {
    display: grid;
    grid-template-columns: minmax(0, 7fr) minmax(0, 5fr);
    gap: var(--space-8);
    align-items: stretch;
    min-width: 0;
  }
  @media (max-width: 1023px) {
    .analysis-row {
      grid-template-columns: minmax(0, 1fr);
      gap: var(--space-8);
    }
    .annual-ledger {
      grid-template-columns: minmax(0, 1fr);
      gap: 0;
    }
  }
  .trend-controls {
    display: flex;
    flex-wrap: wrap;
    gap: 0 var(--space-6);
  }
  .trend-body {
    min-height: 19rem;
  }

  /* Stub 04: Calendar */
  .calendar-toolbar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-4);
    font-size: var(--text-small);
  }
  .calendar-body {
    min-width: 0;
  }
  select {
    min-height: 2.75rem;
    border: 1px solid var(--control-border);
    border-radius: var(--radius-control);
    padding: 0.45rem 0.5rem;
    margin-left: 0.3rem;
    background: var(--surface);
  }
  .day-drawer {
    overflow: hidden;
  }
  .day-panel {
    margin-top: var(--space-4);
    padding: var(--space-4);
    border: 1px solid var(--border);
    border-radius: var(--radius-well);
    background: var(--receipt-well);
  }
  .day-title {
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
  }
  .day-list > li + li {
    border-top: 1px dashed var(--perforation-line);
  }
  .day-activity {
    display: block;
    padding: var(--space-3) var(--space-2);
    transition: background-color var(--transition-control);
  }
  .day-activity-row {
    display: grid;
    grid-template-columns: auto minmax(1rem, 1fr) auto;
    align-items: baseline;
    gap: var(--space-2);
  }
  .day-activity-dots {
    border-bottom: 2px dotted var(--leader-line);
    transform: translateY(-0.2rem);
  }
  .day-activity strong {
    font-variant-numeric: tabular-nums;
  }
  @media (hover: hover) {
    .day-activity:hover {
      background: color-mix(in srgb, var(--primary) 6%, transparent);
    }
  }
  .day-height {
    overflow: hidden;
    padding: 3px;
    margin: calc(var(--space-2) - 3px) -3px -3px;
    transition: height 280ms cubic-bezier(0.22, 0.61, 0.36, 1);
  }
  .day-fade {
    animation: day-fade 240ms ease-out both;
    transition: opacity 160ms ease;
  }
  .day-fade.stale {
    opacity: 0.55;
  }
  @keyframes day-fade {
    from {
      opacity: 0;
    }
    to {
      opacity: 1;
    }
  }
  @media (prefers-reduced-motion: reduce) {
    .day-fade {
      animation: none;
    }
  }

  /* Colophon + Mileage Fingerprint Footer */
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .receipt-colophon :global(.colophon-rule) {
    margin-block: 0;
  }
  .statistics-notes {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  summary {
    cursor: pointer;
    color: var(--primary);
    font-weight: var(--weight-medium);
  }
  .notes-content {
    display: grid;
    gap: 0.75rem;
    margin-top: 1rem;
    line-height: var(--line-height-body);
  }
  .mileage-fingerprint {
    display: grid;
    grid-template-columns: repeat(36, minmax(0, 1fr));
    align-items: end;
    gap: clamp(2px, 0.4vw, 5px);
    height: 2.5rem;
    padding-top: var(--space-2);
  }
  .fp-bar {
    display: block;
    width: 100%;
    border-radius: 1px;
    background: var(--foreground);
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

  /* The year switch stays beside the 28px title on phones instead of taking a row of its own. */
  @media (max-width: 639px) {
    .dashboard-page :global(.page-actions) {
      width: auto;
    }
    .hero-masthead {
      grid-template-columns: minmax(0, 1fr) auto;
      align-items: center;
      gap: var(--space-3);
    }
    .hero-seal {
      padding-right: 0;
    }
  }
  @media (max-width: 359px) {
    .hero-masthead {
      grid-template-columns: minmax(0, 1fr);
    }
    .hero-seal {
      justify-content: flex-start;
    }
  }
  @media (max-width: 767px) {
    .trend-body {
      min-height: 16rem;
    }
    .dashboard-page :global(.calendar-card),
    .dashboard-page :global(.calendar-divider) {
      display: none;
    }
    .keyboard-hint {
      display: none;
    }
  }
</style>
