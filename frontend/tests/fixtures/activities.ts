import { expect, type Page } from '@playwright/test';
import type { Activity } from '../../src/lib/api/activities';
import type { Share } from '../../src/lib/api/sharing';
export const sampleActivity: Activity = {
  id: '11111111-1111-4111-8111-111111111111', title: '河畔晨跑', activity_date: '2026-10-13', timezone: 'Asia/Shanghai',
  started_at: '2026-10-13T00:00:00Z', ended_at: '2026-10-13T00:30:00Z', distance_m: '5123.456', elapsed_seconds: '1800', avg_pace_seconds_per_km: '351.3',
  temporal_quality: 'complete', visibility: 'private', allow_shared_route: false, quality_summary: { valid_point_count: 3, input_segment_count: 1, warnings: [] },
  metrics_version: 'gpx-v1', has_route: true, created_at: '2026-10-13T01:00:00Z'
};
export const incompleteActivity: Activity = { ...sampleActivity, id: '22222222-2222-4222-8222-222222222222', title: '缺少时间的长标题记录，用于检查手机布局和质量提示', activity_date: '2026-10-12', elapsed_seconds: null, avg_pace_seconds_per_km: null, temporal_quality: 'incomplete', visibility: 'unlisted', has_route: false, quality_summary: { missing_time_count: 2, warnings: ['TIME_INCOMPLETE'] } };
/** 121 synthetic points over 10 minutes at ~3 m/s in one segment, then a 2-minute signal gap and a short second segment. */
export function syntheticReplay(mode: 'real' | 'simulated' = 'real') {
  const segment = (index: number, from: number, count: number, start: number, distance: number, lon: number) => ({
    segment_index: index,
    coordinates: Array.from({ length: count }, (_, i) => [lon + i * 0.00006, 31.23 + Math.sin(i / 12) * 0.0006]),
    elapsed_s: Array.from({ length: count }, (_, i) => start + i * 5),
    moving_s: Array.from({ length: count }, (_, i) => from + i * 5),
    distance_m: Array.from({ length: count }, (_, i) => distance + i * 15),
    pace_s_per_km: mode === 'real' ? Array.from({ length: count }, (_, i) => (i ? 333.3 : null)) : null,
  });
  return {
    mode, point_count: 141, interpolated_point_count: 0, distance_m: 2085, elapsed_seconds: 815, moving_seconds: 695,
    segments: [segment(0, 0, 121, 0, 0, 121.48), segment(1, 600, 20, 720, 1800, 121.4875)],
  };
}
export function uiOrigin() {
  return `http://127.0.0.1:${process.env.UI_WEB_PORT ?? 5191}`;
}
export async function loginUser(page: Page, email: string, password: string) {
  const origin = uiOrigin();
  const response = await page.request.post(`${origin}/api/v1/auth/login`, {
    headers: { Origin: origin },
    data: { email, password },
  });
  expect(response.ok()).toBe(true);
  // Park the page on the same origin without loading SvelteKit/Vite so immediate localStorage/sessionStorage/fetch setup works.
  await page.route(
    `${origin}/__ui_origin`,
    (route) => route.fulfill({ status: 200, contentType: 'text/html', body: '<!doctype html>' }),
    { times: 1 },
  );
  await page.goto(`${origin}/__ui_origin`, { waitUntil: 'commit' });
}
export async function loginRunner(page: Page) {
  await loginUser(page, 'runner@example.com', 'Synthetic-ui-password-2026');
}
export async function installActivities(page: Page) {
  const state = {
    records: [{ ...sampleActivity }, { ...incompleteActivity }], links: [] as Share[],
    listFailures: 0, detailFailures: 0, uploadMode: 'success' as 'success' | 'error' | 'duplicate', uploadCount: 0,
    uploadBody: '', holdUpload: null as Promise<void> | null, writes: [] as { method: string; path: string; data: unknown }[]
  };
  await page.route(/\/api\/v1\/(?:showcase\/)?activities(?:\?|\/|$)/, async route => {
    const req = route.request(), url = new URL(req.url()), path = url.pathname.replace('/api/v1/showcase/', '/api/v1/');
    const send = (data: unknown, status = 200) => route.fulfill({ status, json: { data, error: status >= 400 ? { message: '暂时无法读取，请重试' } : null } });
    if (path === '/api/v1/activities') {
      if (state.listFailures-- > 0) return send(null, 503);
      const offset = Number(url.searchParams.get('offset') ?? 0), limit = Number(url.searchParams.get('limit') ?? 20);
      const records = state.records.filter(item => (!url.searchParams.has('category') || (item.category ?? '') === url.searchParams.get('category')) && (!url.searchParams.has('activity_month') || item.activity_date.startsWith(url.searchParams.get('activity_month')!)));
      return send({ items: records.slice(offset, offset + limit), total: records.length, limit, offset });
    }
    if (path === '/api/v1/activities/categories') return send([...new Set(state.records.map(item => item.category ?? ''))].sort());
    if (req.method() !== 'GET') state.writes.push({ method: req.method(), path, data: req.postData() ? req.postDataJSON() : null });
    if (path === '/api/v1/activities/batch-delete' && req.method() === 'POST') {
      const ids = req.postDataJSON().ids as string[];
      if (ids.some(id => !state.records.some(record => record.id === id))) return send(null, 404);
      state.records = state.records.filter(record => !ids.includes(record.id));
      return send({ deleted: true, deleted_count: ids.length });
    }
    if (path.endsWith('/replay')) return send(syntheticReplay());
    if (path.endsWith('/route')) return send({ type: 'FeatureCollection', start: [121.48,31.23], end: [121.49,31.237], features: [{ type: 'Feature', geometry: { type: 'LineString', coordinates: [[121.48,31.23],[121.485,31.235],[121.49,31.237]] }, properties: { segment_index: 0, point_count: 3 } }] });
    if (path.endsWith('/shares') && req.method() === 'GET') return send({ items: state.links });
    if (path.endsWith('/shares') && req.method() === 'POST') {
      const link: Share = { link_id: '33333333-3333-4333-8333-333333333333', created_at: '2026-10-13T02:00:00Z', expires_at: null, revoked_at: null, status: 'active' };
      state.links = [link]; return send({ link_id: link.link_id, share_url: `${uiOrigin()}/shared/synthetic-token`, expires_at: null });
    }
    if (req.method() === 'DELETE') { state.links = state.links.map(link => ({ ...link, status: 'revoked', revoked_at: '2026-10-13T02:01:00Z' })); return send({}); }
    const item = state.records.find(record => path.endsWith(record.id));
    if (!item) return send(null, 404);
    if (req.method() === 'PATCH') {
      Object.assign(item, req.postDataJSON());
      if (item.visibility === 'private') state.links = state.links.map(link => ({ ...link, status: 'revoked' }));
      return send(item);
    }
    if (state.detailFailures-- > 0) return send(null, 503);
    return send(item);
  });
  await page.route('**/api/v1/gpx-imports', async route => {
    state.uploadCount++; state.uploadBody = route.request().postData() ?? '';
    if (state.holdUpload) await state.holdUpload;
    if (state.uploadMode === 'error') return route.fulfill({ status: 503, json: { error: { message: '上传暂时失败，请重试' } } });
    if (state.uploadMode === 'duplicate') return route.fulfill({ status: 409, json: { error: { code: 'DUPLICATE_GPX', message: '这条记录已经导入', details: [{ existing_activity_id: sampleActivity.id, duplicate_kind: 'raw' }] } } });
    const imported = { ...incompleteActivity, id: '44444444-4444-4444-8444-444444444444', title: '新导入的跑步', visibility: 'private' as const };
    state.records = [imported, ...state.records];
    return route.fulfill({ json: { data: { activity: imported, warnings: ['TIME_INCOMPLETE'] }, error: null } });
  });
  // Deterministic basemap outage: local GeoJSON should still render, with no external data calls.
  await page.route('**/*tile.openstreetmap.org/**', route => route.abort());
  await page.route('https://tiles.openfreemap.org/**', route => route.abort());
  return state;
}

/** The import area on the records page is folded behind "导入轨迹"; open it before touching the upload forms. */
export async function openImport(page: Page) {
  const toggle = page.getByRole('button', { name: '导入轨迹', exact: true });
  await expect(toggle).toBeVisible();
  // A click before hydration is not handled, so retry until the region is really open.
  await expect(async () => {
    if ((await toggle.getAttribute('aria-expanded')) !== 'true') await toggle.click();
    await expect(toggle).toHaveAttribute('aria-expanded', 'true', { timeout: 1000 });
  }).toPass();
  // The region opens with a height animation; layout measured before it settles (and what sits beside it) is not final.
  await page.waitForFunction(() => new Promise<boolean>(resolve => {
    const fold = document.querySelector('.import-fold'); let last = -1, since = performance.now();
    const tick = () => {
      const height = fold?.getBoundingClientRect().height ?? 0;
      if (height !== last) { last = height; since = performance.now(); }
      if (height > 0 && performance.now() - since > 150) resolve(true); else requestAnimationFrame(tick);
    };
    tick();
  }));
}
