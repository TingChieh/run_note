import { isCapacitorNative, type CapacitorHealthDataPlugin, type CapacitorWindowRuntime } from '#lib/capacitor-env.ts';

/**
 * Unified, strictly read-only health metric set aligned with RunNote's running, alignment,
 * and recovery data fields. Both Android Health Connect and future iOS HealthKit map onto these IDs.
 */
export const HEALTH_METRICS = [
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
] as const;

export type HealthMetricId = (typeof HEALTH_METRICS)[number];

export const HEALTH_METRIC_LABELS: Record<HealthMetricId, string> = {
  steps: '步数',
  distance: '距离',
  active_calories: '活动热量',
  heart_rate: '心率',
  resting_heart_rate: '静息心率',
  sleep: '睡眠时长与分期',
  exercise_sessions: '运动记录',
  heart_rate_variability: '心率变异性 (HRV)',
  oxygen_saturation: '血氧饱和度',
  vo2_max: '最大摄氧量 (VO2max)',
  weight: '体重',
  body_fat: '体脂率',
};

export type HealthPlatform = 'android' | 'ios' | 'web';

export type HealthAvailabilityStatus = 'available' | 'provider_update_required' | 'unsupported' | 'web_unavailable';

export interface HealthAvailability {
  available: boolean;
  status: HealthAvailabilityStatus;
  platform: HealthPlatform;
  readOnly: true;
  supportedMetrics: HealthMetricId[];
  reason: string | null;
}

export type HealthPermissionState = 'not_requested' | 'granted' | 'partial' | 'denied' | 'revoked' | 'unsupported';

export interface HealthPermissionSnapshot {
  status: HealthPermissionState;
  granted: HealthMetricId[];
  denied: HealthMetricId[];
  revoked: HealthMetricId[];
  readOnly: true;
}

export interface HealthHeartRateSummary {
  avgBpm: number | null;
  minBpm: number | null;
  maxBpm: number | null;
  sampleCount: number;
}

export interface HealthSleepStages {
  awakeMinutes: number;
  awakeInBedMinutes: number;
  lightMinutes: number;
  deepMinutes: number;
  remMinutes: number;
}

export interface HealthSleepSession {
  bedtime: string;
  wakeTime: string;
  inBedMinutes: number;
  totalSleepMinutes: number;
  efficiencyPct: number | null;
  hasStages: boolean;
  stages: HealthSleepStages;
}

export interface HealthSummaryMetrics {
  steps: number | null;
  distanceMeters: number | null;
  activeCaloriesKcal: number | null;
  heartRate: HealthHeartRateSummary | null;
  restingHeartRateBpm: number | null;
  sleepMinutes: number | null;
  sleepDetail: HealthSleepSession | null;
  sleepSessions: HealthSleepSession[];
  hrvRmssdMs: number | null;
  oxygenSaturationPct: number | null;
  vo2MaxMlKgMin: number | null;
  weightKg: number | null;
  bodyFatPct: number | null;
  exerciseSessionsCount: number | null;
}

export type HealthExerciseKind = 'running' | 'running_treadmill' | 'walking' | 'hiking' | 'other';

export interface HealthExerciseSession {
  startTime: string;
  endTime: string;
  exerciseType: HealthExerciseKind;
  title: string | null;
  distanceMeters: number | null;
  activeCaloriesKcal: number | null;
  steps: number | null;
  avgHeartRateBpm: number | null;
  maxHeartRateBpm: number | null;
}

export interface HealthActivityWindowFallback {
  startTime: string;
  endTime: string;
  distanceMeters: number | null;
  activeCaloriesKcal: number | null;
  steps: number | null;
  avgHeartRateBpm: number | null;
  maxHeartRateBpm: number | null;
}

export interface HealthDailyAggregateItem {
  summary_date: string;
  timezone: string;
  steps?: number;
  distance_m?: number;
  active_calories_kcal?: number;
  avg_heart_rate_bpm?: number;
  min_heart_rate_bpm?: number;
  max_heart_rate_bpm?: number;
  resting_heart_rate_bpm?: number;
  sleep_minutes?: number;
  sleep_awake_minutes?: number;
  sleep_awake_in_bed_minutes?: number;
  sleep_light_minutes?: number;
  sleep_deep_minutes?: number;
  sleep_rem_minutes?: number;
  hrv_rmssd_ms?: number;
  oxygen_saturation_pct?: number;
  vo2_max_ml_kg_min?: number;
  weight_kg?: number;
  body_fat_pct?: number;
}

export type HealthSummaryStatus = 'ok' | 'empty' | 'denied' | 'revoked' | 'unsupported' | 'error';

export interface HealthSummaryResult {
  status: HealthSummaryStatus;
  windowStart: string | null;
  windowEnd: string | null;
  grantedMetrics: HealthMetricId[];
  metrics: HealthSummaryMetrics;
  readOnly: true;
  message: string | null;
}

export interface HealthActivityWindowResult {
  status: HealthSummaryStatus;
  grantedMetrics: HealthMetricId[];
  exerciseSessions: HealthExerciseSession[];
  windowFallback: HealthActivityWindowFallback | null;
  readOnly: true;
  message: string | null;
}

export interface HealthDailyAggregatesResult {
  status: HealthSummaryStatus;
  timezone: string | null;
  grantedMetrics: HealthMetricId[];
  days: HealthDailyAggregateItem[];
  readOnly: true;
  message: string | null;
}

/**
 * Cross-platform adapter contract.
 * - Android uses the in-repo HealthData Capacitor plugin backed by Jetpack Health Connect.
 * - Future iOS HealthKit implements the exact same contract without modifying Svelte UI code.
 */
export interface HealthProviderAdapter {
  readonly platform: HealthPlatform;
  getAvailability(): Promise<HealthAvailability>;
  checkPermissions(metrics?: HealthMetricId[]): Promise<HealthPermissionSnapshot>;
  requestPermissions(metrics?: HealthMetricId[]): Promise<HealthPermissionSnapshot>;
  readSummary(options?: {
    startDate?: string;
    endDate?: string;
    metrics?: HealthMetricId[];
  }): Promise<HealthSummaryResult>;
  readActivityWindow(options: {
    startDate: string;
    endDate: string;
    activityStart?: string;
    activityEnd?: string;
  }): Promise<HealthActivityWindowResult>;
  readDailyAggregates(options?: {
    startDate?: string;
    endDate?: string;
    timezone?: string;
    metrics?: HealthMetricId[];
  }): Promise<HealthDailyAggregatesResult>;
  openSettings(): Promise<boolean>;
}

const VALID_METRICS = new Set<string>(HEALTH_METRICS);
const GRANT_MARKER_PREFIX = 'runnote-health-grants:v1:';
const EXERCISE_KINDS = new Set<string>(['running', 'running_treadmill', 'walking', 'hiking', 'other']);
const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;

function isObject(value: unknown): value is Record<string, unknown> {
  return !!value && typeof value === 'object' && !Array.isArray(value);
}

export function normalizeMetrics(input?: readonly string[]): HealthMetricId[] {
  if (!input || input.length === 0) return [...HEALTH_METRICS];
  const seen = new Set<HealthMetricId>();
  for (const item of input) {
    if (VALID_METRICS.has(item)) seen.add(item as HealthMetricId);
  }
  return Array.from(seen);
}

function parseMetricArray(value: unknown): HealthMetricId[] {
  if (!Array.isArray(value)) return [];
  const out: HealthMetricId[] = [];
  for (const item of value) {
    if (typeof item === 'string' && VALID_METRICS.has(item) && !out.includes(item as HealthMetricId)) {
      out.push(item as HealthMetricId);
    }
  }
  return out;
}

function finiteNonNegative(value: unknown): number | null {
  return typeof value === 'number' && Number.isFinite(value) && value >= 0 ? value : null;
}

function finiteInRange(value: unknown, min: number, max: number): number | null {
  return typeof value === 'number' && Number.isFinite(value) && value >= min && value <= max ? value : null;
}

function validIso(value: unknown): string | null {
  return typeof value === 'string' && value.trim().length > 0 && Number.isFinite(Date.parse(value)) ? value : null;
}

export function emptyHealthMetrics(): HealthSummaryMetrics {
  return {
    steps: null,
    distanceMeters: null,
    activeCaloriesKcal: null,
    heartRate: null,
    restingHeartRateBpm: null,
    sleepMinutes: null,
    sleepDetail: null,
    sleepSessions: [],
    hrvRmssdMs: null,
    oxygenSaturationPct: null,
    vo2MaxMlKgMin: null,
    weightKg: null,
    bodyFatPct: null,
    exerciseSessionsCount: null,
  };
}

function parseHeartRate(value: unknown): HealthHeartRateSummary | null {
  if (!isObject(value)) return null;
  const avg = finiteNonNegative(value.avgBpm);
  const min = finiteNonNegative(value.minBpm);
  const max = finiteNonNegative(value.maxBpm);
  const count = finiteNonNegative(value.sampleCount);
  if (avg === null && min === null && max === null) return null;
  return {
    avgBpm: avg !== null ? Math.round(avg) : null,
    minBpm: min !== null ? Math.round(min) : null,
    maxBpm: max !== null ? Math.round(max) : null,
    sampleCount: count !== null ? Math.round(count) : 0,
  };
}

export function parseSleepSession(value: unknown): HealthSleepSession | null {
  if (!isObject(value)) return null;
  const bedtime = validIso(value.bedtime);
  const wakeTime = validIso(value.wakeTime);
  const inBed = finiteNonNegative(value.inBedMinutes);
  const totalSleep = finiteNonNegative(value.totalSleepMinutes);
  if (!bedtime || !wakeTime || inBed === null || totalSleep === null) return null;
  const rawStages = isObject(value.stages) ? value.stages : {};
  const stages: HealthSleepStages = {
    awakeMinutes: Math.round(finiteNonNegative(rawStages.awakeMinutes) ?? 0),
    awakeInBedMinutes: Math.round(finiteNonNegative(rawStages.awakeInBedMinutes) ?? 0),
    lightMinutes: Math.round(finiteNonNegative(rawStages.lightMinutes) ?? 0),
    deepMinutes: Math.round(finiteNonNegative(rawStages.deepMinutes) ?? 0),
    remMinutes: Math.round(finiteNonNegative(rawStages.remMinutes) ?? 0),
  };
  const hasStages = value.hasStages === true;
  const eff = finiteInRange(value.efficiencyPct, 0, 100);
  return {
    bedtime,
    wakeTime,
    inBedMinutes: Math.round(inBed),
    totalSleepMinutes: Math.round(totalSleep),
    efficiencyPct: hasStages && eff !== null ? Math.round(eff * 10) / 10 : null,
    hasStages,
    stages,
  };
}

function parseMetrics(value: unknown): HealthSummaryMetrics {
  if (!isObject(value)) return emptyHealthMetrics();
  const sleepSessions = Array.isArray(value.sleepSessions)
    ? value.sleepSessions.map(parseSleepSession).filter((s): s is HealthSleepSession => s !== null)
    : [];
  const sleepDetail = parseSleepSession(value.sleepDetail) ?? sleepSessions[0] ?? null;
  return {
    steps: finiteNonNegative(value.steps) !== null ? Math.round(value.steps as number) : null,
    distanceMeters: finiteNonNegative(value.distanceMeters),
    activeCaloriesKcal:
      finiteNonNegative(value.activeCaloriesKcal) !== null ? Math.round(value.activeCaloriesKcal as number) : null,
    heartRate: parseHeartRate(value.heartRate),
    restingHeartRateBpm:
      finiteNonNegative(value.restingHeartRateBpm) !== null ? Math.round(value.restingHeartRateBpm as number) : null,
    sleepMinutes: finiteNonNegative(value.sleepMinutes) !== null ? Math.round(value.sleepMinutes as number) : null,
    sleepDetail,
    sleepSessions,
    hrvRmssdMs: finiteInRange(value.hrvRmssdMs, 1, 500),
    oxygenSaturationPct: finiteInRange(value.oxygenSaturationPct, 50, 100),
    vo2MaxMlKgMin: finiteInRange(value.vo2MaxMlKgMin, 10, 120),
    weightKg: finiteInRange(value.weightKg, 20, 300),
    bodyFatPct: finiteInRange(value.bodyFatPct, 1, 80),
    exerciseSessionsCount:
      finiteNonNegative(value.exerciseSessionsCount) !== null
        ? Math.round(value.exerciseSessionsCount as number)
        : null,
  };
}

function parseExerciseSession(value: unknown): HealthExerciseSession | null {
  if (!isObject(value)) return null;
  const startTime = validIso(value.startTime);
  const endTime = validIso(value.endTime);
  if (!startTime || !endTime || Date.parse(endTime) <= Date.parse(startTime)) return null;
  const kindRaw = typeof value.exerciseType === 'string' ? value.exerciseType : 'other';
  const exerciseType: HealthExerciseKind = EXERCISE_KINDS.has(kindRaw) ? (kindRaw as HealthExerciseKind) : 'other';
  const dist = finiteNonNegative(value.distanceMeters);
  const cal = finiteNonNegative(value.activeCaloriesKcal);
  const steps = finiteNonNegative(value.steps);
  const avgHr = finiteInRange(value.avgHeartRateBpm, 1, 300);
  const maxHr = finiteInRange(value.maxHeartRateBpm, 1, 300);
  return {
    startTime,
    endTime,
    exerciseType,
    title: typeof value.title === 'string' && value.title.trim() ? value.title.trim().slice(0, 120) : null,
    distanceMeters: dist !== null && dist > 0 ? dist : null,
    activeCaloriesKcal: cal !== null && cal > 0 ? Math.round(cal) : null,
    steps: steps !== null && steps > 0 ? Math.round(steps) : null,
    avgHeartRateBpm: avgHr !== null ? Math.round(avgHr) : null,
    maxHeartRateBpm: maxHr !== null ? Math.round(maxHr) : null,
  };
}

function parseWindowFallback(value: unknown): HealthActivityWindowFallback | null {
  if (!isObject(value)) return null;
  const startTime = validIso(value.startTime);
  const endTime = validIso(value.endTime);
  if (!startTime || !endTime || Date.parse(endTime) <= Date.parse(startTime)) return null;
  const dist = finiteNonNegative(value.distanceMeters);
  const cal = finiteNonNegative(value.activeCaloriesKcal);
  const steps = finiteNonNegative(value.steps);
  const avgHr = finiteInRange(value.avgHeartRateBpm, 1, 300);
  const maxHr = finiteInRange(value.maxHeartRateBpm, 1, 300);
  if (dist === null && cal === null && steps === null && avgHr === null && maxHr === null) return null;
  return {
    startTime,
    endTime,
    distanceMeters: dist !== null && dist > 0 ? dist : null,
    activeCaloriesKcal: cal !== null && cal > 0 ? Math.round(cal) : null,
    steps: steps !== null && steps > 0 ? Math.round(steps) : null,
    avgHeartRateBpm: avgHr !== null ? Math.round(avgHr) : null,
    maxHeartRateBpm: maxHr !== null ? Math.round(maxHr) : null,
  };
}

/**
 * Strictly whitelists only approved daily aggregate fields; drops any raw samples, GPS, or unknown keys.
 */
export function parseDailyAggregateItem(value: unknown): HealthDailyAggregateItem | null {
  if (!isObject(value)) return null;
  const dateStr = typeof value.summary_date === 'string' ? value.summary_date.trim() : '';
  const tz = typeof value.timezone === 'string' ? value.timezone.trim() : '';
  if (!DATE_RE.test(dateStr) || !tz || tz.length > 64) return null;
  const out: HealthDailyAggregateItem = { summary_date: dateStr, timezone: tz };
  let hasMetric = false;

  const setInt = (key: keyof HealthDailyAggregateItem, raw: unknown, min: number, max: number) => {
    const n = finiteInRange(raw, min, max);
    if (n !== null) {
      (out as unknown as Record<string, unknown>)[key] = Math.round(n);
      hasMetric = true;
    }
  };
  const setNum = (key: keyof HealthDailyAggregateItem, raw: unknown, min: number, max: number, digits = 2) => {
    const n = finiteInRange(raw, min, max);
    if (n !== null) {
      const factor = 10 ** digits;
      (out as unknown as Record<string, unknown>)[key] = Math.round(n * factor) / factor;
      hasMetric = true;
    }
  };

  setInt('steps', value.steps, 0, 999999999);
  setNum('distance_m', value.distance_m, 0, 999999999.999, 3);
  setInt('active_calories_kcal', value.active_calories_kcal, 0, 999999999);
  setInt('avg_heart_rate_bpm', value.avg_heart_rate_bpm, 1, 300);
  setInt('min_heart_rate_bpm', value.min_heart_rate_bpm, 1, 300);
  setInt('max_heart_rate_bpm', value.max_heart_rate_bpm, 1, 300);
  setInt('resting_heart_rate_bpm', value.resting_heart_rate_bpm, 1, 300);
  setInt('sleep_minutes', value.sleep_minutes, 0, 1440);
  setInt('sleep_awake_minutes', value.sleep_awake_minutes, 0, 1440);
  setInt('sleep_awake_in_bed_minutes', value.sleep_awake_in_bed_minutes, 0, 1440);
  setInt('sleep_light_minutes', value.sleep_light_minutes, 0, 1440);
  setInt('sleep_deep_minutes', value.sleep_deep_minutes, 0, 1440);
  setInt('sleep_rem_minutes', value.sleep_rem_minutes, 0, 1440);
  setNum('hrv_rmssd_ms', value.hrv_rmssd_ms, 0.01, 1000, 2);
  setNum('oxygen_saturation_pct', value.oxygen_saturation_pct, 50, 100, 2);
  setNum('vo2_max_ml_kg_min', value.vo2_max_ml_kg_min, 0.01, 150, 2);
  setNum('weight_kg', value.weight_kg, 0.01, 500, 2);
  setNum('body_fat_pct', value.body_fat_pct, 0.01, 100, 2);

  return hasMetric ? out : null;
}

/**
 * Strips any health metric numbers or tokens before writing diagnostic telemetry.
 */
export function sanitizeHealthLog(event: {
  action: string;
  platform: HealthPlatform;
  status: string;
  grantedCount?: number;
  deniedCount?: number;
}): string {
  return `health:${event.platform}:${event.action}:${event.status}(g=${event.grantedCount ?? 0},d=${event.deniedCount ?? 0})`;
}

export interface GrantHistoryStore {
  read(accountKey: string): { requested: boolean; previouslyGranted: HealthMetricId[] };
  write(accountKey: string, state: { requested: boolean; previouslyGranted: HealthMetricId[] }): void;
  clear(accountKey?: string): void;
}

export function createBrowserGrantHistoryStore(storage?: Storage | null): GrantHistoryStore {
  const resolveStorage = (): Storage | null => {
    if (storage !== undefined) return storage;
    try {
      return typeof window !== 'undefined' ? window.localStorage : null;
    } catch {
      return null;
    }
  };
  return {
    read(accountKey) {
      const store = resolveStorage();
      if (!store) return { requested: false, previouslyGranted: [] };
      try {
        const raw = store.getItem(`${GRANT_MARKER_PREFIX}${accountKey}`);
        if (!raw) return { requested: false, previouslyGranted: [] };
        const parsed: unknown = JSON.parse(raw);
        if (!isObject(parsed)) return { requested: false, previouslyGranted: [] };
        return {
          requested: parsed.requested === true,
          previouslyGranted: parseMetricArray(parsed.previouslyGranted),
        };
      } catch {
        return { requested: false, previouslyGranted: [] };
      }
    },
    write(accountKey, state) {
      const store = resolveStorage();
      if (!store) return;
      try {
        store.setItem(
          `${GRANT_MARKER_PREFIX}${accountKey}`,
          JSON.stringify({
            requested: state.requested,
            previouslyGranted: parseMetricArray(state.previouslyGranted),
          }),
        );
      } catch {
        /* Storage quota or privacy mode must never break health permission flow. */
      }
    },
    clear(accountKey) {
      const store = resolveStorage();
      if (!store) return;
      try {
        if (accountKey) {
          store.removeItem(`${GRANT_MARKER_PREFIX}${accountKey}`);
          return;
        }
        const toDelete: string[] = [];
        for (let i = 0; i < store.length; i += 1) {
          const key = store.key(i);
          if (key && key.startsWith(GRANT_MARKER_PREFIX)) toDelete.push(key);
        }
        for (const key of toDelete) store.removeItem(key);
      } catch {
        /* Ignore storage errors on cleanup. */
      }
    },
  };
}

export interface HealthClientOptions {
  accountKey?: string;
  windowRef?: Window & { Capacitor?: CapacitorWindowRuntime };
  grantStore?: GrantHistoryStore;
}

function detectPlatform(win: (Window & { Capacitor?: CapacitorWindowRuntime }) | undefined): HealthPlatform {
  if (!win || !isCapacitorNative(win)) return 'web';
  const raw = win.Capacitor?.getPlatform?.();
  if (raw === 'ios') return 'ios';
  return 'android';
}

function resolvePermissionSnapshot(
  raw: unknown,
  requested: HealthMetricId[],
  history: { requested: boolean; previouslyGranted: HealthMetricId[] },
  wasInteractiveRequest: boolean,
): HealthPermissionSnapshot {
  if (!isObject(raw)) {
    return { status: 'unsupported', granted: [], denied: requested, revoked: [], readOnly: true };
  }
  if (raw.status === 'unsupported') {
    return { status: 'unsupported', granted: [], denied: requested, revoked: [], readOnly: true };
  }
  const granted = parseMetricArray(raw.granted).filter((m) => requested.includes(m));
  const denied = requested.filter((m) => !granted.includes(m));
  const revoked = history.previouslyGranted.filter((m) => requested.includes(m) && !granted.includes(m));

  let status: HealthPermissionState;
  if (granted.length === requested.length && requested.length > 0) {
    status = 'granted';
  } else if (revoked.length > 0 && granted.length === 0) {
    status = 'revoked';
  } else if (granted.length > 0) {
    status = 'partial';
  } else if (wasInteractiveRequest || history.requested) {
    status = 'denied';
  } else {
    status = 'not_requested';
  }

  return { status, granted, denied, revoked, readOnly: true };
}

function hasAnySummaryData(metrics: HealthSummaryMetrics): boolean {
  return (
    metrics.steps !== null ||
    metrics.distanceMeters !== null ||
    metrics.activeCaloriesKcal !== null ||
    metrics.heartRate !== null ||
    metrics.restingHeartRateBpm !== null ||
    metrics.sleepMinutes !== null ||
    metrics.sleepDetail !== null ||
    metrics.hrvRmssdMs !== null ||
    metrics.oxygenSaturationPct !== null ||
    metrics.vo2MaxMlKgMin !== null ||
    metrics.weightKg !== null ||
    metrics.bodyFatPct !== null ||
    metrics.exerciseSessionsCount !== null
  );
}

/**
 * Creates a platform-neutral read-only health data client.
 * Safely degrades to `web_unavailable` during SSR and in standard desktop/mobile browsers.
 */
export function createHealthClient(options: HealthClientOptions = {}): HealthProviderAdapter {
  const win =
    options.windowRef ??
    (typeof window !== 'undefined' ? (window as Window & { Capacitor?: CapacitorWindowRuntime }) : undefined);
  const platform = detectPlatform(win);
  const plugin: CapacitorHealthDataPlugin | undefined =
    win && isCapacitorNative(win) ? win.Capacitor?.Plugins?.HealthData : undefined;
  const accountKey = options.accountKey ?? 'default';
  const grantStore = options.grantStore ?? createBrowserGrantHistoryStore();

  const unavailableAvailability = (): HealthAvailability => ({
    available: false,
    status: platform === 'web' ? 'web_unavailable' : 'unsupported',
    platform,
    readOnly: true,
    supportedMetrics: [],
    reason:
      platform === 'web'
        ? '设备健康数据读取仅在 RunNote 移动端 App（Android Health Connect / 未来 iOS HealthKit）中可用。'
        : '当前设备暂不支持只读健康数据桥接。',
  });

  return {
    platform,

    async getAvailability(): Promise<HealthAvailability> {
      if (!plugin || typeof plugin.getAvailability !== 'function') {
        return unavailableAvailability();
      }
      try {
        const raw = await plugin.getAvailability();
        if (!isObject(raw)) return unavailableAvailability();
        const status =
          raw.status === 'available' || raw.status === 'provider_update_required' || raw.status === 'unsupported'
            ? raw.status
            : 'unsupported';
        const supportedMetrics = parseMetricArray(raw.supportedMetrics);
        const reportedPlatform = raw.platform === 'ios' ? 'ios' : raw.platform === 'android' ? 'android' : platform;
        return {
          available: raw.available === true && status === 'available',
          status,
          platform: reportedPlatform,
          readOnly: true,
          supportedMetrics: supportedMetrics.length ? supportedMetrics : [...HEALTH_METRICS],
          reason: typeof raw.reason === 'string' && raw.reason.trim() ? raw.reason : null,
        };
      } catch {
        return {
          available: false,
          status: 'unsupported',
          platform,
          readOnly: true,
          supportedMetrics: [],
          reason: '无法检测 Health Connect 服务状态，请稍后重试。',
        };
      }
    },

    async checkPermissions(metrics?: HealthMetricId[]): Promise<HealthPermissionSnapshot> {
      const requested = normalizeMetrics(metrics);
      if (!plugin || typeof plugin.checkPermissions !== 'function') {
        return { status: 'unsupported', granted: [], denied: requested, revoked: [], readOnly: true };
      }
      try {
        const raw = await plugin.checkPermissions({ metrics: requested });
        const history = grantStore.read(accountKey);
        const snapshot = resolvePermissionSnapshot(raw, requested, history, false);
        if (snapshot.granted.length > 0) {
          grantStore.write(accountKey, {
            requested: true,
            previouslyGranted: Array.from(new Set([...history.previouslyGranted, ...snapshot.granted])),
          });
        }
        return snapshot;
      } catch {
        return { status: 'unsupported', granted: [], denied: requested, revoked: [], readOnly: true };
      }
    },

    async requestPermissions(metrics?: HealthMetricId[]): Promise<HealthPermissionSnapshot> {
      const requested = normalizeMetrics(metrics);
      if (!plugin || typeof plugin.requestPermissions !== 'function') {
        return { status: 'unsupported', granted: [], denied: requested, revoked: [], readOnly: true };
      }
      const history = grantStore.read(accountKey);
      const raw = await plugin.requestPermissions({ metrics: requested });
      const snapshot = resolvePermissionSnapshot(raw, requested, history, true);
      grantStore.write(accountKey, {
        requested: true,
        previouslyGranted: snapshot.granted.length > 0 ? snapshot.granted : history.previouslyGranted,
      });
      return snapshot;
    },

    async readSummary(readOptions = {}): Promise<HealthSummaryResult> {
      const requested = normalizeMetrics(readOptions.metrics);
      if (!plugin || typeof plugin.readSummary !== 'function') {
        return {
          status: 'unsupported',
          windowStart: null,
          windowEnd: null,
          grantedMetrics: [],
          metrics: emptyHealthMetrics(),
          readOnly: true,
          message: unavailableAvailability().reason,
        };
      }
      try {
        const raw = await plugin.readSummary({
          startDate: readOptions.startDate,
          endDate: readOptions.endDate,
          metrics: requested,
        });
        if (!isObject(raw)) {
          return {
            status: 'error',
            windowStart: null,
            windowEnd: null,
            grantedMetrics: [],
            metrics: emptyHealthMetrics(),
            readOnly: true,
            message: '设备健康数据返回格式无效',
          };
        }
        const history = grantStore.read(accountKey);
        const grantedMetrics = parseMetricArray(raw.grantedMetrics);
        const rawStatus = raw.status;
        if (rawStatus === 'unsupported') {
          return {
            status: 'unsupported',
            windowStart: null,
            windowEnd: null,
            grantedMetrics: [],
            metrics: emptyHealthMetrics(),
            readOnly: true,
            message: '当前设备不支持 Health Connect。',
          };
        }
        if (rawStatus === 'denied') {
          const wasGranted = history.previouslyGranted.some((m) => requested.includes(m));
          return {
            status: wasGranted ? 'revoked' : 'denied',
            windowStart: typeof raw.windowStart === 'string' ? raw.windowStart : null,
            windowEnd: typeof raw.windowEnd === 'string' ? raw.windowEnd : null,
            grantedMetrics: [],
            metrics: emptyHealthMetrics(),
            readOnly: true,
            message: wasGranted
              ? '健康数据权限已被撤销，请重新授权或在系统设置中开启只读权限。'
              : '尚未获得只读健康数据权限。',
          };
        }
        const metrics = parseMetrics(raw.metrics);
        return {
          status: rawStatus === 'empty' || !hasAnySummaryData(metrics) ? 'empty' : 'ok',
          windowStart: typeof raw.windowStart === 'string' ? raw.windowStart : null,
          windowEnd: typeof raw.windowEnd === 'string' ? raw.windowEnd : null,
          grantedMetrics,
          metrics,
          readOnly: true,
          message: null,
        };
      } catch {
        return {
          status: 'error',
          windowStart: null,
          windowEnd: null,
          grantedMetrics: [],
          metrics: emptyHealthMetrics(),
          readOnly: true,
          message: '读取设备健康数据失败，请稍后重试。',
        };
      }
    },

    async readActivityWindow(readOptions): Promise<HealthActivityWindowResult> {
      if (!plugin || typeof plugin.readActivityWindow !== 'function') {
        return {
          status: 'unsupported',
          grantedMetrics: [],
          exerciseSessions: [],
          windowFallback: null,
          readOnly: true,
          message: unavailableAvailability().reason,
        };
      }
      try {
        const raw = await plugin.readActivityWindow(readOptions);
        if (!isObject(raw)) {
          return {
            status: 'error',
            grantedMetrics: [],
            exerciseSessions: [],
            windowFallback: null,
            readOnly: true,
            message: '设备运动记录返回格式无效',
          };
        }
        const history = grantStore.read(accountKey);
        const grantedMetrics = parseMetricArray(raw.grantedMetrics);
        if (raw.status === 'unsupported') {
          return {
            status: 'unsupported',
            grantedMetrics: [],
            exerciseSessions: [],
            windowFallback: null,
            readOnly: true,
            message: '当前设备不支持 Health Connect。',
          };
        }
        if (raw.status === 'denied') {
          const wasGranted = history.previouslyGranted.length > 0;
          return {
            status: wasGranted ? 'revoked' : 'denied',
            grantedMetrics: [],
            exerciseSessions: [],
            windowFallback: null,
            readOnly: true,
            message: wasGranted ? '健康数据权限已被撤销，请重新授权。' : '尚未获得运动/健康指标读取权限。',
          };
        }
        const sessions = Array.isArray(raw.exerciseSessions)
          ? raw.exerciseSessions.map(parseExerciseSession).filter((s): s is HealthExerciseSession => s !== null)
          : [];
        const fallback = parseWindowFallback(raw.windowFallback);
        return {
          status: sessions.length > 0 || fallback !== null ? 'ok' : 'empty',
          grantedMetrics,
          exerciseSessions: sessions,
          windowFallback: fallback,
          readOnly: true,
          message: null,
        };
      } catch {
        return {
          status: 'error',
          grantedMetrics: [],
          exerciseSessions: [],
          windowFallback: null,
          readOnly: true,
          message: '读取设备运动记录失败，请稍后重试。',
        };
      }
    },

    async readDailyAggregates(readOptions = {}): Promise<HealthDailyAggregatesResult> {
      const requested: HealthMetricId[] = normalizeMetrics(readOptions.metrics).filter((m) => m !== 'exercise_sessions');
      if (!plugin || typeof plugin.readDailyAggregates !== 'function') {
        return {
          status: 'unsupported',
          timezone: readOptions.timezone ?? null,
          grantedMetrics: [],
          days: [],
          readOnly: true,
          message: unavailableAvailability().reason,
        };
      }
      try {
        const raw = await plugin.readDailyAggregates({
          startDate: readOptions.startDate,
          endDate: readOptions.endDate,
          timezone: readOptions.timezone,
          metrics: requested,
        });
        if (!isObject(raw)) {
          return {
            status: 'error',
            timezone: readOptions.timezone ?? null,
            grantedMetrics: [],
            days: [],
            readOnly: true,
            message: '每日健康汇总返回格式无效',
          };
        }
        const history = grantStore.read(accountKey);
        const grantedMetrics = parseMetricArray(raw.grantedMetrics);
        const tz = typeof raw.timezone === 'string' ? raw.timezone : (readOptions.timezone ?? null);
        if (raw.status === 'unsupported') {
          return {
            status: 'unsupported',
            timezone: tz,
            grantedMetrics: [],
            days: [],
            readOnly: true,
            message: '当前设备不支持 Health Connect。',
          };
        }
        if (raw.status === 'denied') {
          const wasGranted = history.previouslyGranted.some((m) => requested.includes(m));
          return {
            status: wasGranted ? 'revoked' : 'denied',
            timezone: tz,
            grantedMetrics: [],
            days: [],
            readOnly: true,
            message: wasGranted ? '健康数据权限已被撤销，已停止上传。' : '尚未授予健康数据读取权限。',
          };
        }
        const days = Array.isArray(raw.days)
          ? raw.days.map(parseDailyAggregateItem).filter((d): d is HealthDailyAggregateItem => d !== null)
          : [];
        return {
          status: days.length > 0 ? 'ok' : 'empty',
          timezone: tz,
          grantedMetrics,
          days,
          readOnly: true,
          message: null,
        };
      } catch {
        return {
          status: 'error',
          timezone: readOptions.timezone ?? null,
          grantedMetrics: [],
          days: [],
          readOnly: true,
          message: '读取每日健康汇总失败，请稍后重试。',
        };
      }
    },

    async openSettings(): Promise<boolean> {
      if (!plugin || typeof plugin.openSettings !== 'function') return false;
      try {
        const raw = await plugin.openSettings();
        return isObject(raw) ? raw.opened !== false : true;
      } catch {
        return false;
      }
    },
  };
}

export function clearHealthGrantHistory(accountKey?: string, store?: GrantHistoryStore): void {
  (store ?? createBrowserGrantHistoryStore()).clear(accountKey);
}

export function formatSleepMinutes(minutes: number | null): string {
  if (minutes === null || !Number.isFinite(minutes) || minutes <= 0) return '—';
  if (minutes < 60) return `${Math.round(minutes)} 分钟`;
  const hours = Math.round((minutes / 60) * 10) / 10;
  return `${Number.isInteger(hours) ? hours : hours.toFixed(1)} 小时`;
}

export function formatSleepClock(iso: string | null, timezone?: string): string {
  if (!iso) return '—';
  const ts = Date.parse(iso);
  if (!Number.isFinite(ts)) return '—';
  try {
    return new Intl.DateTimeFormat('zh-CN', {
      ...(timezone ? { timeZone: timezone } : {}),
      hour: '2-digit',
      minute: '2-digit',
      hourCycle: 'h23',
    }).format(new Date(ts));
  } catch {
    return '—';
  }
}
