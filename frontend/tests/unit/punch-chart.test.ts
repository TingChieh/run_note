import { describe, expect, it } from 'vitest';
import { buildPacePath, buildPunchChartModel } from '../../src/lib/components/punch-chart';
import type { TrendBucket, Trends } from '../../src/lib/api/statistics';

const bucket = (
  start: string,
  end: string,
  count: number,
  distance: string,
  duration: number | null,
  pace: string | null,
  partial = false,
): TrendBucket =>
  ({
    bucket_start: start,
    bucket_end: end,
    is_partial: partial,
    activity_count: count,
    distance_m: distance,
    duration_sum_seconds: duration,
    known_duration_count: duration === null ? 0 : count,
    missing_duration_count: duration === null ? count : 0,
    activity_days: count,
    pace_eligible_count: pace === null ? 0 : count,
    pace_eligible_distance_m: pace === null ? '0' : distance,
    avg_pace_seconds_per_km: pace,
    quality_warning_count: 0,
    date_assignment: 'activity_local_date',
  }) as TrendBucket;

const monthlyTrends: Trends = {
  period: 'month',
  date_from: '2026-01-01',
  date_to: '2026-05-01',
  week_start: 'monday',
  date_assignment: 'activity_local_date',
  buckets: [
    bucket('2026-01-01', '2026-02-01', 2, '15000.000', 5250, '350.000'),
    bucket('2026-02-01', '2026-03-01', 0, '0', null, null),
    bucket('2026-03-01', '2026-04-01', 4, '30000.000', 9600, '320.000'),
    bucket('2026-04-01', '2026-05-01', 1, '6000.000', 2160, '360.000'),
  ],
};

describe('buildPunchChartModel', () => {
  it('computes 10-segment monthly punch stacks with peak emphasis, empty baseline, and active-year marker', () => {
    const model = buildPunchChartModel(monthlyTrends, 'distance', { today: '2026-04-17', year: 2026 });
    expect(model.maxBlocks).toBe(10);
    expect(model.isActiveYear).toBe(true);
    expect(model.activeYearLabel).toBe('2026 进行中 · 截至 04.17');
    expect(model.activeCount).toBe(3);
    expect(model.observedCount).toBe(4);
    expect(model.peakIndices).toEqual([2]);
    expect(model.peakSummary).toContain('3月');
    expect(model.peakSummary).toContain('30.0 km');

    const [jan, feb, mar, apr] = model.columns;
    expect(jan.blocks).toBe(5);
    expect(jan.isPeak).toBe(false);
    expect(feb.blocks).toBe(0);
    expect(feb.isEmpty).toBe(true);
    expect(mar.blocks).toBe(10);
    expect(mar.isPeak).toBe(true);
    expect(apr.blocks).toBe(2);
    expect(apr.isCurrent).toBe(true);
    expect(model.hasMissingFallback).toBe(true);
  });

  it('tracks tied peaks and marks completed past years as full year', () => {
    const tied: Trends = {
      ...monthlyTrends,
      date_from: '2025-01-01',
      date_to: '2025-04-01',
      buckets: [
        bucket('2025-01-01', '2025-02-01', 3, '20000.000', 7000, '350.000'),
        bucket('2025-02-01', '2025-03-01', 3, '20000.000', 6800, '340.000'),
      ],
    };
    const model = buildPunchChartModel(tied, 'distance', { today: '2026-11-28', year: 2025 });
    expect(model.isActiveYear).toBe(false);
    expect(model.activeYearLabel).toBe('2025 全年');
    expect(model.peakIndices).toEqual([0, 1]);
    expect(model.peakSummary).toContain('并列峰值');
    expect(model.columns.every((col) => !col.isCurrent)).toBe(true);
  });

  it('uses 8-segment micro stacks for weekly period and distinguishes today from clipped is_partial', () => {
    const weekly: Trends = {
      period: 'week',
      date_from: '2025-01-01',
      date_to: '2026-01-01',
      week_start: 'monday',
      date_assignment: 'activity_local_date',
      buckets: [
        bucket('2025-01-01', '2025-01-06', 1, '5000.000', 1800, '360.000', true),
        bucket('2025-12-22', '2025-12-29', 2, '10000.000', 3500, '350.000', false),
        bucket('2025-12-29', '2026-01-01', 1, '5000.000', 1800, '360.000', true),
      ],
    };
    const model = buildPunchChartModel(weekly, 'distance', { today: '2025-12-30', year: 2025 });
    expect(model.maxBlocks).toBe(8);
    expect(model.columns.map((c) => c.isCurrent)).toEqual([false, false, true]);
    expect(model.columns[1].blocks).toBe(8);
    expect(model.columns[0].blocks).toBe(4);
  });

  it('builds an inverted pace profile where faster pace sits higher and nulls stay gaps', () => {
    const model = buildPunchChartModel(monthlyTrends, 'pace', { today: '2026-04-17', year: 2026 });
    expect(model.pace).not.toBeNull();
    expect(model.pace!.validCount).toBe(3);
    expect(model.peakIndices).toEqual([2]);
    expect(model.columns[2].isFastest).toBe(true);
    expect(model.pace!.points[1].yPct).toBeNull();
    // 320 s/km (faster) must sit higher (smaller yPct) than 360 s/km (slower).
    expect(model.pace!.points[2].yPct!).toBeLessThan(model.pace!.points[3].yPct!);
  });

  it('distinguishes zero-distance activities, missing metrics, and truly empty periods', () => {
    const mixed: Trends = {
      period: 'month',
      date_from: '2026-01-01',
      date_to: '2026-05-01',
      week_start: 'monday',
      date_assignment: 'activity_local_date',
      buckets: [
        // 1 zero-distance activity (no duration, no pace)
        bucket('2026-01-01', '2026-02-01', 1, '0', null, null),
        // Truly empty period (0 activities)
        bucket('2026-02-01', '2026-03-01', 0, '0', null, null),
        // 1 activity with distance but unknown duration and no reliable pace
        bucket('2026-03-01', '2026-04-01', 1, '5123.456', null, null),
        // 2 complete activities
        bucket('2026-04-01', '2026-05-01', 2, '10246.912', 3600, '351.3'),
      ],
    };

    const dist = buildPunchChartModel(mixed, 'distance', { today: '2026-01-15', year: 2026 });
    // Active count tracks activity_count > 0 (Jan, Mar, Apr), not distance > 0.
    expect(dist.activeCount).toBe(3);
    expect(dist.hasZeroColumns).toBe(true);
    expect(dist.hasMissingColumns).toBe(false);
    expect(dist.hasEmptyColumns).toBe(true);
    expect(dist.columns[0].hasActivity).toBe(true);
    expect(dist.columns[0].isEmpty).toBe(false);
    expect(dist.columns[0].isZeroValue).toBe(true);
    expect(dist.columns[0].isMetricMissing).toBe(false);
    expect(dist.columns[0].blocks).toBe(0);
    expect(dist.columns[0].readoutText).toBe('0.0 km');
    expect(dist.columns[0].ariaLabel).toBe('1月，距离 0.0 km，1 次活动，里程 0.0 km（进行中）');
    expect(dist.columns[0].ariaLabel).not.toContain('无记录');

    expect(dist.columns[1].hasActivity).toBe(false);
    expect(dist.columns[1].isEmpty).toBe(true);
    expect(dist.columns[1].isZeroValue).toBe(false);
    expect(dist.columns[1].isMetricMissing).toBe(false);
    expect(dist.columns[1].readoutText).toBe('无记录');
    expect(dist.columns[1].ariaLabel).toBe('2月，距离 无记录，0 次活动，里程 0.0 km');

    const dur = buildPunchChartModel(mixed, 'duration', { today: '2026-04-17', year: 2026 });
    expect(dur.activeCount).toBe(3);
    expect(dur.columns[2].hasActivity).toBe(true);
    expect(dur.columns[2].isEmpty).toBe(false);
    expect(dur.columns[2].isMetricMissing).toBe(true);
    expect(dur.columns[2].readoutText).toBe('耗时未知');
    expect(dur.columns[2].ariaLabel).toBe('3月，已知耗时 不可用，1 次活动，里程 5.1 km');
    expect(dur.columns[2].ariaLabel).not.toContain('无记录');
    expect(dur.columns[1].readoutText).toBe('无记录');
    expect(dur.columns[1].ariaLabel).toBe('2月，已知耗时 无记录，0 次活动，里程 0.0 km');

    const pace = buildPunchChartModel(mixed, 'pace', { today: '2026-04-17', year: 2026 });
    expect(pace.activeCount).toBe(3);
    expect(pace.pace!.validCount).toBe(1);
    expect(pace.columns[2].hasActivity).toBe(true);
    expect(pace.columns[2].isEmpty).toBe(false);
    expect(pace.columns[2].isMetricMissing).toBe(true);
    expect(pace.columns[2].readoutText).toBe('配速不可用');
    expect(pace.columns[2].ariaLabel).toBe('3月，可靠配速 不可用，1 次活动，里程 5.1 km');
    expect(pace.columns[2].ariaLabel).not.toContain('无记录');
    expect(pace.columns[1].readoutText).toBe('无记录');
    expect(pace.columns[1].ariaLabel).toBe('2月，可靠配速 无记录，0 次活动，里程 0.0 km');

    // When only zero-distance activity exists in the whole year, activeCount stays 1 and summary avoids "无记录".
    const zeroOnly: Trends = {
      ...mixed,
      buckets: [
        bucket('2026-01-01', '2026-02-01', 1, '0', null, null),
        bucket('2026-02-01', '2026-03-01', 0, '0', null, null),
      ],
    };
    const zeroDist = buildPunchChartModel(zeroOnly, 'distance', { today: '2026-01-15', year: 2026 });
    expect(zeroDist.activeCount).toBe(1);
    expect(zeroDist.hasData).toBe(true);
    expect(zeroDist.peakSummary).toBe('里程合计 0 km');
    expect(zeroDist.ariaLabel).toContain('共 1/1 个月有记录');
    const zeroPace = buildPunchChartModel(zeroOnly, 'pace', { today: '2026-01-15', year: 2026 });
    expect(zeroPace.activeCount).toBe(1);
    expect(zeroPace.hasMissingColumns).toBe(true);
    expect(zeroPace.peakSummary).toBe('暂无可靠配速');
  });

  it('breaks the pace SVG path across missing periods instead of bridging gaps (connectNulls: false)', () => {
    const gapped: Trends = {
      period: 'month',
      date_from: '2026-01-01',
      date_to: '2026-09-01',
      week_start: 'monday',
      date_assignment: 'activity_local_date',
      buckets: [
        bucket('2026-01-01', '2026-02-01', 0, '0', null, null), // leading null
        bucket('2026-02-01', '2026-03-01', 2, '10000', 3500, '350'), // valid #1
        bucket('2026-03-01', '2026-04-01', 2, '10000', 3400, '340'), // valid #2 -> connects to #1
        bucket('2026-04-01', '2026-05-01', 1, '5000', null, null), // interior missing pace -> breaks line
        bucket('2026-05-01', '2026-06-01', 2, '10000', 3300, '330'), // valid #3
        bucket('2026-06-01', '2026-07-01', 2, '10000', 3200, '320'), // valid #4 -> connects to #3
        bucket('2026-07-01', '2026-08-01', 0, '0', null, null), // gap -> breaks line
        bucket('2026-08-01', '2026-09-01', 1, '5000', 1750, '350'), // isolated valid trailing point (no line)
      ],
    };
    const model = buildPunchChartModel(gapped, 'pace', { today: '2026-10-01', year: 2026 });
    expect(model.pace).not.toBeNull();
    expect(model.hasMissingColumns).toBe(true);
    const segments = model.pace!.path.split(/(?=M )/).map((s) => s.trim());
    // Exactly two M..L segments (Feb->Mar and May->Jun); isolated Aug produces no bridge line.
    expect(segments).toHaveLength(2);
    expect(segments[0]).toMatch(/^M [\d.]+ [\d.]+ L [\d.]+ [\d.]+$/);
    expect(segments[1]).toMatch(/^M [\d.]+ [\d.]+ L [\d.]+ [\d.]+$/);
    // Verify no segment bridges an isolated pair separated by a null.
    const isolatedOnly = buildPacePath([
      model.pace!.points[1],
      model.pace!.points[3], // null
      model.pace!.points[4],
    ]);
    expect(isolatedOnly).toBe('');
  });
});
