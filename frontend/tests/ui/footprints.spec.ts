import { expect, test, type Page } from '@playwright/test';
import { loginRunner, installActivities, sampleActivity, incompleteActivity } from '../fixtures/activities';
import { settingsLink } from '../fixtures/top-navigation';
import { installBasemaps } from '../fixtures/basemaps';
import { blockGlassModules, reduceTransparency } from '../fixtures/segmented';
import type { FootprintCollection } from '../../src/lib/api/footprints.ts';
import { encodeFootprints } from '../fixtures/footprint-encoding';
async function fixture(page: Page) {
  const state = {
    multipleCities: false,
    heatCells: 1,
    status: 'ready' as 'ready' | 'pending' | 'failed',
    refreshing: false,
    refreshFailed: false,
    scenario: 'multi' as 'multi' | 'single' | 'point' | 'empty',
    failures: 0,
    expired: false,
    requests: [] as URL[],
  };
  await installActivities(page);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) => {
    const url = new URL(route.request().url());
    state.requests.push(url);
    if (state.expired) return route.fulfill({ status: 401, json: { error: { message: '会话已过期' } } });
    if (state.failures-- > 0)
      return route.fulfill({ status: 503, json: { error: { message: '足迹暂不可用，请重试' } } });
    const mode = url.searchParams.get('mode'),
      empty = state.scenario === 'empty';
    if (state.status !== 'ready')
      return route.fulfill({
        json: { data: { status: state.status, generated_at: null, refreshing: false, result: null }, error: null },
      });
    const records =
      state.scenario === 'multi'
        ? [sampleActivity, { ...incompleteActivity, activity_date: '2024-01-02' }]
        : [sampleActivity];
    const routeCoordinates = [
      [121.48, 31.23],
      [121.485, 31.2335],
      [121.49, 31.237],
    ];
    const features: FootprintCollection['features'] = empty
      ? []
      : mode === 'heatmap'
        ? [
            {
              type: 'Feature',
              geometry: {
                type: 'Polygon',
                coordinates: [
                  [
                    [121.484, 31.233],
                    [121.485, 31.233],
                    [121.485, 31.234],
                    [121.484, 31.234],
                    [121.484, 31.233],
                  ],
                ],
              },
              properties: { i: 135236, j: 36621, count: 2 },
            },
          ]
        : records.map((record) => ({
            type: 'Feature',
            geometry:
              state.scenario === 'point'
                ? { type: 'Point', coordinates: [121.485, 31.235] }
                : {
                    type: 'LineString',
                    coordinates:
                      state.multipleCities && record.id !== sampleActivity.id
                        ? [
                            [116.397, 39.908],
                            [116.402, 39.913],
                          ]
                        : routeCoordinates,
                  },
            properties: {
              activity_id: record.id,
              title: record.title,
              activity_date: record.activity_date,
              segment_index: 0,
            },
          }));
    if (state.multipleCities && mode === 'heatmap')
      features.push({
        ...features[0],
        geometry: {
          type: 'Polygon',
          coordinates: [
            [
              [116.397, 39.908],
              [116.398, 39.908],
              [116.398, 39.909],
              [116.397, 39.909],
              [116.397, 39.908],
            ],
          ],
        },
        properties: { i: 129574, j: 48500, count: 2 },
      } as (typeof features)[number]);
    const result = {
      scope: 'all',
      type: 'FeatureCollection',
      features:
        mode === 'heatmap'
          ? features.flatMap((feature) =>
              Array.from({ length: state.heatCells }, (_, index) => ({
                ...feature,
                properties: { ...feature.properties, i: 135236 + index },
              })),
            )
          : features,
      mode,
      activity_count: empty ? 0 : records.length,
      visible_activity_count: empty ? 0 : records.length,
      unsupported_segment_count: 0,
      grid_size_m: 100,
      grid_crs: 'EPSG:3857',
      count_basis: 'distinct_activity_per_cell',
      max_count: empty ? 0 : mode === 'heatmap' ? 2 : 0,
    };
    return route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: state.refreshing,
          refresh_failed: state.refreshFailed,
          // The page asks for compact coordinates; answer the way the API does.
          result: url.searchParams.get('encoding') === 'delta' ? encodeFootprints(result) : result,
        },
        error: null,
      },
    });
  });
  return state;
}
// Vite dev serves the pre-bundled dependency under this name.
const mapLibrary = /\/maplibre-gl\.js(\?|$)/;
async function ready(page: Page) {
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible();
}
test('keeps main-thread tasks bounded with a maximum-size synthetic track', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.addInitScript(() => {
    const state = window as Window & { __footprintLongTasks?: { start: number; duration: number }[] };
    state.__footprintLongTasks = [];
    if (PerformanceObserver.supportedEntryTypes?.includes('longtask'))
      new PerformanceObserver((list) => {
        state.__footprintLongTasks?.push(
          ...list.getEntries().map((entry) => ({ start: entry.startTime, duration: entry.duration })),
        );
      }).observe({ type: 'longtask', buffered: true });
  });
  const coordinates = Array.from({ length: 250_000 }, (_, index) => [
    121.48 + (index % 500) * 0.000001,
    31.23 + (index % 500) * 0.000001,
  ]);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) =>
    route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          result: {
            scope: 'all',
            type: 'FeatureCollection',
            features: [
              {
                type: 'Feature',
                geometry: { type: 'LineString', coordinates },
                properties: {
                  activity_id: sampleActivity.id,
                  title: '合成性能路线',
                  activity_date: '2026-10-15',
                  segment_index: 0,
                },
              },
            ],
            mode: 'tracks',
            activity_count: 1,
            visible_activity_count: 1,
            unsupported_segment_count: 0,
            grid_size_m: 100,
            grid_crs: 'EPSG:3857',
            count_basis: 'distinct_activity_per_cell',
            max_count: 0,
          },
        },
        error: null,
      },
    }),
  );
  await page.goto('/footprints');
  await ready(page);
  await page.waitForTimeout(100);
  const longTasks = await page.evaluate(() =>
    (
      (window as Window & { __footprintLongTasks?: { start: number; duration: number }[] }).__footprintLongTasks ?? []
    ).map((entry) => entry.duration),
  );
  expect(Math.max(0, ...longTasks)).toBeLessThan(500);
});
test('page loading skeleton follows the real request and respects reduced motion', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  let release!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/api/v1/showcase/footprints/all?**', async (route) => {
    await held;
    await route.fallback();
  });
  try {
    await page.goto('/footprints');
    const skeleton = page.getByTestId('page-skeleton');
    await expect(skeleton).toBeVisible();
    await page.screenshot({ path: 'test-results/footprints-page-skeleton.png' });
    expect(
      await skeleton
        .locator('.skeleton-block')
        .first()
        .evaluate((el) => getComputedStyle(el).animationName),
    ).toBe('none');
    release();
    await ready(page);
    await expect(skeleton).toHaveCount(0);
    expect(await page.locator('.page-reveal').evaluate((el) => getComputedStyle(el).animationName)).toBe('none');
  } finally {
    release();
  }
});
test('footprints arrive as compact coordinates and draw the same records', async ({ page }) => {
  const state = await fixture(page);
  state.multipleCities = true;
  await loginRunner(page);
  await page.goto('/footprints?mode=tracks');
  await ready(page);
  expect(state.requests.at(-1)?.searchParams.get('encoding')).toBe('delta');
  await expect(page.getByTestId('footprint-summary')).toContainText('2');
  await expect(page.getByRole('group', { name: '有记录的城市', exact: true }).getByRole('button')).toHaveCount(2);
});
test('the map library is requested while the footprint data is still on its way', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  let release!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/api/v1/showcase/footprints/all?**', async (route) => {
    await held;
    await route.fallback();
  });
  try {
    const library = page.waitForResponse((response) => mapLibrary.test(response.url()) && response.ok());
    await page.goto('/footprints');
    await library;
    // The data is still held back, so the map component that imports the library is not mounted yet.
    await expect(page.getByTestId('page-skeleton')).toBeVisible();
    await expect(page.getByTestId('footprint-map-loading')).toHaveCount(0);
    release();
    await ready(page);
  } finally {
    release();
  }
});
test('a map library download that fails early is fetched again by the map itself', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  let release!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/api/v1/showcase/footprints/all?**', async (route) => {
    await held;
    await route.fallback();
  });
  let attempts = 0;
  await page.route(mapLibrary, (route) => (++attempts === 1 ? route.abort() : route.fallback()));
  try {
    await page.goto('/footprints');
    await expect.poll(() => attempts).toBe(1);
    release();
    await ready(page);
    expect(attempts).toBeGreaterThan(1);
  } finally {
    release();
  }
});
test('a failed city atlas download keeps the map usable and can be retried', async ({ page }) => {
  const state = await fixture(page);
  state.multipleCities = true;
  await loginRunner(page);
  await page.route('**/china-cities*.json*', (route) => route.fulfill({ status: 503, body: '' }));
  await page.goto('/footprints?mode=tracks');
  await ready(page);
  await expect(page.getByText('城市识别暂不可用，全部足迹仍可查看。')).toBeVisible();
  await expect(page.getByRole('button', { name: '回到全部足迹', exact: true })).toBeEnabled();
  await page.unroute('**/china-cities*.json*');
  await page.getByRole('button', { name: '重试识别城市', exact: true }).click();
  await expect(page.getByRole('group', { name: '有记录的城市', exact: true }).getByRole('button')).toHaveCount(2);
});
test('opens on every footprint rather than one city, also after city lookup finishes', async ({ page }) => {
  const state = await fixture(page);
  state.multipleCities = true;
  await loginRunner(page);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/footprints?mode=tracks');
  await ready(page);
  await expect(page.getByRole('group', { name: '有记录的城市', exact: true }).getByRole('button')).toHaveCount(2);
  const style = '.glass-tuner, .maplibregl-control-container { visibility: hidden !important; }';
  const canvas = page.locator('.maplibregl-canvas');
  const shot = async () => {
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    const box = (await canvas.boundingBox())!;
    return page.screenshot({
      style,
      clip: { x: box.x + 4, y: box.y + 4, width: box.width - 8, height: box.height - 8 },
    });
  };
  const opened = await shot();
  await page.getByRole('button', { name: '回到全部足迹', exact: true }).click();
  expect((await shot()).equals(opened)).toBe(true);
});
for (const mode of ['tracks', 'heatmap'])
  test(`city locator moves and restores the real map without filtering ${mode}`, async ({ page }) => {
    const state = await fixture(page);
    state.multipleCities = true;
    await loginRunner(page);
    await page.emulateMedia({ reducedMotion: mode === 'tracks' ? 'reduce' : 'no-preference', colorScheme: 'dark' });
    await page.setViewportSize({ width: 390, height: 1000 });
    await page.goto(`/footprints?mode=${mode}`);
    await ready(page);
    await page.getByRole('button', { name: '回到全部足迹', exact: true }).click();
    const canvas = page.locator('.maplibregl-canvas');
    // Element screenshots also capture fixed overlays; exclude the development-only tuner and the phone tab bar,
    // whose glass refracts whatever map is under it.
    // The glass map controls re-sample their backdrop and differ by 1-2/255 on a few edge pixels
    // between renders on software GL (SwiftShader); this test compares the map camera, so hide them.
    const screenshotStyle =
      '.glass-tuner, .mobile-tabbar, .maplibregl-control-container { visibility: hidden !important; }';
    async function mapScreenshot(name: string) {
      await canvas.scrollIntoViewIfNeeded();
      const box = (await canvas.boundingBox())!;
      // Crop inside the canvas: fractional page positions can include a row of rounded frame pixels.
      return page.screenshot({
        path: `test-results/city-${mode}-${name}.png`,
        style: screenshotStyle,
        clip: { x: box.x + 4, y: box.y + 4, width: box.width - 8, height: box.height - 8 },
      });
    }
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    const before = await mapScreenshot('before');
    const requestCount = state.requests.length;
    const original = await canvas.elementHandle();
    await expect(page.getByRole('button', { name: '城市', exact: true })).toBeEnabled();
    await page.getByRole('button', { name: '城市', exact: true }).focus();
    await page.keyboard.press('Enter');
    const select = page.getByLabel('选择城市', { exact: true });
    await expect(select).toHaveAttribute('aria-controls', /^rn-select-/);
    await select.focus();
    await page.keyboard.press('Enter');
    await expect(page.getByRole('listbox', { name: '选择城市选项', exact: true })).toBeVisible();
    await page.keyboard.press('ArrowDown');
    await page.keyboard.press('Enter');
    await expect(select).toHaveValue('310000');
    await page.keyboard.press('Enter');
    await page.keyboard.press('Home');
    await page.keyboard.press('Enter');
    await expect(select).toHaveValue('110000');
    await page.getByRole('button', { name: '定位城市', exact: true }).focus();
    await page.keyboard.press('Enter');
    await expect.poll(async () => (await mapScreenshot('beijing')).equals(before)).toBe(false);
    expect(await original!.evaluate((el) => el === document.querySelector('.maplibregl-canvas'))).toBe(true);
    await expect(page.getByTestId('footprint-summary')).toContainText('全部 2 条运动记录，地图显示 2 条');
    if (mode === 'tracks') {
      await page.getByText('全部可显示记录', { exact: false }).click();
      await expect(page.locator('.record-list').getByRole('link')).toHaveCount(2);
    } else {
      await page.getByText('查看热区数据', { exact: false }).click();
      await expect(page.getByRole('button', { name: '定位热区 1', exact: true })).toBeVisible();
      await expect(page.getByRole('button', { name: '定位热区 2', exact: true })).toBeVisible();
      await expect(page.getByTestId('heat-legend')).toContainText('当前最高 2 次');
    }
    expect(state.requests).toHaveLength(requestCount);
    await page.getByRole('button', { name: '回到全部足迹', exact: true }).click();
    await expect(page.getByRole('status').filter({ hasText: '已定位' })).toHaveCount(0);
    // Closing panels restores the same canvas size and viewport before comparing the camera.
    if (mode === 'tracks') await page.getByText('全部可显示记录', { exact: false }).click();
    else await page.getByText('查看热区数据', { exact: false }).click();
    await page.getByRole('button', { name: '城市', exact: true }).click();
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    await expect.poll(async () => (await mapScreenshot('restored')).equals(before)).toBe(true);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    for (const width of [320, 390, 768, 1440]) {
      await page.setViewportSize({ width, height: 1000 });
      const cityButtons = page.getByRole('group', { name: '有记录的城市', exact: true });
      if (width >= 1024) {
        await expect(page.getByRole('button', { name: '城市', exact: true })).toBeHidden();
        await expect(cityButtons.getByRole('button')).toHaveCount(2);
        const beijing = cityButtons.getByRole('button', { name: '北京市', exact: true });
        await beijing.click();
        await expect(beijing).toHaveAttribute('aria-pressed', 'true');
        const shanghai = cityButtons.getByRole('button', { name: '上海市', exact: true });
        await shanghai.click();
        await expect(shanghai).toHaveAttribute('aria-pressed', 'true');
        await expect(cityButtons.getByRole('button', { name: '广州市', exact: true })).toHaveCount(0);
      } else {
        await expect(cityButtons).toBeHidden();
        await page.getByRole('button', { name: '城市', exact: true }).click();
        await expect(select).toBeVisible();
        await expect(select.locator('option')).toHaveCount(2);
      }
      for (const colorScheme of ['light', 'dark'] as const) {
        await page.emulateMedia({ colorScheme });
        expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
        if (width === 390 || width === 1440)
          await page.locator('.map-section').screenshot({
            path: `test-results/city-panel-${mode}-${width}-${colorScheme}.png`,
            style: screenshotStyle,
          });
      }
      if (width < 1024) await page.getByRole('button', { name: '城市', exact: true }).click();
    }
  });
async function capture(page: Page, name: string) {
  await page.evaluate(async () => {
    (document.activeElement as HTMLElement)?.blur();
    scrollTo(0, 0);
    await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
  });
  await page.screenshot({ path: `test-results/footprints-${name}.png`, fullPage: false });
}
test('city lookup failure retries without reloading footprints and uncovered areas remain accessible', async ({
  page,
}) => {
  const state = await fixture(page);
  await loginRunner(page);
  const workerRequest = (url: URL) => url.pathname.endsWith('/footprint-cities.worker.ts');
  await page.route(workerRequest, (route) => route.abort());
  await page.goto('/footprints');
  await ready(page);
  await expect(page.getByRole('status').filter({ hasText: '城市识别暂不可用' })).toBeVisible();
  const requests = state.requests.length;
  const canvas = await page.locator('.maplibregl-canvas').elementHandle();
  await page.unroute(workerRequest);
  await page.getByRole('button', { name: '重试识别城市', exact: true }).click();
  const group = page.getByRole('group', { name: '有记录的城市', exact: true });
  await expect(group.getByRole('button', { name: '上海市', exact: true })).toBeVisible();
  expect(state.requests).toHaveLength(requests);
  expect(await canvas!.evaluate((el) => el === document.querySelector('.maplibregl-canvas'))).toBe(true);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) =>
    route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          result: {
            scope: 'all',
            type: 'FeatureCollection',
            features: [
              {
                type: 'Feature',
                geometry: { type: 'Point', coordinates: [-74, 40.7] },
                properties: {
                  activity_id: sampleActivity.id,
                  title: '合成范围外记录',
                  activity_date: '2026-10-13',
                  segment_index: 0,
                },
              },
            ],
            mode: 'tracks',
            activity_count: 1,
            visible_activity_count: 1,
            unsupported_segment_count: 0,
            grid_size_m: 100,
            grid_crs: 'EPSG:3857',
            count_basis: 'distinct_activity_per_cell',
            max_count: 0,
          },
        },
        error: null,
      },
    }),
  );
  await page.getByRole('button', { name: '重新读取足迹', exact: true }).click();
  await ready(page);
  await expect(group.getByRole('button')).toHaveCount(1);
  const unlocated = group.getByRole('button', { name: '未识别区域', exact: true });
  await unlocated.click();
  await expect(unlocated).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByTestId('footprint-summary')).toContainText('地图显示 1 条');
});
test('all records ignore old date URLs and both modes preserve map, legend and keyboard access', async ({ page }) => {
  const state = await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints?year=2024&filter=range&from=2024-01-01&to=2024-12-31');
  await ready(page);
  await expect(page).toHaveURL(/\/footprints$/);
  await expect(page.getByLabel('时间筛选', { exact: true })).toHaveCount(0);
  await expect(page.getByTestId('footprint-summary')).toContainText('全部 2 条运动记录');
  await expect(page.getByTestId('footprint-generated')).toContainText('更新于');
  expect(state.requests[0].search).toBe('?mode=tracks&encoding=delta');
  await expect(page.getByRole('button', { name: '轨迹叠加', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await ready(page);
  expect(state.requests.at(-1)?.search).toBe('?mode=heatmap&encoding=delta');
  await expect(page).toHaveURL(/\/footprints$/);
  await expect(page.getByTestId('heat-legend')).toContainText('不同运动记录');
  await expect(page.getByTestId('heat-legend')).toContainText('GPS 点');
  await page.getByText('查看热区数据', { exact: false }).click();
  await page.getByRole('button', { name: '定位热区 1' }).focus();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('status').filter({ hasText: '所选网格：2 条不同运动记录' })).toBeVisible();
  await page.setViewportSize({ width: 1440, height: 1400 });
  await capture(page, 'desktop-heatmap');
  await page.setViewportSize({ width: 390, height: 1000 });
  await page.reload();
  await ready(page);
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await ready(page);
  await capture(page, 'mobile-heatmap');
  await page.locator('.map-toolbar').evaluate((el) => el.scrollIntoView({ block: 'start' }));
  await page.screenshot({ path: 'test-results/footprints-mobile-heatmap-map.png', fullPage: false });
});
test('switching back to a loaded mode reuses the live map and revalidates in the background', async ({ page }) => {
  const state = await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints');
  await ready(page);
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await ready(page);
  await expect(page.getByTestId('heat-legend')).toBeVisible();
  await page.locator('.maplibregl-canvas').evaluate((el) => {
    (el as HTMLElement).dataset.mark = 'live';
  });
  const count = state.requests.length;
  await page.getByRole('button', { name: '轨迹叠加', exact: true }).click();
  // Cached result: no skeleton, no new map, legend follows the mode, revalidation still happens.
  await expect(page.getByTestId('heat-legend')).toHaveCount(0);
  await expect(page.getByTestId('page-skeleton')).toHaveCount(0);
  await expect(page.locator('.maplibregl-canvas[data-mark="live"]')).toHaveCount(1);
  await expect(page.getByTestId('footprint-map-ready')).toBeVisible();
  await expect.poll(() => state.requests.length).toBe(count + 1);
  expect(state.requests.at(-1)?.search).toBe('?mode=tracks&encoding=delta');
  await expect(page.locator('.record-list summary')).toContainText('全部可显示记录');
  await expect(page.locator('.maplibregl-canvas[data-mark="live"]')).toHaveCount(1);
});
test('overlapping routes expose every hit and keyboard record selection links to existing details', async ({
  page,
}) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints?year=2026');
  await ready(page);
  const canvas = page.locator('.maplibregl-canvas');
  const box = (await canvas.boundingBox())!;
  // This segment midpoint is at the fitted viewport centre for these symmetric test routes.
  await canvas.click({ position: { x: box.width / 2, y: box.height / 2 } });
  await expect(page.getByTestId('route-choices')).toContainText('2');
  await expect(page.getByTestId('route-choices').getByRole('link')).toHaveCount(2);
  await page.getByTestId('route-choices').getByRole('button', { name: '定位路线', exact: true }).first().click();
  await expect(page.getByTestId('route-choices').getByRole('link')).toHaveCount(2);
  await expect(
    page.getByTestId('route-choices').getByRole('button', { name: '定位路线', exact: true }).first(),
  ).toHaveAttribute('aria-pressed', 'true');
  await page.getByText('全部可显示记录', { exact: false }).click();
  await page.getByRole('button', { name: `定位 ${sampleActivity.title}`, exact: true }).focus();
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('route-choices')).toContainText(sampleActivity.title);
  await page.setViewportSize({ width: 1440, height: 1400 });
  await capture(page, 'desktop-tracks');
  for (const width of [320, 390, 768, 1024, 1440]) {
    await page.setViewportSize({ width, height: 1000 });
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    expect(
      await page.getByTestId('footprint-map-ready').evaluate((el) => el.getBoundingClientRect().height),
    ).toBeGreaterThanOrEqual(420);
  }
  await page.setViewportSize({ width: 390, height: 1000 });
  await capture(page, 'mobile-tracks');
  await page.locator('.map-toolbar').evaluate((el) => el.scrollIntoView({ block: 'start' }));
  await page.screenshot({ path: 'test-results/footprints-mobile-tracks-map.png', fullPage: false });
  await page.getByTestId('route-choices').getByRole('link').click();
  await expect(page).toHaveURL(new RegExp(`/activities/${sampleActivity.id}$`));
  await expect(page.getByRole('heading', { name: sampleActivity.title, exact: true, level: 1 })).toBeVisible();
});
test('single line and point render; empty filters, data and tile failures offer distinct retries', async ({ page }) => {
  const state = await fixture(page);
  state.scenario = 'single';
  await loginRunner(page);
  await page.goto('/footprints?year=2026');
  await ready(page);
  await expect(page.getByTestId('footprint-summary')).toContainText('地图显示 1 条');
  await expect(page.getByRole('button', { name: '重试底图' })).toBeVisible();
  await page.getByRole('button', { name: '重试底图' }).click();
  await expect(page.getByRole('button', { name: '重试底图' })).toBeVisible();
  await page.getByRole('button', { name: '回到全部足迹' }).click();
  await ready(page);
  state.scenario = 'point';
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await ready(page);
  state.failures = 1;
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await expect(page.getByRole('alert')).toContainText('足迹暂不可用');
  await expect(page.getByTestId('footprint-map-ready')).toHaveCount(0);
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await ready(page);
  state.scenario = 'empty';
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await expect(page.getByRole('status').filter({ hasText: '还没有可显示的足迹' })).toBeVisible();
  await expect(page.locator('.maplibregl-canvas')).toHaveCount(0);
  await capture(page, 'desktop-empty');
  await page.setViewportSize({ width: 390, height: 844 });
  await capture(page, 'mobile-empty');
  state.expired = true;
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await expect(page).toHaveURL(/admin\?reason=changed/);
});

test('WebGL initialisation failure retries the same data; successful tiles and map controls work', async ({ page }) => {
  await page.addInitScript(() => {
    const original = HTMLCanvasElement.prototype.getContext;
    (window as unknown as { blockFootprintGL: boolean }).blockFootprintGL = true;
    HTMLCanvasElement.prototype.getContext = function (this: HTMLCanvasElement, ...args: Parameters<typeof original>) {
      if ((window as unknown as { blockFootprintGL: boolean }).blockFootprintGL && String(args[0]).includes('webgl'))
        return null;
      return original.apply(this, args);
    } as typeof original;
  });
  await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints?year=2026');
  await expect(page.getByRole('alert')).toContainText('无法初始化地图');
  await page.getByText('全部可显示记录', { exact: false }).click();
  await expect(page.locator('.record-list').getByRole('link')).toHaveCount(2);
  await page.evaluate(() => {
    (window as unknown as { blockFootprintGL: boolean }).blockFootprintGL = false;
  });
  await installBasemaps(page);
  await page.getByRole('button', { name: '重新绘制地图' }).click();
  await ready(page);
  await expect(page.getByRole('status').filter({ hasText: '正在加载底图' })).toHaveCount(0);
  await expect(page.getByRole('button', { name: '重试底图' })).toHaveCount(0);
  await page.getByRole('button', { name: '放大地图', exact: true }).focus();
  await page.keyboard.press('Enter');
  await page.getByRole('button', { name: '缩小地图', exact: true }).click();
  const canvas = page.locator('.maplibregl-canvas');
  await canvas.focus();
  await page.keyboard.press('ArrowRight');
  await page.keyboard.press('+');
  const box = (await canvas.boundingBox())!;
  await page.mouse.move(box.x + box.width / 2, box.y + box.height / 2);
  await page.mouse.down();
  await page.mouse.move(box.x + box.width / 2 + 35, box.y + box.height / 2 + 20, { steps: 5 });
  await page.mouse.up();
  await page.getByRole('button', { name: '回到全部足迹' }).click();
  await ready(page);
});
test('late mode responses cannot replace the current map', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints');
  await ready(page);
  let release!: () => void;
  const held = new Promise<void>((resolve) => {
    release = resolve;
  });
  let entered!: () => void;
  const started = new Promise<void>((resolve) => {
    entered = resolve;
  });
  await page.route('**/api/v1/showcase/footprints/all?mode=heatmap&encoding=delta', async (route) => {
    entered();
    await held;
    try {
      await route.fallback();
    } catch {
      /* superseded by the current mode */
    }
  });
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await started;
  await expect(page.getByRole('status').filter({ hasText: '正在读取个人足迹' })).toBeVisible();
  await page.getByRole('button', { name: '轨迹叠加', exact: true }).click();
  await ready(page);
  release();
  await expect(page.getByTestId('footprint-summary')).toContainText('地图显示 2 条');
  await expect(page.getByTestId('heat-legend')).toHaveCount(0);
});
test('pending polls until ready, then stops; failures and refresh-in-progress remain readable', async ({ page }) => {
  const state = await fixture(page);
  state.status = 'pending';
  await loginRunner(page);
  await page.clock.install();
  await page.goto('/footprints');
  await expect(page.getByRole('status').filter({ hasText: '正在生成全部足迹' })).toBeVisible();
  state.status = 'ready';
  await page.clock.fastForward(5100);
  await ready(page);
  const count = state.requests.length;
  await page.clock.fastForward(15000);
  expect(state.requests).toHaveLength(count);
  state.status = 'failed';
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('足迹生成暂未完成');
  const failedCount = state.requests.length;
  await page.clock.fastForward(15000);
  expect(state.requests).toHaveLength(failedCount);
  state.status = 'ready';
  state.refreshing = true;
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await ready(page);
  await expect(page.getByTestId('footprint-generated')).toContainText('后台更新中');
  state.refreshFailed = true;
  await page.getByRole('button', { name: '重新读取足迹' }).click();
  await ready(page);
  await expect(page.getByTestId('footprint-refresh-failed')).toContainText('上次生成的足迹');
});
test('pending polling stops after leaving the page and expired polling clears private data', async ({ page }) => {
  const state = await fixture(page);
  state.status = 'pending';
  await loginRunner(page);
  await page.clock.install();
  await page.goto('/footprints');
  await expect(page.getByRole('status').filter({ hasText: '正在生成全部足迹' })).toBeVisible();
  await (await settingsLink(page)).click();
  await expect(page).toHaveURL(/\/settings$/);
  const count = state.requests.length;
  await page.clock.fastForward(15000);
  expect(state.requests).toHaveLength(count);
  await page.getByRole('link', { name: '个人足迹', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '正在生成全部足迹' })).toBeVisible();
  state.expired = true;
  await page.clock.fastForward(5100);
  await expect(page).toHaveURL(/admin\?reason=changed/);
  await expect(page.getByTestId('footprint-summary')).toHaveCount(0);
});

test('heat region data is lazy and paginated without changing counts', async ({ page }) => {
  const state = await fixture(page);
  state.heatCells = 201;
  await loginRunner(page);
  await page.goto('/footprints?year=2026&mode=heatmap');
  await ready(page);
  await expect(page.locator('.heat-data tbody tr')).toHaveCount(0);
  await page.getByText('查看热区数据', { exact: false }).click();
  await expect(page.locator('.heat-data tbody tr')).toHaveCount(50);
  await page.getByRole('button', { name: '下一页热区' }).click();
  await expect(page.getByRole('button', { name: '定位热区 51', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '定位热区 51', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '所选网格：2 条不同运动记录' })).toBeVisible();
  await page.getByRole('button', { name: '上一页热区' }).click();
  await expect(page.getByRole('button', { name: '定位热区 1', exact: true })).toBeVisible();
  await page.getByText('查看热区数据', { exact: false }).click();
  await expect(page.locator('.heat-data tbody tr')).toHaveCount(0);
});
test('a live WebGL context loss shows a retry and redraws existing footprints', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.goto('/footprints?year=2026');
  await ready(page);
  const lost = await page.locator('.maplibregl-canvas').evaluate((el) => {
    const gl = (el as HTMLCanvasElement).getContext('webgl2');
    const extension = gl?.getExtension('WEBGL_lose_context');
    extension?.loseContext();
    return !!extension;
  });
  expect(lost).toBe(true);
  await expect(page.getByRole('alert')).toContainText('绘图上下文');
  await page.getByRole('button', { name: '重新绘制地图' }).click();
  await ready(page);
  await expect(page.getByRole('alert')).toHaveCount(0);
});

// Keep the existing shared calendar regressions on the wellbeing report custom range
// now that both personal footprints and /ai no longer mount date range pickers.
async function dateFixture(page: Page) {
  await loginRunner(page);
  const state = { requests: [] as URL[] };
  page.on('request', (request) => {
    if (request.url().includes('/me/wellbeing/report')) state.requests.push(new URL(request.url()));
  });
  await page.goto('/wellbeing?tab=report');
  await expect(page.getByTestId('wellbeing-report-summary')).toBeVisible();
  await page.getByRole('button', { name: '自定义', exact: true }).click();
  await expect(page.getByLabel('开始日期', { exact: true })).toBeVisible();
  await page.getByLabel('开始日期', { exact: true }).fill('2026-10-01');
  await page.getByLabel('结束日期', { exact: true }).fill('2026-10-13');
  return state;
}
test('nested month and year menus stay anchored inside the open calendar', async ({ page }) => {
  await dateFixture(page);
  await page.getByRole('button', { name: '选择开始日期', exact: true }).click();
  const calendar = page.getByRole('dialog', { name: '选择开始日期', exact: true });
  // The popover expands from its trigger (scale/translate). Interact only once it has settled,
  // as the responsive loop below does; on a slower runner a click mid-expansion never opens the menu.
  await expect.poll(() => calendar.evaluate((el) => el.getAnimations().length)).toBe(0);
  for (const [label, name, value] of [
    ['月份', '11月', '10'],
    ['年份', '2025年', '2025'],
  ]) {
    const select = calendar.getByLabel(label, { exact: true });
    await expect(select).toHaveClass(/rn-liquid-select/);
    // The 32px arrow toggle overlays the select's right 36px; with a narrower font (Linux CJK
    // fallback) the select's exact centre sits under it. Click the label area, as the later
    // responsive loop of this test already does.
    await select.click({ position: { x: 12, y: 20 } });
    const menu = page.getByRole('listbox', { name: `${label}选项`, exact: true });
    await expect(menu).toBeVisible();
    await expect(calendar).toBeVisible();
    const anchor = (await select.boundingBox())!,
      box = (await menu.boundingBox())!;
    expect(Math.abs(box.x - anchor.x)).toBeLessThan(100);
    if (label === '年份') {
      await expect.poll(() => menu.evaluate((el) => getComputedStyle(el).opacity)).toBe('1');
      const selectedBox = (await menu.getByRole('option', { selected: true }).boundingBox())!;
      const glassBox = (await menu.locator('.rn-moving-copy').boundingBox())!;
      expect(glassBox.y + glassBox.height).toBeGreaterThan(selectedBox.y + selectedBox.height / 2);
      await page.screenshot({ path: 'test-results/nested-year-menu.png' });
    }
    await menu.getByRole('option', { name, exact: true }).click();
    await expect(select).toHaveValue(value);
    await expect(calendar).toBeVisible();
    await expect(menu).toBeHidden();
  }
  await expect(calendar.locator('.month-announcement')).toHaveText('2025年11月');
  await calendar.getByLabel('月份', { exact: true }).click({ position: { x: 12, y: 20 } });
  await page.keyboard.press('Escape');
  await expect(page.getByRole('listbox', { name: '月份选项' })).toBeHidden();
  await expect(calendar).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(calendar).toBeHidden();
  for (const width of [320, 390, 1440]) {
    await page.setViewportSize({ width, height: 1000 });
    await page.getByRole('button', { name: '选择开始日期', exact: true }).click();
    // The popover expands from its trigger; measure only once the scale transform has settled.
    await expect
      .poll(async () =>
        Math.abs(
          (await calendar.boundingBox())!.width - (await calendar.evaluate((el) => (el as HTMLElement).offsetWidth)),
        ),
      )
      .toBeLessThan(1);
    const monthSelect = calendar.getByLabel('月份', { exact: true });
    const yearSelect = calendar.getByLabel('年份', { exact: true });
    await monthSelect.focus();
    const ring = await monthSelect.evaluate((el) => {
      const s = getComputedStyle(el);
      return Math.max(0, parseFloat(s.outlineWidth) + parseFloat(s.outlineOffset));
    });
    expect((await monthSelect.boundingBox())!.x - ring).toBeGreaterThanOrEqual(
      (await yearSelect.boundingBox())!.x + (await yearSelect.boundingBox())!.width,
    );
    await monthSelect.click({ position: { x: 12, y: 20 } });
    const menu = page.getByRole('listbox', { name: '月份选项' });
    await expect.poll(() => menu.evaluate((el) => getComputedStyle(el).opacity)).toBe('1');
    const box = (await menu.boundingBox())!;
    expect(box.x).toBeGreaterThanOrEqual(0);
    expect(box.x + box.width).toBeLessThanOrEqual(width);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    if (width === 320) await page.screenshot({ path: 'test-results/nested-month-320.png' });
    if (width === 390) {
      await page.emulateMedia({ colorScheme: 'dark' });
      await page.evaluate(async () => {
        await Promise.all(document.getAnimations().map((animation) => animation.finished.catch(() => {})));
      });
      await page.screenshot({ path: 'test-results/nested-month-dark-mobile.png' });
      await page.emulateMedia({ colorScheme: 'light' });
    }
    await page.keyboard.press('Escape');
    await page.keyboard.press('Escape');
    await expect(calendar).toBeHidden();
  }
});
test('themed date picker supports keyboard selection, required inputs and narrow screens', async ({ page }) => {
  const state = await dateFixture(page);
  const start = page.getByRole('button', { name: '选择开始日期', exact: true });
  await start.focus();
  await page.keyboard.press('Enter');
  const calendar = page.getByRole('dialog', { name: '选择开始日期', exact: true });
  const selected = calendar.getByRole('button', { name: '2026年10月1日', exact: true });
  await expect(selected).toBeFocused();
  await expect(selected).toHaveAttribute('aria-pressed', 'true');
  expect(await selected.evaluate((el) => getComputedStyle(el).backgroundColor)).toBe('rgb(23, 116, 92)');
  await calendar.getByRole('button', { name: '下个月', exact: true }).click();
  await page.keyboard.press('Tab');
  await expect(calendar.getByRole('button', { name: '2026年11月1日', exact: true })).toBeFocused();
  await page.keyboard.press('PageUp');
  await expect(selected).toBeFocused();
  await page.keyboard.press('ArrowRight');
  await page.keyboard.press('Enter');
  await expect(page.getByLabel('开始日期', { exact: true })).toHaveValue('2026-10-02');
  await expect(start).toBeFocused();
  await page.getByRole('button', { name: '选择结束日期', exact: true }).click();
  const endCalendar = page.getByRole('dialog', { name: '选择结束日期', exact: true });
  await endCalendar.getByLabel('月份', { exact: true }).selectOption('9');
  await endCalendar.getByRole('button', { name: '2026年10月13日', exact: true }).click();
  await page.getByLabel('开始日期', { exact: true }).fill('2026-09-07');
  await page.getByLabel('结束日期', { exact: true }).fill('2026-10-05');
  await page.getByRole('button', { name: '查看', exact: true }).click();
  await expect.poll(() => state.requests.some((u) => u.searchParams.get('to') === '2026-10-05')).toBe(true);
  for (const width of [1440, 390, 320]) {
    await page.setViewportSize({ width, height: 844 });
    await start.click();
    await expect(calendar).toBeVisible();
    const box = (await calendar.boundingBox())!;
    expect(box.x).toBeGreaterThanOrEqual(0);
    expect(box.x + box.width).toBeLessThanOrEqual(width);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
    await page.screenshot({ path: `test-results/date-picker-${width}.png` });
    await page.keyboard.press('Escape');
    await expect(calendar).toBeHidden();
    await expect(start).toBeFocused();
  }
  await start.click();
  await calendar.getByRole('button', { name: '清除', exact: true }).click();
  await expect(page.getByLabel('开始日期', { exact: true })).toHaveValue('');
  const requestCount = state.requests.length;
  await expect(page.getByRole('button', { name: '查看', exact: true })).toBeDisabled();
  expect(state.requests).toHaveLength(requestCount);
  await start.click();
  await calendar.getByRole('button', { name: '今天', exact: true }).click();
  await expect(page.getByLabel('开始日期', { exact: true })).not.toHaveValue('');
});

test('generation taking more than five minutes still completes automatically', async ({ page }) => {
  const state = await fixture(page);
  state.status = 'pending';
  await loginRunner(page);
  await page.clock.install();
  await page.goto('/footprints');
  const pending = page.getByRole('status').filter({ hasText: '正在生成全部足迹' });
  await expect(pending).toBeVisible();
  for (let count = 2; count <= 61; count++) {
    await page.clock.fastForward(5000);
    await expect.poll(() => state.requests.length).toBe(count);
    await expect(pending).toBeVisible();
  }
  state.status = 'ready';
  await page.clock.fastForward(5000);
  await ready(page);
  expect(state.requests).toHaveLength(62);
  expect(state.requests.at(-1)?.search).toBe('?mode=tracks&encoding=delta');
});
test('route-less manual records remain counted in the all-record summary', async ({ page }) => {
  await fixture(page);
  await loginRunner(page);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) =>
    route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          result: {
            scope: 'all',
            type: 'FeatureCollection',
            features: [],
            mode: 'tracks',
            activity_count: 3,
            visible_activity_count: 0,
            unsupported_segment_count: 0,
            grid_size_m: 100,
            grid_crs: 'EPSG:3857',
            count_basis: 'distinct_activity_per_cell',
            max_count: 0,
          },
        },
        error: null,
      },
    }),
  );
  await page.goto('/footprints');
  await expect(page.getByTestId('footprint-summary')).toContainText('全部 3 条运动记录，地图显示 0 条');
  await expect(page.getByRole('status').filter({ hasText: '还没有可显示的足迹' })).toContainText('带路线的运动记录');
});
for (const scheme of ['light', 'dark'] as const) {
  test(`the mode switch uses Editorial Receipt underline tabs with 4px map sheet and glass overlay boundary (${scheme})`, async ({
    page,
  }) => {
    await page.addInitScript((theme) => localStorage.setItem('runnote-theme', theme), scheme);
    await page.emulateMedia({ colorScheme: scheme });
    await fixture(page);
    await loginRunner(page);
    await page.goto('/footprints');
    await ready(page);
    await expect(page.locator('html')).toHaveAttribute('data-theme', scheme);
    await expect(page.locator('.editorial-page.footprints-page')).toBeVisible();
    const group = page.locator('.footprints-tabs-bar').getByRole('group', { name: '地图模式', exact: true });
    await expect(group).toHaveClass(/underline-tabs/);
    await expect(group).not.toHaveClass(/settings-tabs/);
    await expect(group).not.toHaveClass(/compact-switch/);
    await expect(group).not.toHaveClass(/rn-liquid-navigation/);
    await expect(group.locator('.rn-moving-copy')).toHaveCount(0);
    const tracks = group.getByRole('button', { name: '轨迹叠加', exact: true }),
      heat = group.getByRole('button', { name: '运动热力图', exact: true });
    await expect(tracks).toHaveAttribute('aria-pressed', 'true');
    await expect(heat).toHaveAttribute('aria-pressed', 'false');
    // Active tab carries the 2px ink underline and >=44px hit height without a glass pill.
    const tabMetrics = await tracks.evaluate((el) => {
      const style = getComputedStyle(el);
      return {
        borderBottomWidth: style.borderBottomWidth,
        borderBottomColor: style.borderBottomColor,
        fontWeight: style.fontWeight,
        height: el.getBoundingClientRect().height,
        hasGlass: el.classList.contains('rn-glass-control'),
      };
    });
    expect(tabMetrics.borderBottomWidth).toBe('2px');
    expect(tabMetrics.borderBottomColor).not.toBe('rgba(0, 0, 0, 0)');
    expect(Number(tabMetrics.fontWeight)).toBeGreaterThanOrEqual(600);
    expect(tabMetrics.height).toBeGreaterThanOrEqual(44);
    expect(tabMetrics.hasGlass).toBe(false);
    // Editorial Receipt sheet boundary: 4px map frame, flat 10px content buttons, Liquid Glass kept on map overlays.
    expect(await page.locator('.map-frame').evaluate((el) => getComputedStyle(el).borderTopLeftRadius)).toBe('4px');
    expect(
      await page
        .getByRole('button', { name: '重新读取足迹', exact: true })
        .evaluate((el) => ({ radius: getComputedStyle(el).borderTopLeftRadius, glass: el.classList.contains('rn-glass-control') })),
    ).toEqual({ radius: '10px', glass: false });
    await expect(page.locator('.map-frame')).toHaveAttribute('data-glass-overlay', '');
    await heat.click();
    await ready(page);
    await expect(heat).toHaveAttribute('aria-pressed', 'true');
    await expect(tracks).toHaveAttribute('aria-pressed', 'false');
    expect(await heat.evaluate((el) => getComputedStyle(el).borderBottomWidth)).toBe('2px');
    expect(await tracks.evaluate((el) => getComputedStyle(el).borderBottomColor)).toBe('rgba(0, 0, 0, 0)');
    await expect(page.getByTestId('footprint-mode-hint')).toContainText('经过的区域');
  });
}
for (const scheme of ['light', 'dark'] as const) {
  const find = (page: Page) => page.locator('.footprints-tabs-bar').getByRole('group', { name: '地图模式', exact: true });
  test(`footprints: underline mode switch keeps plain flat buttons without glass lens (${scheme})`, async ({ page }) => {
    await page.addInitScript((theme) => localStorage.setItem('runnote-theme', theme), scheme);
    await page.emulateMedia({ colorScheme: scheme });
    await fixture(page);
    await loginRunner(page);
    await page.goto('/footprints');
    await ready(page);
    const group = find(page);
    await expect(group).toHaveClass(/underline-tabs/);
    await expect(group).not.toHaveClass(/rn-liquid-navigation/);
    await expect(group.locator('.rn-glass-layer')).toHaveCount(0);
    await expect(group.getByRole('button', { name: '轨迹叠加', exact: true })).toHaveAttribute('aria-pressed', 'true');
  });
  test(`footprints: reduced transparency preserves the selected underline tab (${scheme})`, async ({ page }) => {
    await page.addInitScript((theme) => localStorage.setItem('runnote-theme', theme), scheme);
    await page.emulateMedia({ colorScheme: scheme });
    await fixture(page);
    await loginRunner(page);
    await page.goto('/footprints');
    await ready(page);
    await reduceTransparency(page);
    const active = find(page).getByRole('button', { name: '轨迹叠加', exact: true });
    await expect(active).toHaveAttribute('aria-pressed', 'true');
    expect(await active.evaluate((el) => getComputedStyle(el).borderBottomColor)).not.toBe('rgba(0, 0, 0, 0)');
  });
  test(`footprints: without the glass modules the underline mode switch stays usable (${scheme})`, async ({ page }) => {
    await page.addInitScript((theme) => localStorage.setItem('runnote-theme', theme), scheme);
    await page.emulateMedia({ colorScheme: scheme });
    await blockGlassModules(page);
    await fixture(page);
    await loginRunner(page);
    await page.goto('/footprints');
    const group = find(page);
    await expect(group).toBeVisible();
    const active = group.getByRole('button', { name: '轨迹叠加', exact: true });
    await expect(active).toHaveAttribute('aria-pressed', 'true');
    expect(await active.evaluate((el) => getComputedStyle(el).borderBottomWidth)).toBe('2px');
  });
}

const multiCitySeed = [
  { name: '北京', lon: 116.397, lat: 39.908, runs: 8 },
  { name: '上海', lon: 121.485, lat: 31.235, runs: 18 },
  { name: '苏州', lon: 120.619, lat: 31.3, runs: 6 },
  { name: '杭州', lon: 120.155, lat: 30.274, runs: 12 },
  { name: '南京', lon: 118.797, lat: 32.06, runs: 4 },
  { name: '广州', lon: 113.264, lat: 23.129, runs: 9 },
  { name: '深圳', lon: 114.058, lat: 22.543, runs: 14 },
  { name: '成都', lon: 104.066, lat: 30.572, runs: 5 },
];

async function installMultiCityFootprints(page: Page) {
  await installActivities(page);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) => {
    const url = new URL(route.request().url());
    const mode = url.searchParams.get('mode') === 'heatmap' ? 'heatmap' : 'tracks';
    const features =
      mode === 'heatmap'
        ? multiCitySeed.flatMap((c, idx) =>
            Array.from({ length: Math.min(c.runs, 6) }, (_, k) => {
              const dx = (k % 3) * 0.0012;
              const dy = Math.floor(k / 3) * 0.0012;
              return {
                type: 'Feature' as const,
                geometry: {
                  type: 'Polygon' as const,
                  coordinates: [
                    [
                      [c.lon + dx, c.lat + dy],
                      [c.lon + dx + 0.001, c.lat + dy],
                      [c.lon + dx + 0.001, c.lat + dy + 0.001],
                      [c.lon + dx, c.lat + dy + 0.001],
                      [c.lon + dx, c.lat + dy],
                    ],
                  ],
                },
                properties: { i: 120000 + idx * 100 + k, j: 36000 + idx * 100 + k, count: Math.min(c.runs, 16) },
              };
            }),
          )
        : multiCitySeed.flatMap((c, idx) =>
            Array.from({ length: c.runs }, (_, k) => ({
              type: 'Feature' as const,
              geometry: {
                type: 'LineString' as const,
                coordinates: [
                  [c.lon + k * 0.0005, c.lat],
                  [c.lon + k * 0.0005 + 0.008, c.lat + 0.006],
                ],
              },
              properties: {
                activity_id: `00000000-0000-4000-8000-${String(idx * 100 + k + 1).padStart(12, '0')}`,
                title: `合成路线·${c.name} #${k + 1}`,
                activity_date: `2026-0${1 + (k % 9)}-${String(10 + (k % 15)).padStart(2, '0')}`,
                segment_index: 0,
              },
            })),
          );
    const totalRuns = multiCitySeed.reduce((sum, c) => sum + c.runs, 0);
    const result = {
      scope: 'all' as const,
      type: 'FeatureCollection' as const,
      features,
      mode,
      activity_count: totalRuns,
      visible_activity_count: totalRuns,
      unsupported_segment_count: 0,
      grid_size_m: 100,
      grid_crs: 'EPSG:3857',
      count_basis: 'distinct_activity_per_cell',
      max_count: mode === 'heatmap' ? 16 : 0,
    };
    return route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          refresh_failed: false,
          result: url.searchParams.get('encoding') === 'delta' ? encodeFootprints(result) : result,
        },
        error: null,
      },
    });
  });
}

test('low-zoom city clusters and labels stay consistent across tracks and heatmap, and preserve city detail', async ({
  page,
}) => {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error' && !msg.text().includes('tiles.openfreemap.org') && !msg.text().includes('ERR_FAILED'))
      errors.push(msg.text());
  });
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());
  await installMultiCityFootprints(page);
  await loginRunner(page);
  await page.emulateMedia({ reducedMotion: 'reduce' });

  await page.goto('/footprints?mode=tracks');
  await ready(page);
  const mapEl = page.getByTestId('footprint-map-ready');
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  await expect(page.locator('.map-label.cluster-label').first()).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '北京' })).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '成都' })).toBeVisible();

  // Switch to heatmap: same low-zoom city aggregation & labels appear.
  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await ready(page);
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  await expect(page.locator('.map-label.cluster-label').first()).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '北京' })).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '成都' })).toBeVisible();

  // Switching back and forth between loaded modes updates layers in place without rebuilding the Map instance.
  await page.locator('.maplibregl-canvas').evaluate((el) => {
    (el as HTMLElement).dataset.mark = 'live-lowzoom';
  });
  await page.getByRole('button', { name: '轨迹叠加', exact: true }).click();
  await ready(page);
  await expect(page.locator('.maplibregl-canvas[data-mark="live-lowzoom"]')).toHaveCount(1);
  await expect(page.locator('.map-label.cluster-label').first()).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '北京' })).toBeVisible();

  await page.getByRole('button', { name: '运动热力图', exact: true }).click();
  await ready(page);
  await expect(page.locator('.maplibregl-canvas[data-mark="live-lowzoom"]')).toHaveCount(1);
  await expect(page.locator('.map-label.cluster-label').first()).toBeVisible();
  await expect(page.locator('.map-label').filter({ hasText: '北京' })).toBeVisible();

  // Clicking a dense cluster expands toward regional unclustered cities + labels (6.5 <= z < 10.5).
  await mapEl.scrollIntoViewIfNeeded();
  const clusterBadge = page.locator('.map-label.cluster-label').first();
  const clusterBox = (await clusterBadge.boundingBox())!;
  await page.mouse.click(clusterBox.x + clusterBox.width / 2, clusterBox.y + clusterBox.height / 2);
  await expect.poll(async () => mapEl.getAttribute('data-zoom-tier')).toBe('region');
  await expect(page.locator('.map-label').first()).toBeVisible();

  // Locating a city drills down to city detail (z >= 10.5): low-zoom labels clear and heatmap detail stays interactive.
  await page.getByRole('group', { name: '有记录的城市', exact: true }).getByRole('button', { name: '北京市' }).click();
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'city');
  await expect(page.locator('.map-label')).toHaveCount(0);
  await page.getByText('查看热区数据', { exact: false }).click();
  await page.getByRole('button', { name: '定位热区 1', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '所选网格：8 条不同运动记录' })).toBeVisible();

  // Resetting to overview restores country-tier city aggregation.
  await page.getByRole('button', { name: '回到全部足迹', exact: true }).click();
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  await expect(page.locator('.map-label.cluster-label').first()).toBeVisible();

  // Responsive and light/dark checks with zero horizontal overflow.
  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
  ]) {
    await page.setViewportSize(viewport);
    for (const colorScheme of ['light', 'dark'] as const) {
      await page.emulateMedia({ colorScheme, reducedMotion: 'reduce' });
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    }
  }
  expect(errors).toEqual([]);
});

test('mobile touch tap on low-zoom city marker opens confirmation bar before zooming', async ({ browser }) => {
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
    hasTouch: true,
    isMobile: true,
  });
  const page = await context.newPage();
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());
  await installMultiCityFootprints(page);
  await loginRunner(page);
  await page.emulateMedia({ reducedMotion: 'reduce' });

  await page.goto('/footprints?mode=heatmap');
  await ready(page);
  const mapEl = page.getByTestId('footprint-map-ready');
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  const beijingLabel = page.locator('.map-label').filter({ hasText: '北京' });
  await expect(beijingLabel).toBeVisible();
  // The bottom tab bar covers the lowest strip of a phone screen: bring the marker up to where a thumb would tap it.
  await beijingLabel.evaluate((el) => el.scrollIntoView({ block: 'center' }));
  const labelBox = (await beijingLabel.boundingBox())!;
  const tabBar = (await page.getByTestId('mobile-tabbar').boundingBox())!;
  expect(labelBox.y + labelBox.height / 2 + 18, 'the bubble is above the tab bar').toBeLessThan(tabBar.y);
  // Label is placed 18px above the city bubble center; tap the bubble underneath.
  await page.touchscreen.tap(labelBox.x + labelBox.width / 2, labelBox.y + labelBox.height / 2 + 18);
  const tapBar = page.getByTestId('footprint-city-tap-bar');
  await expect(tapBar).toBeVisible();
  await expect(tapBar).toContainText('北京市');
  const goBtn = tapBar.getByRole('button', { name: '定位该城', exact: true });
  const btnBox = (await goBtn.boundingBox())!;
  expect(btnBox.height).toBeGreaterThanOrEqual(44);
  await goBtn.click();
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'city');
  await expect(tapBar).toHaveCount(0);
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  expect(errors).toEqual([]);
  await context.close();
});

test('overseas heatmap cells and failed city atlas lookup retain low-zoom fallback markers', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());
  await installActivities(page);
  await page.route('**/api/v1/showcase/footprints/all?**', (route) => {
    const url = new URL(route.request().url());
    const result = {
      scope: 'all' as const,
      type: 'FeatureCollection' as const,
      features: [
        {
          type: 'Feature' as const,
          geometry: {
            type: 'Polygon' as const,
            coordinates: [[[-74.0, 40.7], [-73.999, 40.7], [-73.999, 40.701], [-74.0, 40.701], [-74.0, 40.7]]],
          },
          properties: { i: 1, j: 1, count: 6 },
        },
        {
          type: 'Feature' as const,
          geometry: {
            type: 'Polygon' as const,
            coordinates: [[[-118.25, 34.05], [-118.249, 34.05], [-118.249, 34.051], [-118.25, 34.051], [-118.25, 34.05]]],
          },
          properties: { i: 2, j: 2, count: 4 },
        },
      ],
      mode: 'heatmap' as const,
      activity_count: 10,
      visible_activity_count: 10,
      unsupported_segment_count: 0,
      grid_size_m: 100,
      grid_crs: 'EPSG:3857',
      count_basis: 'distinct_activity_per_cell',
      max_count: 6,
    };
    return route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          refresh_failed: false,
          result: url.searchParams.get('encoding') === 'delta' ? encodeFootprints(result) : result,
        },
        error: null,
      },
    });
  });
  await loginRunner(page);
  await page.emulateMedia({ reducedMotion: 'reduce' });

  // 1) Overseas heatmap outside China atlas still populates 2 low-zoom fallback markers (NY + LA).
  await page.goto('/footprints?mode=heatmap');
  await ready(page);
  const mapEl = page.getByTestId('footprint-map-ready');
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  await expect(mapEl).toHaveAttribute('data-lowzoom-markers', '2');
  const unlocatedBtn = page.getByRole('group', { name: '有记录的城市', exact: true }).getByRole('button', { name: '未识别区域', exact: true });
  await expect(unlocatedBtn).toBeVisible();
  await unlocatedBtn.click();
  await expect(mapEl).toHaveAttribute('data-lowzoom-markers', '2');

  // 2) Failed city atlas download (503) also retains coarse low-zoom fallback markers for heatmap.
  await page.route('**/china-cities*.json*', (route) => route.fulfill({ status: 503, body: '' }));
  await page.goto('/footprints?mode=heatmap');
  await ready(page);
  await expect(page.getByText('城市识别暂不可用，全部足迹仍可查看。')).toBeVisible();
  await expect(mapEl).toHaveAttribute('data-lowzoom-markers', '2');
  expect(errors).toEqual([]);
});

test('Receipt-first 结构、非玻璃控件隔离、错误态收尾与强制高对比度适配', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));

  const state = await fixture(page);
  for (const theme of ['light', 'dark'] as const) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.emulateMedia({ colorScheme: theme, forcedColors: 'none' });
    await page.goto('/footprints');
    await ready(page);

    const receipt = page.getByTestId('footprints-receipt');
    await expect(receipt).toBeVisible();
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(page.getByTestId('footprints-colophon')).toContainText('个人足迹档案');

    const trackEyebrows = await page.locator('.receipt-footprints .section-eyebrow').allTextContents();
    expect(trackEyebrows.length).toBeGreaterThanOrEqual(1);
    for (const label of trackEyebrows) {
      expect(label.trim()).not.toMatch(/^\d{2}\s*·/);
    }

    const trackSummary = page.locator('details.record-list > summary');
    const trackMetrics = await trackSummary.evaluate((el) => ({
      display: getComputedStyle(el).display,
      height: el.getBoundingClientRect().height,
    }));
    expect(trackMetrics.display).toBe('list-item');
    expect(trackMetrics.height).toBeGreaterThanOrEqual(44);

    await page.getByRole('button', { name: '运动热力图', exact: true }).click();
    await expect(page.getByText('HEATMAP GRID · 热力网格')).toBeVisible();
    await expect(page.getByText('HEATMAP SCALE · 色阶说明')).toBeVisible();
    const heatEyebrows = await page.locator('.receipt-footprints .section-eyebrow').allTextContents();
    expect(heatEyebrows.length).toBeGreaterThanOrEqual(2);
    for (const label of heatEyebrows) {
      expect(label.trim()).not.toMatch(/^\d{2}\s*·/);
    }

    const surfaces = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell, .public-shell');
      const paper = document.querySelector('[data-testid="footprints-receipt"]');
      const header = document.querySelector('.page-header');
      const tabs = document.querySelector('.footprints-tabs-bar');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        tabsBlur: tabs ? getComputedStyle(tabs).backdropFilter : '',
        nonMapGlassCount: document.querySelectorAll(
          '.receipt-footprints :is(.page-header, .footprints-tabs-bar, .city-buttons, .record-list) :is(.rn-glass-control, .liquid-glass)',
        ).length,
      };
    });
    expect(surfaces.deskBg).not.toBe(surfaces.paperBg);
    expect(surfaces.headerBlur).toBe('none');
    expect(surfaces.tabsBlur).toBe('none');
    expect(surfaces.nonMapGlassCount).toBe(0);
    await expect(page.locator('.map-frame[data-glass-overlay] .basemap-picker > button')).toHaveClass(
      /rn-glass-control/,
    );

    // Summary disclosures preserve list-item native arrow, >= 44px hit height, and keyboard toggling.
    for (const sel of ['details.heat-data', 'details.map-notes']) {
      const details = page.locator(sel).first();
      const summary = details.locator('> summary');
      const metrics = await summary.evaluate((el) => ({
        display: getComputedStyle(el).display,
        height: el.getBoundingClientRect().height,
      }));
      expect(metrics.display).toBe('list-item');
      expect(metrics.height).toBeGreaterThanOrEqual(44);
      await expect(details).not.toHaveAttribute('open', '');
      await summary.focus();
      await page.keyboard.press('Enter');
      await expect(details).toHaveAttribute('open', '');
      await page.keyboard.press('Space');
      await expect(details).not.toHaveAttribute('open', '');
    }
  }

  // Ready-empty (0 activities) renders empty feedback without colophon footer.
  state.scenario = 'empty';
  await page.goto('/footprints');
  await expect(page.getByText('还没有可显示的足迹')).toBeVisible();
  await expect(page.getByTestId('footprints-colophon')).toHaveCount(0);

  // Ready no-track snapshot (activity_count > 0 but features empty) also hides colophon footer.
  await page.route('**/api/v1/showcase/footprints/all?**', (route) =>
    route.fulfill({
      json: {
        data: {
          status: 'ready',
          generated_at: '2026-10-15T00:00:00Z',
          refreshing: false,
          refresh_failed: false,
          result: {
            scope: 'all',
            type: 'FeatureCollection',
            features: [],
            mode: 'tracks',
            activity_count: 1,
            visible_activity_count: 0,
            unsupported_segment_count: 0,
            grid_size_m: 100,
            grid_crs: 'EPSG:3857',
            count_basis: 'distinct_activity_per_cell',
            max_count: 0,
          },
        },
        error: null,
      },
    }),
  );
  await page.goto('/footprints');
  await expect(page.getByText('还没有可显示的足迹')).toBeVisible();
  await expect(page.getByTestId('footprints-colophon')).toHaveCount(0);
  await page.unroute('**/api/v1/showcase/footprints/all?**');

  // Error state renders inside the receipt sheet without the colophon footer.
  const resetState = await fixture(page);
  resetState.failures = 1;
  await page.goto('/footprints');
  await expect(page.getByRole('button', { name: '重新读取足迹' })).toBeVisible();
  await expect(page.getByTestId('footprints-receipt')).toBeVisible();
  await expect(page.getByTestId('footprints-colophon')).toHaveCount(0);

  // Forced colors keeps receipt navigation/tabs legible without horizontal overflow.
  resetState.failures = 0;
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'active' });
  await page.goto('/footprints');
  await ready(page);
  await expect(page.getByRole('button', { name: '轨迹叠加', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: '运动热力图', exact: true })).toBeVisible();
  const noOverflow = await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
  expect(noOverflow).toBe(true);
  expect(errors).toEqual([]);
});
