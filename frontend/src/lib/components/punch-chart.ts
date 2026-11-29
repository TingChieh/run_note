import { formatDuration, formatPace } from '#lib/api/activities.ts';
import { dashboardDistance } from '#lib/api/dashboard-format.ts';
import type { TrendBucket, Trends } from '#lib/api/statistics.ts';
import { bucketLabel, TREND_LABELS, trendText, trendValue, type TrendMetric } from './trend-chart';

export interface PunchColumn {
  index: number;
  start: string;
  end: string;
  label: string;
  shortLabel: string;
  value: number | null;
  formatted: string;
  readoutText: string;
  bareValue: string;
  blocks: number;
  hasActivity: boolean;
  isPeak: boolean;
  isFastest: boolean;
  isCurrent: boolean;
  isEmpty: boolean;
  isMetricMissing: boolean;
  isZeroValue: boolean;
  isPartial: boolean;
  isFuture: boolean;
  activityCount: number;
  distanceText: string;
  durationText: string;
  paceText: string;
  ariaLabel: string;
}

export interface PunchPacePoint {
  index: number;
  xPct: number;
  yPct: number | null;
  column: PunchColumn;
}

export interface PunchChartModel {
  period: Trends['period'];
  metric: TrendMetric;
  maxBlocks: number;
  columns: PunchColumn[];
  observedCount: number;
  activeCount: number;
  peakIndices: number[];
  bestIndex: number;
  peakSummary: string;
  hasData: boolean;
  hasZeroColumns: boolean;
  hasMissingColumns: boolean;
  hasEmptyColumns: boolean;
  hasMissingFallback: boolean;
  isActiveYear: boolean;
  activeYearLabel: string;
  ariaLabel: string;
  pace: {
    points: PunchPacePoint[];
    path: string;
    validCount: number;
    minSec: number;
    maxSec: number;
    avgSec: number | null;
    avgYPct: number | null;
    minText: string;
    maxText: string;
    avgText: string;
  } | null;
}

const bareNumber = (text: string) => text.replace(/^(.*\d)\s+\S+$/, '$1');

/**
 * Build contiguous SVG path segments across valid pace points without bridging gaps/nulls
 * (matching legacy TrendChart `connectNulls: false`). Only runs of >= 2 adjacent valid points
 * produce a line segment; isolated valid points render solely as dots without bridging lines.
 */
export function buildPacePath(points: readonly PunchPacePoint[]): string {
  const segments: string[] = [];
  let run: PunchPacePoint[] = [];
  const flush = () => {
    if (run.length >= 2) {
      segments.push(
        run.map((pt, i) => `${i === 0 ? 'M' : 'L'} ${pt.xPct.toFixed(2)} ${pt.yPct!.toFixed(2)}`).join(' '),
      );
    }
    run = [];
  };
  for (const pt of points) {
    if (pt.yPct === null) {
      flush();
    } else {
      run.push(pt);
    }
  }
  flush();
  return segments.join(' ');
}

function shortMonthLabel(bucket: TrendBucket, period: Trends['period']): string {
  const [, month, day] = bucket.bucket_start.split('-');
  return period === 'month' ? String(Number(month)) : `${Number(month)}/${Number(day)}`;
}

/**
 * Pure presentation model for PunchChart: transforms server-aggregated trend buckets into
 * stacked punch-card segments (distance/count/duration) or inverted pace profile points.
 * Never fabricates values: zero/null buckets render as empty baseline slots.
 */
export function buildPunchChartModel(
  trends: Trends,
  metric: TrendMetric,
  options: { today?: string; year?: number } = {},
): PunchChartModel {
  const { today, year } = options;
  const buckets = trends.buckets;
  const maxBlocks = trends.period === 'month' ? 10 : 8;
  const values = buckets.map((bucket) => trendValue(bucket, metric));
  const isPace = metric === 'pace';

  const positiveValues = values.filter((v): v is number => v !== null && v > 0);
  const maxValue = positiveValues.length ? Math.max(...positiveValues) : 0;
  const fastestPace = isPace && positiveValues.length ? Math.min(...positiveValues) : null;

  const peakIndices: number[] = [];
  values.forEach((value, idx) => {
    if (value === null || value <= 0) return;
    if (isPace) {
      if (fastestPace !== null && Math.abs(value - fastestPace) < 1e-6) peakIndices.push(idx);
    } else if (maxValue > 0 && Math.abs(value - maxValue) < 1e-6) {
      peakIndices.push(idx);
    }
  });
  const bestIndex = peakIndices[0] ?? -1;

  const columns: PunchColumn[] = buckets.map((bucket, index) => {
    const value = values[index];
    const formatted = trendText(bucket, metric);
    const hasActivity = bucket.activity_count > 0;
    const isEmpty = !hasActivity;
    const isMetricMissing = hasActivity && (value === null || !Number.isFinite(value) || (isPace && value <= 0));
    const isZeroValue = hasActivity && !isMetricMissing && value === 0;
    const isPeak = !isPace && peakIndices.includes(index);
    const isFastest = isPace && peakIndices.includes(index);
    const isCurrent = Boolean(today && bucket.bucket_start <= today && today < bucket.bucket_end);
    const isFuture = Boolean(today && bucket.bucket_start > today);
    const blocks =
      isPace || isEmpty || isMetricMissing || value === null || value <= 0 || maxValue <= 0
        ? 0
        : Math.max(1, Math.min(maxBlocks, Math.round((value / maxValue) * maxBlocks)));
    const label = bucketLabel(bucket, trends.period);
    const shortLabel = shortMonthLabel(bucket, trends.period);
    const distanceText = dashboardDistance(bucket.distance_m);
    const durationText = formatDuration(bucket.duration_sum_seconds);
    const paceText = formatPace(bucket.avg_pace_seconds_per_km);
    const missingReadout = metric === 'duration' ? '耗时未知' : metric === 'pace' ? '配速不可用' : '指标不可用';
    const readoutText = isEmpty ? '无记录' : isMetricMissing ? missingReadout : formatted;
    const metricAriaValue = isEmpty ? '无记录' : isMetricMissing ? '不可用' : formatted;
    const tags = [
      isPeak ? '年度峰值' : '',
      isFastest ? '最快均配' : '',
      isCurrent ? '进行中' : '',
      bucket.is_partial ? '部分周期' : '',
    ].filter(Boolean);
    const ariaLabel = `${label}，${TREND_LABELS[metric]} ${metricAriaValue}，${bucket.activity_count} 次活动，里程 ${distanceText}${tags.length ? `（${tags.join('，')}）` : ''}`;

    return {
      index,
      start: bucket.bucket_start,
      end: bucket.bucket_end,
      label,
      shortLabel,
      value,
      formatted,
      readoutText,
      bareValue: isEmpty || isMetricMissing ? '' : bareNumber(formatted),
      blocks,
      hasActivity,
      isPeak,
      isFastest,
      isCurrent,
      isEmpty,
      isMetricMissing,
      isZeroValue,
      isPartial: bucket.is_partial,
      isFuture,
      activityCount: bucket.activity_count,
      distanceText,
      durationText,
      paceText,
      ariaLabel,
    };
  });

  const observed = columns.filter((col) => !col.isFuture);
  const active = columns.filter((col) => col.hasActivity);
  const resolvedYear = year ?? Number(trends.date_from.slice(0, 4));
  const isActiveYear = Boolean(today && Number(today.slice(0, 4)) === resolvedYear);
  const activeYearLabel =
    isActiveYear && today
      ? `${resolvedYear} 进行中 · 截至 ${today.slice(5, 7)}.${today.slice(8, 10)}`
      : `${resolvedYear} 全年`;

  const peakLabels = peakIndices.map((idx) => columns[idx].label);
  const peakLabelJoined =
    peakLabels.length <= 2 ? peakLabels.join('、') : `${peakLabels.slice(0, 2).join('、')} 等 ${peakLabels.length} 段`;
  const noPeakSummary =
    active.length === 0
      ? `暂无${TREND_LABELS[metric]}记录`
      : metric === 'pace'
        ? '暂无可靠配速'
        : metric === 'duration'
          ? '暂无已知耗时'
          : metric === 'distance'
            ? '里程合计 0 km'
            : `暂无可用${TREND_LABELS[metric]}`;
  const peakSummary =
    bestIndex >= 0
      ? `${isPace ? (peakIndices.length > 1 ? '并列最快' : '最快') : peakIndices.length > 1 ? '并列峰值' : '峰值'} · ${peakLabelJoined} ${columns[bestIndex].formatted}`
      : noPeakSummary;

  const unit = trends.period === 'week' ? '周' : '月';
  const ariaLabel = `每${unit}${TREND_LABELS[metric]}打孔节律图，${peakSummary}，共 ${active.length}/${observed.length || columns.length} ${trends.period === 'week' ? '周' : '个月'}有记录，下方提供完整数据表`;

  let pace: PunchChartModel['pace'] = null;
  if (isPace) {
    const validCols = columns.filter((col) => col.value !== null && col.value > 0);
    // Weighted average across pace-eligible buckets if available; fallback to simple mean of valid bucket paces.
    let eligibleDist = 0;
    let eligibleWeightedSec = 0;
    for (const bucket of buckets) {
      const p = trendValue(bucket, 'pace');
      const d = Number(bucket.pace_eligible_distance_m ?? 0);
      if (p !== null && p > 0 && Number.isFinite(d) && d > 0) {
        eligibleDist += d;
        eligibleWeightedSec += p * d;
      }
    }
    const avgSec =
      eligibleDist > 0
        ? eligibleWeightedSec / eligibleDist
        : validCols.length > 0
          ? validCols.reduce((sum, col) => sum + col.value!, 0) / validCols.length
          : null;

    if (validCols.length > 0) {
      const rawVals = validCols.map((col) => col.value!);
      if (avgSec !== null) rawVals.push(avgSec);
      const rawMin = Math.min(...rawVals);
      const rawMax = Math.max(...rawVals);
      const pad = rawMax - rawMin < 10 ? 15 : Math.max(8, (rawMax - rawMin) * 0.18);
      const minSec = Math.max(1, rawMin - pad);
      const maxSec = rawMax + pad;
      const span = Math.max(10, maxSec - minSec);
      const n = columns.length;
      const points: PunchPacePoint[] = columns.map((column, i) => ({
        index: i,
        xPct: n <= 1 ? 50 : ((i + 0.5) / n) * 100,
        // Inverted Y: faster (smaller sec/km) sits higher (closer to 12%).
        yPct: column.value === null || column.value <= 0 ? null : 14 + ((column.value - minSec) / span) * 72,
        column,
      }));
      const avgYPct = avgSec === null ? null : 14 + ((avgSec - minSec) / span) * 72;
      pace = {
        points,
        path: buildPacePath(points),
        validCount: validCols.length,
        minSec,
        maxSec,
        avgSec,
        avgYPct,
        minText: formatPace(minSec).replace(/ \/km$/, ''),
        maxText: formatPace(maxSec).replace(/ \/km$/, ''),
        avgText: avgSec === null ? '—' : formatPace(avgSec),
      };
    } else {
      pace = {
        points: [],
        path: '',
        validCount: 0,
        minSec: 0,
        maxSec: 0,
        avgSec: null,
        avgYPct: null,
        minText: '—',
        maxText: '—',
        avgText: '—',
      };
    }
  }

  return {
    period: trends.period,
    metric,
    maxBlocks,
    columns,
    observedCount: observed.length,
    activeCount: active.length,
    peakIndices,
    bestIndex,
    peakSummary,
    hasData: active.length > 0,
    hasZeroColumns: columns.some((col) => col.isZeroValue),
    hasMissingColumns: columns.some((col) => col.isMetricMissing),
    hasEmptyColumns: columns.some((col) => col.isEmpty),
    hasMissingFallback: buckets.some((b) => trendText(b, 'duration') === '—' || trendText(b, 'pace') === '—'),
    isActiveYear,
    activeYearLabel,
    ariaLabel,
    pace,
  };
}
