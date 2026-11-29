import { expect, test, type Page } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';
import { openAccountMenu } from '../fixtures/top-navigation.ts';

const SYNTH_ACTIVITY_1 = {
  id: '11111111-1111-4111-8111-111111111111',
  title: '合成河畔晨跑 5K',
  notes: '',
  category: '路跑',
  tags: ['轻松跑'],
  activity_date: '2026-11-22',
  timezone: 'Asia/Shanghai',
  started_at: '2026-11-21T23:00:00Z',
  ended_at: '2026-11-21T23:28:00Z',
  distance_m: '5120.000',
  elapsed_seconds: '1680.000',
  timer_seconds: null,
  calories_kcal: 330,
  steps: 4950,
  avg_heart_rate_bpm: 146,
  max_heart_rate_bpm: 165,
  min_heart_rate_bpm: 118,
  avg_pace_seconds_per_km: '328.000',
  temporal_quality: 'complete',
  visibility: 'public',
  allow_shared_route: false,
  quality_summary: {},
  metrics_version: 'gpx-v1',
  has_route: true,
  created_at: '2026-11-22T00:00:00Z',
  updated_at: '2026-11-22T00:05:00Z',
};

const SYNTH_ACTIVITY_2 = {
  ...SYNTH_ACTIVITY_1,
  id: '22222222-2222-4222-8222-222222222222',
  title: '合成操场间歇跑 8K',
  activity_date: '2026-11-23',
  distance_m: '8040.000',
  elapsed_seconds: '2480.000',
  avg_pace_seconds_per_km: '308.000',
  has_route: false,
  created_at: '2026-11-23T00:00:00Z',
  updated_at: '2026-11-23T00:05:00Z',
};

async function installMockHealthBridge(
  page: Page,
  config: {
    platform?: 'android' | 'ios';
    availabilityStatus: 'available' | 'provider_update_required' | 'unsupported';
    initialGranted?: string[];
    onRequestGranted?: string[];
    summaryStatus?: 'ok' | 'empty' | 'denied';
    sleepMode?: 'staged' | 'partial' | 'empty';
    withAppPlugin?: boolean;
    exerciseSessions?: Array<{
      startTime: string;
      endTime: string;
      exerciseType: string;
      title: string;
      distanceMeters: number;
      activeCaloriesKcal: number;
      steps: number;
      avgHeartRateBpm: number;
      maxHeartRateBpm: number;
    }>;
    dailyDays?: Array<Record<string, unknown>>;
  },
) {
  await page.addInitScript((cfg) => {
    let granted = [...(cfg.initialGranted ?? [])];
    let summaryStatus = cfg.summaryStatus ?? 'ok';
    let sleepMode = cfg.sleepMode ?? 'staged';
    let stepsValue = 42180;
    let deferCheckPermissions = false;
    let deferRequestPermissions = false;
    let deferReadSummary = false;
    let deferReadDailyAggregates = false;
    let pendingCheckResolvers: Array<() => void> = [];
    let pendingRequestResolvers: Array<() => void> = [];
    let pendingReadSummaryResolvers: Array<() => void> = [];
    let pendingReadDailyResolvers: Array<() => void> = [];
    const stats = {
      getAvailability: 0,
      checkPermissions: 0,
      requestPermissions: 0,
      readSummary: 0,
      readActivityWindow: 0,
      readDailyAggregates: 0,
      appAddListener: 0,
      appRemoveListener: 0,
    };
    const appListeners = new Set<(state: { isActive: boolean }) => void>();
    const allMetrics = [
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
    ];
    const win = window as unknown as Record<string, unknown>;
    win.__healthBridgeStats = stats;
    win.__setMockHealthState = (next: {
      granted?: string[];
      summaryStatus?: 'ok' | 'empty' | 'denied';
      sleepMode?: 'staged' | 'partial' | 'empty';
      steps?: number;
      deferCheckPermissions?: boolean;
      deferRequestPermissions?: boolean;
      deferReadSummary?: boolean;
      deferReadDailyAggregates?: boolean;
    }) => {
      if (next.granted) granted = [...next.granted];
      if (next.summaryStatus) summaryStatus = next.summaryStatus;
      if (next.sleepMode) sleepMode = next.sleepMode;
      if (typeof next.steps === 'number') stepsValue = next.steps;
      if (typeof next.deferCheckPermissions === 'boolean') deferCheckPermissions = next.deferCheckPermissions;
      if (typeof next.deferRequestPermissions === 'boolean') deferRequestPermissions = next.deferRequestPermissions;
      if (typeof next.deferReadSummary === 'boolean') deferReadSummary = next.deferReadSummary;
      if (typeof next.deferReadDailyAggregates === 'boolean') deferReadDailyAggregates = next.deferReadDailyAggregates;
    };
    win.__resolvePendingCheckPermissions = () => {
      const resolvers = pendingCheckResolvers;
      pendingCheckResolvers = [];
      for (const resolve of resolvers) resolve();
    };
    win.__resolvePendingRequestPermissions = () => {
      const resolvers = pendingRequestResolvers;
      pendingRequestResolvers = [];
      for (const resolve of resolvers) resolve();
    };
    win.__resolvePendingReadSummary = () => {
      const resolvers = pendingReadSummaryResolvers;
      pendingReadSummaryResolvers = [];
      for (const resolve of resolvers) resolve();
    };
    win.__resolvePendingReadDailyAggregates = () => {
      const resolvers = pendingReadDailyResolvers;
      pendingReadDailyResolvers = [];
      for (const resolve of resolvers) resolve();
    };
    win.__emitAppStateChange = (isActive: boolean) => {
      for (const listener of Array.from(appListeners)) {
        listener({ isActive });
      }
    };
    win.__activeAppListenerCount = () => appListeners.size;
    const plugins: Record<string, unknown> = {
      HealthData: {
        getAvailability: async () => {
          stats.getAvailability += 1;
          return {
            available: cfg.availabilityStatus === 'available',
            status: cfg.availabilityStatus,
            platform: cfg.platform ?? 'android',
            readOnly: true,
            supportedMetrics: allMetrics,
            reason:
              cfg.availabilityStatus === 'provider_update_required'
                ? 'Health Connect 需要安装或更新后才能读取健康数据'
                : cfg.availabilityStatus === 'unsupported'
                  ? '当前设备不支持 Health Connect'
                  : null,
          };
        },
        checkPermissions: async () => {
          stats.checkPermissions += 1;
          if (deferCheckPermissions) {
            await new Promise<void>((resolve) => {
              pendingCheckResolvers.push(resolve);
            });
          }
          return {
            status: granted.length === allMetrics.length ? 'granted' : granted.length > 0 ? 'partial' : 'denied',
            granted: [...granted],
            denied: allMetrics.filter((m) => !granted.includes(m)),
            readOnly: true,
          };
        },
        requestPermissions: async () => {
          stats.requestPermissions += 1;
          const snapshotGranted = [...(cfg.onRequestGranted ?? allMetrics)];
          if (deferRequestPermissions) {
            await new Promise<void>((resolve) => {
              pendingRequestResolvers.push(resolve);
            });
          } else {
            granted = snapshotGranted;
          }
          return {
            status:
              snapshotGranted.length === allMetrics.length
                ? 'granted'
                : snapshotGranted.length > 0
                  ? 'partial'
                  : 'denied',
            granted: snapshotGranted,
            denied: allMetrics.filter((m) => !snapshotGranted.includes(m)),
            readOnly: true,
          };
        },
        readSummary: async () => {
          stats.readSummary += 1;
          const snapshotGranted = [...granted];
          const snapshotStatus = summaryStatus;
          const snapshotSteps = stepsValue;
          if (deferReadSummary) {
            await new Promise<void>((resolve) => {
              pendingReadSummaryResolvers.push(resolve);
            });
          }
          if (snapshotGranted.length === 0 || snapshotStatus === 'denied') {
            return { status: 'denied', grantedMetrics: [], readOnly: true };
          }
          if (snapshotStatus === 'empty') {
            return { status: 'empty', grantedMetrics: snapshotGranted, metrics: {}, readOnly: true };
          }
          return {
            status: 'ok',
            windowStart: '2026-11-16T00:00:00Z',
            windowEnd: '2026-11-23T00:00:00Z',
            grantedMetrics: snapshotGranted,
            readOnly: true,
            metrics: {
              steps: snapshotGranted.includes('steps') ? snapshotSteps : null,
              distanceMeters: snapshotGranted.includes('distance') ? 31420.5 : null,
              activeCaloriesKcal: snapshotGranted.includes('active_calories') ? 2140 : null,
              heartRate: snapshotGranted.includes('heart_rate')
                ? { avgBpm: 149, minBpm: 112, maxBpm: 176, sampleCount: 96 }
                : null,
              restingHeartRateBpm: snapshotGranted.includes('resting_heart_rate') ? 53 : null,
              sleepMinutes: snapshotGranted.includes('sleep') && sleepMode !== 'empty' ? 460 : null,
              sleepDetail:
                snapshotGranted.includes('sleep') && sleepMode !== 'empty'
                  ? {
                      bedtime: '2026-11-22T15:00:00Z',
                      wakeTime: '2026-11-22T23:00:00Z',
                      inBedMinutes: 480,
                      totalSleepMinutes: sleepMode === 'staged' ? 450 : 480,
                      efficiencyPct: sleepMode === 'staged' ? 93.8 : null,
                      hasStages: sleepMode === 'staged',
                      stages:
                        sleepMode === 'staged'
                          ? {
                              awakeMinutes: 15,
                              awakeInBedMinutes: 15,
                              lightMinutes: 215,
                              deepMinutes: 130,
                              remMinutes: 105,
                            }
                          : {
                              awakeMinutes: 0,
                              awakeInBedMinutes: 0,
                              lightMinutes: 0,
                              deepMinutes: 0,
                              remMinutes: 0,
                            },
                    }
                  : null,
              hrvRmssdMs: snapshotGranted.includes('heart_rate_variability') ? 54.2 : null,
              oxygenSaturationPct: snapshotGranted.includes('oxygen_saturation') ? 98.3 : null,
              vo2MaxMlKgMin: snapshotGranted.includes('vo2_max') ? 51.4 : null,
              weightKg: snapshotGranted.includes('weight') ? 67.6 : null,
              bodyFatPct: snapshotGranted.includes('body_fat') ? 14.8 : null,
              exerciseSessionsCount: snapshotGranted.includes('exercise_sessions') ? 3 : null,
            },
          };
        },
        readActivityWindow: async () => {
          stats.readActivityWindow += 1;
          return {
            status: 'ok',
            grantedMetrics: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
            readOnly: true,
            exerciseSessions: cfg.exerciseSessions ?? [
              {
                startTime: '2026-11-21T23:02:00Z',
                endTime: '2026-11-21T23:30:00Z',
                exerciseType: 'running',
                title: '晨跑 5K',
                distanceMeters: 5350,
                activeCaloriesKcal: 342,
                steps: 5120,
                avgHeartRateBpm: 151,
                maxHeartRateBpm: 175,
              },
            ],
          };
        },
        readDailyAggregates: async () => {
          stats.readDailyAggregates += 1;
          if (deferReadDailyAggregates) {
            await new Promise<void>((resolve) => {
              pendingReadDailyResolvers.push(resolve);
            });
          }
          if (granted.length === 0) {
            return { status: 'denied', timezone: 'Asia/Shanghai', grantedMetrics: [], days: [], readOnly: true };
          }
          return {
            status: 'ok',
            timezone: 'Asia/Shanghai',
            grantedMetrics: granted.filter((m) => m !== 'exercise_sessions'),
            readOnly: true,
            days: cfg.dailyDays ?? [
              {
                summary_date: '2026-11-22',
                timezone: 'Asia/Shanghai',
                steps: 10420,
                distance_m: 8120.5,
                active_calories_kcal: 520,
                avg_heart_rate_bpm: 148,
                resting_heart_rate_bpm: 53,
                sleep_minutes: 450,
                sleep_deep_minutes: 130,
                hrv_rmssd_ms: 54.2,
              },
            ],
          };
        },
        openSettings: async () => ({ opened: true }),
      },
    };
    if (cfg.withAppPlugin) {
      plugins.App = {
        addListener: async (eventName: string, cb: (state: { isActive: boolean }) => void) => {
          if (eventName !== 'appStateChange') {
            return { remove: async () => {} };
          }
          stats.appAddListener += 1;
          appListeners.add(cb);
          return {
            remove: async () => {
              stats.appRemoveListener += 1;
              appListeners.delete(cb);
            },
          };
        },
      };
    }
    win.Capacitor = {
      isNativePlatform: () => true,
      getPlatform: () => cfg.platform ?? 'android',
      Plugins: plugins,
    };
  }, config);
}

test('health panel shows web_unavailable in standard web browser without crashing', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('companion-health-panel')).toBeVisible();
  await expect(page.getByTestId('health-status-badge')).toHaveText('仅移动端可用');
  await expect(page.getByTestId('health-web-unavailable')).toBeVisible();
});

test('health panel handles Android Health Connect authorize, empty, denied, revoked, and unsupported states', async ({
  page,
}) => {
  await loginRunner(page);

  // 1. Unsupported device
  await installMockHealthBridge(page, { availabilityStatus: 'unsupported' });
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-status-badge')).toHaveText('设备不支持');
  await expect(page.getByTestId('health-unsupported')).toBeVisible();

  // 2. Provider update required
  await installMockHealthBridge(page, { availabilityStatus: 'provider_update_required' });
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-status-badge')).toHaveText('需更新 Health Connect');
  await expect(page.getByTestId('health-provider-update')).toBeVisible();

  // 3. Available -> denied -> authorized with synthetic metrics -> empty -> revoked
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [],
    onRequestGranted: [],
  });
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-not-requested')).toBeVisible();
  await page.getByRole('button', { name: '授权只读健康数据' }).click();
  await expect(page.getByTestId('health-denied')).toBeVisible();

  // Now allow granting all 12 read-only metrics
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [],
    onRequestGranted: [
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
    ],
    summaryStatus: 'ok',
  });
  await page.goto('/settings/preferences');
  await page.getByRole('button', { name: '重新申请授权' }).click();
  await expect(page.getByTestId('health-status-badge')).toHaveText('已授权');
  await expect(page.getByTestId('health-steps')).toContainText('42,180');
  await expect(page.getByTestId('health-heart-rate')).toContainText('149 bpm');
  await expect(page.getByTestId('health-sleep')).toContainText('7.7 小时');
  await expect(page.getByTestId('health-hrv')).toContainText('54.2');
  await expect(page.getByTestId('health-spo2')).toContainText('98.3');
  await expect(page.getByTestId('health-vo2max')).toContainText('51.4');
  await expect(page.getByTestId('health-weight')).toContainText('67.6');
  await expect(page.getByTestId('health-body-fat')).toContainText('14.8');
  await expect(page.getByTestId('health-sleep-bar')).toBeVisible();
  await expect(page.getByTestId('health-sleep-range')).toContainText('效率 93.8%');

  // Empty data state after refresh
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      summaryStatus: 'empty',
    });
  });
  await page.getByRole('button', { name: '刷新健康数据' }).click();
  await expect(page.getByTestId('health-empty')).toBeVisible();

  // Revoked permission state after system revocation
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      granted: [],
      summaryStatus: 'denied',
    });
  });
  await page.getByRole('button', { name: '刷新健康数据' }).click();
  await expect(page.getByTestId('health-revoked')).toBeVisible();
  await expect(page.getByTestId('health-status-badge')).toHaveText('权限已撤销');
});

test('health panel refreshes on visibilitychange and Capacitor appStateChange, hides stale data while refreshing, deduplicates events, and cleans up listeners', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [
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
    ],
    summaryStatus: 'ok',
    withAppPlugin: true,
  });

  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-status-badge')).toHaveText('已授权');
  await expect(page.getByTestId('health-steps')).toContainText('42,180');
  await expect(page.getByTestId('health-heart-rate')).toContainText('149 bpm');

  const initialStats = await page.evaluate(
    () => (window as unknown as { __healthBridgeStats: Record<string, number> }).__healthBridgeStats,
  );
  expect(initialStats.checkPermissions).toBe(1);
  expect(initialStats.readSummary).toBe(1);
  expect(initialStats.appAddListener).toBe(1);

  // 1. Both visibilitychange and appStateChange fire together on resume -> single refresh updates values.
  await page.evaluate(() => {
    const win = window as unknown as {
      __setMockHealthState: (s: unknown) => void;
      __emitAppStateChange: (isActive: boolean) => void;
    };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(false);
    win.__setMockHealthState({ steps: 55120 });
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
  });
  await expect(page.getByTestId('health-steps')).toContainText('55,120');

  const afterResumeStats = await page.evaluate(
    () => (window as unknown as { __healthBridgeStats: Record<string, number> }).__healthBridgeStats,
  );
  expect(afterResumeStats.checkPermissions).toBe(2);
  expect(afterResumeStats.readSummary).toBe(2);

  // 2. Partial revocation via Capacitor appStateChange removes revoked metrics and shows partial banner.
  await page.evaluate(() => {
    const win = window as unknown as {
      __setMockHealthState: (s: unknown) => void;
      __emitAppStateChange: (isActive: boolean) => void;
    };
    win.__emitAppStateChange(false);
    win.__setMockHealthState({ granted: ['steps'], steps: 61000 });
    win.__emitAppStateChange(true);
  });
  await expect(page.getByTestId('health-status-badge')).toHaveText('部分授权');
  await expect(page.getByTestId('health-partial-note')).toBeVisible();
  await expect(page.getByTestId('health-steps')).toContainText('61,000');
  await expect(page.getByTestId('health-heart-rate')).toHaveCount(0);

  // 3. Full revocation on visibilitychange clears stale summary immediately while checkPermissions is in flight.
  await page.evaluate(() => {
    const win = window as unknown as { __setMockHealthState: (s: unknown) => void };
    win.__setMockHealthState({ granted: [], summaryStatus: 'denied', deferCheckPermissions: true });
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
  });
  await expect(page.getByTestId('health-status-badge')).toHaveText('检测中…');
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);
  await expect(page.getByTestId('health-steps')).toHaveCount(0);

  await page.evaluate(() => {
    (window as unknown as { __resolvePendingCheckPermissions: () => void }).__resolvePendingCheckPermissions();
  });
  await expect(page.getByTestId('health-revoked')).toBeVisible();
  await expect(page.getByTestId('health-status-badge')).toHaveText('权限已撤销');
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);

  const beforeUnmountStats = await page.evaluate(() => {
    const stats = (
      window as unknown as {
        __healthBridgeStats: {
          getAvailability: number;
          checkPermissions: number;
          readSummary: number;
          appAddListener: number;
          appRemoveListener: number;
        };
      }
    ).__healthBridgeStats;
    const activeListeners = (
      window as unknown as { __activeAppListenerCount: () => number }
    ).__activeAppListenerCount();
    return {
      checkPermissions: stats.checkPermissions,
      readSummary: stats.readSummary,
      activeListeners,
    };
  });
  expect(beforeUnmountStats.checkPermissions).toBe(4);
  expect(beforeUnmountStats.readSummary).toBe(3);
  expect(beforeUnmountStats.activeListeners).toBe(1);

  // 4. Navigating away cleans up both visibilitychange and Capacitor appStateChange listeners.
  await page.getByRole('link', { name: '账户总览' }).click();
  await page.waitForURL('**/settings');
  await expect(page.getByTestId('companion-health-panel')).toHaveCount(0);

  const afterUnmount = await page.evaluate(() => {
    const win = window as unknown as {
      __healthBridgeStats: {
        getAvailability: number;
        checkPermissions: number;
        readSummary: number;
        appAddListener: number;
        appRemoveListener: number;
      };
      __emitAppStateChange: (isActive: boolean) => void;
      __activeAppListenerCount: () => number;
    };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
    return {
      appRemoveListener: win.__healthBridgeStats.appRemoveListener,
      checkPermissions: win.__healthBridgeStats.checkPermissions,
      readSummary: win.__healthBridgeStats.readSummary,
      activeListeners: win.__activeAppListenerCount(),
    };
  });
  expect(afterUnmount.appRemoveListener).toBe(1);
  expect(afterUnmount.activeListeners).toBe(0);
  expect(afterUnmount.checkPermissions).toBe(4);
  expect(afterUnmount.readSummary).toBe(3);
});

test('health panel clears summary on background while busy, discards stale responses, and auto-refreshes when busy settles', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [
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
    ],
    onRequestGranted: [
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
    ],
    summaryStatus: 'ok',
    withAppPlugin: true,
  });

  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-status-badge')).toHaveText('已授权');
  await expect(page.getByTestId('health-steps')).toContainText('42,180');

  // 1. Delayed readLatest across background -> revoke -> foreground -> busy settle auto-refresh.
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      deferReadSummary: true,
    });
  });
  await page.getByRole('button', { name: '刷新健康数据' }).click();
  await expect(page.getByRole('button', { name: '刷新中…' })).toBeDisabled();
  await page.waitForFunction(
    () => (window as unknown as { __healthBridgeStats: { readSummary: number } }).__healthBridgeStats.readSummary === 2,
  );

  // Enter background while readSummary is still in flight -> stale metrics must clear immediately.
  await page.evaluate(() => {
    const win = window as unknown as {
      __emitAppStateChange: (isActive: boolean) => void;
    };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(false);
  });
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);
  await expect(page.getByTestId('health-steps')).toHaveCount(0);

  // Permissions are revoked in system settings and user returns to foreground while readLatest is still busy.
  await page.evaluate(() => {
    const win = window as unknown as {
      __setMockHealthState: (s: unknown) => void;
      __emitAppStateChange: (isActive: boolean) => void;
    };
    win.__setMockHealthState({ granted: [], summaryStatus: 'denied', deferReadSummary: false });
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
  });
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);

  const midFlightStats = await page.evaluate(
    () =>
      (window as unknown as { __healthBridgeStats: { checkPermissions: number; readSummary: number } })
        .__healthBridgeStats,
  );
  expect(midFlightStats.checkPermissions).toBe(2);
  expect(midFlightStats.readSummary).toBe(2);

  // Resolving the delayed pre-revocation readSummary must NOT render stale 42,180 data;
  // instead, notifyIdle() automatically flushes the queued foreground refresh.
  await page.evaluate(() => {
    (window as unknown as { __resolvePendingReadSummary: () => void }).__resolvePendingReadSummary();
  });
  await expect(page.getByTestId('health-revoked')).toBeVisible();
  await expect(page.getByTestId('health-status-badge')).toHaveText('权限已撤销');
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);
  await expect(page.getByTestId('health-steps')).toHaveCount(0);

  const afterReadSettleStats = await page.evaluate(
    () =>
      (window as unknown as { __healthBridgeStats: { checkPermissions: number; readSummary: number } })
        .__healthBridgeStats,
  );
  expect(afterReadSettleStats.checkPermissions).toBe(3);
  expect(afterReadSettleStats.readSummary).toBe(2);

  // 2. Delayed authorize() across background -> revoke -> foreground -> busy settle auto-refresh.
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      deferRequestPermissions: true,
    });
  });
  await page.getByRole('button', { name: '重新授权' }).click();
  await expect(page.getByRole('button', { name: '申请中…' })).toBeDisabled();
  await page.waitForFunction(
    () =>
      (window as unknown as { __healthBridgeStats: { requestPermissions: number } }).__healthBridgeStats
        .requestPermissions === 1,
  );

  await page.evaluate(() => {
    const win = window as unknown as {
      __setMockHealthState: (s: unknown) => void;
      __emitAppStateChange: (isActive: boolean) => void;
    };
    win.__emitAppStateChange(false);
    win.__setMockHealthState({ granted: [], summaryStatus: 'denied', deferRequestPermissions: false });
    win.__emitAppStateChange(true);
  });

  await page.evaluate(() => {
    (window as unknown as { __resolvePendingRequestPermissions: () => void }).__resolvePendingRequestPermissions();
  });
  await expect(page.getByTestId('health-revoked')).toBeVisible();
  await expect(page.getByTestId('health-status-badge')).toHaveText('权限已撤销');
  await expect(page.getByTestId('health-summary-metrics')).toHaveCount(0);

  const afterAuthSettleStats = await page.evaluate(
    () =>
      (
        window as unknown as {
          __healthBridgeStats: { checkPermissions: number; requestPermissions: number; readSummary: number };
        }
      ).__healthBridgeStats,
  );
  expect(afterAuthSettleStats.requestPermissions).toBe(1);
  expect(afterAuthSettleStats.checkPermissions).toBe(4);
  expect(afterAuthSettleStats.readSummary).toBe(2);
});

test('incremental sync populates offline cache, supports offline viewing, and clears private cache on logout', async ({
  page,
}) => {
  await loginRunner(page);

  let syncCalls = 0;
  await page.route('**/api/v1/activities/sync**', async (route) => {
    syncCalls += 1;
    const url = new URL(route.request().url());
    const sinceVersion = url.searchParams.get('since_version');
    if (sinceVersion === '4') {
      await route.fulfill({
        status: 200,
        json: {
          data: {
            data_version: 4,
            unchanged: true,
            server_time: '2026-11-23T09:05:00Z',
            total_count: 2,
            items: [],
            next_cursor: null,
            has_more: false,
            active_ids: null,
            full_resync_required: false,
          },
          error: null,
          meta: { request_id: 'sync-unchanged' },
        },
      });
      return;
    }
    await route.fulfill({
      status: 200,
      json: {
        data: {
          data_version: 4,
          unchanged: false,
          server_time: '2026-11-23T09:00:00Z',
          total_count: 2,
          items: [SYNTH_ACTIVITY_1, SYNTH_ACTIVITY_2],
          next_cursor: null,
          has_more: false,
          active_ids: null,
          full_resync_required: false,
        },
        error: null,
        meta: { request_id: 'sync-initial' },
      },
    });
  });

  // Trigger sync on preferences page & verify cache panel updates cleanly.
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('companion-cache-panel')).toBeVisible();
  await page.getByTestId('cache-sync-button').click();
  await expect(page.getByTestId('cache-data-version')).toHaveText('v4');
  await expect(page.getByTestId('cache-sections')).toContainText('跑步记录（2 条）');

  // Second manual sync should hit unchanged short-circuit (no duplicate records).
  await page.getByTestId('cache-sync-button').click();
  await expect(page.getByTestId('cache-status-message')).toContainText('已是最新');
  expect(syncCalls).toBe(2);

  // Visit footprints online so lightweight metadata is cached.
  await page.route('**/api/v1/showcase/footprints/all**', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-11-23T08:00:00Z',
          refreshing: false,
          refresh_failed: false,
          result: {
            scope: 'all',
            type: 'FeatureCollection',
            features: [],
            mode: 'tracks',
            activity_count: 2,
            visible_activity_count: 1,
            unsupported_segment_count: 0,
            grid_size_m: 100,
            grid_crs: 'EPSG:3857',
            count_basis: 'distinct_activity_per_cell',
            max_count: 1,
          },
        },
        error: null,
      },
    });
  });
  await page.goto('/footprints');
  await expect(page.getByTestId('footprint-summary')).toContainText('全部 2 条运动记录');

  // Now simulate offline / network failure on activities & footprints reads.
  await page.unroute('**/api/v1/showcase/footprints/all**');
  await page.route('**/api/v1/showcase/activities**', (route) => route.abort('internetdisconnected'));
  await page.route('**/api/v1/showcase/footprints/all**', (route) => route.abort('internetdisconnected'));

  await page.goto('/activities');
  await expect(page.getByTestId('activities-offline-cache-notice')).toBeVisible();
  await expect(page.getByRole('heading', { name: '合成操场间歇跑 8K' })).toBeVisible();
  await expect(page.getByRole('heading', { name: '合成河畔晨跑 5K' })).toBeVisible();

  await page.goto('/footprints');
  await expect(page.getByTestId('footprint-offline-meta')).toBeVisible();
  await expect(page.getByTestId('footprint-offline-meta')).toContainText('全部 2 条记录');

  // Restore routes, verify IndexedDB has entries, then logout and confirm private cache is purged.
  await page.unroute('**/api/v1/showcase/activities**');
  await page.unroute('**/api/v1/showcase/footprints/all**');
  const countBeforeLogout = await page.evaluate(
    () =>
      new Promise<number>((resolve) => {
        const req = indexedDB.open('runnote-companion-cache', 1);
        req.onsuccess = () => {
          const tx = req.result.transaction('entries', 'readonly');
          const keysReq = tx.objectStore('entries').getAllKeys();
          keysReq.onsuccess = () => resolve((keysReq.result as string[]).filter((k) => k.startsWith('user:')).length);
        };
      }),
  );
  expect(countBeforeLogout).toBeGreaterThan(0);

  // Open account menu and sign out.
  await page.goto('/settings/preferences');
  await (await openAccountMenu(page)).getByRole('button', { name: '退出登录', exact: true }).click();
  await page.waitForURL((url) => url.pathname === '/admin' || url.pathname === '/');

  const countAfterLogout = await page.evaluate(
    () =>
      new Promise<number>((resolve) => {
        const req = indexedDB.open('runnote-companion-cache', 1);
        req.onsuccess = () => {
          const tx = req.result.transaction('entries', 'readonly');
          const keysReq = tx.objectStore('entries').getAllKeys();
          keysReq.onsuccess = () => resolve((keysReq.result as string[]).filter((k) => k.startsWith('user:')).length);
        };
      }),
  );
  expect(countAfterLogout).toBe(0);
});

test('visual QA: preferences health & offline panels have no overflow at 1440x900, 768x1024, 390x844 in light and dark themes', async ({
  page,
}, testInfo) => {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));

  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [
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
    ],
    summaryStatus: 'ok',
  });
  await page.route('**/api/v1/activities/sync**', async (route) => {
    await route.fulfill({
      status: 200,
      json: {
        data: {
          data_version: 4,
          unchanged: false,
          server_time: '2026-11-23T09:00:00Z',
          total_count: 2,
          items: [SYNTH_ACTIVITY_1, SYNTH_ACTIVITY_2],
          next_cursor: null,
          has_more: false,
          active_ids: null,
          full_resync_required: false,
        },
        error: null,
        meta: { request_id: 'visual-sync' },
      },
    });
  });

  const viewports = [
    { name: 'desktop', width: 1440, height: 900 },
    { name: 'tablet', width: 768, height: 1024 },
    { name: 'mobile', width: 390, height: 844 },
  ] as const;

  for (const theme of ['light', 'dark'] as const) {
    for (const vp of viewports) {
      await page.setViewportSize({ width: vp.width, height: vp.height });
      await page.emulateMedia({ colorScheme: theme });
      await page.goto('/settings/preferences');
      await page.evaluate((t) => {
        localStorage.setItem('runnote-theme', t);
        document.documentElement.dataset.theme = t;
      }, theme);
      await expect(page.getByTestId('health-steps')).toBeVisible();
      await expect(page.getByTestId('cache-data-version')).toHaveText('v4');

      const overflow = await page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      );
      expect(overflow, `No horizontal overflow on ${vp.name} ${theme}`).toBeLessThanOrEqual(1);

      await page.evaluate(() => {
        window.scrollTo({ top: 0, behavior: 'instant' });
        const panel = document.querySelector('[data-testid="companion-health-panel"]');
        if (panel instanceof HTMLElement) {
          // Floating top navigation occupies --top-navigation-offset (14px) + --top-navigation-height (64px) = 78px.
          const topNavClearance = 96;
          const targetTop = Math.max(0, panel.getBoundingClientRect().top - topNavClearance);
          window.scrollTo({ top: targetTop, behavior: 'instant' });
        }
      });
      await page.screenshot({
        path: testInfo.outputPath(`phase2-${vp.name}-${theme}.png`),
        fullPage: false,
      });
    }
  }
  expect(errors).toEqual([]);
});

test('health sleep detail partial/empty states and opt-in daily upload enable, upload, disable, and delete', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: [
      'steps',
      'distance',
      'active_calories',
      'heart_rate',
      'resting_heart_rate',
      'sleep',
      'heart_rate_variability',
    ],
    sleepMode: 'partial',
    summaryStatus: 'ok',
  });

  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-status-badge')).toHaveText('部分授权');
  await expect(page.getByTestId('health-sleep-detail')).toBeVisible();
  await expect(page.getByTestId('health-sleep-partial')).toBeVisible();

  // Switch to empty sleep state
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      sleepMode: 'empty',
    });
  });
  await page.getByRole('button', { name: '刷新健康数据' }).click();
  await expect(page.getByTestId('health-sleep-empty')).toBeVisible();

  // Daily aggregate upload setting defaults strictly to OFF
  const toggle = page.getByTestId('health-sync-toggle');
  await expect(toggle).toHaveAttribute('aria-checked', 'false');
  await expect(page.getByTestId('health-sync-status')).toContainText('已关闭');
  await expect(page.getByTestId('health-sync-upload-btn')).toHaveCount(0);

  // Enable opt-in upload -> foreground upload button appears -> upload stores 1 day
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-checked', 'true');
  await expect(page.getByTestId('health-sync-upload-btn')).toBeVisible();
  await page.getByTestId('health-sync-upload-btn').click();
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 1 天汇总');
  await expect(page.getByTestId('health-sync-delete-btn')).toBeVisible();

  // Delete cloud rows and disable upload atomically
  await page.getByTestId('health-sync-delete-btn').click();
  await expect(page.getByTestId('health-sync-delete-dialog')).toBeVisible();
  await page.getByTestId('health-sync-confirm-delete-disable').click();
  await expect(toggle).toHaveAttribute('aria-checked', 'false');
  await expect(page.getByTestId('health-sync-status')).toContainText('已关闭 · 云端已保存 0 天汇总');
  await expect(page.getByTestId('health-sync-upload-btn')).toHaveCount(0);
  await expect(page.getByTestId('health-sync-delete-btn')).toHaveCount(0);
});

test('activity edit Health Connect preview requires explicit confirmation, protects GPS distance, and supports reject/accept', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  const activityWithMissing = {
    ...SYNTH_ACTIVITY_1,
    calories_kcal: null,
    steps: null,
    avg_heart_rate_bpm: null,
    max_heart_rate_bpm: null,
    min_heart_rate_bpm: null,
  };
  let patchPayloads: Record<string, unknown>[] = [];

  await page.route(`**/api/v1/activities/${SYNTH_ACTIVITY_1.id}`, async (route) => {
    if (route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        json: { data: activityWithMissing, error: null, meta: { request_id: 'hc-act-get' } },
      });
      return;
    }
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      const fill = (body.fill_missing_metrics ?? {}) as Record<string, number>;
      await route.fulfill({
        status: 200,
        json: {
          data: {
            ...activityWithMissing,
            title: typeof body.title === 'string' ? body.title : activityWithMissing.title,
            calories_kcal: fill.calories_kcal ?? activityWithMissing.calories_kcal,
            steps: fill.steps ?? activityWithMissing.steps,
            avg_heart_rate_bpm: fill.avg_heart_rate_bpm ?? activityWithMissing.avg_heart_rate_bpm,
            max_heart_rate_bpm: fill.max_heart_rate_bpm ?? activityWithMissing.max_heart_rate_bpm,
          },
          error: null,
          meta: { request_id: 'hc-act-patch' },
        },
      });
      return;
    }
    await route.continue();
  });

  await page.goto(`/activities/${SYNTH_ACTIVITY_1.id}`);
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-section')).toBeVisible();

  // Default OFF: fill button is disabled with clear notice, while ordinary title edit still saves cleanly.
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeDisabled();
  await page.locator('input[name="title"]').fill('关闭上传时的常规编辑');
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].title).toBe('关闭上传时的常规编辑');
  expect(patchPayloads[0].fill_missing_metrics).toBeUndefined();
  patchPayloads = [];

  // Enable opt-in health sync -> preview/reject/accept works cleanly with GPS protection.
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: true }),
    });
  });

  await page.reload();
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();

  // Trigger match -> preview opens without mutating anything yet
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();
  await expect(page.getByTestId('health-fill-row-calories_kcal')).toContainText('342 kcal');
  await expect(page.getByTestId('health-fill-row-steps')).toContainText('5,120 步');
  await expect(page.getByTestId('health-fill-row-avg_heart_rate_bpm')).toContainText('151 bpm');
  await expect(page.getByTestId('health-fill-row-max_heart_rate_bpm')).toContainText('175 bpm');
  await expect(page.getByTestId('health-fill-protected')).toContainText('已有 GPS 轨迹距离，不会覆盖');
  expect(patchPayloads).toHaveLength(0);

  // Reject preview -> clears preview and sends nothing
  await page.getByTestId('health-fill-reject').click();
  await expect(page.getByTestId('health-fill-preview')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-accepted')).toHaveCount(0);
  expect(patchPayloads).toHaveLength(0);

  // Match again -> accept preview -> save -> PATCH carries missing-only fill without distance_m
  await page.getByTestId('health-fill-match-btn').click();
  await page.getByTestId('health-fill-accept').click();
  await expect(page.getByTestId('health-fill-accepted')).toBeVisible();
  await page.getByRole('button', { name: '保存修改' }).click();

  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].fill_missing_metrics).toEqual({
    calories_kcal: 342,
    steps: 5120,
    avg_heart_rate_bpm: 151,
    max_heart_rate_bpm: 175,
  });

  // Disable sync again -> editor disables fill submission once more.
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: false }),
    });
  });
  await page.reload();
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeDisabled();
});

test('backgrounding during daily aggregate read cancels upload with zero PUT and allows manual retry on foreground', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['steps', 'distance', 'active_calories', 'heart_rate', 'sleep'],
    summaryStatus: 'ok',
    withAppPlugin: true,
  });

  let putCount = 0;
  page.on('request', (req) => {
    if (req.method() === 'PUT' && req.url().includes('/api/v1/me/health-sync/days')) {
      putCount += 1;
    }
  });

  await page.goto('/settings/preferences');
  const toggle = page.getByTestId('health-sync-toggle');
  await expect(toggle).toHaveAttribute('aria-checked', 'false');
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-checked', 'true');

  // Hold readDailyAggregates open while clicking upload, then move app to background before releasing it.
  await page.evaluate(() => {
    (window as unknown as { __setMockHealthState: (s: unknown) => void }).__setMockHealthState({
      deferReadDailyAggregates: true,
    });
  });

  await page.getByTestId('health-sync-upload-btn').click();
  await expect
    .poll(
      () =>
        page.evaluate(
          () => (window as unknown as { __healthBridgeStats: Record<string, number> }).__healthBridgeStats.readDailyAggregates,
        ),
    )
    .toBe(1);

  await page.evaluate(() => {
    const win = window as unknown as {
      __emitAppStateChange: (isActive: boolean) => void;
      __resolvePendingReadDailyAggregates: () => void;
    };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(false);
    win.__resolvePendingReadDailyAggregates();
  });

  await page.waitForTimeout(300);
  expect(putCount).toBe(0);
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 0 天汇总');

  // Return to foreground: manual upload button is enabled again and succeeds.
  await page.evaluate(() => {
    const win = window as unknown as {
      __setMockHealthState: (s: unknown) => void;
      __emitAppStateChange: (isActive: boolean) => void;
    };
    win.__setMockHealthState({ deferReadDailyAggregates: false });
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
  });

  await expect(page.getByTestId('health-sync-upload-btn')).toBeEnabled();
  await page.getByTestId('health-sync-upload-btn').click();
  await expect.poll(() => putCount).toBe(1);
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 1 天汇总');
});

test('ambiguous Health Connect match disables confirm until user explicitly selects a candidate', async ({ page }) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
    exerciseSessions: [
      {
        startTime: '2026-11-21T23:00:00Z',
        endTime: '2026-11-21T23:30:00Z',
        exerciseType: 'running',
        title: '晨跑候选一',
        distanceMeters: 5000,
        activeCaloriesKcal: 310,
        steps: 4700,
        avgHeartRateBpm: 145,
        maxHeartRateBpm: 168,
      },
      {
        startTime: '2026-11-22T10:30:00Z',
        endTime: '2026-11-22T11:00:00Z',
        exerciseType: 'running',
        title: '夜跑候选二',
        distanceMeters: 6200,
        activeCaloriesKcal: 425,
        steps: 6150,
        avgHeartRateBpm: 158,
        maxHeartRateBpm: 182,
      },
    ],
  });

  // Date-only activity (started_at/ended_at null) triggers ambiguous multi-candidate matching.
  const dateOnlyActivity = {
    ...SYNTH_ACTIVITY_1,
    started_at: null,
    ended_at: null,
    calories_kcal: null,
    steps: null,
    avg_heart_rate_bpm: null,
    max_heart_rate_bpm: null,
    min_heart_rate_bpm: null,
  };
  let patchPayloads: Record<string, unknown>[] = [];

  await page.route(`**/api/v1/activities/${SYNTH_ACTIVITY_1.id}`, async (route) => {
    if (route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        json: { data: dateOnlyActivity, error: null, meta: { request_id: 'hc-ambig-get' } },
      });
      return;
    }
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      await route.fulfill({
        status: 200,
        json: { data: dateOnlyActivity, error: null, meta: { request_id: 'hc-ambig-patch' } },
      });
      return;
    }
    await route.continue();
  });

  await page.goto(`/activities/${SYNTH_ACTIVITY_1.id}`);
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: true }),
    });
  });
  await page.reload();
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();

  await expect(page.getByTestId('health-fill-candidates')).toBeVisible();
  await expect(page.getByTestId('health-fill-select-prompt')).toBeVisible();
  const radios = page.getByTestId('health-fill-candidates').locator('input[type="radio"]');
  await expect(radios).toHaveCount(2);
  await expect(radios.nth(0)).not.toBeChecked();
  await expect(radios.nth(1)).not.toBeChecked();

  const acceptBtn = page.getByTestId('health-fill-accept');
  await expect(acceptBtn).toBeDisabled();

  // Select candidate #2 explicitly -> preview updates and confirm becomes enabled.
  await radios.nth(1).check();
  await expect(acceptBtn).toBeEnabled();
  await expect(page.getByTestId('health-fill-row-calories_kcal')).toContainText('425 kcal');
  await expect(page.getByTestId('health-fill-row-steps')).toContainText('6,150 步');

  await acceptBtn.click();
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].fill_missing_metrics).toEqual({
    calories_kcal: 425,
    steps: 6150,
    avg_heart_rate_bpm: 158,
    max_heart_rate_bpm: 182,
  });
});

test('timezone conflict surfaces conflicting day, supports single-day delete and retry while preserving other days', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['steps', 'distance', 'active_calories', 'heart_rate', 'sleep'],
    summaryStatus: 'ok',
    dailyDays: [
      {
        summary_date: '2026-11-21',
        timezone: 'Asia/Shanghai',
        steps: 8200,
      },
      {
        summary_date: '2026-11-22',
        timezone: 'Asia/Shanghai',
        steps: 10420,
      },
    ],
  });

  // Seed enabled=true plus one unrelated stored day (2026-11-20 in Asia/Shanghai) and one conflicting day (2026-11-22 in UTC).
  await page.goto('/settings/preferences');
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    const postHeaders = { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf };
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({ enabled: true }),
    });
    await fetch('/api/v1/me/health-sync/days', {
      method: 'PUT',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({
        items: [
          { summary_date: '2026-11-20', timezone: 'Asia/Shanghai', steps: 7777 },
          { summary_date: '2026-11-22', timezone: 'UTC', steps: 123 },
        ],
      }),
    });
  });

  await page.reload();
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 2 天汇总');

  // Attempt upload -> server returns 409 HEALTH_SYNC_TIMEZONE_CONFLICT; UI lists exact conflicting day from server.
  await page.getByTestId('health-sync-upload-btn').click();
  await expect(page.getByTestId('health-sync-tz-conflicts')).toBeVisible();
  await expect(page.getByTestId('health-sync-conflict-2026-11-22')).toContainText('2026-11-22');
  await expect(page.getByTestId('health-sync-conflict-2026-11-22')).toContainText('UTC');
  await expect(page.getByTestId('health-sync-conflict-2026-11-22')).toContainText('Asia/Shanghai');
  await expect(page.getByTestId('health-sync-conflict-2026-11-20')).toHaveCount(0);
  await expect(page.getByTestId('health-sync-conflict-2026-11-21')).toHaveCount(0);

  // Delete ONLY the conflicting day 2026-11-22 -> 2026-11-20 remains intact.
  await page.getByTestId('health-sync-delete-day-2026-11-22').click();
  await expect(page.getByTestId('health-sync-tz-conflicts')).toHaveCount(0);
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 1 天汇总');

  // Retry upload -> succeeds cleanly for 2026-11-21 & 2026-11-22, and 2026-11-20 is preserved.
  await page.getByTestId('health-sync-upload-btn').click();
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 3 天汇总');

  const stored = await page.evaluate(async () => {
    const res = await fetch('/api/v1/me/health-sync/days?limit=10', { credentials: 'same-origin' });
    return (await res.json()).data.items as Array<{ summary_date: string; timezone: string; steps: number | null }>;
  });
  const byDate = new Map(stored.map((row) => [row.summary_date, row]));
  expect(byDate.get('2026-11-20')).toMatchObject({ timezone: 'Asia/Shanghai', steps: 7777 });
  expect(byDate.get('2026-11-21')).toMatchObject({ timezone: 'Asia/Shanghai', steps: 8200 });
  expect(byDate.get('2026-11-22')).toMatchObject({ timezone: 'Asia/Shanghai', steps: 10420 });
});

test('backgrounding during settings load or cloud delete does not freeze UI busy state', async ({ page }) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['steps', 'distance', 'active_calories', 'heart_rate', 'sleep'],
    summaryStatus: 'ok',
    withAppPlugin: true,
  });

  // Part 1: Hold initial GET /settings, move app to background, release response while backgrounded, then resume.
  let holdFirstSettings = true;
  let releaseSettings!: () => void;
  const settingsGate = new Promise<void>((resolve) => {
    releaseSettings = resolve;
  });
  let settingsIntercepted = false;

  await page.route('**/api/v1/me/health-sync/settings', async (route) => {
    if (route.request().method() === 'GET' && holdFirstSettings) {
      holdFirstSettings = false;
      settingsIntercepted = true;
      await settingsGate;
    }
    await route.continue();
  });

  await page.goto('/settings/preferences');
  await expect.poll(() => settingsIntercepted).toBe(true);
  await expect(page.getByTestId('health-sync-loading')).toBeVisible();

  await page.evaluate(() => {
    const win = window as unknown as { __emitAppStateChange: (isActive: boolean) => void };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(false);
  });
  releaseSettings();
  await page.waitForTimeout(150);

  await page.evaluate(() => {
    const win = window as unknown as { __emitAppStateChange: (isActive: boolean) => void };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
  });

  const toggle = page.getByTestId('health-sync-toggle');
  await expect(page.getByTestId('health-sync-loading')).toHaveCount(0);
  await expect(toggle).toBeEnabled();
  await expect(toggle).toHaveAttribute('aria-checked', 'false');

  // Part 2: Enable & upload 1 day, then hold DELETE ?disable=true while moving to background and resuming.
  await toggle.click();
  await expect(toggle).toHaveAttribute('aria-checked', 'true');
  await page.getByTestId('health-sync-upload-btn').click();
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 1 天汇总');

  let releaseDelete!: () => void;
  const deleteGate = new Promise<void>((resolve) => {
    releaseDelete = resolve;
  });
  let deleteIntercepted = false;

  await page.route('**/api/v1/me/health-sync/days?disable=true', async (route) => {
    if (route.request().method() === 'DELETE' && !deleteIntercepted) {
      deleteIntercepted = true;
      await deleteGate;
    }
    await route.continue();
  });

  await page.getByTestId('health-sync-delete-btn').click();
  await expect(page.getByTestId('health-sync-delete-dialog')).toBeVisible();
  await page.getByTestId('health-sync-confirm-delete-disable').click();
  await expect.poll(() => deleteIntercepted).toBe(true);
  await expect(page.getByTestId('health-sync-confirm-delete-disable')).toBeDisabled();

  await page.evaluate(() => {
    const win = window as unknown as { __emitAppStateChange: (isActive: boolean) => void };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(false);
  });
  releaseDelete();
  await page.waitForTimeout(150);

  await page.evaluate(() => {
    const win = window as unknown as { __emitAppStateChange: (isActive: boolean) => void };
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
    win.__emitAppStateChange(true);
  });

  await expect(page.getByTestId('health-sync-delete-dialog')).not.toBeVisible();
  await expect(toggle).toBeEnabled();
  await expect(toggle).toHaveAttribute('aria-checked', 'false');
  await expect(page.getByTestId('health-sync-status')).toContainText('已关闭 · 云端已保存 0 天汇总');
});

test('stale conflict delete button does not delete another session rebuilt day and refreshes conflict state', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['steps', 'distance', 'active_calories', 'heart_rate', 'sleep'],
    summaryStatus: 'ok',
    dailyDays: [
      {
        summary_date: '2026-11-22',
        timezone: 'Asia/Shanghai',
        steps: 10420,
      },
    ],
  });

  // Seed enabled=true, unrelated 2026-11-20, and conflicting 2026-11-22 in UTC.
  await page.goto('/settings/preferences');
  const initialRowId = await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    const postHeaders = { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf };
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({ enabled: true }),
    });
    const res = await fetch('/api/v1/me/health-sync/days', {
      method: 'PUT',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({
        items: [
          { summary_date: '2026-11-20', timezone: 'Asia/Shanghai', steps: 7777 },
          { summary_date: '2026-11-22', timezone: 'UTC', steps: 123 },
        ],
      }),
    });
    const data = (await res.json()).data.items as Array<{ id: string; summary_date: string }>;
    return data.find((r) => r.summary_date === '2026-11-22')!.id;
  });

  await page.reload();
  // Page A hits upload -> 409 -> displays conflict button holding initialRowId.
  await page.getByTestId('health-sync-upload-btn').click();
  await expect(page.getByTestId('health-sync-conflict-2026-11-22')).toBeVisible();

  // Case 1: Session B deletes 2026-11-22 and rebuilds it in the SAME conflicting UTC timezone (new id).
  const rebuiltUtcId = await page.evaluate(async (oldId: string) => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    const postHeaders = { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf };
    await fetch(`/api/v1/me/health-sync/days/2026-11-22?expected_id=${encodeURIComponent(oldId)}`, {
      method: 'DELETE',
      credentials: 'same-origin',
      headers: postHeaders,
    });
    const rebuilt = await fetch('/api/v1/me/health-sync/days', {
      method: 'PUT',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({
        items: [{ summary_date: '2026-11-22', timezone: 'UTC', steps: 555 }],
      }),
    });
    return ((await rebuilt.json()).data.items as Array<{ id: string }>)[0].id;
  }, initialRowId);
  expect(rebuiltUtcId).not.toBe(initialRowId);

  // Page A clicks stale delete button -> 409 HEALTH_SYNC_DAY_STALE; B's rebuilt row stays intact,
  // UI refreshes conflict with rebuiltUtcId and asks user to re-confirm.
  await page.getByTestId('health-sync-delete-day-2026-11-22').click();
  await expect(page.getByText(/已刷新冲突列表，请重新确认后再删除/)).toBeVisible();
  await expect(page.getByTestId('health-sync-conflict-2026-11-22')).toBeVisible();
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 2 天汇总');

  // Case 2: Session B deletes rebuiltUtcId and rebuilds 2026-11-22 in Asia/Shanghai (no longer conflicting).
  await page.evaluate(async (idToDelete: string) => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    const postHeaders = { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf };
    await fetch(`/api/v1/me/health-sync/days/2026-11-22?expected_id=${encodeURIComponent(idToDelete)}`, {
      method: 'DELETE',
      credentials: 'same-origin',
      headers: postHeaders,
    });
    await fetch('/api/v1/me/health-sync/days', {
      method: 'PUT',
      credentials: 'same-origin',
      headers: postHeaders,
      body: JSON.stringify({
        items: [{ summary_date: '2026-11-22', timezone: 'Asia/Shanghai', steps: 9999 }],
      }),
    });
  }, rebuiltUtcId);

  // Page A clicks stale delete button holding rebuiltUtcId -> 409 -> B's Asia/Shanghai row preserved
  // AND conflict list clears automatically because timezone now matches!
  await page.getByTestId('health-sync-delete-day-2026-11-22').click();
  await expect(page.getByTestId('health-sync-tz-conflicts')).toHaveCount(0);
  await expect(page.getByTestId('health-sync-status')).toContainText('云端已保存 2 天汇总');

  const stored = await page.evaluate(async () => {
    const res = await fetch('/api/v1/me/health-sync/days?limit=10', { credentials: 'same-origin' });
    return (await res.json()).data.items as Array<{ summary_date: string; timezone: string; steps: number | null }>;
  });
  const byDate = new Map(stored.map((row) => [row.summary_date, row]));
  expect(byDate.get('2026-11-20')).toMatchObject({ timezone: 'Asia/Shanghai', steps: 7777 });
  expect(byDate.get('2026-11-22')).toMatchObject({ timezone: 'Asia/Shanghai', steps: 9999 });
});

test('recording completed receipt Health Connect fill respects sync switch across default-off, enable, and disable', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  // Attach a minimal native LocationRecorder alongside HealthData so stopping an active recording
  // immediately uploads to /api/v1/gpx-imports and renders the completed receipt + ActivityHealthFillPreview.
  await page.addInitScript(() => {
    const startMs = Date.parse('2026-11-21T23:00:00Z');
    const endMs = Date.parse('2026-11-21T23:30:00Z');
    let session: Record<string, unknown> | null = {
      sessionId: `rec-hc-${crypto.randomUUID()}`,
      accountId: '00000000-0000-4000-8000-000000000001',
      idempotencyKey: crypto.randomUUID(),
      title: '完成小票健康补全测试',
      status: 'recording',
      startedAtMs: startMs,
      endedAtMs: null,
      activeDurationMs: 1_800_000,
      segmentIndex: 0,
      pointCount: 3,
      previewDistanceM: 5120,
      lastPointTimeMs: endMs - 10_000,
      lastAccuracyM: 6,
      interruptedReason: null,
    };
    const points = [
      { lat: 31.23, lon: 121.47, elevationM: 12, accuracyM: 6, recordedAtMs: startMs, segmentIndex: 0 },
      { lat: 31.235, lon: 121.47, elevationM: 13, accuracyM: 6, recordedAtMs: startMs + 900_000, segmentIndex: 0 },
      { lat: 31.241, lon: 121.47, elevationM: 14, accuracyM: 6, recordedAtMs: endMs, segmentIndex: 0 },
    ];
    const perms = { location: 'granted', notification: 'granted', locationServicesEnabled: true };
    const buildState = () => ({
      serviceRunning: session?.status === 'recording',
      status: session ? session.status : 'idle',
      gpsStatus: session?.status === 'recording' ? 'good' : 'inactive',
      permissions: perms,
      session: session ? { ...session } : null,
    });
    const cap = (window as unknown as { Capacitor: { Plugins: Record<string, unknown> } }).Capacitor;
    cap.Plugins.LocationRecorder = {
      getCapabilities: async () => ({
        platform: 'android',
        native: true,
        backgroundSupported: true,
        requiresNotificationPermission: true,
        locationServicesEnabled: true,
      }),
      checkPermissions: async () => perms,
      syncAccountClaim: async () => ({ synced: true }),
      revokeAccountClaim: async () => ({ revoked: true }),
      getSessionState: async () => buildState(),
      getPoints: async () => ({ points: [...points] }),
      stopSession: async () => {
        if (session) {
          session.status = 'stopped';
          session.endedAtMs = endMs;
        }
        return { ...buildState(), points: [...points] };
      },
      acknowledgeHandoff: async () => {
        session = null;
        return { acknowledged: true };
      },
      discardSession: async () => {
        session = null;
        return { discarded: true };
      },
      addListener: async () => ({ remove: async () => {} }),
    };
  });

  const patchPayloads: Record<string, unknown>[] = [];
  await page.route('**/api/v1/activities/33333333-3333-4333-8333-333333333333', async (route) => {
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      const fill = (body.fill_missing_metrics ?? {}) as Record<string, number>;
      await route.fulfill({
        status: 200,
        json: {
          data: {
            ...SYNTH_ACTIVITY_1,
            id: '33333333-3333-4333-8333-333333333333',
            calories_kcal: fill.calories_kcal ?? null,
            steps: fill.steps ?? null,
            avg_heart_rate_bpm: fill.avg_heart_rate_bpm ?? null,
            max_heart_rate_bpm: fill.max_heart_rate_bpm ?? null,
          },
          error: null,
          meta: { request_id: 'rec-hc-patch' },
        },
      });
      return;
    }
    await route.continue();
  });

  // 1. Default OFF: stopping recording uploads GPX & renders completed receipt, but health fill is disabled.
  await page.goto('/activities/record');
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('recording-done-sync-status')).toContainText('已同步至服务端');
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeDisabled();
  expect(patchPayloads).toHaveLength(0);

  // 2. Enable opt-in health sync -> fresh recording receipt allows explicit preview & confirm PATCH.
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: true }),
    });
  });

  await page.reload();
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();
  expect(patchPayloads).toHaveLength(0);

  await page.getByTestId('health-fill-accept').click();
  await expect(page.getByTestId('recording-health-fill-done')).toBeVisible();
  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].fill_missing_metrics).toEqual({
    calories_kcal: 342,
    steps: 5120,
    avg_heart_rate_bpm: 151,
    max_heart_rate_bpm: 175,
  });

  // 3. Disable health sync again -> receipt fill is disabled once more.
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: false }),
    });
  });

  await page.reload();
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeDisabled();
  expect(patchPayloads).toHaveLength(1);
});

test('activity editor re-checks health sync switch on submit, preserves ordinary edits on remote disable and server race, and refreshes on reverse enable', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  let activityState = {
    ...SYNTH_ACTIVITY_1,
    calories_kcal: null as number | null,
    steps: null as number | null,
    avg_heart_rate_bpm: null as number | null,
    max_heart_rate_bpm: null as number | null,
    min_heart_rate_bpm: null as number | null,
  };
  let simulateRaceSkip = false;
  const patchPayloads: Record<string, unknown>[] = [];

  await page.route(`**/api/v1/activities/${SYNTH_ACTIVITY_1.id}`, async (route) => {
    if (route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        json: { data: activityState, error: null, meta: { request_id: 'hc-stale-get' } },
      });
      return;
    }
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      const nextTitle = typeof body.title === 'string' ? body.title : activityState.title;
      if (simulateRaceSkip && body.fill_missing_metrics) {
        simulateRaceSkip = false;
        activityState = { ...activityState, title: nextTitle };
        await route.fulfill({
          status: 200,
          json: {
            data: { ...activityState, health_fill_skipped_reason: 'health_sync_disabled' },
            error: null,
            meta: { request_id: 'hc-stale-race-patch' },
          },
        });
        return;
      }
      const fill = (body.fill_missing_metrics ?? {}) as Record<string, number>;
      activityState = {
        ...activityState,
        title: nextTitle,
        calories_kcal: fill.calories_kcal ?? activityState.calories_kcal,
        steps: fill.steps ?? activityState.steps,
        avg_heart_rate_bpm: fill.avg_heart_rate_bpm ?? activityState.avg_heart_rate_bpm,
        max_heart_rate_bpm: fill.max_heart_rate_bpm ?? activityState.max_heart_rate_bpm,
      };
      await route.fulfill({
        status: 200,
        json: {
          data: { ...activityState, health_fill_skipped_reason: null },
          error: null,
          meta: { request_id: 'hc-stale-patch' },
        },
      });
      return;
    }
    await route.continue();
  });

  const setHealthSync = async (enabled: boolean) => {
    await page.evaluate(async (nextEnabled: boolean) => {
      const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
      const csrf = (await csrfRes.json()).data.csrf_token as string;
      await fetch('/api/v1/me/health-sync/settings', {
        method: 'PATCH',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
        body: JSON.stringify({ enabled: nextEnabled }),
      });
    }, enabled);
  };

  // 1. A opens editor with sync ON, previews & accepts health fill, edits title -> B disables upload -> A submits.
  await page.goto(`/activities/${SYNTH_ACTIVITY_1.id}`);
  await setHealthSync(true);
  await page.reload();
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await page.getByTestId('health-fill-accept').click();
  await expect(page.getByTestId('health-fill-accepted')).toBeVisible();
  await page.locator('input[name="title"]').fill('远端关闭后保留普通编辑');

  // Client B turns off health sync remotely while A's editor is still open.
  await setHealthSync(false);

  // Client A submits -> pre-submit re-check drops fill_missing_metrics, ordinary title saves, UI shows explicit notice.
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].title).toBe('远端关闭后保留普通编辑');
  expect(patchPayloads[0].fill_missing_metrics).toBeUndefined();
  await expect(page.locator('#activity-title')).toHaveText('远端关闭后保留普通编辑');
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toBeVisible();
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toContainText('健康缺失指标未保存');

  // 2. Server-race fallback: pre-submit GET saw ON, then B disabled before PATCH reached server.
  // Server saves ordinary edit, writes 0 fill rows, and returns health_fill_skipped_reason='health_sync_disabled'.
  await setHealthSync(true);
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await page.getByTestId('health-fill-accept').click();
  await page.locator('input[name="title"]').fill('并发关闭仍保留标题');
  simulateRaceSkip = true;
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(2);
  expect(patchPayloads[1].title).toBe('并发关闭仍保留标题');
  expect(patchPayloads[1].fill_missing_metrics).toBeDefined();
  await expect(page.locator('#activity-title')).toHaveText('并发关闭仍保留标题');
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toBeVisible();
  expect(activityState.steps).toBeNull();

  // 3. Reverse order: A opens editor with sync OFF -> B enables upload -> visibilitychange refreshes switch -> fill saves!
  await setHealthSync(false);
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeDisabled();

  await setHealthSync(true);
  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
  });
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await page.getByTestId('health-fill-accept').click();
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(3);
  expect(patchPayloads[2].fill_missing_metrics).toEqual({
    calories_kcal: 342,
    steps: 5120,
    avg_heart_rate_bpm: 151,
    max_heart_rate_bpm: 175,
  });
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toHaveCount(0);
});

test('recording completed receipt re-checks health sync switch on confirm, handles remote disable & race without false success, and refreshes on reverse enable', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  await page.addInitScript(() => {
    const startMs = Date.parse('2026-11-21T23:00:00Z');
    const endMs = Date.parse('2026-11-21T23:30:00Z');
    let session: Record<string, unknown> | null = {
      sessionId: `rec-hc-stale-${crypto.randomUUID()}`,
      accountId: '00000000-0000-4000-8000-000000000001',
      idempotencyKey: crypto.randomUUID(),
      title: '小票远端开关变更测试',
      status: 'recording',
      startedAtMs: startMs,
      endedAtMs: null,
      activeDurationMs: 1_800_000,
      segmentIndex: 0,
      pointCount: 3,
      previewDistanceM: 5120,
      lastPointTimeMs: endMs - 10_000,
      lastAccuracyM: 6,
      interruptedReason: null,
    };
    const points = [
      { lat: 31.23, lon: 121.47, elevationM: 12, accuracyM: 6, recordedAtMs: startMs, segmentIndex: 0 },
      { lat: 31.235, lon: 121.47, elevationM: 13, accuracyM: 6, recordedAtMs: startMs + 900_000, segmentIndex: 0 },
      { lat: 31.241, lon: 121.47, elevationM: 14, accuracyM: 6, recordedAtMs: endMs, segmentIndex: 0 },
    ];
    const perms = { location: 'granted', notification: 'granted', locationServicesEnabled: true };
    const buildState = () => ({
      serviceRunning: session?.status === 'recording',
      status: session ? session.status : 'idle',
      gpsStatus: session?.status === 'recording' ? 'good' : 'inactive',
      permissions: perms,
      session: session ? { ...session } : null,
    });
    const cap = (window as unknown as { Capacitor: { Plugins: Record<string, unknown> } }).Capacitor;
    cap.Plugins.LocationRecorder = {
      getCapabilities: async () => ({
        platform: 'android',
        native: true,
        backgroundSupported: true,
        requiresNotificationPermission: true,
        locationServicesEnabled: true,
      }),
      checkPermissions: async () => perms,
      syncAccountClaim: async () => ({ synced: true }),
      revokeAccountClaim: async () => ({ revoked: true }),
      getSessionState: async () => buildState(),
      getPoints: async () => ({ points: [...points] }),
      stopSession: async () => {
        if (session) {
          session.status = 'stopped';
          session.endedAtMs = endMs;
        }
        return { ...buildState(), points: [...points] };
      },
      acknowledgeHandoff: async () => {
        session = null;
        return { acknowledged: true };
      },
      discardSession: async () => {
        session = null;
        return { discarded: true };
      },
      addListener: async () => ({ remove: async () => {} }),
    };
  });

  let rejectPatchWithDisabled = false;
  const patchPayloads: Record<string, unknown>[] = [];
  await page.route('**/api/v1/activities/33333333-3333-4333-8333-333333333333', async (route) => {
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      if (rejectPatchWithDisabled) {
        rejectPatchWithDisabled = false;
        await route.fulfill({
          status: 409,
          json: {
            data: null,
            error: {
              code: 'HEALTH_SYNC_DISABLED',
              message: '健康数据云端保存未开启，请先在「设置 → 目标与隐私」中开启后再保存',
            },
            meta: { request_id: 'rec-hc-disabled' },
          },
        });
        return;
      }
      const fill = (body.fill_missing_metrics ?? {}) as Record<string, number>;
      await route.fulfill({
        status: 200,
        json: {
          data: {
            ...SYNTH_ACTIVITY_1,
            id: '33333333-3333-4333-8333-333333333333',
            calories_kcal: fill.calories_kcal ?? null,
            steps: fill.steps ?? null,
            avg_heart_rate_bpm: fill.avg_heart_rate_bpm ?? null,
            max_heart_rate_bpm: fill.max_heart_rate_bpm ?? null,
            health_fill_skipped_reason: null,
          },
          error: null,
          meta: { request_id: 'rec-hc-ok' },
        },
      });
      return;
    }
    await route.continue();
  });

  const setHealthSync = async (enabled: boolean) => {
    await page.evaluate(async (nextEnabled: boolean) => {
      const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
      const csrf = (await csrfRes.json()).data.csrf_token as string;
      await fetch('/api/v1/me/health-sync/settings', {
        method: 'PATCH',
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
        body: JSON.stringify({ enabled: nextEnabled }),
      });
    }, enabled);
  };

  // 1. Open completed receipt with sync ON -> open preview -> B disables upload -> A clicks accept.
  // Pre-confirm re-check catches disabled state, sends ZERO PATCH, and updates UI to disabled with explicit notice.
  await page.goto('/activities/record');
  await setHealthSync(true);
  await page.reload();
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();

  await setHealthSync(false);
  await page.getByTestId('health-fill-accept').click();
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByTestId('health-fill-stale-disabled')).toContainText('健康缺失指标未保存');
  await expect(page.getByTestId('recording-health-fill-done')).toHaveCount(0);
  expect(patchPayloads).toHaveLength(0);

  // 2. Reverse order on the SAME open receipt: B enables upload -> visibilitychange refreshes switch ->
  // first simulate server 409 race (UI must NOT claim done and refreshes switch to disabled),
  // then re-enable -> visibilitychange -> match & confirm succeeds cleanly.
  await setHealthSync(true);
  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
  });
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  rejectPatchWithDisabled = true;
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => patchPayloads.length).toBe(1);
  await expect(page.getByTestId('recording-health-fill-done')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-sync-disabled')).toBeVisible();
  await expect(page.getByText(/本次健康缺失指标未保存/)).toBeVisible();

  await page.evaluate(() => {
    Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
    document.dispatchEvent(new Event('visibilitychange'));
  });
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => patchPayloads.length).toBe(2);
  await expect(page.getByTestId('recording-health-fill-done')).toBeVisible();
});

test('activity editor reject, save, or cancel while health preview GET is pending never submits health PATCH and keeps ordinary edits working', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  let activityState = {
    ...SYNTH_ACTIVITY_1,
    calories_kcal: null as number | null,
    steps: null as number | null,
    avg_heart_rate_bpm: null as number | null,
    max_heart_rate_bpm: null as number | null,
    min_heart_rate_bpm: null as number | null,
  };
  const patchPayloads: Record<string, unknown>[] = [];
  const putRequests: string[] = [];
  let deferSettingsGet = false;
  const deferredSettingsGets: Array<() => Promise<void>> = [];

  await page.route('**/api/v1/me/health-sync/days*', async (route) => {
    if (route.request().method() === 'PUT') putRequests.push(route.request().url());
    await route.continue();
  });

  await page.route('**/api/v1/me/health-sync/settings', async (route) => {
    if (route.request().method() === 'GET' && deferSettingsGet) {
      await new Promise<void>((resolve) => {
        deferredSettingsGets.push(async () => {
          await route
            .fulfill({
              status: 200,
              json: {
                data: { enabled: true, stored_days: 0, latest_date: null, last_synced_at: null },
                error: null,
                meta: { request_id: 'hc-deferred-settings' },
              },
            })
            .catch(() => {});
          resolve();
        });
      });
      return;
    }
    await route.continue();
  });

  await page.route(`**/api/v1/activities/${SYNTH_ACTIVITY_1.id}`, async (route) => {
    if (route.request().method() === 'GET') {
      await route.fulfill({
        status: 200,
        json: { data: activityState, error: null, meta: { request_id: 'hc-race-get' } },
      });
      return;
    }
    if (route.request().method() === 'PATCH') {
      const body = route.request().postDataJSON() as Record<string, unknown>;
      patchPayloads.push(body);
      activityState = {
        ...activityState,
        title: typeof body.title === 'string' ? body.title : activityState.title,
      };
      await route.fulfill({
        status: 200,
        json: { data: activityState, error: null, meta: { request_id: 'hc-race-patch' } },
      });
      return;
    }
    await route.continue();
  });

  await page.goto(`/activities/${SYNTH_ACTIVITY_1.id}`);
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: true }),
    });
  });

  // 1. Click accept -> GET pending -> click reject -> resolve delayed GET -> zero PATCH, no accepted banner, ordinary edit works.
  await page.reload();
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-section')).toHaveAttribute('aria-label', 'Health Connect 缺失指标补全');
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();

  deferSettingsGet = true;
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => deferredSettingsGets.length).toBe(1);
  await expect(page.getByTestId('health-fill-accept')).toBeDisabled();
  await expect(page.getByTestId('health-fill-accept')).toHaveText('校验中…');

  await page.getByTestId('health-fill-reject').click();
  await expect(page.getByTestId('health-fill-preview')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-accepted')).toHaveCount(0);

  deferSettingsGet = false;
  await deferredSettingsGets.shift()!();
  await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 60)));

  await expect(page.getByTestId('health-fill-preview')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-accepted')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-sync-disabled')).toHaveCount(0);
  expect(patchPayloads).toHaveLength(0);

  // Ordinary edit after rejecting still saves normally with zero health fill.
  await page.locator('input[name="title"]').fill('放弃预览后普通编辑不受影响');
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(1);
  expect(patchPayloads[0].title).toBe('放弃预览后普通编辑不受影响');
  expect(patchPayloads[0].fill_missing_metrics).toBeUndefined();
  await expect(page.locator('#activity-title')).toHaveText('放弃预览后普通编辑不受影响');
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toHaveCount(0);

  // 2. Save clicked while preview confirm GET is still pending -> late GET never injects health fill.
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();

  deferSettingsGet = true;
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => deferredSettingsGets.length).toBe(1);
  await page.locator('input[name="title"]').fill('确认加载中直接保存普通编辑');
  await page.getByRole('button', { name: '保存修改' }).click();
  await expect.poll(() => patchPayloads.length).toBe(2);
  expect(patchPayloads[1].title).toBe('确认加载中直接保存普通编辑');
  expect(patchPayloads[1].fill_missing_metrics).toBeUndefined();
  await expect(page.locator('#activity-title')).toHaveText('确认加载中直接保存普通编辑');

  deferSettingsGet = false;
  await deferredSettingsGets.shift()!();
  await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 60)));
  expect(patchPayloads).toHaveLength(2);
  await expect(page.getByTestId('activity-health-fill-skipped-notice')).toHaveCount(0);

  // 3. Cancel editor while preview confirm GET is pending -> late GET causes zero PATCH and zero UI leak.
  await page.getByRole('button', { name: '编辑记录' }).click();
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();

  deferSettingsGet = true;
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => deferredSettingsGets.length).toBe(1);
  await page.getByRole('button', { name: '取消编辑' }).click();
  await expect(page.getByTestId('health-fill-section')).toHaveCount(0);

  deferSettingsGet = false;
  await deferredSettingsGets.shift()!();
  await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 60)));
  expect(patchPayloads).toHaveLength(2);
  expect(putRequests).toHaveLength(0);
});

test('recording completed receipt reject or dismiss while health preview GET is pending never submits health PATCH or shows false success', async ({
  page,
}) => {
  await loginRunner(page);
  await installMockHealthBridge(page, {
    availabilityStatus: 'available',
    initialGranted: ['exercise_sessions', 'distance', 'active_calories', 'steps', 'heart_rate'],
    summaryStatus: 'ok',
  });

  await page.addInitScript(() => {
    const startMs = Date.parse('2026-11-21T23:00:00Z');
    const endMs = Date.parse('2026-11-21T23:30:00Z');
    let session: Record<string, unknown> | null = {
      sessionId: `rec-hc-abort-${crypto.randomUUID()}`,
      accountId: '00000000-0000-4000-8000-000000000001',
      idempotencyKey: crypto.randomUUID(),
      title: '小票放弃预览竞态测试',
      status: 'recording',
      startedAtMs: startMs,
      endedAtMs: null,
      activeDurationMs: 1_800_000,
      segmentIndex: 0,
      pointCount: 3,
      previewDistanceM: 5120,
      lastPointTimeMs: endMs - 10_000,
      lastAccuracyM: 6,
      interruptedReason: null,
    };
    const points = [
      { lat: 31.23, lon: 121.47, elevationM: 12, accuracyM: 6, recordedAtMs: startMs, segmentIndex: 0 },
      { lat: 31.235, lon: 121.47, elevationM: 13, accuracyM: 6, recordedAtMs: startMs + 900_000, segmentIndex: 0 },
      { lat: 31.241, lon: 121.47, elevationM: 14, accuracyM: 6, recordedAtMs: endMs, segmentIndex: 0 },
    ];
    const perms = { location: 'granted', notification: 'granted', locationServicesEnabled: true };
    const buildState = () => ({
      serviceRunning: session?.status === 'recording',
      status: session ? session.status : 'idle',
      gpsStatus: session?.status === 'recording' ? 'good' : 'inactive',
      permissions: perms,
      session: session ? { ...session } : null,
    });
    const cap = (window as unknown as { Capacitor: { Plugins: Record<string, unknown> } }).Capacitor;
    cap.Plugins.LocationRecorder = {
      getCapabilities: async () => ({
        platform: 'android',
        native: true,
        backgroundSupported: true,
        requiresNotificationPermission: true,
        locationServicesEnabled: true,
      }),
      checkPermissions: async () => perms,
      syncAccountClaim: async () => ({ synced: true }),
      revokeAccountClaim: async () => ({ revoked: true }),
      getSessionState: async () => buildState(),
      getPoints: async () => ({ points: [...points] }),
      stopSession: async () => {
        if (session) {
          session.status = 'stopped';
          session.endedAtMs = endMs;
        }
        return { ...buildState(), points: [...points] };
      },
      acknowledgeHandoff: async () => {
        session = null;
        return { acknowledged: true };
      },
      discardSession: async () => {
        session = null;
        return { discarded: true };
      },
      addListener: async () => ({ remove: async () => {} }),
    };
  });

  const patchPayloads: Record<string, unknown>[] = [];
  const putRequests: string[] = [];
  let deferNextSettingsGets = 0;
  const deferredSettingsGets: Array<() => Promise<void>> = [];

  await page.route('**/api/v1/me/health-sync/days*', async (route) => {
    if (route.request().method() === 'PUT') putRequests.push(route.request().url());
    await route.continue();
  });

  await page.route('**/api/v1/me/health-sync/settings', async (route) => {
    if (route.request().method() === 'GET' && deferNextSettingsGets > 0) {
      deferNextSettingsGets--;
      await new Promise<void>((resolve) => {
        deferredSettingsGets.push(async () => {
          await route
            .fulfill({
              status: 200,
              json: {
                data: { enabled: true, stored_days: 0, latest_date: null, last_synced_at: null },
                error: null,
                meta: { request_id: 'rec-hc-deferred-settings' },
              },
            })
            .catch(() => {});
          resolve();
        });
      });
      return;
    }
    await route.continue();
  });

  await page.route('**/api/v1/activities/33333333-3333-4333-8333-333333333333', async (route) => {
    if (route.request().method() === 'PATCH') {
      patchPayloads.push(route.request().postDataJSON() as Record<string, unknown>);
      await route.fulfill({
        status: 200,
        json: {
          data: { ...SYNTH_ACTIVITY_1, id: '33333333-3333-4333-8333-333333333333' },
          error: null,
          meta: { request_id: 'rec-hc-abort-patch' },
        },
      });
      return;
    }
    await route.continue();
  });

  await page.goto('/activities/record');
  await page.evaluate(async () => {
    const csrfRes = await fetch('/api/v1/auth/csrf', { credentials: 'same-origin' });
    const csrf = (await csrfRes.json()).data.csrf_token as string;
    await fetch('/api/v1/me/health-sync/settings', {
      method: 'PATCH',
      credentials: 'same-origin',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ enabled: true }),
    });
  });

  await page.reload();
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('health-fill-section')).toHaveAttribute('aria-label', 'Health Connect 缺失指标补全');
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();

  // 1. Click accept -> GET pending -> click reject -> resolve delayed GET -> zero PATCH, no success banner, preview closed.
  deferNextSettingsGets = 1;
  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => deferredSettingsGets.length).toBe(1);
  await expect(page.getByTestId('health-fill-accept')).toBeDisabled();
  await expect(page.getByTestId('health-fill-accept')).toHaveText('校验中…');

  await page.getByTestId('health-fill-reject').click();
  await expect(page.getByTestId('health-fill-preview')).toHaveCount(0);
  await expect(page.getByTestId('recording-health-fill-done')).toHaveCount(0);

  await deferredSettingsGets.shift()!();
  await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 60)));

  expect(patchPayloads).toHaveLength(0);
  await expect(page.getByTestId('recording-health-fill-done')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-preview')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-sync-disabled')).toHaveCount(0);
  await expect(page.getByTestId('health-fill-match-btn')).toBeEnabled();

  // 2. Re-open preview, accept (preview GET succeeds, RecordingWorkspace onaccept GET is deferred),
  // then click "再跑一次" to dismiss receipt before GET resolves -> zero PATCH, no false success.
  await page.getByTestId('health-fill-match-btn').click();
  await expect(page.getByTestId('health-fill-preview')).toBeVisible();
  // 1st GET is ActivityHealthFillPreview.acceptPreview (let pass), 2nd GET is RecordingWorkspace.onaccept (defer)
  await page.evaluate(() => {});
  let seenAcceptPreviewGet = false;
  await page.unroute('**/api/v1/me/health-sync/settings');
  await page.route('**/api/v1/me/health-sync/settings', async (route) => {
    if (route.request().method() === 'GET') {
      if (!seenAcceptPreviewGet) {
        seenAcceptPreviewGet = true;
        await route.continue();
        return;
      }
      await new Promise<void>((resolve) => {
        deferredSettingsGets.push(async () => {
          await route
            .fulfill({
              status: 200,
              json: {
                data: { enabled: true, stored_days: 0, latest_date: null, last_synced_at: null },
                error: null,
                meta: { request_id: 'rec-hc-onaccept-deferred' },
              },
            })
            .catch(() => {});
          resolve();
        });
      });
      return;
    }
    await route.continue();
  });

  await page.getByTestId('health-fill-accept').click();
  await expect.poll(() => deferredSettingsGets.length).toBe(1);
  await page.getByTestId('recording-new-run-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toHaveCount(0);

  await deferredSettingsGets.shift()!();
  await page.evaluate(() => new Promise((resolve) => setTimeout(resolve, 60)));
  expect(patchPayloads).toHaveLength(0);
  expect(putRequests).toHaveLength(0);
  await expect(page.getByTestId('recording-health-fill-done')).toHaveCount(0);
});
