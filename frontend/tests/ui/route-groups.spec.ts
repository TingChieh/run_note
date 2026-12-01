import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test, type Page } from '@playwright/test';
import type { Coordinate } from '../../src/lib/api/activities';
import type { RouteGroupItem, RouteRun } from '../../src/lib/api/route-groups';
import { loginRunner, installActivities } from '../fixtures/activities';
import { installBasemaps } from '../fixtures/basemaps';

const id = '11111111-1111-4111-8111-111111111111';
const id2 = '22222222-2222-4222-8222-222222222222';
const id3 = '33333333-3333-4333-8333-333333333333';
const shape: Coordinate[][] = [
  [
    [121.47, 31.23],
    [121.474, 31.23],
    [121.474, 31.233],
    [121.47, 31.233],
    [121.47, 31.23],
  ],
];
const shape2: Coordinate[][] = [
  [
    [121.48, 31.24],
    [121.488, 31.242],
    [121.493, 31.246],
    [121.486, 31.249],
    [121.48, 31.24],
  ],
];
const shape3: Coordinate[][] = [
  [
    [121.45, 31.21],
    [121.456, 31.214],
    [121.462, 31.211],
  ],
];

const item = {
  id,
  run_count: 3,
  first_date: '2025-01-01',
  last_date: '2025-02-01',
  median_distance_m: '1200.000',
  best_duration_seconds: '360.000',
  avg_duration_seconds: '380.000',
  best_pace_seconds_per_km: '300.000',
  avg_pace_seconds_per_km: '316.667',
  shape,
};

const galleryItems = [
  {
    ...item,
    id,
    run_count: 14,
    first_date: '2025-03-02',
    last_date: '2026-10-18',
    median_distance_m: '6120.000',
    best_duration_seconds: '1768.000',
    avg_duration_seconds: '1910.000',
    best_pace_seconds_per_km: '289.000',
    avg_pace_seconds_per_km: '312.000',
    shape,
  },
  {
    id: id2,
    run_count: 8,
    first_date: '2025-06-14',
    last_date: '2026-09-20',
    median_distance_m: '10040.000',
    best_duration_seconds: '2658.000',
    avg_duration_seconds: '2940.000',
    best_pace_seconds_per_km: '265.000',
    avg_pace_seconds_per_km: '293.000',
    shape: shape2,
  },
  {
    id: id3,
    run_count: 5,
    first_date: '2026-01-09',
    last_date: '2026-10-04',
    median_distance_m: '5030.000',
    best_duration_seconds: '1495.000',
    avg_duration_seconds: '1580.000',
    best_pace_seconds_per_km: '297.000',
    avg_pace_seconds_per_km: '314.000',
    shape: shape3,
  },
];

const runs = [
  {
    activity_id: id,
    title: '周末环湖',
    activity_date: '2025-02-01',
    distance_m: '1200.000',
    duration_seconds: '360.000',
    avg_pace_seconds_per_km: '300.000',
    coverage: 0.96,
  },
  {
    activity_id: '22222222-2222-4222-8222-222222222222',
    title: '晨跑',
    activity_date: '2025-01-01',
    distance_m: '1200.000',
    duration_seconds: '400.000',
    avg_pace_seconds_per_km: '333.333',
    coverage: 1,
  },
];

const richRuns = [
  {
    activity_id: '44444444-4444-4444-8444-444444444401',
    title: '秋日环湖节奏跑',
    activity_date: '2026-10-18',
    distance_m: '6140.000',
    duration_seconds: '1774.000',
    avg_pace_seconds_per_km: '289.000',
    coverage: 0.98,
  },
  {
    activity_id: '44444444-4444-4444-8444-444444444402',
    title: '松风湖晨间恢复跑',
    activity_date: '2026-09-12',
    distance_m: '6100.000',
    duration_seconds: '1980.000',
    avg_pace_seconds_per_km: '325.000',
    coverage: 0.95,
  },
  {
    activity_id: '44444444-4444-4444-8444-444444444403',
    title: '夏夜绕湖六公里',
    activity_date: '2026-07-04',
    distance_m: '6120.000',
    duration_seconds: '1890.000',
    avg_pace_seconds_per_km: '309.000',
    coverage: 0.97,
  },
  {
    activity_id: '44444444-4444-4444-8444-444444444404',
    title: '初夏环湖慢跑',
    activity_date: '2026-05-16',
    distance_m: '6090.000',
    duration_seconds: '1945.000',
    avg_pace_seconds_per_km: '319.000',
    coverage: 0.93,
  },
  {
    activity_id: '44444444-4444-4444-8444-444444444405',
    title: '春季折返测试',
    activity_date: '2026-03-22',
    distance_m: '6150.000',
    duration_seconds: '1960.000',
    avg_pace_seconds_per_km: '319.000',
    coverage: 0.94,
  },
];

async function fixture(
  page: Page,
  scenario: 'ready' | 'empty' | 'building' | 'error' = 'ready',
  options?: {
    listItems?: RouteGroupItem[];
    detailItem?: RouteGroupItem;
    detailRuns?: RouteRun[];
    detailError?: boolean;
  },
) {
  const requests: URL[] = [];
  await installActivities(page);
  await installBasemaps(page);
  await page.route(/\/api\/v1\/(?:showcase\/(?:users\/[^/]+\/)?)?routes\/groups(?:\?|$)/i, (route) => {
    const url = new URL(route.request().url());
    requests.push(url);
    if (scenario === 'error')
      return route.fulfill({ status: 503, json: { data: null, error: { message: '路线暂不可用，请重试' } } });
    const items = scenario === 'empty' || scenario === 'building' ? [] : (options?.listItems ?? [item]);
    return route.fulfill({
      json: {
        data: { items, total: items.length, limit: 20, offset: 0, building: scenario === 'building' },
        error: null,
      },
    });
  });
  await page.route(new RegExp(`/api/v1/(?:showcase/(?:users/[^/]+/)?)?routes/groups/${id}$`, 'i'), (route) => {
    if (options?.detailError) {
      return route.fulfill({ status: 503, json: { data: null, error: { message: '路线详情暂不可用，请重试' } } });
    }
    return route.fulfill({
      json: {
        data: { ...(options?.detailItem ?? item), runs: options?.detailRuns ?? runs },
        error: null,
      },
    });
  });
  return requests;
}

async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_ROUTES_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  await page.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
}

test('lists routes with counts and best time, and links to the detail', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/routes');
  const card = page.getByTestId('route-card').first();
  await expect(card).toContainText('3 次');
  await expect(card).toContainText('6:00');
  await card.getByRole('link').click();
  await expect(page).toHaveURL(new RegExp(`/routes/${id}$`));
  await expect(page.getByTestId('route-detail-ready')).toBeVisible();
  await expect(page.getByTestId('route-run-row')).toHaveCount(2);
});

test('sorting asks the server and keeps the URL clean', async ({ page }) => {
  const requests = await fixture(page);
  await loginRunner(page);
  await page.goto('/routes');
  await expect(page.getByTestId('route-card').first()).toBeVisible();
  const total = page.getByTestId('page-meta');
  await expect(total).toHaveText('共 1 条常跑路线');
  await expect(total, '结果数量变化通过实时区域播报').toHaveAttribute('aria-live', 'polite');
  await page.getByRole('button', { name: '最近跑过' }).click();
  await expect.poll(() => requests.some((url) => url.searchParams.get('sort') === 'recent')).toBe(true);
  await expect(page).toHaveURL(/\/routes$/);
  await expect(total).toHaveText('共 1 条常跑路线');
  await expect(total).toHaveAttribute('aria-live', 'polite');
});

test('shows the empty state', async ({ page }) => {
  await fixture(page, 'empty');
  await loginRunner(page);
  await page.goto('/routes');
  await expect(page.getByText('还没有跑过两次以上的路线')).toBeVisible();
  await expect(page.getByTestId('routes-colophon')).toHaveCount(0);
  await capture(page, 'state-routes-empty-1440-light');
});

test('shows the building state while routes are being grouped', async ({ page }) => {
  await fixture(page, 'building');
  await loginRunner(page);
  await page.goto('/routes');
  await expect(page.getByTestId('route-building')).toBeVisible();
  await expect(page.getByTestId('routes-colophon')).toHaveCount(0);
  await capture(page, 'state-routes-building-1440-light');
});

test('shows an error with a retry', async ({ page }) => {
  await fixture(page, 'error');
  await loginRunner(page);
  await page.goto('/routes');
  await expect(page.getByText('路线暂不可用，请重试')).toBeVisible();
  await expect(page.getByRole('button', { name: '重新读取' })).toBeVisible();
  await expect(page.getByTestId('routes-colophon')).toHaveCount(0);
  await capture(page, 'state-routes-error-1440-light');
});

test('works on a phone width without horizontal scroll, with the dark scheme applied', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.emulateMedia({ colorScheme: 'dark' });
  await page.setViewportSize({ width: 375, height: 800 });
  await page.goto('/routes');
  await expect(page.getByTestId('route-card').first()).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
});

test('anonymous visitors see the list without being sent to the admin login', async ({ page }) => {
  await fixture(page);
  await page.goto('/routes');
  await expect(page.getByTestId('route-card').first()).toContainText('3 次');
  await expect(page).toHaveURL(/\/routes(?:\?.*)?$/);
  expect(page.url()).not.toContain('/admin');
});

test('anonymous visitors can open a route detail with its run table', async ({ page }) => {
  await fixture(page);
  await page.goto(`/routes/${id}`);
  await expect(page.getByTestId('route-detail-ready')).toBeVisible();
  await expect(page.getByTestId('route-run-row')).toHaveCount(2);
  expect(page.url()).not.toContain('/admin');
});

test('keeps polling after a transient error until the building banner clears', async ({ page }) => {
  let calls = 0;
  await installActivities(page);
  await installBasemaps(page);
  await page.route('**/api/v1/showcase/routes/groups?**', (route) => {
    calls += 1;
    if (calls === 2)
      return route.fulfill({ status: 503, json: { data: null, error: { message: '路线暂不可用，请重试' } } });
    const building = calls === 1;
    return route.fulfill({
      json: {
        data: { items: building ? [] : [item], total: building ? 0 : 1, limit: 20, offset: 0, building },
        error: null,
      },
    });
  });
  await page.clock.install();
  await page.goto('/routes');
  await expect(page.getByTestId('route-building')).toBeVisible();
  await page.clock.fastForward(5000);
  await expect.poll(() => calls).toBe(2);
  await expect(page.getByTestId('route-building')).toBeVisible();
  await page.clock.fastForward(5000);
  await expect(page.getByTestId('route-card').first()).toBeVisible();
  await expect(page.getByTestId('route-building')).toHaveCount(0);
});

test('sort buttons use Editorial Receipt underline tabs with a selected item', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/routes');
  await expect(page.locator('.editorial-page.routes-shell')).toBeVisible();
  const group = page.getByRole('group', { name: '排序方式' });
  await expect(group).toHaveClass(/underline-tabs/);
  await expect(group).not.toHaveClass(/settings-tabs/);
  await expect(group).not.toHaveClass(/compact-switch/);
  await expect(page.getByTestId('route-card').first()).toBeVisible();
  const selected = group.getByRole('button', { name: '跑得最多' }),
    other = group.getByRole('button', { name: '最近跑过' });
  await expect(selected).toHaveAttribute('aria-pressed', 'true');
  await expect(other).toHaveAttribute('aria-pressed', 'false');
  await expect(group.locator('.rn-moving-copy')).toHaveCount(0);
});

for (const [width, height] of [
  [1440, 900],
  [768, 1024],
  [390, 844],
  [320, 640],
] as const) {
  for (const scheme of ['light', 'dark'] as const) {
    test(`/routes and /routes/[id] render cleanly without overflow at ${width}x${height} (${scheme})`, async ({
      page,
    }) => {
      await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
      await page.setViewportSize({ width, height });
      await fixture(page);
      await loginRunner(page);
      await page.goto('/routes');
      await expect(page.locator('.editorial-page.routes-shell')).toBeVisible();
      await expect(page.getByTestId('route-card').first()).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

      await page.goto(`/routes/${id}`);
      await expect(page.locator('.editorial-page.route-detail-shell')).toBeVisible();
      await expect(page.getByTestId('route-detail-ready')).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    });
  }
}

// PR #169 follow-up: fixed table layout keeps long titles wrapping in place so 日期/距离/用时/配速 stay visible
// without horizontal scrolling across 320/390/768/1440px in both light and dark themes.
const sixCharTitle = '周末环湖晨跑';
const longTitle = '沿江晨跑'.repeat(30);

async function detailWithTitle(page: Page, title: string) {
  const rows = runs.map((run, index) =>
    index === 0
      ? { ...run, title, distance_m: '12345.000', duration_seconds: '3723.000', avg_pace_seconds_per_km: '375.000' }
      : { ...run, title },
  );
  await page.route(`**/api/v1/showcase/routes/groups/${id}`, (route) =>
    route.fulfill({ json: { data: { ...item, runs: rows }, error: null } }),
  );
}

for (const [slug, title] of [
  ['six', sixCharTitle],
  ['long120', longTitle],
] as const) {
  const label = slug === 'six' ? '六字标题' : '120 字标题';
  for (const [width, height] of [
    [320, 640],
    [390, 844],
    [768, 1024],
    [1440, 900],
  ] as const) {
    for (const scheme of ['light', 'dark'] as const) {
      test(`${label} keeps all run-table columns visible without horizontal scroll at ${width}x${height} (${scheme})`, async ({
        page,
      }) => {
        await page.emulateMedia({ colorScheme: scheme, reducedMotion: 'reduce' });
        await page.setViewportSize({ width, height });
        await fixture(page);
        await detailWithTitle(page, title);
        await loginRunner(page);
        await page.goto(`/routes/${id}`);
        await expect(page.getByTestId('route-detail-ready')).toBeVisible();
        await expect(page.getByTestId('route-run-row')).toHaveCount(2);

        expect(
          await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
          '页面不产生横向滚动',
        ).toBe(true);

        const metrics = await page.locator('.table-wrap').evaluate((wrap) => {
          const box = wrap.getBoundingClientRect();
          const measure = (cell: Element) => {
            const rect = cell.getBoundingClientRect();
            return {
              left: rect.left,
              right: rect.right,
              scrollWidth: cell.scrollWidth,
              clientWidth: cell.clientWidth,
              text: (cell.textContent ?? '').trim(),
            };
          };
          return {
            left: box.left,
            right: box.right,
            scrollWidth: wrap.scrollWidth,
            clientWidth: wrap.clientWidth,
            headers: [...wrap.querySelectorAll('thead th')].map(measure),
            cells: [...wrap.querySelectorAll('tbody tr:first-child > td')].map(measure),
          };
        });

        expect(metrics.headers).toHaveLength(5);
        expect(metrics.cells).toHaveLength(5);
        expect(metrics.scrollWidth, '表格容器不产生横向滚动').toBeLessThanOrEqual(metrics.clientWidth + 1);
        for (const [index, cell] of metrics.cells.entries()) {
          expect(cell.text.length, `第 ${index + 1} 列有内容`).toBeGreaterThan(0);
          expect(cell.left, `第 ${index + 1} 列不越过表格左缘`).toBeGreaterThanOrEqual(metrics.left - 1);
          expect(cell.right, `第 ${index + 1} 列不越过表格右缘`).toBeLessThanOrEqual(metrics.right + 1);
          expect(cell.right, `第 ${index + 1} 列在视口内`).toBeLessThanOrEqual(width);
          expect(cell.scrollWidth, `第 ${index + 1} 列文本完整可见`).toBeLessThanOrEqual(cell.clientWidth + 1);
        }
        for (const [index, header] of metrics.headers.entries()) {
          expect(header.right, `表头第 ${index + 1} 列不越过表格右缘`).toBeLessThanOrEqual(metrics.right + 1);
          expect(header.scrollWidth, `表头第 ${index + 1} 列完整可见`).toBeLessThanOrEqual(header.clientWidth + 1);
        }
      });
    }
  }
}

test('Receipt-first multi-viewport and light/dark sweep for /routes and /routes/[id]', async ({ page }) => {
  test.setTimeout(90_000);
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  await fixture(page, 'ready', {
    listItems: galleryItems,
    detailItem: galleryItems[0],
    detailRuns: richRuns,
  });
  await loginRunner(page);

  const viewports = [
    [1440, 900],
    [768, 1024],
    [390, 844],
    [320, 568],
  ] as const;

  for (const theme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
    await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);

    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto('/routes');
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
    await expect(page.getByTestId('routes-receipt')).toBeVisible();
    await expect(page.getByTestId('route-card')).toHaveCount(3);
    await expect(page.getByTestId('routes-colophon')).toContainText('常跑路线档案');
    for (const [width, height] of viewports) {
      await page.setViewportSize({ width, height });
      await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `/routes overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-routes-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-routes-${width}-${theme}-full`, true);
    }

    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto(`/routes/${id}`);
    await expect(page.getByTestId('route-detail-receipt')).toBeVisible();
    await expect(page.getByTestId('route-detail-ready')).toBeVisible();
    await expect(page.getByTestId('route-map-ready')).toBeVisible();
    await expect(page.getByTestId('route-trend-chart')).toBeVisible();
    await expect(page.getByTestId('route-detail-colophon')).toContainText('常跑路线档案');
    for (const [width, height] of viewports) {
      await page.setViewportSize({ width, height });
      await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `/routes/[id] overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-route-detail-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-route-detail-${width}-${theme}-full`, true);
    }
  }

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});

test('Receipt-first structure, desk/paper contrast, glass boundary, disclosures, and keyboard focus', async ({
  page,
}) => {
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  await fixture(page, 'ready', {
    listItems: galleryItems,
    detailItem: galleryItems[0],
    detailRuns: richRuns,
  });
  await loginRunner(page);

  await page.setViewportSize({ width: 1440, height: 900 });
  for (const theme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme: theme, forcedColors: 'none' });
    await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);

    await page.goto('/routes');
    await expect(page.getByTestId('routes-receipt')).toBeVisible();
    await expect(page.getByTestId('route-card').first()).toBeVisible();
    await expect(page.getByTestId('routes-receipt').locator('.binder-holes')).toBeVisible();
    await expect(page.getByTestId('routes-receipt').locator('.serrated-edge')).toBeVisible();

    const listSurfaces = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell, .public-shell');
      const paper = document.querySelector('[data-testid="routes-receipt"] .receipt-paper');
      const header = document.querySelector('.routes-shell .page-header');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
        glassCount: document.querySelectorAll('.receipt-routes :is(.rn-glass-control, .liquid-glass)').length,
      };
    });
    expect(listSurfaces.deskBg).not.toBe(listSurfaces.paperBg);
    expect(listSurfaces.headerBlur).toBe('none');
    expect(listSurfaces.paperBlur).toBe('none');
    expect(listSurfaces.glassCount).toBe(0);

    const listEyebrows = await page.locator('.routes-shell .section-eyebrow').allInnerTexts();
    expect(listEyebrows.length).toBeGreaterThanOrEqual(1);
    for (const label of listEyebrows) expect(label.trim()).not.toMatch(/^\d{2}\s*·/);

    await page.goto(`/routes/${id}`);
    await expect(page.getByTestId('route-detail-ready')).toBeVisible();
    await expect(page.getByTestId('route-map-ready')).toBeVisible();
    const detailReceipt = page.getByTestId('route-detail-receipt');
    await expect(detailReceipt.locator('.binder-holes')).toBeVisible();
    await expect(detailReceipt.locator('.serrated-edge')).toBeVisible();
    await expect(detailReceipt.locator('.perforated-divider.is-notched')).toHaveCount(2);

    const detailSurfaces = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell, .public-shell');
      const paper = document.querySelector('[data-testid="route-detail-receipt"] .receipt-paper');
      const header = document.querySelector('.route-detail-shell .page-header');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
        nonMapGlassCount: document.querySelectorAll(
          '.receipt-route-detail :is(.page-header, .route-stub, .trend-section, .runs-section) :is(.rn-glass-control, .liquid-glass)',
        ).length,
      };
    });
    expect(detailSurfaces.deskBg).not.toBe(detailSurfaces.paperBg);
    expect(detailSurfaces.headerBlur).toBe('none');
    expect(detailSurfaces.paperBlur).toBe('none');
    expect(detailSurfaces.nonMapGlassCount).toBe(0);
    await expect(page.locator('[data-glass-overlay] .basemap-picker > button')).toHaveClass(/rn-glass-control/);

    const detailEyebrows = await page.locator('.route-detail-shell .section-eyebrow').allInnerTexts();
    expect(detailEyebrows.length).toBeGreaterThanOrEqual(3);
    for (const label of detailEyebrows) expect(label.trim()).not.toMatch(/^\d{2}\s*·/);

    // Disclosures preserve native list-item arrow, >= 44px hit height, and Enter/Space toggle.
    for (const sel of ['details.route-privacy-details', 'details.trend-details']) {
      const details = page.locator(sel).first();
      const summary = details.locator('> summary');
      const box = await summary.evaluate((el) => ({
        display: getComputedStyle(el).display,
        height: el.getBoundingClientRect().height,
      }));
      expect(box.display).toBe('list-item');
      expect(box.height).toBeGreaterThanOrEqual(44);
      await expect(details).not.toHaveAttribute('open', '');
      await summary.focus();
      await page.keyboard.press('Enter');
      await expect(details).toHaveAttribute('open', '');
      await page.keyboard.press('Space');
      await expect(details).not.toHaveAttribute('open', '');
    }
  }

  // Keyboard focus check on route card link.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.goto('/routes');
  const firstCardLink = page.getByTestId('route-card').first().getByRole('link');
  await firstCardLink.focus();
  await expect(firstCardLink).toBeFocused();

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});

test('workspace/public reuse, forced-colors, loading/error states, and extreme values at 320x568', async ({ page }) => {
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  await fixture(page, 'ready', {
    listItems: galleryItems,
    detailItem: galleryItems[0],
    detailRuns: richRuns,
  });
  await loginRunner(page);
  await page.setViewportSize({ width: 1440, height: 900 });

  // Workspace & public /p/runner reuse ReceiptSurface cleanly with scoped links.
  await page.goto('/workspace/routes');
  await expect(page.getByTestId('routes-receipt')).toBeVisible();
  await expect(page.getByTestId('route-card').first().getByRole('link')).toHaveAttribute(
    'href',
    `/workspace/routes/${id}`,
  );
  await capture(page, 'state-routes-workspace-1440-light');

  await page.goto(`/workspace/routes/${id}`);
  await expect(page.getByTestId('route-detail-receipt')).toBeVisible();
  await expect(page.getByRole('link', { name: '返回常跑路线' })).toHaveAttribute('href', '/workspace/routes');
  await expect(page.getByTestId('route-run-row').first().getByRole('link')).toHaveAttribute(
    'href',
    `/workspace/activities/${richRuns[0].activity_id}`,
  );

  await page.goto('/p/runner/routes');
  await expect(page.getByTestId('routes-receipt')).toBeVisible();
  await expect(page.getByTestId('route-card').first().getByRole('link')).toHaveAttribute(
    'href',
    `/p/runner/routes/${id}`,
  );
  await capture(page, 'state-routes-public-p-1440-light');

  await page.goto(`/p/runner/routes/${id}`);
  await expect(page.getByTestId('route-detail-receipt')).toBeVisible();
  await expect(page.getByRole('link', { name: '返回常跑路线' })).toHaveAttribute('href', '/p/runner/routes');
  await expect(page.getByTestId('route-run-row').first().getByRole('link')).toHaveAttribute(
    'href',
    `/p/runner/activities/${richRuns[0].activity_id}`,
  );

  // Forced-colors mode preserves boundaries and zero overflow.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'active' });
  await page.goto('/routes');
  await expect(page.getByTestId('routes-receipt')).toBeVisible();
  await expect(page.getByTestId('route-card').first()).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-routes-forced-colors-1440');

  await page.goto(`/routes/${id}`);
  await expect(page.getByTestId('route-detail-receipt')).toBeVisible();
  await expect(page.getByTestId('route-detail-ready')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-route-detail-forced-colors-1440');

  // Loading state inside receipt sheet (without colophon) + detail error/retry state.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  let releaseList!: () => void;
  const listPending = new Promise<void>((resolve) => {
    releaseList = resolve;
  });
  await page.route(/\/api\/v1\/(?:showcase\/)?routes\/groups(?:\?|$)/i, async (route) => {
    await listPending;
    return route.fulfill({
      json: {
        data: { items: galleryItems, total: galleryItems.length, limit: 20, offset: 0, building: false },
        error: null,
      },
    });
  });
  await page.goto('/routes');
  await expect(page.getByTestId('routes-receipt')).toBeVisible();
  await expect(page.getByTestId('page-skeleton')).toBeVisible();
  await expect(page.getByTestId('routes-colophon')).toHaveCount(0);
  await capture(page, 'state-routes-loading-1440-light');
  releaseList();
  await expect(page.getByTestId('route-card')).toHaveCount(3);

  expect(consoleErrors).toEqual([]);
  let failDetail = true;
  await page.route(new RegExp(`/api/v1/(?:showcase/(?:users/[^/]+/)?)?routes/groups/${id}$`, 'i'), (route) => {
    if (failDetail) {
      failDetail = false;
      return route.fulfill({ status: 503, json: { data: null, error: { message: '路线详情暂不可用，请重试' } } });
    }
    return route.fulfill({
      json: {
        data: { ...galleryItems[0], runs: richRuns },
        error: null,
      },
    });
  });
  await page.goto(`/routes/${id}`);
  await expect(page.getByTestId('route-detail-error')).toBeVisible();
  await expect(page.getByTestId('route-detail-colophon')).toHaveCount(0);
  await capture(page, 'state-route-detail-error-1440-light');
  await page.getByTestId('route-detail-error').getByRole('button', { name: '重新读取' }).click();
  await expect(page.getByTestId('route-detail-ready')).toBeVisible();
  consoleErrors.length = 0;

  // Extreme values on 320x568 without horizontal overflow.
  const extremeItem = {
    ...item,
    run_count: 9999,
    median_distance_m: '123456.000',
    best_duration_seconds: '36000.000',
    avg_duration_seconds: '41234.000',
    best_pace_seconds_per_km: '291.000',
    avg_pace_seconds_per_km: '334.000',
  };
  const extremeRuns = [
    {
      ...runs[0],
      title: longTitle,
      distance_m: '123456.000',
      duration_seconds: '36000.000',
      avg_pace_seconds_per_km: '291.000',
    },
    {
      ...runs[1],
      title: '缺少用时极值样本',
      distance_m: '12345.000',
      duration_seconds: null,
      avg_pace_seconds_per_km: null,
    },
  ];
  await fixture(page, 'ready', {
    listItems: [extremeItem],
    detailItem: extremeItem,
    detailRuns: extremeRuns,
  });
  await page.setViewportSize({ width: 320, height: 568 });
  await page.goto('/routes');
  await expect(page.getByTestId('route-card').first()).toContainText('9999 次');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

  await page.goto(`/routes/${id}`);
  await expect(page.getByTestId('route-detail-ready')).toBeVisible();
  await expect(page.getByTestId('route-detail-receipt')).toContainText('10:00:00');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-route-detail-extreme-320-light');

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});
