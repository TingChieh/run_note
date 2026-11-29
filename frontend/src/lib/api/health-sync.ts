import { parseDailyAggregateItem, type HealthDailyAggregateItem } from '#lib/capacitor-health.ts';

export interface HealthSyncSettings {
  enabled: boolean;
  stored_days: number;
  latest_date: string | null;
  last_synced_at: string | null;
}

export interface HealthDailySummaryRow {
  id: string;
  summary_date: string;
  timezone: string;
  steps: number | null;
  distance_m: number | string | null;
  active_calories_kcal: number | null;
  avg_heart_rate_bpm: number | null;
  min_heart_rate_bpm: number | null;
  max_heart_rate_bpm: number | null;
  resting_heart_rate_bpm: number | null;
  sleep_minutes: number | null;
  sleep_awake_minutes: number | null;
  sleep_awake_in_bed_minutes: number | null;
  sleep_light_minutes: number | null;
  sleep_deep_minutes: number | null;
  sleep_rem_minutes: number | null;
  hrv_rmssd_ms: number | string | null;
  oxygen_saturation_pct: number | string | null;
  vo2_max_ml_kg_min: number | string | null;
  weight_kg: number | string | null;
  body_fat_pct: number | string | null;
  updated_at: string;
}

export interface HealthDailySummaryList {
  items: HealthDailySummaryRow[];
  total: number;
  limit: number;
  offset: number;
}

export interface HealthDailySyncResult {
  synced_count: number;
  created_count: number;
  updated_count: number;
  items: HealthDailySummaryRow[];
}

export class HealthSyncError extends Error {
  constructor(
    message: string,
    public status: number,
    public code = 'REQUEST_FAILED',
  ) {
    super(message);
  }
}

const DATE_RE = /^\d{4}-\d{2}-\d{2}$/;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const isObject = (value: unknown): value is Record<string, unknown> =>
  !!value && typeof value === 'object' && !Array.isArray(value);

function invalid(): never {
  throw new HealthSyncError('健康汇总服务返回了无效响应，请刷新重试', 502, 'INVALID_RESPONSE');
}

function nullableInt(value: unknown, min: number, max: number): number | null {
  if (value === null) return null;
  if (typeof value !== 'number' || !Number.isInteger(value) || value < min || value > max) invalid();
  return value;
}

function nullableMetric(value: unknown, min: number, max: number): number | string | null {
  if (value === null) return null;
  if (typeof value !== 'number' && typeof value !== 'string') invalid();
  const parsed = Number(value);
  if (!Number.isFinite(parsed) || parsed < min || parsed > max) invalid();
  return value;
}

export function parseHealthSyncSettings(value: unknown): HealthSyncSettings {
  if (!isObject(value)) invalid();
  if (typeof value.enabled !== 'boolean') invalid();
  if (typeof value.stored_days !== 'number' || !Number.isInteger(value.stored_days) || value.stored_days < 0) invalid();
  if (value.latest_date !== null && (typeof value.latest_date !== 'string' || !DATE_RE.test(value.latest_date)))
    invalid();
  if (
    value.last_synced_at !== null &&
    (typeof value.last_synced_at !== 'string' || !Number.isFinite(Date.parse(value.last_synced_at)))
  ) {
    invalid();
  }
  return {
    enabled: value.enabled,
    stored_days: value.stored_days,
    latest_date: value.latest_date,
    last_synced_at: value.last_synced_at,
  };
}

export function parseHealthDailySummaryRow(value: unknown): HealthDailySummaryRow {
  if (!isObject(value)) invalid();
  if (typeof value.id !== 'string' || !UUID_RE.test(value.id)) invalid();
  if (typeof value.summary_date !== 'string' || !DATE_RE.test(value.summary_date)) invalid();
  if (typeof value.timezone !== 'string' || !value.timezone.trim()) invalid();
  if (typeof value.updated_at !== 'string' || !Number.isFinite(Date.parse(value.updated_at))) invalid();
  return {
    id: value.id,
    summary_date: value.summary_date,
    timezone: value.timezone,
    steps: nullableInt(value.steps, 0, 999999999),
    distance_m: nullableMetric(value.distance_m, 0, 999999999.999),
    active_calories_kcal: nullableInt(value.active_calories_kcal, 0, 999999999),
    avg_heart_rate_bpm: nullableInt(value.avg_heart_rate_bpm, 1, 300),
    min_heart_rate_bpm: nullableInt(value.min_heart_rate_bpm, 1, 300),
    max_heart_rate_bpm: nullableInt(value.max_heart_rate_bpm, 1, 300),
    resting_heart_rate_bpm: nullableInt(value.resting_heart_rate_bpm, 1, 300),
    sleep_minutes: nullableInt(value.sleep_minutes, 0, 1440),
    sleep_awake_minutes: nullableInt(value.sleep_awake_minutes, 0, 1440),
    sleep_awake_in_bed_minutes: nullableInt(value.sleep_awake_in_bed_minutes, 0, 1440),
    sleep_light_minutes: nullableInt(value.sleep_light_minutes, 0, 1440),
    sleep_deep_minutes: nullableInt(value.sleep_deep_minutes, 0, 1440),
    sleep_rem_minutes: nullableInt(value.sleep_rem_minutes, 0, 1440),
    hrv_rmssd_ms: nullableMetric(value.hrv_rmssd_ms, 0, 1000),
    oxygen_saturation_pct: nullableMetric(value.oxygen_saturation_pct, 50, 100),
    vo2_max_ml_kg_min: nullableMetric(value.vo2_max_ml_kg_min, 0, 150),
    weight_kg: nullableMetric(value.weight_kg, 0, 500),
    body_fat_pct: nullableMetric(value.body_fat_pct, 0, 100),
    updated_at: value.updated_at,
  };
}

export interface HealthSyncRequestOptions {
  signal?: AbortSignal;
  shouldContinue?: () => boolean;
}

function assertNotAborted(options?: HealthSyncRequestOptions): void {
  if (options?.signal?.aborted || (options?.shouldContinue && !options.shouldContinue())) {
    throw new HealthSyncError('应用已切换至后台，已取消本次上传', 0, 'ABORTED');
  }
}

function combinedSignal(signal?: AbortSignal): AbortSignal {
  const timeout = AbortSignal.timeout(10000);
  if (!signal) return timeout;
  if (typeof AbortSignal.any === 'function') {
    return AbortSignal.any([signal, timeout]);
  }
  return signal;
}

async function request(
  path: string,
  init: RequestInit,
  fetcher: typeof fetch,
  options?: HealthSyncRequestOptions,
): Promise<unknown> {
  assertNotAborted(options);
  let response: Response;
  try {
    response = await fetcher(path, {
      ...init,
      credentials: 'same-origin',
      cache: 'no-store',
      signal: combinedSignal(options?.signal),
    });
  } catch {
    if (options?.signal?.aborted || (options?.shouldContinue && !options.shouldContinue())) {
      throw new HealthSyncError('应用已切换至后台，已取消本次上传', 0, 'ABORTED');
    }
    throw new HealthSyncError('无法连接健康汇总服务，请稍后重试', 503, 'NETWORK_ERROR');
  }
  if (response.status === 401) throw new HealthSyncError('登录已过期，请重新登录', 401, 'AUTH_REQUIRED');
  let body: unknown;
  try {
    body = await response.json();
  } catch {
    if (!response.ok) throw new HealthSyncError(`请求失败（${response.status}），请稍后重试`, response.status);
    invalid();
  }
  if (!isObject(body)) invalid();
  if (!response.ok || body.error) {
    const err = isObject(body.error) ? body.error : {};
    const msg = typeof err.message === 'string' ? err.message : `请求失败（${response.status}），请稍后重试`;
    const code = typeof err.code === 'string' ? err.code : 'REQUEST_FAILED';
    throw new HealthSyncError(msg, response.status, code);
  }
  return body.data;
}

async function write(
  path: string,
  method: 'PATCH' | 'PUT' | 'DELETE',
  payload: unknown,
  fetcher: typeof fetch,
  options?: HealthSyncRequestOptions,
) {
  assertNotAborted(options);
  const csrf = await request('/api/v1/auth/csrf', {}, fetcher, options);
  if (!isObject(csrf) || typeof csrf.csrf_token !== 'string' || !csrf.csrf_token) invalid();
  assertNotAborted(options);
  return request(
    path,
    {
      method,
      headers: {
        'Content-Type': 'application/json',
        'X-CSRF-Token': csrf.csrf_token,
      },
      ...(payload === undefined ? {} : { body: JSON.stringify(payload) }),
    },
    fetcher,
    options,
  );
}

export async function readHealthSyncSettings(
  fetcher: typeof fetch = fetch,
  options?: HealthSyncRequestOptions,
): Promise<HealthSyncSettings> {
  return parseHealthSyncSettings(await request('/api/v1/me/health-sync/settings', {}, fetcher, options));
}

export async function updateHealthSyncSettings(
  enabled: boolean,
  fetcher: typeof fetch = fetch,
): Promise<HealthSyncSettings> {
  return parseHealthSyncSettings(await write('/api/v1/me/health-sync/settings', 'PATCH', { enabled }, fetcher));
}

export async function readHealthDailySummaries(
  options: { from?: string; to?: string; limit?: number; offset?: number } = {},
  fetcher: typeof fetch = fetch,
): Promise<HealthDailySummaryList> {
  const params = new URLSearchParams();
  if (options.from) params.set('from', options.from);
  if (options.to) params.set('to', options.to);
  if (options.limit !== undefined) params.set('limit', String(options.limit));
  if (options.offset !== undefined) params.set('offset', String(options.offset));
  const query = params.toString();
  const data = await request(`/api/v1/me/health-sync/days${query ? `?${query}` : ''}`, {}, fetcher);
  if (
    !isObject(data) ||
    !Array.isArray(data.items) ||
    typeof data.total !== 'number' ||
    typeof data.limit !== 'number' ||
    typeof data.offset !== 'number'
  ) {
    invalid();
  }
  return {
    items: data.items.map(parseHealthDailySummaryRow),
    total: data.total,
    limit: data.limit,
    offset: data.offset,
  };
}

export async function uploadHealthDailySummaries(
  items: HealthDailyAggregateItem[],
  fetcher: typeof fetch = fetch,
  options?: HealthSyncRequestOptions,
): Promise<HealthDailySyncResult> {
  assertNotAborted(options);
  // Enforce client-side allowlist reconstruction so zero raw samples or unexpected keys ever leave the device.
  const sanitized = items
    .map(parseDailyAggregateItem)
    .filter((item): item is HealthDailyAggregateItem => item !== null)
    .slice(0, 31);
  if (sanitized.length === 0) {
    throw new HealthSyncError('当前没有可上传的每日健康汇总数据', 422, 'EMPTY_SYNC_PAYLOAD');
  }
  const data = await write('/api/v1/me/health-sync/days', 'PUT', { items: sanitized }, fetcher, options);
  if (
    !isObject(data) ||
    typeof data.synced_count !== 'number' ||
    typeof data.created_count !== 'number' ||
    typeof data.updated_count !== 'number' ||
    !Array.isArray(data.items)
  ) {
    invalid();
  }
  return {
    synced_count: data.synced_count,
    created_count: data.created_count,
    updated_count: data.updated_count,
    items: data.items.map(parseHealthDailySummaryRow),
  };
}

export async function deleteHealthDailySummary(
  day: string,
  expectedId: string,
  fetcher: typeof fetch = fetch,
): Promise<void> {
  if (!DATE_RE.test(day)) throw new HealthSyncError('日期格式无效', 422, 'VALIDATION_ERROR');
  if (!UUID_RE.test(expectedId)) throw new HealthSyncError('缺少有效的汇总记录标识', 422, 'VALIDATION_ERROR');
  const query = `?expected_id=${encodeURIComponent(expectedId)}`;
  const data = await write(`/api/v1/me/health-sync/days/${day}${query}`, 'DELETE', undefined, fetcher);
  if (!isObject(data) || data.deleted !== true) invalid();
}

export async function deleteAllHealthDailySummaries(
  options: { disable?: boolean } = {},
  fetcher: typeof fetch = fetch,
): Promise<number> {
  const path = options.disable ? '/api/v1/me/health-sync/days?disable=true' : '/api/v1/me/health-sync/days';
  const data = await write(path, 'DELETE', undefined, fetcher);
  if (!isObject(data) || data.deleted !== true || typeof data.deleted_count !== 'number') invalid();
  return data.deleted_count;
}
