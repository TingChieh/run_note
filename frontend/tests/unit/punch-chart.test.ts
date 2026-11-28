import { describe, expect, it } from 'vitest';
import { buildPunchChartModel } from '../../src/lib/components/punch-chart';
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
    expect(model.peakSummary).toContain('30 km');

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
});
