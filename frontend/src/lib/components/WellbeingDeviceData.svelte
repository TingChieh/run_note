<script lang="ts">
  import { onMount } from 'svelte';
  import FeedbackState from './FeedbackState.svelte';
  import LedgerRow from './LedgerRow.svelte';
  import PageSkeleton from './PageSkeleton.svelte';
  import Stamp from './Stamp.svelte';
  import { deviceHeadline, deviceMetrics } from './wellbeing-device-metrics.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    HealthSyncError,
    readHealthDailySummaries,
    readHealthSyncSettings,
    type HealthDailySummaryRow,
    type HealthSyncSettings,
  } from '#lib/api/health-sync.ts';
  import { dateLabel, dateTimeLabel } from '#lib/api/wellbeing.ts';
  import { useViewContext } from '#lib/view-context.ts';
  // Read-only: the daily summaries the owner chose to upload from the Android app. The browser never reads device health data.
  // `embedded`: shown inside Settings → 目标与隐私, whose health panel already gives the title, upload state and controls.
  let {
    timezone,
    embedded = false,
    onauthrequired,
  }: { timezone: string; embedded?: boolean; onauthrequired?: () => void } = $props();
  const view = useViewContext();
  const PAGE = 30;
  let settings = $state<HealthSyncSettings | null>(null);
  let days = $state<HealthDailySummaryRow[]>([]);
  let total = $state(0);
  let loading = $state(true);
  let loadingMore = $state(false);
  let message = $state('');
  let moreMessage = $state('');
  let disposed = false;
  let token = 0;

  const stateLine = $derived(
    settings
      ? [
          settings.enabled ? '上传已开启' : '上传已关闭',
          `已保存 ${settings.stored_days} 天`,
          ...(settings.last_synced_at ? [`最近上传 ${dateTimeLabel(settings.last_synced_at, timezone)}`] : []),
        ].join(' · ')
      : '',
  );

  function failure(cause: unknown, fallback: string): string | null {
    if (cause instanceof HealthSyncError && cause.status === 401) {
      disposed = true;
      token++;
      days = [];
      settings = null;
      if (onauthrequired) onauthrequired();
      else redirectToLogin('expired');
      return null;
    }
    return cause instanceof Error ? cause.message : fallback;
  }
  async function load() {
    const mine = ++token;
    loading = true;
    loadingMore = false;
    message = '';
    moreMessage = '';
    try {
      const [state, list] = await Promise.all([readHealthSyncSettings(), readHealthDailySummaries({ limit: PAGE })]);
      if (disposed || mine !== token) return;
      settings = state;
      days = list.items;
      total = list.total;
    } catch (cause) {
      if (disposed || mine !== token) return;
      const text = failure(cause, '读取失败，请稍后重试');
      if (text !== null) message = text;
    } finally {
      if (!disposed && mine === token) loading = false;
    }
  }
  async function more() {
    if (loadingMore) return;
    const mine = token;
    loadingMore = true;
    moreMessage = '';
    try {
      const list = await readHealthDailySummaries({ limit: PAGE, offset: days.length });
      if (disposed || mine !== token) return;
      // An upload between two pages shifts the offset: never list a date twice.
      const seen = new Set(days.map((day) => day.summary_date));
      const fresh = list.items.filter((day) => !seen.has(day.summary_date));
      days = [...days, ...fresh];
      total = fresh.length ? list.total : days.length;
    } catch (cause) {
      if (disposed || mine !== token) return;
      const text = failure(cause, '读取失败，请稍后重试');
      if (text !== null) moreMessage = text;
    } finally {
      if (!disposed && mine === token) loadingMore = false;
    }
  }
  onMount(() => {
    void load();
    return () => {
      disposed = true;
      token++;
      days = [];
      settings = null;
    };
  });
</script>

<section
  class="device"
  aria-labelledby={embedded ? undefined : 'device-data-title'}
  aria-label={embedded ? '已上传的每日健康汇总' : undefined}
  data-testid="wellbeing-device-data"
>
  {#if !embedded}
    <div class="head">
      <h2 id="device-data-title">设备健康汇总</h2>
      <Stamp variant="badge" tone="muted" value="只读" />
    </div>
    <p class="hint">这里只显示你在 Android 应用里主动上传的每日汇总。网页不读取设备上的健康数据。</p>
  {/if}

  {#if loading && !settings}<PageSkeleton title="正在读取设备健康汇总…" />{/if}
  {#if message}<div data-testid="wellbeing-device-error">
      <FeedbackState kind="error" title={message}>
        <button type="button" class="button-secondary" onclick={() => void load()} aria-label="重试读取设备健康汇总"
          >重试</button
        >
      </FeedbackState>
    </div>{/if}

  {#if settings && !message}
    {#if !embedded}<p class="state" data-testid="wellbeing-device-state">{stateLine}</p>{/if}
    {#if !days.length}
      <div data-testid="wellbeing-device-empty">
        <FeedbackState kind="empty" title="还没有上传过健康汇总">
          <p>
            {settings.enabled
              ? '在 Android 应用的“数据与隐私”里对某一天点“上传这一天的汇总”，之后会显示在这里。'
              : '需要在 Android 应用的“数据与隐私”里开启上传，并手动上传某一天的汇总。'}
          </p>
        </FeedbackState>
      </div>
    {:else}
      <ul class="days">
        {#each days as day, index (day.summary_date)}
          <li data-testid="wellbeing-device-day" data-date={day.summary_date}>
            <details open={index === 0}>
              <summary>
                <span class="date">{dateLabel(day.summary_date)}</span>
                <span class="headline">{deviceHeadline(day)}</span>
              </summary>
              <dl class="metrics">
                {#each deviceMetrics(day) as metric (metric.key)}
                  <LedgerRow as="dl" label={metric.label} value={metric.value} wrap />
                {/each}
              </dl>
              <p class="meta">时区 {day.timezone} · 更新于 {dateTimeLabel(day.updated_at, timezone)}</p>
            </details>
          </li>
        {/each}
      </ul>
      {#if days.length < total}
        <button type="button" class="button-secondary more" disabled={loadingMore} onclick={() => void more()}>
          {loadingMore ? '读取中…' : '显示更早的日期'}
        </button>
      {/if}
      {#if moreMessage}<FeedbackState kind="error" title={moreMessage} />{/if}
    {/if}
    {#if !embedded}
      <p class="manage">
        <a href={`${view.href('/settings/preferences')}#device-health`}>管理上传与删除</a>
      </p>
    {/if}
  {/if}
</section>

<style>
  .device {
    display: grid;
    gap: var(--space-3);
    min-width: 0;
  }
  .head {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
  }
  h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    letter-spacing: 0;
  }
  .hint,
  .meta,
  .headline {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .state {
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .days {
    margin: 0;
    padding: 0;
    list-style: none;
  }
  .days > li {
    border-top: 1px solid var(--border);
  }
  summary {
    padding-block: var(--space-3);
    cursor: pointer;
  }
  summary:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .date {
    font-weight: var(--weight-semibold);
    font-variant-numeric: tabular-nums;
  }
  .headline {
    margin-left: var(--space-2);
    font-variant-numeric: tabular-nums;
  }
  .metrics {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 18rem), 1fr));
    column-gap: var(--space-8);
    margin: 0;
  }
  .meta {
    padding-block: var(--space-2) var(--space-3);
  }
  .more {
    justify-self: start;
  }
  .manage a {
    display: inline-flex;
    align-items: center;
    min-height: 2.75rem;
    color: var(--primary);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    text-decoration: underline;
  }
</style>
