import { describe, expect, it, vi } from 'vitest';
import {
  clearHealthGrantHistory,
  createHealthClient,
  formatSleepClock,
  formatSleepMinutes,
  HEALTH_METRICS,
  normalizeMetrics,
  parseDailyAggregateItem,
  parseSleepSession,
  sanitizeHealthLog,
  type GrantHistoryStore,
  type HealthMetricId,
} from '../../src/lib/capacitor-health.ts';
import type { CapacitorHealthDataPlugin, CapacitorWindowRuntime } from '../../src/lib/capacitor-env.ts';

function memoryGrantStore(): GrantHistoryStore {
  const map = new Map<string, { requested: boolean; previouslyGranted: HealthMetricId[] }>();
  return {
    read: (key) => map.get(key) ?? { requested: false, previouslyGranted: [] },
    write: (key, state) => {
      map.set(key, state);
    },
    clear: (key) => {
      if (key) map.delete(key);
      else map.clear();
    },
  };
}

function makeNativeWindow(
  plugin: CapacitorHealthDataPlugin,
  platform: 'android' | 'ios' = 'android',
): Window & { Capacitor?: CapacitorWindowRuntime } {
  return {
    Capacitor: {
      isNativePlatform: () => true,
      getPlatform: () => platform,
      Plugins: { HealthData: plugin },
    },
  } as unknown as Window & { Capacitor?: CapacitorWindowRuntime };
}

describe('capacitor-health unified read-only interface (12 metrics)', () => {
  it('exposes the exact 12 approved read-only health metric ids', () => {
    expect(HEALTH_METRICS).toEqual([
      'steps',
      'distance',
      'active_calories',
      'heart_rate',
      'resting_heart_rate',
      'sleep',
      'exercise_sessions',
      'heart_rate_variability',
      'oxygen_saturation',
      'vo2_max',
      'weight',
      'body_fat',
    ]);
    expect(HEALTH_METRICS).toHaveLength(12);
  });

  it('degrades cleanly to web_unavailable outside native Capacitor', async () => {
    const client = createHealthClient({ windowRef: {} as Window, grantStore: memoryGrantStore() });
    expect(client.platform).toBe('web');
    const availability = await client.getAvailability();
    expect(availability.available).toBe(false);
    expect(availability.status).toBe('web_unavailable');
    expect(availability.readOnly).toBe(true);
    const summary = await client.readSummary();
    expect(summary.status).toBe('unsupported');
    const daily = await client.readDailyAggregates();
    expect(daily.status).toBe('unsupported');
  });

  it('handles provider_update_required and unsupported device states on Android', async () => {
    const updateClient = createHealthClient({
      windowRef: makeNativeWindow({
        getAvailability: async () => ({
          available: false,
          status: 'provider_update_required',
          platform: 'android',
          reason: '需要安装 Health Connect',
        }),
        openSettings: async () => ({ opened: true }),
      }),
      grantStore: memoryGrantStore(),
    });
    const avail = await updateClient.getAvailability();
    expect(avail.available).toBe(false);
    expect(avail.status).toBe('provider_update_required');
    expect(avail.reason).toContain('Health Connect');
    expect(await updateClient.openSettings()).toBe(true);

    const unsupportedClient = createHealthClient({
      windowRef: makeNativeWindow({
        getAvailability: async () => ({
          available: false,
          status: 'unsupported',
          platform: 'android',
          reason: '系统版本不支持',
        }),
      }),
      grantStore: memoryGrantStore(),
    });
    expect((await unsupportedClient.getAvailability()).status).toBe('unsupported');
  });

  it('tracks not_requested, granted, partial, denied, and revoked permission states across all 12 metrics', async () => {
    const grantStore = memoryGrantStore();
    let currentGranted: HealthMetricId[] = [];
    const plugin: CapacitorHealthDataPlugin = {
      getAvailability: async () => ({ available: true, status: 'available', platform: 'android' }),
      checkPermissions: async ({ metrics } = {}) => ({
        status: currentGranted.length ? 'granted' : 'denied',
        granted: currentGranted,
        denied: (metrics ?? HEALTH_METRICS).filter((m) => !currentGranted.includes(m as HealthMetricId)),
      }),
      requestPermissions: async () => ({
        status: currentGranted.length ? 'granted' : 'denied',
        granted: currentGranted,
        denied: HEALTH_METRICS.filter((m) => !currentGranted.includes(m)),
      }),
      readSummary: async () => ({
        status: currentGranted.length ? 'ok' : 'denied',
        grantedMetrics: currentGranted,
        windowStart: '2026-11-16T00:00:00Z',
        windowEnd: '2026-11-23T00:00:00Z',
        metrics: {
          steps: 18420,
          distanceMeters: 14250.5,
          activeCaloriesKcal: 860,
          heartRate: { avgBpm: 148, minBpm: 112, maxBpm: 174, sampleCount: 42 },
          restingHeartRateBpm: 54,
          sleepMinutes: 455,
          sleepDetail: {
            bedtime: '2026-11-22T15:00:00Z',
            wakeTime: '2026-11-22T23:00:00Z',
            inBedMinutes: 480,
            totalSleepMinutes: 455,
            efficiencyPct: 94.8,
            hasStages: true,
            stages: {
              awakeMinutes: 15,
              awakeInBedMinutes: 10,
              lightMinutes: 220,
              deepMinutes: 130,
              remMinutes: 105,
            },
          },
          hrvRmssdMs: 52.4,
          oxygenSaturationPct: 98.2,
          vo2MaxMlKgMin: 51.3,
          weightKg: 67.8,
          bodyFatPct: 14.9,
          exerciseSessionsCount: 4,
        },
      }),
    };

    const client = createHealthClient({
      accountKey: 'user-a',
      windowRef: makeNativeWindow(plugin, 'android'),
      grantStore,
    });

    expect((await client.checkPermissions()).status).toBe('not_requested');

    const denied = await client.requestPermissions();
    expect(denied.status).toBe('denied');
    expect(denied.granted).toEqual([]);

    currentGranted = ['steps', 'heart_rate', 'heart_rate_variability'];
    const partial = await client.requestPermissions();
    expect(partial.status).toBe('partial');
    expect(partial.granted).toEqual(['steps', 'heart_rate', 'heart_rate_variability']);

    currentGranted = [...HEALTH_METRICS];
    const granted = await client.requestPermissions();
    expect(granted.status).toBe('granted');
    const summary = await client.readSummary();
    expect(summary.status).toBe('ok');
    expect(summary.metrics.steps).toBe(18420);
    expect(summary.metrics.heartRate?.avgBpm).toBe(148);
    expect(summary.metrics.sleepMinutes).toBe(455);
    expect(summary.metrics.sleepDetail?.efficiencyPct).toBe(94.8);
    expect(summary.metrics.sleepDetail?.stages.deepMinutes).toBe(130);
    expect(summary.metrics.hrvRmssdMs).toBe(52.4);
    expect(summary.metrics.oxygenSaturationPct).toBe(98.2);
    expect(summary.metrics.vo2MaxMlKgMin).toBe(51.3);
    expect(summary.metrics.weightKg).toBe(67.8);
    expect(summary.metrics.bodyFatPct).toBe(14.9);
    expect(summary.metrics.exerciseSessionsCount).toBe(4);

    currentGranted = [];
    const revoked = await client.checkPermissions();
    expect(revoked.status).toBe('revoked');
    expect(revoked.revoked).toEqual([...HEALTH_METRICS]);
    const readAfterRevoke = await client.readSummary();
    expect(readAfterRevoke.status).toBe('revoked');

    clearHealthGrantHistory('user-a', grantStore);
    expect((await client.checkPermissions()).status).toBe('not_requested');
  });

  it('parses sleep stages truthfully and keeps efficiency null when stages are absent', () => {
    const partialSleep = parseSleepSession({
      bedtime: '2026-11-22T15:00:00Z',
      wakeTime: '2026-11-22T22:30:00Z',
      inBedMinutes: 450,
      totalSleepMinutes: 450,
      efficiencyPct: 99, // Must be ignored when hasStages is false
      hasStages: false,
      stages: {},
    });
    expect(partialSleep).not.toBeNull();
    expect(partialSleep?.hasStages).toBe(false);
    expect(partialSleep?.efficiencyPct).toBeNull();
    expect(formatSleepClock('2026-11-22T15:00:00Z', 'Asia/Shanghai')).toBe('23:00');
  });

  it('whitelists daily aggregate items and strips raw samples, GPS, routes, and exercise payloads', async () => {
    const clean = parseDailyAggregateItem({
      summary_date: '2026-11-22',
      timezone: 'Asia/Shanghai',
      steps: 10200,
      sleep_deep_minutes: 115,
      hrv_rmssd_ms: 53.25,
      raw_samples: [140, 150],
      gps_route: [[121.4, 31.2]],
      exercise_sessions: [{ title: 'Run' }],
    });
    expect(clean).toEqual({
      summary_date: '2026-11-22',
      timezone: 'Asia/Shanghai',
      steps: 10200,
      sleep_deep_minutes: 115,
      hrv_rmssd_ms: 53.25,
    });
    expect(parseDailyAggregateItem({ summary_date: '2026-11-22', timezone: 'Asia/Shanghai' })).toBeNull();

    const plugin: CapacitorHealthDataPlugin = {
      readDailyAggregates: async () => ({
        status: 'ok',
        timezone: 'Asia/Shanghai',
        grantedMetrics: ['steps', 'sleep'],
        days: [
          {
            summary_date: '2026-11-22',
            timezone: 'Asia/Shanghai',
            steps: 9800,
            sleep_minutes: 420,
            raw_samples: [120],
          },
        ],
      }),
    };
    const client = createHealthClient({ windowRef: makeNativeWindow(plugin), grantStore: memoryGrantStore() });
    const result = await client.readDailyAggregates({ timezone: 'Asia/Shanghai' });
    expect(result.status).toBe('ok');
    expect(result.days).toEqual([
      {
        summary_date: '2026-11-22',
        timezone: 'Asia/Shanghai',
        steps: 9800,
        sleep_minutes: 420,
      },
    ]);
  });

  it('distinguishes empty health data from denied or error and supports future iOS platform', async () => {
    const plugin: CapacitorHealthDataPlugin = {
      getAvailability: async () => ({ available: true, status: 'available', platform: 'ios' }),
      checkPermissions: async () => ({ status: 'granted', granted: [...HEALTH_METRICS], denied: [] }),
      readSummary: async () => ({
        status: 'empty',
        grantedMetrics: [...HEALTH_METRICS],
        metrics: {},
      }),
    };
    const iosClient = createHealthClient({
      windowRef: makeNativeWindow(plugin, 'ios'),
      grantStore: memoryGrantStore(),
    });
    expect(iosClient.platform).toBe('ios');
    const avail = await iosClient.getAvailability();
    expect(avail.platform).toBe('ios');
    const result = await iosClient.readSummary();
    expect(result.status).toBe('empty');
    expect(result.readOnly).toBe(true);
  });

  it('normalizes metrics, formats sleep, and sanitizes diagnostic logs without raw values', () => {
    expect(normalizeMetrics(['steps', 'unknown', 'steps', 'vo2_max'])).toEqual(['steps', 'vo2_max']);
    expect(formatSleepMinutes(455)).toBe('7.6 小时');
    expect(formatSleepMinutes(420)).toBe('7 小时');
    expect(formatSleepMinutes(45)).toBe('45 分钟');
    expect(formatSleepMinutes(null)).toBe('—');
    const line = sanitizeHealthLog({
      action: 'readSummary',
      platform: 'android',
      status: 'ok',
      grantedCount: 12,
      deniedCount: 0,
    });
    expect(line).toBe('health:android:readSummary:ok(g=12,d=0)');
    expect(vi).toBeDefined();
  });
});
