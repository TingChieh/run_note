import { expect, test, type Page, type Route } from '@playwright/test';
import { installActivities, loginRunner, sampleActivity } from '../fixtures/activities';
import { settingsLink } from '../fixtures/top-navigation';
const empty = {
  activity_count: 0,
  distance_m: 0,
  duration_sum_seconds: null,
  known_duration_count: 0,
  missing_duration_count: 0,
  activity_days: 0,
  pace_eligible_count: 0,
  pace_eligible_distance_m: 0,
  avg_pace_seconds_per_km: null,
  quality_warning_count: 0,
  date_assignment: 'activity_local_date',
};
const populated = {
  ...empty,
  activity_count: 2,
  distance_m: '10246.912',
  duration_sum_seconds: 1800,
  known_duration_count: 1,
  missing_duration_count: 1,
  activity_days: 2,
  pace_eligible_count: 1,
  pace_eligible_distance_m: '5123.456',
  avg_pace_seconds_per_km: '351.3',
  quality_warning_count: 1,
};
// Receipt-first trend chart renders native punch-card segmented columns (distance/count/duration) or inverted pace profile.
async function trendVisual(page: Page) {
  const region = page.getByRole('region', { name: '运动趋势', exact: true });
  await region.scrollIntoViewIfNeeded();
  return region.getByTestId('punch-chart');
}
async function fixture(page: Page) {
  await installActivities(page);
  const state = {
    cumulativeFailures: 0,
    summaryFailures: 0,
    calendarFailures: 0,
    trendFailures: 0,
    dayFailures: 0,
    expired: false,
  };
  await page.route('**/api/v1/showcase/statistics/**', async (route) => {
    const url = new URL(route.request().url());
    if (url.pathname.endsWith('/streaks') || url.pathname.endsWith('/records')) return route.fallback();
    const year = Number(url.searchParams.get('year') ?? url.searchParams.get('date_from')?.slice(0, 4) ?? '2026');
    const summary = year === 2026 ? populated : empty;
    const send = (data: unknown, status = 200) =>
      route.fulfill({ status, json: { data, error: status >= 400 ? { message: '统计暂时不可用' } : null } });
    if (state.expired) return send(null, 401);
    if (url.pathname.endsWith('/summary')) {
      if (!url.searchParams.has('date_from') && state.cumulativeFailures-- > 0) return send(null, 503);
      if (
        url.searchParams.get('date_from')?.endsWith('-01-01') &&
        url.searchParams.get('date_to') === `${year + 1}-01-01` &&
        state.summaryFailures-- > 0
      )
        return send(null, 503);
      return send(summary);
    }
    if (url.pathname.endsWith('/calendar')) {
      if (state.calendarFailures-- > 0) return send(null, 503);
      const days = [];
      for (let d = new Date(`${year}-01-01T00:00:00Z`); d.getUTCFullYear() === year; d = new Date(+d + 86400000)) {
        const date = d.toISOString().slice(0, 10),
          active = year === 2026 && ['2026-10-12', '2026-10-13'].includes(date);
        days.push({
          date,
          activity_count: active ? 1 : 0,
          distance_m: active ? '5123.456' : 0,
          duration_sum_seconds: date === '2026-10-13' ? 1800 : null,
          known_duration_count: date === '2026-10-13' ? 1 : 0,
          missing_duration_count: date === '2026-10-12' ? 1 : 0,
        });
      }
      return send({
        year,
        metric: url.searchParams.get('metric'),
        days,
        activity_count: summary.activity_count,
        distance_m: summary.distance_m,
        date_assignment: 'activity_local_date',
      });
    }
    if (state.trendFailures-- > 0) return send(null, 503);
    const from = `${year}-01-01`,
      to = `${year + 1}-01-01`,
      period = url.searchParams.get('period');
    // Contiguous contract buckets, with the actual totals in the October bucket.
    const buckets = [];
    let cursor = new Date(`${from}T00:00:00Z`);
    while (cursor.getUTCFullYear() === year) {
      const start = cursor.toISOString().slice(0, 10);
      const end = new Date(cursor);
      if (period === 'month') end.setUTCMonth(end.getUTCMonth() + 1, 1);
      else end.setUTCDate(end.getUTCDate() + ((8 - end.getUTCDay()) % 7 || 7));
      const capped = end.toISOString().slice(0, 10) > to ? to : end.toISOString().slice(0, 10);
      buckets.push({
        ...(start <= '2026-10-13' && capped > '2026-10-13' ? summary : empty),
        bucket_start: start,
        bucket_end: capped,
        is_partial: period === 'week' && (start === from || capped === to),
      });
      cursor = new Date(`${capped}T00:00:00Z`);
    }
    return send({
      period,
      date_from: from,
      date_to: to,
      week_start: 'monday',
      date_assignment: 'activity_local_date',
      buckets,
    });
  });
  await page.route(/\/api\/v1\/showcase\/activities\?/, (route) => {
    if (new URL(route.request().url()).searchParams.has('activity_date') && state.dayFailures-- > 0)
      return route.fulfill({ status: 503, json: { error: { message: '当天读取失败' } } });
    return route.fulfill({ json: { data: { items: [sampleActivity], total: 1, limit: 20, offset: 0 }, error: null } });
  });
  return state;
}
async function capture(page: Page, name: string) {
  await page.evaluate(async () => {
    (document.activeElement as HTMLElement)?.blur();
    window.scrollTo(0, 0);
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
  });
  await page.screenshot({ path: `test-results/dashboard-${name}.png`, fullPage: false });
}
test('home opens data summary, preserves filters and reaches every section from the main navigation', async ({
  page,
  request,
}) => {
  const home = await request.get('/?year=2026&metric=count', { maxRedirects: 0 });
  expect(home.status()).toBe(200);
  const redirect = await request.get('/dashboard?year=2026&metric=count', { maxRedirects: 0 });
  expect(redirect.status()).toBe(308);
  expect(new URL(redirect.headers().location ?? '', 'http://127.0.0.1').pathname).toBe('/');
  expect(new URL(redirect.headers().location ?? '', 'http://127.0.0.1').search).toBe('?year=2026&metric=count');
  await page.goto('/');
  await expect(page).toHaveURL(/\/$/);
  await fixture(page);
  await page.goto('/admin');
  await page.getByLabel('邮箱', { exact: true }).fill('runner@example.com');
  await page.getByLabel('密码', { exact: true }).fill('Synthetic-ui-password-2026');
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await expect(page).toHaveURL(/\/$/);
  await page.goto('/?year=2026&metric=count');
  await expect(page.getByRole('heading', { level: 1, name: '数据汇总', exact: true })).toBeVisible();
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  await expect(page.getByRole('button', { name: /导入/ })).toHaveCount(0);
  await expect(page.getByLabel('日历维度')).toHaveValue('count');
  const nav = page.getByRole('navigation', { name: '主要导航' });
  await expect(nav.getByRole('link', { name: '数据汇总', exact: true })).toHaveAttribute('aria-current', 'page');
  await expect(nav.getByRole('link', { name: '项目概览' })).toHaveCount(0);
  // The dashboard no longer repeats the sidebar as a "功能入口" card grid; the main navigation carries these links.
  await expect(page.getByRole('navigation', { name: '功能入口' })).toHaveCount(0);
  for (const [name, href] of [
    ['跑步记录', '/activities'],
    ['个人足迹', '/footprints'],
    ['AI 助手', '/ai'],
  ]) {
    await expect(nav.getByRole('link', { name, exact: true })).toHaveAttribute('href', href);
  }
  // In the top bar the settings entry belongs to the avatar menu, not to the main navigation.
  await expect(await settingsLink(page)).toHaveAttribute('href', '/settings');
  await page.keyboard.press('Escape');
  await nav.getByRole('link', { name: '个人足迹', exact: true }).focus();
  await page.keyboard.press('Enter');
  await expect(page).toHaveURL(/\/footprints$/);
  await page.getByRole('link', { name: 'RunNote 数据汇总', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1, name: '数据汇总', exact: true })).toBeVisible();
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  await expect(page.locator('.calendar')).toBeVisible();
  for (const width of [320, 390, 768, 1440]) {
    await page.setViewportSize({ width, height: 1000 });
    await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await expect(page.getByTestId('records-banner')).toBeVisible();
    if (width === 390 || width === 1440) await capture(page, `home-${width}`);
  }
});
test('populated dashboard: hierarchy, disclosure, calendar keyboard, date and chart controls', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  await expect(page.getByTestId('annual-count')).toHaveText('2 次');
  await expect(page.getByTestId('annual-days')).toHaveText('2 天');
  await expect(page.getByTestId('annual-pace')).toHaveText('5:51 /km');
  // Section 01 deliberately omits the circular seal; badge stamps remain in 02/03A/05.
  await expect(page.getByTestId('annual-completion-stamp')).toHaveCount(0);
  await expect(page.locator('.hero .seal')).toHaveCount(0);
  const coverage = page.getByRole('row', { name: /^缺少耗时/ });
  await expect(coverage).toBeHidden();
  await page.getByText('查看数据覆盖', { exact: true }).click();
  await expect(coverage).toContainText('1 次');
  await page.getByText('查看数据覆盖', { exact: true }).click();
  await expect(page.getByTestId('guide-link-statistics')).toHaveAttribute('href', '/guide#statistics');
  const day = page.getByRole('button', { name: /2026-10-13，/ });
  await day.focus();
  await page.keyboard.press('ArrowUp');
  await expect(page.getByRole('button', { name: /2026-10-12，/ })).toBeFocused();
  await page.keyboard.press('ArrowDown');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: /2026-10-13 的活动/ })).toBeVisible();
  await expect(page.locator('.day-activity').filter({ hasText: '河畔晨跑' })).toBeVisible();
  await expect(page).not.toHaveURL(/day=/);
  await page.getByLabel('日历维度').selectOption('count');
  await expect(page).not.toHaveURL(/metric=/);
  await expect(day).toHaveAttribute('aria-pressed', 'true');
  await expect(await trendVisual(page)).toBeVisible();
  await expect(page.getByTestId('punch-chart').locator('[data-testid="punch-column"][data-peak="true"]')).toHaveCount(1);
  const trendPeriod = page.getByRole('group', { name: '趋势周期' }),
    trendMetric = page.getByRole('group', { name: '趋势指标' });
  await trendPeriod.getByRole('button', { name: '周', exact: true }).click();
  await expect(await trendVisual(page)).toBeVisible();
  await expect(page).not.toHaveURL(/period=/);
  await trendMetric.getByRole('button', { name: '配速', exact: true }).click();
  await expect(trendMetric.getByRole('button', { name: '配速', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByTestId('punch-pace-stage')).toBeVisible();
  await trendPeriod.getByRole('button', { name: '月', exact: true }).click();
  await trendMetric.getByRole('button', { name: '距离', exact: true }).click();
  await expect(page.getByText('查看每月数据')).toBeVisible();
  await page.getByRole('button', { name: '收起当天记录' }).click();
  await page.setViewportSize({ width: 1440, height: 1380 });
  await capture(page, 'desktop-data');
  const email = page.getByTestId('current-user');
  await expect(email).toHaveText('管理员模式');
  expect(await email.evaluate((el) => getComputedStyle(el).whiteSpace)).toBe('nowrap');
  for (const width of [320, 390, 768, 1024, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    // ECharts resizes its canvas in ResizeObserver after the viewport changes.
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), {
        message: `Dashboard fits ${width}px after chart resize`,
      })
      .toBe(true);
    if (width < 768) await expect(day).toBeHidden();
    else await expect.poll(() => day.evaluate((el) => el.getBoundingClientRect().width)).toBeGreaterThan(4);
  }
  await page.setViewportSize({ width: 390, height: 1100 });
  await capture(page, 'mobile-data');
  await page.getByRole('heading', { name: '运动趋势', exact: true }).scrollIntoViewIfNeeded();
  await page.screenshot({ path: 'test-results/dashboard-mobile-trend.png', fullPage: false });
});
test('empty years, leap year, year controls, activity navigation and reload', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/dashboard?year=2025');
  await expect(page.getByTestId('trend-empty')).toBeVisible();
  await expect(page.getByRole('region', { name: '运动趋势', exact: true }).getByTestId('punch-chart')).toHaveCount(0);
  await expect(page.getByRole('button', { name: /导入/ })).toHaveCount(0);
  await capture(page, 'desktop-empty');
  await page.getByRole('button', { name: '上一年', exact: true }).click();
  await expect(page.getByRole('button', { name: /2024-02-29，/ })).toHaveCount(1);
  await page.getByRole('button', { name: '下一年', exact: true }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByLabel('年份', { exact: true })).toHaveValue('2025');
  await page.setViewportSize({ width: 390, height: 1100 });
  await capture(page, 'mobile-empty');
  // No chart, so no room held for one.
  expect((await page.locator('.trend-body').boundingBox())!.height).toBeLessThan(240);
  await page.getByTestId('trend-empty').scrollIntoViewIfNeeded();
  await page.screenshot({ path: 'test-results/dashboard-mobile-empty-trend.png', fullPage: false });
  await page.getByTestId('trend-empty').getByRole('link', { name: '查看跑步记录' }).click();
  await expect(page).toHaveURL(/\/activities$/);
});
test('statistics and date errors have independent retries; session expiry redirects', async ({ page }) => {
  const state = await fixture(page);
  state.cumulativeFailures = 1;
  state.summaryFailures = 1;
  state.calendarFailures = 1;
  state.trendFailures = 1;
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  await expect(page.getByRole('button', { name: '重新读取统计', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '重新读取趋势', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '重试累计统计', exact: true }).click();
  await expect(page.getByRole('button', { name: '重试累计统计', exact: true })).toHaveCount(0);
  await page.getByRole('button', { name: '重新读取统计', exact: true }).click();
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  await expect(await trendVisual(page)).toBeVisible();
  state.dayFailures = 1;
  await page.getByRole('button', { name: /2026-10-13，/ }).click();
  await page.getByRole('button', { name: '重试当天活动' }).click();
  await expect(page.locator('.day-activity').filter({ hasText: '河畔晨跑' })).toBeVisible();
  // The day card animates its height; it must settle on the full content height, not clip the last card.
  await page.waitForTimeout(600); // let the height transition settle
  expect(
    await page.locator('.day-height').evaluate((el) => {
      const card = el.querySelector('.day-activity')!.getBoundingClientRect();
      return card.bottom - el.getBoundingClientRect().bottom;
    }),
  ).toBeLessThanOrEqual(0);
  state.trendFailures = 1;
  await page.getByRole('group', { name: '趋势周期' }).getByRole('button', { name: '周', exact: true }).click();
  await page.getByRole('button', { name: '重新读取趋势' }).click();
  await expect(await trendVisual(page)).toBeVisible();
  state.expired = true;
  await page.getByRole('button', { name: '上一年', exact: true }).click();
  await expect(page).toHaveURL(/admin\?reason=expired/);
});

test('year input, boundaries, URL date restore and slow previous-year response', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/dashboard?year=2026&day=2026-10-13&metric=count&period=week');
  await expect(page.locator('.day-activity').filter({ hasText: '河畔晨跑' })).toBeVisible();
  await expect(page.getByLabel('日历维度')).toHaveValue('count');
  await expect(
    page.getByRole('group', { name: '趋势周期' }).getByRole('button', { name: '周', exact: true }),
  ).toHaveAttribute('aria-pressed', 'true');
  await page.getByLabel('年份', { exact: true }).fill('abc');
  await expect(page.locator('#year-error')).toContainText('1900–2100');
  await page.getByLabel('年份', { exact: true }).fill('1900');
  await expect(page.getByRole('button', { name: '上一年', exact: true })).toBeDisabled();
  await page.getByLabel('年份', { exact: true }).fill('2100');
  await expect(page.getByRole('button', { name: '下一年', exact: true })).toBeDisabled();
  let release!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  let entered!: () => void;
  const started = new Promise<void>((resolve) => {
    entered = resolve;
  });
  await page.route('**/api/v1/showcase/statistics/calendar?year=2025&metric=count', async (route) => {
    entered();
    await held;
    await route.fallback();
  });
  await page.getByLabel('年份', { exact: true }).fill('2025');
  await started;
  await expect(page.getByRole('status').filter({ hasText: '正在读取 2025' })).toBeVisible();
  await page.getByRole('button', { name: '下一年', exact: true }).click();
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  release();
  await expect(page.getByRole('heading', { name: '2026 年运动日历', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /2026-10-13，/ })).toHaveCount(1);
  await expect(page.getByRole('button', { name: /2025-10-13，/ })).toHaveCount(0);
});
test('the explorer map starts only when a reader scrolls near it and punch chart renders without echarts', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  const chartLibrary: string[] = [];
  page.on('request', (request) => {
    if (/\/echarts/.test(request.url())) chartLibrary.push(request.url());
  });
  await page.setViewportSize({ width: 1440, height: 500 });
  await page.goto('/dashboard?year=2026');
  await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
  const explorer = page.getByRole('region', { name: '运动足迹', exact: true });
  const trend = page.getByRole('region', { name: '运动趋势', exact: true });
  await expect(explorer.getByRole('button', { name: /选择运动/ }).first()).toBeAttached();
  await page.waitForTimeout(800);
  // Explorer sits below the first screen and has not mounted its map canvas yet; punch chart never loads echarts.
  expect(await explorer.evaluate((el) => el.getBoundingClientRect().top)).toBeGreaterThan(1000);
  expect(chartLibrary).toEqual([]);
  await expect(explorer.getByTestId('route-map-ready')).toHaveCount(0);
  await expect(explorer.locator('canvas')).toHaveCount(0);
  await explorer.scrollIntoViewIfNeeded();
  await expect(explorer.getByTestId('route-map-ready')).toBeVisible();
  await expect(explorer.locator('canvas')).toBeVisible();
  await trend.scrollIntoViewIfNeeded();
  await expect(trend.getByTestId('punch-chart')).toBeVisible();
  expect(chartLibrary).toEqual([]);
});
test('the summary keeps its place while the totals and yearly metrics load', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  for (const width of [1440, 390]) {
    let release!: () => void;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    const hold = async (route: Route) => {
      await held;
      await route.fallback();
    };
    await page.route('**/api/v1/showcase/statistics/summary**', hold);
    await page.setViewportSize({ width, height: 900 });
    await page.goto('/dashboard?year=2026');
    const goals = page.locator('.milestone-section');
    await expect(goals).toBeVisible();
    const before = await goals.evaluate((el) => el.getBoundingClientRect().top + scrollY);
    await expect(page.getByTestId('annual-distance')).toHaveCount(0);
    release();
    await expect(page.getByTestId('annual-distance')).toHaveText('10.2 km');
    await expect(page.locator('.cumulative')).toHaveCount(1);
    // Reserved, invisible placeholders kept the space: the goals did not move when the numbers arrived.
    expect(await goals.evaluate((el) => el.getBoundingClientRect().top + scrollY)).toBe(before);
    await page.unroute('**/api/v1/showcase/statistics/summary**', hold);
  }
});
test('punch chart exposes interactive period buttons and readings in the accessibility tree for bar and pace views', async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date('2026-11-28T06:00:00Z'));
  await fixture(page);
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  const chart = await trendVisual(page);
  await expect(chart).toBeVisible();
  // Never wrap interactive period buttons inside role="img" (presentational children hide buttons from assistive tech).
  await expect(chart.getByRole('img')).toHaveCount(0);

  // 1. Segmented punch bar view (distance)
  const barGroup = chart.getByRole('group', { name: /每月距离打孔节律图/ });
  await expect(barGroup).toBeVisible();
  await expect(barGroup.getByRole('button')).toHaveCount(12);
  const barTree = await barGroup.ariaSnapshot();
  expect(barTree).toContain('- button "10月，距离 10.2 km，2 次活动，里程 10.2 km（年度峰值）"');
  expect(barTree).toContain('- button "1月，距离 无记录，0 次活动，里程 0.0 km"');

  const octBar = barGroup.getByRole('button', { name: '10月，距离 10.2 km，2 次活动，里程 10.2 km（年度峰值）', exact: true });
  await octBar.focus();
  await expect(octBar).toBeFocused();
  const readout = chart.locator('.punch-readout');
  await expect(readout).toContainText('10月');
  await expect(readout).toContainText('10.2 km');
  await expect(readout).toContainText('2 次 · 10.2 km');
  await page.keyboard.press('Tab');
  const novBar = barGroup.getByRole('button', { name: '11月，距离 无记录，0 次活动，里程 0.0 km（进行中）', exact: true });
  await expect(novBar).toBeFocused();
  await expect(readout).toContainText('11月 · 进行中');
  await expect(readout).toContainText('无记录');

  // 2. Inverted pace profile view
  await page.getByRole('group', { name: '趋势指标' }).getByRole('button', { name: '配速', exact: true }).click();
  await expect(chart.getByRole('img')).toHaveCount(0);
  const paceGroup = chart.getByRole('group', { name: /每月可靠配速打孔节律图/ });
  await expect(paceGroup).toBeVisible();
  await expect(paceGroup).toHaveAttribute('data-testid', 'punch-pace-stage');
  await expect(paceGroup.getByRole('button')).toHaveCount(12);
  const paceTree = await paceGroup.ariaSnapshot();
  expect(paceTree).toContain('- button "10月，可靠配速 5:51 /km，2 次活动，里程 10.2 km（最快均配）"');
  expect(paceTree).toContain('- button "1月，可靠配速 无记录，0 次活动，里程 0.0 km"');

  const octPace = paceGroup.getByRole('button', {
    name: '10月，可靠配速 5:51 /km，2 次活动，里程 10.2 km（最快均配）',
    exact: true,
  });
  await octPace.focus();
  await expect(octPace).toBeFocused();
  await expect(readout).toContainText('10月');
  await expect(readout).toContainText('5:51 /km');
  await expect(readout).toContainText('2 次 · 10.2 km');
});
test('punch chart distinguishes zero-distance activities, missing metrics, and empty periods in accessibility tree and readout', async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date('2026-11-28T06:00:00Z'));
  await fixture(page);
  await page.route('**/api/v1/showcase/statistics/trends**', (route) => {
    const url = new URL(route.request().url());
    const period = url.searchParams.get('period') ?? 'month';
    const buckets = Array.from({ length: 12 }, (_, idx) => {
      const start = `2026-${String(idx + 1).padStart(2, '0')}-01`;
      const end = idx === 11 ? '2027-01-01' : `2026-${String(idx + 2).padStart(2, '0')}-01`;
      if (idx === 0) {
        // 1 zero-distance activity (distance = 0, duration/pace unknown)
        return {
          ...empty,
          bucket_start: start,
          bucket_end: end,
          is_partial: false,
          activity_count: 1,
          activity_days: 1,
          missing_duration_count: 1,
        };
      }
      if (idx === 2) {
        // 1 activity with distance but unknown duration and no reliable pace
        return {
          ...empty,
          bucket_start: start,
          bucket_end: end,
          is_partial: false,
          activity_count: 1,
          activity_days: 1,
          distance_m: '5123.456',
          missing_duration_count: 1,
        };
      }
      if (idx === 9) {
        return { ...populated, bucket_start: start, bucket_end: end, is_partial: false };
      }
      return { ...empty, bucket_start: start, bucket_end: end, is_partial: false };
    });
    return route.fulfill({
      json: {
        data: {
          period,
          date_from: '2026-01-01',
          date_to: '2027-01-01',
          week_start: 'monday',
          date_assignment: 'activity_local_date',
          buckets,
        },
        error: null,
      },
    });
  });
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  const chart = await trendVisual(page);
  await expect(chart).toBeVisible();
  const readout = chart.locator('.punch-readout');
  // Active count tracks activity_count > 0: Jan (0 km) + Mar (missing duration/pace) + Oct = 3 active months.
  await expect(readout).toContainText('3/11 个月活跃');

  // 1. Distance view: zero-distance month shows "0 km" (never "无记录"); truly empty month stays "无记录".
  const distGroup = chart.getByRole('group', { name: /每月距离打孔节律图/ });
  const distTree = await distGroup.ariaSnapshot();
  expect(distTree).toContain('- button "1月，距离 0.0 km，1 次活动，里程 0.0 km"');
  expect(distTree).toContain('- button "2月，距离 无记录，0 次活动，里程 0.0 km"');
  const janDist = distGroup.getByRole('button', { name: '1月，距离 0.0 km，1 次活动，里程 0.0 km', exact: true });
  await janDist.focus();
  await expect(janDist).toBeFocused();
  await expect(readout).toContainText('0.0 km');
  await expect(readout).not.toContainText('无记录');
  const febDist = distGroup.getByRole('button', { name: '2月，距离 无记录，0 次活动，里程 0.0 km', exact: true });
  await febDist.focus();
  await expect(readout).toContainText('无记录');

  // 2. Duration view: active month with unknown duration shows "不可用"/"耗时未知" (never "无记录").
  const metricGroup = page.getByRole('group', { name: '趋势指标' });
  await metricGroup.getByRole('button', { name: '耗时', exact: true }).click();
  const durGroup = chart.getByRole('group', { name: /每月已知耗时打孔节律图/ });
  const durTree = await durGroup.ariaSnapshot();
  expect(durTree).toContain('- button "3月，已知耗时 不可用，1 次活动，里程 5.1 km"');
  expect(durTree).toContain('- button "2月，已知耗时 无记录，0 次活动，里程 0.0 km"');
  const marDur = durGroup.getByRole('button', { name: '3月，已知耗时 不可用，1 次活动，里程 5.1 km', exact: true });
  await marDur.focus();
  await expect(readout).toContainText('耗时未知');
  await expect(readout).not.toContainText('无记录');

  // 3. Pace view: active month without reliable pace shows "不可用"/"配速不可用" (never "无记录"); empty stays "无记录".
  await metricGroup.getByRole('button', { name: '配速', exact: true }).click();
  const paceGroup = chart.getByRole('group', { name: /每月可靠配速打孔节律图/ });
  const paceTree = await paceGroup.ariaSnapshot();
  expect(paceTree).toContain('- button "3月，可靠配速 不可用，1 次活动，里程 5.1 km"');
  expect(paceTree).toContain('- button "2月，可靠配速 无记录，0 次活动，里程 0.0 km"');
  const marPace = paceGroup.getByRole('button', { name: '3月，可靠配速 不可用，1 次活动，里程 5.1 km', exact: true });
  await marPace.focus();
  await expect(readout).toContainText('配速不可用');
  await expect(readout).not.toContainText('无记录');
  const febPace = paceGroup.getByRole('button', { name: '2月，可靠配速 无记录，0 次活动，里程 0.0 km', exact: true });
  await febPace.focus();
  await expect(readout).toContainText('无记录');

  // 4. Mobile 390px verification: even with non-peak numbers hidden (<=34rem), visual markers and legend distinguish
  //    zero-distance active, missing-metric active, and truly empty periods without reusing "无记录".
  await page.setViewportSize({ width: 390, height: 844 });
  const legend = chart.getByTestId('punch-legend');

  // 4a. Pace view on 390px: Mar (missing pace) shows hollow ring marker & "有活动 · 配速不可用" legend; Feb shows empty tick & "无记录".
  await expect(paceGroup.locator('button[data-date="2026-03-01"] [data-marker="missing"]')).toBeVisible();
  await expect(paceGroup.locator('button[data-date="2026-03-01"] [data-marker="empty"]')).toHaveCount(0);
  await expect(paceGroup.locator('button[data-date="2026-02-01"] [data-marker="empty"]')).toBeVisible();
  await expect(legend.locator('[data-legend="missing"]')).toHaveText('有活动 · 配速不可用');
  await expect(legend.locator('[data-legend="empty"]')).toHaveText('无记录');

  // 4b. Distance view on 390px: Jan (0 km active) shows solid baseline dot & "有活动 · 零值" legend; Feb shows dashed empty slot.
  await metricGroup.getByRole('button', { name: '距离', exact: true }).click();
  await expect(distGroup.locator('button[data-date="2026-01-01"] [data-marker="zero"]')).toBeVisible();
  await expect(distGroup.locator('button[data-date="2026-01-01"] [data-marker="empty"]')).toHaveCount(0);
  await expect(distGroup.locator('button[data-date="2026-01-01"] .punch-block')).toHaveCount(0);
  await expect(distGroup.locator('button[data-date="2026-02-01"] [data-marker="empty"]')).toBeVisible();
  await expect(legend.locator('[data-legend="zero"]')).toHaveText('有活动 · 零值');
  await expect(legend.locator('[data-legend="empty"]')).toHaveText('无记录');
  await janDist.focus();
  await expect(readout).toContainText('0 km');
  await expect(readout).not.toContainText('无记录');

  // 4c. Duration view on 390px: Mar (unknown duration) shows hollow ring & "有活动 · 耗时未知" legend; Feb shows dashed empty slot.
  await metricGroup.getByRole('button', { name: '耗时', exact: true }).click();
  await expect(durGroup.locator('button[data-date="2026-03-01"] [data-marker="missing"]')).toBeVisible();
  await expect(durGroup.locator('button[data-date="2026-03-01"] [data-marker="empty"]')).toHaveCount(0);
  await expect(durGroup.locator('button[data-date="2026-02-01"] [data-marker="empty"]')).toBeVisible();
  await expect(legend.locator('[data-legend="missing"]')).toHaveText('有活动 · 耗时未知');
  await expect(legend.locator('[data-legend="empty"]')).toHaveText('无记录');
  await marDur.focus();
  await expect(readout).toContainText('耗时未知');
  await expect(readout).not.toContainText('无记录');
});
test('pace SVG line connects adjacent valid months and breaks across leading, interior, and trailing gaps', async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date('2026-11-28T06:00:00Z'));
  await fixture(page);
  await page.route('**/api/v1/showcase/statistics/trends**', (route) => {
    const url = new URL(route.request().url());
    const period = url.searchParams.get('period') ?? 'month';
    const paceByMonth: Record<number, string> = {
      1: '360.0', // Feb
      2: '345.0', // Mar (adjacent to Feb -> connected)
      4: '335.0', // May (Apr missing -> must NOT connect Mar->May)
      5: '320.0', // Jun (adjacent to May -> connected)
      7: '350.0', // Aug (isolated between Jul & Sep nulls -> dot only, no bridge)
    };
    const buckets = Array.from({ length: 12 }, (_, idx) => {
      const start = `2026-${String(idx + 1).padStart(2, '0')}-01`;
      const end = idx === 11 ? '2027-01-01' : `2026-${String(idx + 2).padStart(2, '0')}-01`;
      const p = paceByMonth[idx];
      if (p) {
        return {
          ...populated,
          bucket_start: start,
          bucket_end: end,
          is_partial: false,
          avg_pace_seconds_per_km: p,
        };
      }
      // Make Apr (idx=3) an active month with missing pace; Jan (0), Jul (6), Sep-Dec (8-11) empty.
      if (idx === 3) {
        return {
          ...empty,
          bucket_start: start,
          bucket_end: end,
          is_partial: false,
          activity_count: 1,
          activity_days: 1,
          distance_m: '5000',
          missing_duration_count: 1,
        };
      }
      return { ...empty, bucket_start: start, bucket_end: end, is_partial: false };
    });
    return route.fulfill({
      json: {
        data: {
          period,
          date_from: '2026-01-01',
          date_to: '2027-01-01',
          week_start: 'monday',
          date_assignment: 'activity_local_date',
          buckets,
        },
        error: null,
      },
    });
  });
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  const chart = await trendVisual(page);
  await expect(chart).toBeVisible();
  const paceBtn = page.getByRole('group', { name: '趋势指标' }).getByRole('button', { name: '配速', exact: true });
  await paceBtn.click();
  await expect(paceBtn).toHaveAttribute('aria-pressed', 'true');
  const paceLine = chart.getByTestId('punch-pace-line');
  await expect(paceLine).toBeVisible();
  const d = (await paceLine.getAttribute('d')) ?? '';
  const subpaths = d.split(/(?=M )/).map((s) => s.trim());
  // Exactly 2 contiguous segments: Feb->Mar (idx 1->2) and May->Jun (idx 4->5).
  // Leading Jan null, interior Apr missing pace, Jul null, isolated Aug point, and trailing Sep-Dec nulls never bridge.
  expect(subpaths).toHaveLength(2);
  const coords = (seg: string) =>
    [...seg.matchAll(/[ML] ([\d.]+) ([\d.]+)/g)].map((m) => ({ x: Number(m[1]), y: Number(m[2]) }));
  const seg1 = coords(subpaths[0]);
  const seg2 = coords(subpaths[1]);
  expect(seg1).toHaveLength(2);
  expect(seg2).toHaveLength(2);
  const xForMonth = (idx: number) => ((idx + 0.5) / 12) * 100;
  expect(seg1[0].x).toBeCloseTo(xForMonth(1), 1);
  expect(seg1[1].x).toBeCloseTo(xForMonth(2), 1);
  expect(seg2[0].x).toBeCloseTo(xForMonth(4), 1);
  expect(seg2[1].x).toBeCloseTo(xForMonth(5), 1);
  // Isolated Aug (idx 7) renders its dot without any line connecting from Jun.
  await expect(chart.locator('button[data-date="2026-08-01"] [data-marker="value"]')).toBeVisible();
  // Interior Apr (idx 3) renders missing-pace ring marker, while leading Jan and trailing Dec render empty ticks.
  await expect(chart.locator('button[data-date="2026-04-01"] [data-marker="missing"]')).toBeVisible();
  await expect(chart.locator('button[data-date="2026-01-01"] [data-marker="empty"]')).toBeVisible();
  await expect(chart.locator('button[data-date="2026-12-01"] [data-marker="empty"]')).toBeVisible();
});
test('punch chart month labels stay inside their columns without overlap at 320px and 390px when current month adjoins peak', async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date('2026-11-28T06:00:00Z'));
  await fixture(page);
  await page.route('**/api/v1/showcase/statistics/trends**', (route) => {
    const url = new URL(route.request().url());
    const period = url.searchParams.get('period') ?? 'month';
    const monthlyKm = [28, 31, 42, 36, 45, 33, 0, 30, 38, 57.4, 42.6, 0];
    const buckets = monthlyKm.map((km, idx) => {
      const start = `2026-${String(idx + 1).padStart(2, '0')}-01`;
      const end = idx === 11 ? '2027-01-01' : `2026-${String(idx + 2).padStart(2, '0')}-01`;
      const runs = km > 0 ? 5 : 0;
      return {
        ...empty,
        bucket_start: start,
        bucket_end: end,
        is_partial: idx === 10,
        activity_count: runs,
        activity_days: runs,
        distance_m: String(Math.round(km * 1000)),
        duration_sum_seconds: runs > 0 ? Math.round(km * 340) : null,
        known_duration_count: runs,
        pace_eligible_count: runs,
        pace_eligible_distance_m: String(Math.round(km * 1000)),
        avg_pace_seconds_per_km: runs > 0 ? '340.0' : null,
      };
    });
    return route.fulfill({
      json: {
        data: {
          period,
          date_from: '2026-01-01',
          date_to: '2027-01-01',
          week_start: 'monday',
          date_assignment: 'activity_local_date',
          buckets,
        },
        error: null,
      },
    });
  });
  await loginRunner(page);
  await page.goto('/dashboard?year=2026');
  const chart = await trendVisual(page);
  await expect(chart).toBeVisible();

  for (const forcedColors of ['none', 'active'] as const) {
    await page.emulateMedia({ forcedColors });
    for (const width of [320, 390]) {
      await page.setViewportSize({ width, height: 844 });
      await chart.scrollIntoViewIfNeeded();
      await expect(chart.locator('[data-testid="punch-column"]')).toHaveCount(12);
      await expect.poll(() => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);

      const geometry = await chart.evaluate((root) => {
        const wellRect = root.querySelector('.punch-well')!.getBoundingClientRect();
        const peakVal = root.querySelector('.col-val.is-peak-val')!.getBoundingClientRect();
        const cols = [...root.querySelectorAll('[data-testid="punch-column"]')].map((col) => {
          const colRect = col.getBoundingClientRect();
          const labelRect = col.querySelector('.col-label')!.getBoundingClientRect();
          return {
            date: col.getAttribute('data-date'),
            peak: col.getAttribute('data-peak') === 'true',
            current: col.getAttribute('data-current') === 'true',
            colLeft: colRect.left,
            colRight: colRect.right,
            labelLeft: labelRect.left,
            labelRight: labelRect.right,
            labelWidth: labelRect.width,
            labelHeight: labelRect.height,
          };
        });
        return { wellLeft: wellRect.left, wellRight: wellRect.right, peakVal: { left: peakVal.left, right: peakVal.right, width: peakVal.width }, cols };
      });

      expect(geometry.cols[9].peak).toBe(true);
      expect(geometry.cols[10].current).toBe(true);
      expect(geometry.peakVal.width).toBeGreaterThan(0);
      expect(geometry.peakVal.left).toBeGreaterThanOrEqual(geometry.wellLeft - 1);
      expect(geometry.peakVal.right).toBeLessThanOrEqual(geometry.wellRight + 1);

      for (let i = 0; i < geometry.cols.length; i++) {
        const item = geometry.cols[i];
        expect(item.labelWidth, `month ${i + 1} visible at ${width}px (${forcedColors})`).toBeGreaterThan(0);
        expect(item.labelHeight, `month ${i + 1} height at ${width}px (${forcedColors})`).toBeGreaterThan(0);
        expect(item.labelLeft, `month ${i + 1} left inside column at ${width}px (${forcedColors})`).toBeGreaterThanOrEqual(
          item.colLeft - 0.5,
        );
        expect(item.labelRight, `month ${i + 1} right inside column at ${width}px (${forcedColors})`).toBeLessThanOrEqual(
          item.colRight + 0.5,
        );
        if (i + 1 < geometry.cols.length) {
          const next = geometry.cols[i + 1];
          expect(
            item.labelRight,
            `month ${i + 1} (${item.labelLeft.toFixed(2)}..${item.labelRight.toFixed(2)}) must not overlap month ${i + 2} (${next.labelLeft.toFixed(2)}..${next.labelRight.toFixed(2)}) at ${width}px (${forcedColors})`,
          ).toBeLessThanOrEqual(next.labelLeft - 0.5);
        }
      }

      await chart.screenshot({ path: `test-results/punch-chart-labels-${width}-${forcedColors}.png` });
    }
  }
  await page.emulateMedia({ forcedColors: 'none' });
});
