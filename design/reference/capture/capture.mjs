#!/usr/bin/env node
// Captures the reference screenshots in design/reference/screenshots/ from the production build
// (no DEV glass tuner) against the synthetic UI API (frontend/tests/fixtures/ui-api.mjs). It never
// talks to a real backend, database or third-party host: every non-loopback request is aborted.
//
//   cd frontend && node node_modules/vite/bin/vite.js build      # once, produces frontend/build
//   node design/reference/capture/capture.mjs [--only <id-substring>]
//
// Ports default to 8391 (API) / 5391 (web) so it can run next to the regular UI suite (8191/5191).
import { spawn } from 'node:child_process';
import { createRequire } from 'node:module';
import { mkdirSync, writeFileSync, existsSync, readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const repo = resolve(here, '../../..');
const frontend = resolve(repo, 'frontend');
const out = resolve(repo, 'design/reference/screenshots');
const apiPort = Number(process.env.CAPTURE_API_PORT ?? 8391);
const webPort = Number(process.env.CAPTURE_WEB_PORT ?? 5391);
const origin = `http://127.0.0.1:${webPort}`;
// tests/fixtures/activities.ts builds share URLs from UI_WEB_PORT; set it before importing.
process.env.UI_WEB_PORT = String(webPort);

const require = createRequire(resolve(frontend, 'package.json'));
const { chromium } = require('@playwright/test');
const { installActivities, sampleActivity } = await import(
  pathToFileURL(resolve(frontend, 'tests/fixtures/activities.ts')).href
);

const only = process.argv.includes('--only') ? process.argv[process.argv.indexOf('--only') + 1] : null;
if (!existsSync(resolve(frontend, 'build/handler.js'))) {
  console.error('frontend/build is missing: run `node node_modules/vite/bin/vite.js build` in frontend/ first');
  process.exit(1);
}

// Fixed "now" inside the browser: the synthetic records/trends cover 2025-01 … 2026-10.
const FIXED_NOW = new Date('2026-10-20T02:00:00Z');
const VIEWPORTS = {
  desktop: { width: 1440, height: 900 },
  tablet: { width: 768, height: 1024 },
  phone: { width: 390, height: 844 },
  narrow: { width: 320, height: 568 },
};
const ALL = ['desktop', 'tablet', 'phone'];
const WIDE_PHONE = ['desktop', 'phone'];
const THEMES = ['light', 'dark'];

// Dashboard numbers follow tests/ui/dashboard.spec.ts `populated`, so the summary matches the 2 synthetic runs.
const populated = {
  activity_count: 2, distance_m: '10246.912', duration_sum_seconds: 1800, known_duration_count: 1,
  missing_duration_count: 1, activity_days: 2, pace_eligible_count: 1, pace_eligible_distance_m: '5123.456',
  avg_pace_seconds_per_km: '351.3', quality_warning_count: 1, date_assignment: 'activity_local_date',
};
async function installDashboard(page) {
  const send = (route, data) => route.fulfill({ json: { data, error: null } });
  await page.route(/\/api\/v1\/(?:showcase\/)?statistics\/summary/, (route) => send(route, populated));
  await page.route(/\/api\/v1\/(?:showcase\/)?statistics\/streaks/, (route) =>
    send(route, {
      today: '2026-10-20', current_days: 1, longest_days: 3, current_weeks: 2, longest_weeks: 6,
      week: Array.from({ length: 7 }, (_, i) => ({ date: `2026-10-${String(19 + i).padStart(2, '0')}`, active: i === 0 })),
    }),
  );
  await page.route(/\/api\/v1\/(?:showcase\/)?statistics\/calendar/, (route) => {
    const url = new URL(route.request().url());
    const year = Number(url.searchParams.get('year'));
    const days = [];
    let index = 0;
    for (let d = new Date(Date.UTC(year, 0, 1)); d.getUTCFullYear() === year; d = new Date(+d + 86400000), index++) {
      // Deterministic rhythm: a run every third day up to 2026-10-13, heavier mid-month.
      const active = year === 2026 && d <= new Date('2026-10-13T00:00:00Z') && index % 3 === 0;
      const km = active ? 3000 + ((index * 37) % 9) * 1000 : 0;
      days.push({ date: d.toISOString().slice(0, 10), activity_count: active ? 1 : 0, distance_m: km,
        duration_sum_seconds: active ? Math.round(km * 0.36) : null, known_duration_count: active ? 1 : 0, missing_duration_count: 0 });
    }
    const total = days.reduce((t, d) => ({ n: t.n + d.activity_count, m: t.m + d.distance_m }), { n: 0, m: 0 });
    return send(route, { year, metric: url.searchParams.get('metric'), days, activity_count: total.n, distance_m: total.m, date_assignment: 'activity_local_date' });
  });
  // Trends: month/week buckets with a fixed weight pattern (the fixture's showcase trends are empty).
  await page.route(/\/api\/v1\/(?:showcase\/)?statistics\/trends/, (route) => {
    const url = new URL(route.request().url());
    const from = url.searchParams.get('date_from'), to = url.searchParams.get('date_to'), period = url.searchParams.get('period');
    const buckets = [];
    for (let cursor = from, i = 0; cursor < to; i++) {
      const date = new Date(`${cursor}T00:00:00Z`);
      const next = period === 'week' ? new Date(+date + (7 - ((date.getUTCDay() + 6) % 7)) * 86400000) : new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth() + 1, 1));
      const end = next.toISOString().slice(0, 10) < to ? next.toISOString().slice(0, 10) : to;
      const future = cursor > '2026-10-20';
      const km = future ? 0 : [42, 58, 76, 64, 92, 55, 48, 81, 88, 110, 70, 80][i % 12] * (period === 'week' ? 0.25 : 1);
      const count = future ? 0 : Math.max(1, Math.round(km / 8));
      const pace = future ? null : 352 - (i % 12) * 2;
      buckets.push({ activity_count: count, distance_m: km * 1000, duration_sum_seconds: future ? null : Math.round(km * pace), known_duration_count: count, missing_duration_count: 0, activity_days: count, pace_eligible_count: future ? 0 : count, pace_eligible_distance_m: km * 1000, avg_pace_seconds_per_km: pace, quality_warning_count: 0, date_assignment: 'activity_local_date', bucket_start: cursor, bucket_end: end, is_partial: cursor <= '2026-10-20' && end > '2026-10-20' });
      cursor = end;
    }
    return send(route, { period, date_from: from, date_to: to, week_start: 'monday', date_assignment: 'activity_local_date', buckets });
  });
  await page.route(/\/api\/v1\/(?:me|showcase)\/running-goals$/, (route) =>
    route.request().method() === 'GET' ? send(route, { week: 20, month: 80, year: 1000 }) : route.fallback(),
  );
}

const holdForever = (page, pattern) => page.route(pattern, () => new Promise(() => {}));

/** @type {{id:string, route:string, auth:'owner'|'anon', viewports:string[], setup?:(page)=>Promise<void>, act?:(page)=>Promise<void>, settle?:'idle'|'fixed', note:string, state:string}[]} */
const SCENARIOS = [
  { id: 'dashboard', route: '/', auth: 'owner', viewports: [...ALL, 'narrow'], setup: async (p) => { await installActivities(p); await installDashboard(p); }, state: '合成数据（2 条活动 + 日历/目标/趋势/个人记录）', note: 'Receipt-first 数据汇总' },
  { id: 'activities', route: '/activities', auth: 'owner', viewports: [...ALL, 'narrow'], setup: installActivities, state: '2 条合成活动（有/无轨迹）', note: '跑步记录：时间线 + ≥1024 预览栏' },
  { id: 'activity-detail', route: `/activities/${sampleActivity.id}`, auth: 'owner', viewports: [...ALL, 'narrow'], setup: installActivities, state: '有轨迹的合成活动；底图被拦截→本地背景', note: '跑步详情（票据页）+ RouteMap' },
  { id: 'footprints', route: '/footprints', auth: 'owner', viewports: ALL, setup: installActivities, state: '空足迹（合成 API 默认）；底图被拦截', note: '个人足迹地图' },
  { id: 'records', route: '/records', auth: 'owner', viewports: ALL, state: '合成个人记录（22 个月）', note: '个人记录（RecordsBanner hero + 图表）' },
  { id: 'recap', route: '/workspace/records/recap?period=year&year=2025', auth: 'owner', viewports: ALL, state: '合成 2025 年度报告', note: '年度回顾（票据页）' },
  { id: 'settings', route: '/settings', auth: 'owner', viewports: ALL, state: '合成站主账户', note: '设置 · 账户总览（操作页）' },
  { id: 'admin-login', route: '/admin', auth: 'anon', viewports: ALL, state: '匿名', note: '公开页头 + 登录表单' },
  { id: 'record', route: '/activities/record', auth: 'owner', viewports: [...WIDE_PHONE, 'narrow'], state: '准备开跑（无定位权限）', note: '沉浸式记录页（无底部标签栏）' },
  { id: 'routes', route: '/routes', auth: 'owner', viewports: WIDE_PHONE, state: '合成 API 默认数据', note: '常跑路线' },
  { id: 'preferences', route: '/settings/preferences', auth: 'owner', viewports: WIDE_PHONE, state: '目标为空', note: '目标与隐私（开关、SaveBar）' },
  { id: 'admin-users', route: '/admin/users', auth: 'owner', viewports: WIDE_PHONE, state: '1 个合成账户', note: '用户管理（表格/工具栏）' },
  { id: 'ai', route: '/ai', auth: 'owner', viewports: WIDE_PHONE, state: '合成 AI 工作台（无供应商）', note: 'AI 助手' },
  { id: 'together', route: '/together', auth: 'owner', viewports: WIDE_PHONE, state: '无参与者', note: '一起跑步（空）' },
  { id: 'privacy', route: '/privacy', auth: 'anon', viewports: WIDE_PHONE, state: '匿名', note: '隐私政策（长文）' },
  { id: 'shared', route: '/shared/synthetic-token', auth: 'anon', viewports: WIDE_PHONE, state: '合成摘要分享', note: '公开分享页（公开页头）' },
  // States
  { id: 'state-empty-activities', route: '/activities', auth: 'owner', viewports: WIDE_PHONE, state: '空：合成 API 返回 0 条活动', note: '空状态' },
  { id: 'state-error-activities', route: '/activities', auth: 'owner', viewports: WIDE_PHONE, setup: (p) => p.route(/\/api\/v1\/(?:showcase\/)?activities(?:\?|$)/, (r) => r.fulfill({ status: 503, json: { data: null, error: { message: '暂时无法读取，请重试' } } })), state: '错误：活动列表 503', note: '错误状态 + 重试' },
  { id: 'state-loading-dashboard', route: '/', auth: 'owner', viewports: WIDE_PHONE, settle: 'fixed', setup: async (p) => { await installActivities(p); await holdForever(p, /\/api\/v1\/(?:showcase\/)?statistics\//); }, state: '加载：统计接口挂起不返回', note: '区块加载占位' },
  { id: 'state-poster-dialog', route: '/activities', auth: 'owner', viewports: WIDE_PHONE, setup: installActivities,
    act: async (p) => { await p.getByRole('button', { name: '生成分享图', exact: true }).first().click(); await p.getByRole('dialog').waitFor(); await p.waitForTimeout(1200); },
    state: '弹窗：RoutePosterDialog 打开（合成样例/本人数据）', note: '弹窗 + 分享海报预览' },
];

// Component crops for design/specs/components.md (desktop light/dark + phone light).
const CROPS = [
  { id: 'top-navigation', route: '/', setup: async (p) => { await installActivities(p); await installDashboard(p); }, selector: '#app-navigation', viewports: ['desktop'] },
  { id: 'mobile-tabbar', route: '/', setup: async (p) => { await installActivities(p); await installDashboard(p); }, selector: '[data-testid="mobile-tabbar"]', viewports: ['phone'] },
  { id: 'page-header', route: '/activities', setup: installActivities, selector: '.page-header', viewports: ['desktop', 'phone'] },
  { id: 'goal-overview', route: '/', setup: async (p) => { await installActivities(p); await installDashboard(p); }, selector: 'section.goal-overview', viewports: ['desktop', 'phone'] },
  { id: 'punch-chart', route: '/', setup: async (p) => { await installActivities(p); await installDashboard(p); }, selector: '[data-testid="punch-chart"]', viewports: ['desktop', 'phone'],
    prepare: async (p) => { await p.getByRole('region', { name: '运动趋势', exact: true }).scrollIntoViewIfNeeded(); await p.waitForTimeout(1500); } },
  { id: 'records-banner', route: '/', setup: async (p) => { await installActivities(p); await installDashboard(p); }, selector: '[data-testid="records-banner"]', viewports: ['desktop', 'phone'] },
  { id: 'activity-timeline', route: '/activities', setup: installActivities, selector: '.activity-timeline, [aria-label="跑步记录列表"], ol.timeline', viewports: ['desktop', 'phone'] },
  { id: 'activity-preview', route: '/activities', setup: installActivities, selector: '[data-testid="activity-preview"]', viewports: ['desktop'] },
  { id: 'sport-hero', route: `/activities/${sampleActivity.id}`, setup: installActivities, selector: '[data-testid="sport-hero"]', viewports: ['desktop', 'phone'] },
  { id: 'feedback-error', route: '/activities', setup: (p) => p.route(/\/api\/v1\/(?:showcase\/)?activities(?:\?|$)/, (r) => r.fulfill({ status: 503, json: { data: null, error: { message: '暂时无法读取，请重试' } } })), selector: '.feedback', viewports: ['desktop', 'phone'] },
  { id: 'settings-form', route: '/settings', selector: '.settings-editorial-group', viewports: ['desktop', 'phone'] },
];

function startServer(command, args, env, label) {
  const child = spawn(command, args, { cwd: frontend, env: { ...process.env, ...env }, stdio: ['ignore', 'pipe', 'pipe'] });
  child.stdout.on('data', () => {});
  child.stderr.on('data', (chunk) => process.env.CAPTURE_VERBOSE && process.stderr.write(`[${label}] ${chunk}`));
  return child;
}
async function waitFor(url, label) {
  for (let i = 0; i < 120; i++) {
    try {
      const response = await fetch(url);
      if (response.status < 500) return;
    } catch {}
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`${label} did not start: ${url}`);
}

const servers = [
  startServer('node', ['tests/fixtures/ui-api.mjs'], { UI_API_PORT: String(apiPort) }, 'api'),
  startServer('node', ['scripts/start-node-local.mjs'], { INTERNAL_API_BASE_URL: `http://127.0.0.1:${apiPort}`, HOST: '127.0.0.1', PORT: String(webPort) }, 'web'),
];
const stop = () => servers.forEach((s) => s.kill('SIGTERM'));
process.on('exit', stop);

await waitFor(`http://127.0.0.1:${apiPort}/api/health`, 'ui-api');
await waitFor(`${origin}/admin`, 'adapter-node');

const browser = await chromium.launch({ channel: 'chrome', headless: true });
const browserVersion = browser.version();
mkdirSync(out, { recursive: true });
const manifest = [];

async function openPage({ viewport, theme, auth }) {
  const context = await browser.newContext({
    viewport: VIEWPORTS[viewport], deviceScaleFactor: 1, colorScheme: theme, reducedMotion: 'reduce',
    locale: 'zh-CN', timezoneId: 'Asia/Shanghai', baseURL: origin,
  });
  await context.clock.setFixedTime(FIXED_NOW);
  // Keep every request on loopback: basemap tiles, fonts and anything external are aborted.
  await context.route((url) => !['127.0.0.1', 'localhost'].includes(url.hostname), (route) => route.abort());
  // Each capture starts from the fixture's initial state (wellbeing, goals, site).
  await context.request.post(`http://127.0.0.1:${apiPort}/__ui/reset`);
  if (auth === 'owner') {
    const response = await context.request.post(`${origin}/api/v1/auth/login`, {
      headers: { Origin: origin }, data: { email: 'runner@example.com', password: 'Synthetic-ui-password-2026' },
    });
    if (!response.ok()) throw new Error(`login failed: ${response.status()}`);
  }
  const page = await context.newPage();
  const errors = [];
  page.on('pageerror', (error) => errors.push(String(error)));
  return { context, page, errors };
}
async function settle(page, mode) {
  if (mode === 'fixed') {
    await page.waitForLoadState('domcontentloaded');
    await page.waitForTimeout(2500);
  } else {
    await page.waitForLoadState('networkidle', { timeout: 20000 }).catch(() => {});
    await page.waitForFunction(() => !document.querySelector('main [aria-busy="true"]'), null, { timeout: 8000 }).catch(() => {});
    await page.waitForTimeout(800);
  }
  await page.evaluate(() => document.fonts.ready);
}

for (const scenario of SCENARIOS) {
  if (only && !scenario.id.includes(only)) continue;
  for (const viewport of scenario.viewports) {
    for (const theme of THEMES) {
      if (viewport === 'narrow' && theme === 'dark') continue;
      const { context, page, errors } = await openPage({ viewport, theme, auth: scenario.auth });
      try {
        if (scenario.setup) await scenario.setup(page);
        const response = await page.goto(scenario.route, { waitUntil: 'domcontentloaded' });
        await settle(page, scenario.settle);
        if (scenario.act) { await scenario.act(page); await page.waitForTimeout(400); }
        const { width, height } = VIEWPORTS[viewport];
        const file = `${scenario.id}-${width}x${height}-${theme}.jpg`;
        await page.screenshot({ path: resolve(out, file), type: 'jpeg', quality: 80 });
        const devOverlay = await page.locator('text=玻璃调节').count();
        manifest.push({ kind: 'page', id: scenario.id, file, route: scenario.route, finalUrl: new URL(page.url()).pathname + new URL(page.url()).search, status: response?.status() ?? null, viewport: `${width}×${height}`, theme, auth: scenario.auth, state: scenario.state, note: scenario.note, devOverlay, pageErrors: errors.length });
        console.log('ok', file, errors.length ? `(${errors.length} page errors)` : '');
      } catch (error) {
        console.error('FAIL', scenario.id, viewport, theme, String(error).split('\n')[0]);
        manifest.push({ kind: 'page', id: scenario.id, file: null, route: scenario.route, viewport: `${VIEWPORTS[viewport].width}×${VIEWPORTS[viewport].height}`, theme, error: String(error).split('\n')[0] });
      } finally {
        await context.close();
      }
    }
  }
}

for (const crop of CROPS) {
  if (only && !crop.id.includes(only)) continue;
  for (const viewport of crop.viewports) {
    for (const theme of viewport === 'desktop' ? THEMES : ['light']) {
      const { context, page } = await openPage({ viewport, theme, auth: 'owner' });
      try {
        if (crop.setup) await crop.setup(page);
        await page.goto(crop.route, { waitUntil: 'domcontentloaded' });
        await settle(page);
        if (crop.prepare) await crop.prepare(page);
        const target = page.locator(crop.selector).first();
        await target.waitFor({ state: 'visible', timeout: 8000 });
        await target.scrollIntoViewIfNeeded();
        await page.waitForTimeout(300);
        const { width, height } = VIEWPORTS[viewport];
        const file = `components/${crop.id}-${width}-${theme}.jpg`;
        mkdirSync(resolve(out, 'components'), { recursive: true });
        await target.screenshot({ path: resolve(out, file), type: 'jpeg', quality: 85 });
        manifest.push({ kind: 'component', id: crop.id, file, route: crop.route, selector: crop.selector, viewport: `${width}×${height}`, theme, auth: 'owner' });
        console.log('ok', file);
      } catch (error) {
        console.error('FAIL crop', crop.id, viewport, theme, String(error).split('\n')[0]);
        manifest.push({ kind: 'component', id: crop.id, file: null, selector: crop.selector, viewport: `${VIEWPORTS[viewport].width}×${VIEWPORTS[viewport].height}`, theme, error: String(error).split('\n')[0] });
      } finally {
        await context.close();
      }
    }
  }
}

await browser.close();
stop();
const gitRev = (ref) => new Promise((done) => {
  const git = spawn('git', ['rev-parse', ref], { cwd: repo });
  let text = '';
  git.stdout.on('data', (c) => (text += c));
  git.on('close', () => done(text.trim()));
});
const commit = await gitRev('HEAD');
// frontend/src tree hash: equal hashes prove shots taken at different commits rendered the same app code.
const frontendSrcTree = await gitRev('HEAD:frontend/src');
for (const m of manifest) Object.assign(m, { commit, frontendSrcTree });
{
  const manifestPath = resolve(out, 'manifest.json');
  if (only && existsSync(manifestPath)) {
    const before = JSON.parse(readFileSync(manifestPath, 'utf8'));
    const previous = before.shots;
    for (const m of previous) {
      if (!m.commit) m.commit = before.commit;
      if (!m.frontendSrcTree) m.frontendSrcTree = await gitRev(`${m.commit}:frontend/src`);
    }
    const key = (m) => `${m.kind}|${m.id}|${m.viewport}|${m.theme}`;
    const fresh = new Map(manifest.map((m) => [key(m), m]));
    const viewportLabel = (m) => (VIEWPORTS[m.viewport] ? `${VIEWPORTS[m.viewport].width}×${VIEWPORTS[m.viewport].height}` : m.viewport);
    for (const m of manifest) m.viewport = viewportLabel(m);
    manifest.splice(0, manifest.length, ...previous.map((m) => fresh.get(key(m)) ?? m), ...[...fresh.values()].filter((m) => !previous.some((p) => key(p) === key(m))));
  }
  writeFileSync(
    resolve(out, 'manifest.json'),
    JSON.stringify({ commit, browser: `Google Chrome ${browserVersion} (Playwright, headless)`, fixedNow: FIXED_NOW.toISOString(), reducedMotion: true, deviceScaleFactor: 1, server: 'frontend/build (adapter-node) + tests/fixtures/ui-api.mjs', shots: manifest }, null, 2) + '\n',
  );
}
console.log(`done: ${manifest.filter((m) => m.file).length} captured, ${manifest.filter((m) => !m.file).length} failed`);
process.exit(0);
