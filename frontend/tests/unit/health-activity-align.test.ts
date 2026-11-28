import { describe, expect, it } from 'vitest';
import {
  activityHasMissingHealthFields,
  buildActivityQueryWindow,
  computeMissingActivityFill,
  matchHealthCandidates,
} from '../../src/lib/health-activity-align.ts';
import type { Activity } from '../../src/lib/api/activities.ts';
import type { HealthActivityWindowResult } from '../../src/lib/capacitor-health.ts';

function baseActivity(overrides: Partial<Activity> = {}): Activity {
  return {
    id: '11111111-1111-4111-8111-111111111111',
    title: '晨跑 5K',
    activity_date: '2026-11-23',
    timezone: 'Asia/Shanghai',
    started_at: '2026-11-22T23:00:00Z', // 07:00 Asia/Shanghai
    ended_at: '2026-11-22T23:30:00Z', // 07:30 Asia/Shanghai
    distance_m: '5120.000',
    elapsed_seconds: '1800.000',
    timer_seconds: null,
    calories_kcal: null,
    steps: null,
    avg_heart_rate_bpm: null,
    max_heart_rate_bpm: null,
    min_heart_rate_bpm: null,
    avg_pace_seconds_per_km: '351.563',
    temporal_quality: 'complete',
    visibility: 'private',
    allow_shared_route: false,
    quality_summary: {},
    metrics_version: 'gpx-v1',
    has_route: true,
    created_at: '2026-11-23T00:00:00Z',
    ...overrides,
  };
}

describe('health-activity-align: matching, disambiguation, and missing-only fill', () => {
  it('matches an aligned running exercise session within tolerance and prefers running over walking', () => {
    const act = baseActivity();
    const windowResult: HealthActivityWindowResult = {
      status: 'ok',
      grantedMetrics: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
      readOnly: true,
      message: null,
      windowFallback: null,
      exerciseSessions: [
        {
          startTime: '2026-11-22T23:02:00Z',
          endTime: '2026-11-22T23:31:00Z',
          exerciseType: 'running',
          title: '户外跑步',
          distanceMeters: 5210,
          activeCaloriesKcal: 345,
          steps: 4920,
          avgHeartRateBpm: 152,
          maxHeartRateBpm: 176,
        },
        {
          startTime: '2026-11-22T23:01:00Z',
          endTime: '2026-11-22T23:29:00Z',
          exerciseType: 'walking',
          title: '晨间步行',
          distanceMeters: 2100,
          activeCaloriesKcal: 120,
          steps: 2600,
          avgHeartRateBpm: 104,
          maxHeartRateBpm: 118,
        },
      ],
    };

    const aligned = matchHealthCandidates(act, windowResult);
    expect(aligned.candidates).toHaveLength(2);
    expect(aligned.selected?.label).toContain('户外跑步');
    expect(aligned.selected?.confidence).toBe('high');
    expect(aligned.ambiguous).toBe(false);
  });

  it('rejects exercise sessions outside time/duration tolerances', () => {
    const act = baseActivity();
    const windowResult: HealthActivityWindowResult = {
      status: 'ok',
      grantedMetrics: ['exercise_sessions'],
      readOnly: true,
      message: null,
      windowFallback: null,
      exerciseSessions: [
        {
          // 2 hours later -> outside 30/45 min tolerance
          startTime: '2026-11-23T01:00:00Z',
          endTime: '2026-11-23T01:30:00Z',
          exerciseType: 'running',
          title: '延迟跑步',
          distanceMeters: 5000,
          activeCaloriesKcal: 320,
          steps: 4800,
          avgHeartRateBpm: 150,
          maxHeartRateBpm: 170,
        },
        {
          // Starts at same time, but 2.5h long vs 30m activity -> fails duration sanity check
          startTime: '2026-11-22T23:00:00Z',
          endTime: '2026-11-23T01:30:00Z',
          exerciseType: 'running',
          title: '超长跑步',
          distanceMeters: 21000,
          activeCaloriesKcal: 1400,
          steps: 20000,
          avgHeartRateBpm: 155,
          maxHeartRateBpm: 180,
        },
      ],
    };

    const aligned = matchHealthCandidates(act, windowResult);
    expect(aligned.candidates).toEqual([]);
    expect(aligned.selected).toBeNull();
  });

  it('flags ambiguous candidates for explicit user disambiguation when scores are close or date-only', () => {
    const dateOnlyActivity = baseActivity({ started_at: null, ended_at: null });
    const query = buildActivityQueryWindow(dateOnlyActivity);
    expect(query.activityStart).toBeUndefined();

    const aligned = matchHealthCandidates(dateOnlyActivity, {
      status: 'ok',
      grantedMetrics: ['exercise_sessions'],
      readOnly: true,
      message: null,
      windowFallback: {
        // Must NOT be used when timestamps are missing!
        startTime: '2026-11-22T16:00:00Z',
        endTime: '2026-11-23T16:00:00Z',
        distanceMeters: 12000,
        activeCaloriesKcal: 800,
        steps: 14000,
        avgHeartRateBpm: 120,
        maxHeartRateBpm: 170,
      },
      exerciseSessions: [
        {
          startTime: '2026-11-22T23:00:00Z',
          endTime: '2026-11-22T23:30:00Z',
          exerciseType: 'running',
          title: '晨跑',
          distanceMeters: 5000,
          activeCaloriesKcal: 330,
          steps: 4900,
          avgHeartRateBpm: 148,
          maxHeartRateBpm: 171,
        },
        {
          startTime: '2026-11-23T10:30:00Z',
          endTime: '2026-11-23T11:00:00Z',
          exerciseType: 'running',
          title: '夜跑',
          distanceMeters: 6000,
          activeCaloriesKcal: 400,
          steps: 5800,
          avgHeartRateBpm: 154,
          maxHeartRateBpm: 179,
        },
      ],
    });
    expect(aligned.candidates).toHaveLength(2);
    expect(aligned.ambiguous).toBe(true);
    expect(aligned.selected).toBeNull();
  });

  it('falls back to exact activity window samples only when no exercise session matched and timestamps exist', () => {
    const act = baseActivity();
    const aligned = matchHealthCandidates(act, {
      status: 'ok',
      grantedMetrics: ['active_calories', 'steps', 'heart_rate'],
      readOnly: true,
      message: null,
      exerciseSessions: [],
      windowFallback: {
        startTime: act.started_at!,
        endTime: act.ended_at!,
        distanceMeters: 5050,
        activeCaloriesKcal: 340,
        steps: 4850,
        avgHeartRateBpm: 149,
        maxHeartRateBpm: 173,
      },
    });
    expect(aligned.selected?.kind).toBe('window_samples');
    expect(aligned.ambiguous).toBe(false);
  });

  it('fills strictly missing fields, NEVER overwrites GPS distance or existing values, and excludes recovery metrics', () => {
    const routedActivity = baseActivity({
      has_route: true,
      distance_m: '5120.000',
      calories_kcal: 310, // existing -> must stay protected
      steps: null,
      avg_heart_rate_bpm: null,
      max_heart_rate_bpm: null,
    });
    const plan = computeMissingActivityFill(routedActivity, {
      id: 'session-0',
      kind: 'exercise_session',
      confidence: 'high',
      score: 0.95,
      label: '户外跑步',
      reason: '匹配',
      startTime: '2026-11-22T23:00:00Z',
      endTime: '2026-11-22T23:30:00Z',
      startDeltaMinutes: 0,
      distanceMeters: 5400, // MUST NOT overwrite GPS distance!
      activeCaloriesKcal: 360, // MUST NOT overwrite existing 310 kcal!
      steps: 4950,
      avgHeartRateBpm: 151,
      maxHeartRateBpm: 174,
    });

    expect(plan.hasFillable).toBe(true);
    expect(plan.fill).toEqual({
      steps: 4950,
      avg_heart_rate_bpm: 151,
      max_heart_rate_bpm: 174,
    });
    expect(plan.fill.distance_m).toBeUndefined();
    expect(plan.fill.calories_kcal).toBeUndefined();
    expect(plan.protectedRows.map((r) => r.field)).toEqual(['distance_m', 'calories_kcal']);
    expect(plan.protectedRows[0].reason).toContain('GPS');
    // Ensure zero recovery keys exist on fill
    expect(Object.keys(plan.fill)).toEqual(['steps', 'avg_heart_rate_bpm', 'max_heart_rate_bpm']);

    // Activity without route and 0 distance CAN fill distance_m
    const unrouted = baseActivity({ has_route: false, distance_m: '0.000' });
    const unroutedPlan = computeMissingActivityFill(unrouted, {
      id: 'session-1',
      kind: 'exercise_session',
      confidence: 'high',
      score: 0.95,
      label: '室内跑',
      reason: '匹配',
      startTime: '2026-11-22T23:00:00Z',
      endTime: '2026-11-22T23:30:00Z',
      startDeltaMinutes: 0,
      distanceMeters: 4820.4,
      activeCaloriesKcal: 315,
      steps: 4700,
      avgHeartRateBpm: 147,
      maxHeartRateBpm: 169,
    });
    expect(unroutedPlan.fill.distance_m).toBe(4820.4);
    expect(
      activityHasMissingHealthFields(
        baseActivity({
          calories_kcal: 300,
          steps: 5000,
          avg_heart_rate_bpm: 150,
          max_heart_rate_bpm: 170,
        }),
      ),
    ).toBe(false);
  });

  it('skips heart rate candidate values that conflict with existing min/avg/max heart rate', () => {
    const act = baseActivity({ min_heart_rate_bpm: 160, avg_heart_rate_bpm: null, max_heart_rate_bpm: null });
    const plan = computeMissingActivityFill(act, {
      id: 's',
      kind: 'exercise_session',
      confidence: 'high',
      score: 0.9,
      label: '跑步',
      reason: '匹配',
      startTime: '2026-11-22T23:00:00Z',
      endTime: '2026-11-22T23:30:00Z',
      startDeltaMinutes: 0,
      distanceMeters: null,
      activeCaloriesKcal: null,
      steps: 4000,
      avgHeartRateBpm: 145, // < existing min 160 -> skipped
      maxHeartRateBpm: 175, // >= 160 -> allowed
    });
    expect(plan.fill).toEqual({ steps: 4000, max_heart_rate_bpm: 175 });
    expect(plan.skippedInconsistent.length).toBe(1);
  });
});
