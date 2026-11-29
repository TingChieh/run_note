import { describe, expect, it, vi } from 'vitest';
import {
  deleteAllHealthDailySummaries,
  deleteHealthDailySummary,
  HealthSyncError,
  parseHealthDailySummaryRow,
  readHealthDailySummaries,
  readHealthSyncSettings,
  updateHealthSyncSettings,
  uploadHealthDailySummaries,
} from '../../src/lib/api/health-sync.ts';

function jsonResponse(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

describe('health-sync API client (opt-in daily aggregate upload)', () => {
  it('reads settings, toggles opt-in, strips raw fields on upload, and deletes cloud rows', async () => {
    const calls: { url: string; method: string; body?: unknown }[] = [];
    const fetcher = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const url = String(input);
      const method = init?.method ?? 'GET';
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;
      calls.push({ url, method, body });

      if (url === '/api/v1/auth/csrf') return jsonResponse({ data: { csrf_token: 'tok-1' }, error: null });
      if (url === '/api/v1/me/health-sync/settings' && method === 'GET') {
        return jsonResponse({
          data: { enabled: false, stored_days: 0, latest_date: null, last_synced_at: null },
          error: null,
        });
      }
      if (url === '/api/v1/me/health-sync/settings' && method === 'PATCH') {
        return jsonResponse({
          data: { enabled: true, stored_days: 0, latest_date: null, last_synced_at: null },
          error: null,
        });
      }
      if (url === '/api/v1/me/health-sync/days' && method === 'PUT') {
        return jsonResponse({
          data: {
            synced_count: 1,
            created_count: 1,
            updated_count: 0,
            items: [
              {
                id: '11111111-1111-4111-8111-111111111111',
                summary_date: '2026-11-22',
                timezone: 'Asia/Shanghai',
                steps: 9800,
                distance_m: '7120.500',
                active_calories_kcal: 490,
                avg_heart_rate_bpm: 145,
                min_heart_rate_bpm: 54,
                max_heart_rate_bpm: 172,
                resting_heart_rate_bpm: 52,
                sleep_minutes: 440,
                sleep_awake_minutes: 15,
                sleep_awake_in_bed_minutes: 10,
                sleep_light_minutes: 210,
                sleep_deep_minutes: 120,
                sleep_rem_minutes: 110,
                hrv_rmssd_ms: '53.40',
                oxygen_saturation_pct: '98.20',
                vo2_max_ml_kg_min: '51.10',
                weight_kg: '67.80',
                body_fat_pct: '14.90',
                updated_at: '2026-11-23T01:00:00Z',
              },
            ],
          },
          error: null,
        });
      }
      if (url.startsWith('/api/v1/me/health-sync/days') && method === 'GET') {
        return jsonResponse({ data: { items: [], total: 0, limit: 30, offset: 0 }, error: null });
      }
      if (url.startsWith('/api/v1/me/health-sync/days/2026-11-22') && method === 'DELETE') {
        return jsonResponse({ data: { deleted: true }, error: null });
      }
      if (url === '/api/v1/me/health-sync/days?disable=true' && method === 'DELETE') {
        return jsonResponse({ data: { deleted: true, deleted_count: 1 }, error: null });
      }
      return jsonResponse({ data: null, error: { code: 'NOT_FOUND', message: 'not found' } }, 404);
    });

    const settings = await readHealthSyncSettings(fetcher as unknown as typeof fetch);
    expect(settings.enabled).toBe(false);

    const enabled = await updateHealthSyncSettings(true, fetcher as unknown as typeof fetch);
    expect(enabled.enabled).toBe(true);

    const dirtyInput = {
      summary_date: '2026-11-22',
      timezone: 'Asia/Shanghai',
      steps: 9800,
      raw_samples: [140, 145],
      gps: [[121.4, 31.2]],
    } as unknown as Parameters<typeof uploadHealthDailySummaries>[0][number];
    const uploaded = await uploadHealthDailySummaries([dirtyInput], fetcher as unknown as typeof fetch);
    expect(uploaded.synced_count).toBe(1);
    const putCall = calls.find((c) => c.method === 'PUT');
    expect(putCall?.body).toEqual({
      items: [{ summary_date: '2026-11-22', timezone: 'Asia/Shanghai', steps: 9800 }],
    });

    const list = await readHealthDailySummaries(
      { from: '2026-11-20', to: '2026-11-23' },
      fetcher as unknown as typeof fetch,
    );
    expect(list.total).toBe(0);

    await deleteHealthDailySummary(
      '2026-11-22',
      '11111111-1111-4111-8111-111111111111',
      fetcher as unknown as typeof fetch,
    );
    expect(
      calls.some(
        (c) =>
          c.method === 'DELETE' &&
          c.url === '/api/v1/me/health-sync/days/2026-11-22?expected_id=11111111-1111-4111-8111-111111111111',
      ),
    ).toBe(true);
    await expect(
      deleteHealthDailySummary('2026-11-22', '', fetcher as unknown as typeof fetch),
    ).rejects.toMatchObject({ status: 422, code: 'VALIDATION_ERROR' });
    await expect(
      deleteHealthDailySummary('2026-11-22', 'not-a-uuid', fetcher as unknown as typeof fetch),
    ).rejects.toMatchObject({ status: 422, code: 'VALIDATION_ERROR' });
    const deletedCount = await deleteAllHealthDailySummaries({ disable: true }, fetcher as unknown as typeof fetch);
    expect(deletedCount).toBe(1);
  });

  it('surfaces 401 and 409 HEALTH_SYNC_DISABLED cleanly', async () => {
    const fetcher = vi.fn(async (input: RequestInfo | URL) => {
      if (String(input) === '/api/v1/auth/csrf') {
        return jsonResponse({ data: { csrf_token: 'tok-1' }, error: null });
      }
      return jsonResponse(
        { data: null, error: { code: 'HEALTH_SYNC_DISABLED', message: '每日健康汇总上传未开启' } },
        409,
      );
    });
    await expect(
      uploadHealthDailySummaries(
        [{ summary_date: '2026-11-22', timezone: 'Asia/Shanghai', steps: 5000 }],
        fetcher as unknown as typeof fetch,
      ),
    ).rejects.toMatchObject({ status: 409, code: 'HEALTH_SYNC_DISABLED' });

    const unauth = vi.fn(async () => jsonResponse({ data: null, error: { code: 'AUTH_REQUIRED' } }, 401));
    await expect(readHealthSyncSettings(unauth as unknown as typeof fetch)).rejects.toBeInstanceOf(HealthSyncError);
  });

  it('aligns distance_m response parsing with Numeric(12,3) bounds and aborts PUT when backgrounded after CSRF', async () => {
    const baseRow = {
      id: '22222222-2222-4222-8222-222222222222',
      summary_date: '2026-11-22',
      timezone: 'Asia/Shanghai',
      steps: null,
      distance_m: '999999999.999',
      active_calories_kcal: null,
      avg_heart_rate_bpm: null,
      min_heart_rate_bpm: null,
      max_heart_rate_bpm: null,
      resting_heart_rate_bpm: null,
      sleep_minutes: null,
      sleep_awake_minutes: null,
      sleep_awake_in_bed_minutes: null,
      sleep_light_minutes: null,
      sleep_deep_minutes: null,
      sleep_rem_minutes: null,
      hrv_rmssd_ms: '0.01',
      oxygen_saturation_pct: null,
      vo2_max_ml_kg_min: null,
      weight_kg: null,
      body_fat_pct: null,
      updated_at: '2026-11-23T01:00:00Z',
    };
    expect(parseHealthDailySummaryRow(baseRow).distance_m).toBe('999999999.999');
    expect(() => parseHealthDailySummaryRow({ ...baseRow, distance_m: '1000000000.000' })).toThrow(HealthSyncError);

    // If backgrounded between CSRF and PUT, no PUT request may be sent.
    let inForeground = true;
    const methods: string[] = [];
    const fetcher = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
      const method = init?.method ?? 'GET';
      methods.push(`${method} ${String(input)}`);
      if (String(input) === '/api/v1/auth/csrf') {
        inForeground = false; // App moved to background during CSRF round-trip
        return jsonResponse({ data: { csrf_token: 'tok-bg' }, error: null });
      }
      return jsonResponse({ data: null }, 500);
    });

    await expect(
      uploadHealthDailySummaries(
        [{ summary_date: '2026-11-22', timezone: 'Asia/Shanghai', steps: 5000 }],
        fetcher as unknown as typeof fetch,
        { shouldContinue: () => inForeground },
      ),
    ).rejects.toMatchObject({ code: 'ABORTED' });
    expect(methods).toEqual(['GET /api/v1/auth/csrf']);

    const controller = new AbortController();
    const abortedSettingsFetcher = vi.fn(async (_input: RequestInfo | URL, init?: RequestInit) => {
      expect(init?.signal).toBeDefined();
      expect(init?.signal?.aborted).toBe(true);
      throw new DOMException('Aborted', 'AbortError');
    });
    controller.abort();
    await expect(
      readHealthSyncSettings(abortedSettingsFetcher as unknown as typeof fetch, { signal: controller.signal }),
    ).rejects.toMatchObject({ code: 'ABORTED' });
  });
});
