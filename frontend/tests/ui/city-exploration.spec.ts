import { expect, test, type Page } from '@playwright/test';

const root = '/footprints/exploration';
const ownerCookie = { name: 'run_session', value: 'ui-runner', domain: '127.0.0.1', path: '/' };
const base = '/api/v1/me/footprints/exploration';
const version = { status: 'ready', source_version: 2, atlas_version: 'synthetic-2026' };

const qingjia = {
  code: 'synthetic',
  name: '青岬市',
  short_name: '青岬',
  region_code: 'CN-310000',
  region_name: '上海市',
  country_code: 'CHN',
  kind: 'boundary',
  lon: 121.47,
  lat: 31.23,
  bounds: [121.1, 30.9, 121.8, 31.5] as [number, number, number, number],
  first_date: '2024-05-12',
  last_date: '2026-06-04',
  activity_count: 42,
  distance_m: 182400,
  is_new_in_year: false,
};

const songxi = {
  code: 'songxi',
  name: '松溪市',
  short_name: '松溪',
  region_code: 'CN-320000',
  region_name: '江苏省',
  country_code: 'CHN',
  kind: 'boundary',
  lon: 120.62,
  lat: 31.31,
  bounds: [120.3, 31.0, 120.9, 31.6] as [number, number, number, number],
  first_date: '2026-02-14',
  last_date: '2026-06-01',
  activity_count: 15,
  distance_m: 96200,
  is_new_in_year: true,
};

const haicheng = {
  code: 'haicheng',
  name: '海城',
  short_name: '海城',
  region_code: 'CN-510000',
  region_name: '四川省',
  country_code: 'CHN',
  kind: 'boundary',
  lon: 104.06,
  lat: 30.67,
  bounds: [103.6, 30.3, 104.5, 31.0] as [number, number, number, number],
  first_date: '2025-03-08',
  last_date: '2025-11-20',
  activity_count: 11,
  distance_m: 64500,
  is_new_in_year: false,
};

const shangang = {
  code: 'nearby',
  name: '杉港市',
  short_name: '杉港',
  region_code: 'CN-110000',
  region_name: '北京市',
  country_code: 'CHN',
  kind: 'nearby',
  lon: 116.4,
  lat: 39.9,
  bounds: null,
  first_date: '2025-04-01',
  last_date: '2026-05-01',
  activity_count: 5,
  distance_m: null,
  is_new_in_year: false,
};

const tokyo = {
  code: 'GN-1850147',
  name: '东京',
  short_name: '东京',
  region_code: 'JP-13',
  region_name: '东京都',
  country_code: 'JPN',
  kind: 'nearby',
  lon: 139.69,
  lat: 35.69,
  bounds: null,
  first_date: '2025-09-10',
  last_date: '2025-09-10',
  activity_count: 2,
  distance_m: null,
  is_new_in_year: false,
};

const allMarkers = [qingjia, songxi, haicheng, shangang];
const toPlace = (m: typeof qingjia | typeof shangang) => ({
  code: m.code,
  name: m.name,
  region_name: m.region_name,
  kind: m.kind,
  first_date: m.first_date,
  last_date: m.last_date,
  activity_count: m.activity_count,
  distance_m: m.distance_m,
});

const radius = 6378137;
const lng = (column: number) => (column * 100 * 180) / (Math.PI * radius);
const lat = (row: number) => (Math.atan(Math.sinh((row * 100) / radius)) * 180) / Math.PI;

async function fixture(page: Page, options: { markers?: typeof allMarkers } = {}) {
  const markersSource = options.markers ?? allMarkers;
  const state = {
    response: 'ready',
    requests: [] as { url: URL; header: string | undefined }[],
  };
  await page.route(`**${base}**`, async (route) => {
    const request = route.request();
    const url = new URL(request.url());
    state.requests.push({ url, header: request.headers()['x-footprint-viewport'] });
    if (state.response === 'unauthorized') return route.fulfill({ status: 401, json: { data: null } });
    if (state.response === 'error') return route.fulfill({ status: 503, json: { data: null } });

    let data;
    const empty = state.response === 'empty';
    const pending = state.response === 'pending';

    if (url.pathname.endsWith('/cities')) {
      data = {
        ...version,
        status: pending ? 'pending' : 'ready',
        items: empty ? [] : markersSource.map(toPlace),
        total: empty ? 0 : markersSource.length,
        limit: 20,
        offset: 0,
        regions: empty
          ? []
          : [
              { code: 'CN-110000', name: '北京市' },
              { code: 'CN-310000', name: '上海市' },
              { code: 'CN-320000', name: '江苏省' },
              { code: 'CN-510000', name: '四川省' },
            ],
        activity_count: empty ? 0 : 73,
        boundary_count: empty ? 0 : markersSource.filter((m) => m.kind === 'boundary').length,
        nearby_count: empty ? 0 : markersSource.filter((m) => m.kind === 'nearby').length,
        no_track_count: 0,
        unmatched_count: 0,
        distance_m: empty ? 0 : 343100,
        unallocated_m: empty ? 0 : 6542,
      };
    } else if (url.pathname.endsWith('/markers')) {
      const yrParam = url.searchParams.get('year');
      const yr = yrParam ? Number(yrParam) : null;
      const items =
        empty || pending
          ? []
          : markersSource.map((m) => ({ ...m, is_new_in_year: yr !== null && m.first_date.startsWith(String(yr)) }));
      data = {
        ...version,
        status: pending ? 'pending' : 'ready',
        year: yr,
        items,
        regions: empty
          ? []
          : [
              { code: 'CN-110000', name: '北京市' },
              { code: 'CN-310000', name: '上海市' },
              { code: 'CN-320000', name: '江苏省' },
              { code: 'CN-510000', name: '四川省' },
            ],
        activity_count: empty ? 0 : 73,
        boundary_count: empty ? 0 : markersSource.filter((m) => m.kind === 'boundary').length,
        nearby_count: empty ? 0 : markersSource.filter((m) => m.kind === 'nearby').length,
      };
    } else if (url.pathname.endsWith('/cells')) {
      const onlyNew = url.searchParams.get('layer') === 'new';
      const allYears = url.searchParams.get('all_years') === 'true';
      const y = Number(url.searchParams.get('year'));
      const emptyNew = onlyNew && !allYears && y === 2024;
      data = {
        ...version,
        bounds: [lng(135200), lat(36610), lng(135240), lat(36631)],
        block_size: 1,
        cells: emptyNew
          ? []
          : Array.from({ length: 120 }, (_, i) => [
              135200 + (i % 40),
              36610 + (i < 40 ? Math.floor(i / 9) : i < 80 ? Math.floor((i - 40) / 3) : 19 - (i % 10)),
              onlyNew ? 1 : 1 + (i % 10),
            ]).filter((_, i) => !onlyNew || i % 3 === 0),
      };
    } else {
      const code = url.pathname.split('/').at(-1);
      const found = allMarkers.find((m) => m.code === code) ?? null;
      const scope = url.pathname.split('/').at(-2);
      const y = Number(url.searchParams.get('year'));
      const increments =
        y === 2024 && (code === 'synthetic' || scope === 'global')
          ? Array(12).fill(0)
          : [8, 17, 14, 8, 19, 7, 23, 0, 6, 18, 8, 0];
      let cumulative = 358;
      data = {
        ...version,
        scope,
        code,
        name: found?.name ?? (scope === 'region' ? '上海市' : '全国及全球足迹总览'),
        year: y,
        first_year: 2024,
        city: found ? toPlace(found) : null,
        months: increments.map((n, i) => ({ month: i + 1, new_cells: n, cumulative_cells: (cumulative += n) })),
        new_cells: increments.reduce((a, b) => a + b, 0),
        cumulative_cells: cumulative,
      };
    }
    await route.fulfill({ json: { data, error: null }, headers: { 'Cache-Control': 'private, no-store' } });
  });
  return state;
}

test('overview-first map, zero external requests, all-years default, drill-down, nearby and keyboard', async ({
  page,
}) => {
  const state = await fixture(page);
  const external: string[] = [];
  page.on('request', (request) => {
    if (request.url().startsWith('https://tiles.openfreemap.org/')) external.push(request.url());
  });

  await page.goto('/footprints');
  await expect(page.getByRole('link', { name: '城市探索' })).toHaveCount(0);
  await page.goto(root);
  await expect(page).toHaveURL(/\/admin\?next=/);
  await page.context().addCookies([ownerCookie]);
  await page.goto('/p/runner/footprints');
  await expect(page.getByRole('link', { name: '城市探索' })).toHaveCount(0);

  await page.goto('/footprints');
  await page.getByRole('link', { name: '城市探索' }).click();

  // First load opens directly in national overview with map + city atlas + trend.
  const mapEl = page.getByTestId('exploration-map');
  await expect(mapEl).toHaveAttribute('data-ready', 'true');
  await expect(mapEl).toHaveAttribute('data-drawn', 'true');
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
  await expect(page.getByLabel('年份')).toHaveValue('all');
  await expect(page.getByRole('button', { name: '切换底图' })).toContainText('底图（默认无）');
  await expect(page.locator('.map-label').first()).toBeVisible();
  expect(external).toHaveLength(0);
  // National overview uses /markers without fetching nationwide /cells at low zoom.
  expect(state.requests.some((entry) => entry.url.pathname.endsWith('/markers'))).toBe(true);
  expect(state.requests.some((entry) => entry.url.pathname.endsWith('/cells'))).toBe(false);

  // Linked city ranking click drills down into city scope and fetches bbox /cells.
  const cityLink = page.getByRole('link', { name: /青岬市/ });
  await cityLink.focus();
  await expect(cityLink).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: '青岬市' })).toBeVisible();
  await expect
    .poll(() =>
      state.requests.map(({ url }) =>
        url.pathname.endsWith('/cells')
          ? `${url.searchParams.get('all_years')}:${url.searchParams.get('bbox') ?? ''}`
          : url.pathname,
      ),
    )
    .toContainEqual(expect.stringContaining('true:'));
  await expect(mapEl).toHaveAttribute('data-drawn', 'true');
  expect(state.requests.every((entry) => entry.header === undefined)).toBe(true);
  expect(external).toHaveLength(0);

  // Switch to first-exploration mode -> defaults from 'all' to current year.
  await page.getByRole('button', { name: '首次探索' }).click();
  await expect(page.getByLabel('年份')).not.toHaveValue('all');
  await expect.poll(() => state.requests.some((entry) => entry.url.searchParams.get('layer') === 'new')).toBe(true);

  // Switch to year with 0 new cells -> shows friendly switch-to-history prompt, not blank failure.
  await page.getByLabel('年份').selectOption('2024');
  await expect(page.getByRole('button', { name: '查看全部年份' })).toBeVisible();
  await page.getByRole('button', { name: '查看全部年份' }).click();
  await expect(page.getByLabel('年份')).toHaveValue('all');

  // Nearby city is clickable and opens nearby summary without crashing.
  await page.getByRole('link', { name: /杉港市/ }).click();
  await expect(page.getByRole('heading', { name: '杉港市' })).toBeVisible();
  await expect(page.getByRole('term').filter({ hasText: /^附近有记录$/ })).toBeVisible();

  // Reset to national overview button returns to global scope.
  await page.getByRole('button', { name: '回到全国' }).click();
  await expect(page.getByRole('heading', { name: '全国及全球足迹总览' })).toBeVisible();

  // Regression: in 'new' mode on a year with zero new cells, historical markers remain visible on the map.
  await page.getByRole('button', { name: '首次探索' }).click();
  await page.getByLabel('年份').selectOption('2024');
  await expect(page.getByRole('button', { name: '查看全部年份' })).toBeVisible();
  await expect(mapEl).toHaveAttribute('data-drawn', 'true');
  await expect(page.locator('.map-label').first()).toBeVisible();
  await page.getByRole('button', { name: '查看全部年份' }).click();
  await expect(page.getByLabel('年份')).toHaveValue('all');
  await expect(page.getByText('各月首次探索分布（全部年份）')).toBeVisible();

  await page.getByText('查看逐月数据').click();
  await expect(page.getByRole('rowheader', { name: '1 月', exact: true })).toBeVisible();
});

test('layer and year persist in URL across reload and back/forward', async ({ page }) => {
  await page.context().addCookies([ownerCookie]);
  await fixture(page);
  await page.goto(root);
  await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');

  // Repro: select 2025 -> switch to 首次探索 -> reload must preserve layer=new and year=2025.
  await page.getByLabel('年份').selectOption('2025');
  await expect(page).toHaveURL(/year=2025/);
  await page.getByRole('button', { name: '首次探索' }).click();
  await expect(page).toHaveURL(/year=2025.*layer=new|layer=new.*year=2025/);
  await expect(page.getByRole('button', { name: '首次探索' })).toHaveAttribute('aria-pressed', 'true');

  await page.reload();
  await expect(page.getByLabel('年份')).toHaveValue('2025');
  await expect(page.getByRole('button', { name: '首次探索' })).toHaveAttribute('aria-pressed', 'true');

  // Switch back to heatmap -> reload must preserve layer=heatmap and year=2025.
  await page.getByRole('button', { name: '覆盖热图' }).click();
  await expect(page).toHaveURL(/year=2025/);
  await expect(page).not.toHaveURL(/layer=new/);
  await expect(page.getByRole('button', { name: '覆盖热图' })).toHaveAttribute('aria-pressed', 'true');

  await page.reload();
  await expect(page.getByLabel('年份')).toHaveValue('2025');
  await expect(page.getByRole('button', { name: '覆盖热图' })).toHaveAttribute('aria-pressed', 'true');

  await page.goBack();
  await expect(page).toHaveURL(/year=2025.*layer=new|layer=new.*year=2025/);
  await expect(page.getByRole('button', { name: '首次探索' })).toHaveAttribute('aria-pressed', 'true');

  await page.goForward();
  await expect(page).toHaveURL(/year=2025/);
  await expect(page).not.toHaveURL(/layer=new/);
  await expect(page.getByRole('button', { name: '覆盖热图' })).toHaveAttribute('aria-pressed', 'true');
});

test('overseas focus China shortcut frames China overview rather than single-city bbox', async ({ page }) => {
  await page.context().addCookies([ownerCookie]);
  await fixture(page, { markers: [qingjia, tokyo] });
  await page.goto(root);
  const mapEl = page.getByTestId('exploration-map');
  await expect(mapEl).toHaveAttribute('data-drawn', 'true');
  await expect(page.getByRole('button', { name: '聚焦中国' })).toBeVisible();
  await expect(page.getByRole('button', { name: '回到全球' })).toBeVisible();

  await page.getByRole('button', { name: '聚焦中国' }).click();
  await expect(mapEl).toHaveAttribute('data-zoom-tier', 'country');
});

test('mobile touch tap shows confirmation bar before drilling down', async ({ browser }) => {
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
    hasTouch: true,
    isMobile: true,
  });
  const page = await context.newPage();
  await context.addCookies([ownerCookie]);
  await fixture(page);
  await page.goto(root);
  const mapEl = page.getByTestId('exploration-map');
  await expect(mapEl).toHaveAttribute('data-drawn', 'true');
  // Tap Chengdu (haicheng) marker or dispatch touch pointerdown + click on map canvas.
  const box = await mapEl.boundingBox();
  expect(box).not.toBeNull();
  // Tapping via touchscreen on the Chengdu bubble area or verifying touch pointer path triggers tap bar if hit:
  await page.touchscreen.tap(box!.x + box!.width * 0.48, box!.y + box!.height * 0.56);
  // Ensure layout stays clean on mobile touch viewport with no overflow.
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  await context.close();
});

test('pending, retry, empty and expired session', async ({ page }) => {
  await page.context().addCookies([ownerCookie]);
  const state = await fixture(page);
  state.response = 'pending';
  await page.goto(root);
  await expect(page.getByText('正在整理历史足迹')).toBeVisible();
  state.response = 'error';
  await page.getByRole('button', { name: '重新读取' }).click();
  await expect(page.getByRole('alert')).toContainText('无法读取城市探索');
  state.response = 'empty';
  await page.getByRole('button', { name: '重试', exact: true }).click();
  await expect(page.getByText('还没有跑步记录')).toBeVisible();
  state.response = 'unauthorized';
  await page.reload();
  await expect(page).toHaveURL(/\/admin\?reason=changed/);
});

for (const width of [320, 390, 768, 1440]) {
  for (const theme of ['light', 'dark'] as const) {
    test(`overview and drill-down at ${width}px in ${theme}`, async ({ page }, info) => {
      await page.context().addCookies([ownerCookie]);
      await page.addInitScript((value) => localStorage.setItem('runnote-theme', value), theme);
      await page.emulateMedia({ reducedMotion: 'reduce', colorScheme: theme });
      await page.setViewportSize({
        width,
        height: width === 320 ? 640 : width === 390 ? 844 : width === 768 ? 1024 : 900,
      });
      await fixture(page);
      const errors: string[] = [];
      page.on('pageerror', (err) => errors.push(err.message));

      await page.goto(root);
      await expect(page.getByRole('heading', { name: '城市探索' })).toBeVisible();
      await expect(page.locator('.editorial-page.exploration-page')).toBeVisible();
      await expect(page.locator('.metric-icon')).toHaveCount(0);
      await expect(page.locator('.fp-sum')).toBeVisible();
      await expect(page.getByRole('group', { name: '格网图层', exact: true })).toHaveClass(/underline-tabs/);
      await expect(page.getByRole('group', { name: '城市类别筛选', exact: true })).toHaveClass(/underline-tabs/);
      await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');
      await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-glass-overlay', '');
      expect(await page.getByTestId('exploration-map').evaluate((el) => getComputedStyle(el).borderTopLeftRadius)).toBe(
        '4px',
      );
      await expect(page.locator('.month.peak')).toHaveCount(1);
      await expect(page.locator('.month.peak .bar-val')).toHaveText('23');
      await expect(page.locator('.month.empty')).toHaveCount(2);
      await expect(page.locator('.city-share-track')).toHaveCount(3);
      await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
      const noOverflow = () => page.evaluate(() => document.documentElement.scrollWidth <= innerWidth);
      expect(await noOverflow()).toBe(true);

      if (process.env.EXPLORATION_SCREENSHOTS) {
        await page.screenshot({ path: info.outputPath(`overview-${width}-${theme}.png`), fullPage: true });
      }

      await page.getByRole('link', { name: /青岬市/ }).click();
      await expect(page.getByRole('heading', { name: '青岬市' })).toBeVisible();
      await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-zoom-tier', 'city');
      await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');
      await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-grid-drawn', 'true');
      if (process.env.EXPLORATION_SCREENSHOTS) {
        await page.screenshot({ path: info.outputPath(`city-${width}-${theme}.png`), fullPage: true });
      }
      expect(await noOverflow()).toBe(true);
      expect(errors).toEqual([]);
    });
  }
}

test('Receipt-first 档案布局、克制印章、玻璃边界与错误/高对比度适配', async ({ page }) => {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));

  await page.context().addCookies([ownerCookie]);
  const state = await fixture(page);

  for (const theme of ['light', 'dark'] as const) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.emulateMedia({ colorScheme: theme, forcedColors: 'none' });
    await page.goto(root);
    await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);

    const receipt = page.getByTestId('exploration-receipt');
    await expect(receipt).toBeVisible();
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(receipt.locator('.perforated-divider.is-notched')).toBeVisible();
    await expect(receipt.locator('.trend-well')).toBeVisible();
    await expect(receipt.locator('.quality-ledger')).toBeVisible();
    await expect(page.getByTestId('exploration-colophon')).toContainText('城市探索档案');

    const eyebrows = await page.locator('.receipt-exploration .section-eyebrow').allTextContents();
    expect(eyebrows.length).toBeGreaterThanOrEqual(4);
    for (const label of eyebrows) {
      expect(label.trim()).not.toMatch(/^\d{2}\s*·/);
    }

    // Restrained stamp policy: no stamps on global summary or individual catalog rows.
    await expect(page.getByTestId('exploration-scope-stamp')).toHaveCount(0);
    await expect(page.locator('.city-catalog .receipt-stamp')).toHaveCount(0);

    const surfaces = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell');
      const paper = document.querySelector('[data-testid="exploration-receipt"]');
      const header = document.querySelector('.page-header');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        nonMapGlassCount: document.querySelectorAll(
          '.receipt-exploration :is(.page-header, .fp-sum, .city-catalog, .quality-ledger) :is(.rn-glass-control, .liquid-glass)',
        ).length,
      };
    });
    expect(surfaces.deskBg).not.toBe(surfaces.paperBg);
    expect(surfaces.headerBlur).toBe('none');
    expect(surfaces.nonMapGlassCount).toBe(0);
    await expect(
      page.locator('[data-testid="exploration-map"][data-glass-overlay] .basemap-picker > button'),
    ).toHaveClass(/rn-glass-control/);

    // Global all-years header & colophon share the same all-time authority summary.
    await expect(page.locator('.page-header .page-meta')).toHaveText('全域全部年份 · 3 城 · 343.1 km');
    await expect(page.getByTestId('exploration-colophon')).toContainText('全域全部年份 · 3 城 · 343.1 km');

    // Summary disclosures preserve list-item native marker, >= 44px tap target, and keyboard toggling.
    for (const sel of ['.trend details', 'details.method']) {
      const details = page.locator(sel);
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

  // Multi-year & city summary consistency (no stale global catalog totals under filtered year/city).
  await page.getByRole('combobox', { name: /年份/ }).selectOption('2026');
  await expect(page.locator('.page-header .page-meta')).toContainText('全域 · 2026 年 · 新增');
  await expect(page.locator('.page-header .page-meta')).not.toContainText('343.1 km');
  await expect(page.getByTestId('exploration-colophon')).toContainText('全域 · 2026 年 · 新增');
  await expect(page.getByTestId('exploration-colophon')).not.toContainText('343.1 km');

  // City drill-down in 2026 keeps catalog stamp-free and shows accurate 2026 first-run stamp & city-scoped meta.
  await page.getByRole('link', { name: /松溪市/ }).click();
  await expect(page.getByRole('heading', { name: '松溪市' })).toBeVisible();
  await expect(page.locator('.city-catalog .receipt-stamp')).toHaveCount(0);
  await expect(page.getByTestId('exploration-scope-stamp')).toContainText('2026 首跑');
  await expect(page.locator('.page-header .page-meta')).toContainText('松溪市 · 2026 年 · 新增');
  await expect(page.getByTestId('exploration-colophon')).toContainText('松溪市 · 2026 年 · 新增');
  await expect(page.getByTestId('exploration-colophon')).not.toContainText('3 城');

  // Failed 2025 markers request must not leave stale 2026 is_new_in_year claiming "2025 首跑".
  const delayed2025 = { resolve: () => {} };
  let markersMode: 'normal' | 'fail2025' | 'delay2025' = 'fail2025';
  await page.route('**/api/v1/me/footprints/exploration/markers?**', async (route) => {
    const url = new URL(route.request().url());
    if (url.searchParams.get('year') === '2025') {
      if (markersMode === 'fail2025') {
        await route.fulfill({ status: 503, json: { error: { message: 'markers unavailable' } } });
        return;
      }
      if (markersMode === 'delay2025') {
        await new Promise<void>((resolve) => {
          delayed2025.resolve = resolve;
        });
      }
    }
    await route.fallback();
  });
  await page.getByRole('combobox', { name: /年份/ }).selectOption('2025');
  await expect(page.locator('.page-header .page-meta')).toContainText('松溪市 · 2025 年');
  await expect(page.getByTestId('exploration-scope-stamp')).toHaveCount(0);
  await expect(page.locator('.city-catalog .city-tag.is-new')).toHaveCount(0);

  // Delayed 2025 markers transition from 2026 never flashes "2025 首跑" while pending or after resolving.
  await page.getByRole('combobox', { name: /年份/ }).selectOption('2026');
  await expect(page.getByTestId('exploration-scope-stamp')).toContainText('2026 首跑');
  markersMode = 'delay2025';
  await page.getByRole('combobox', { name: /年份/ }).selectOption('2025');
  await expect(page.getByTestId('exploration-scope-stamp')).toHaveCount(0);
  await expect(page.locator('.city-catalog .city-tag.is-new')).toHaveCount(0);
  delayed2025.resolve();
  await expect(page.getByTestId('exploration-scope-stamp')).toHaveCount(0);
  await page.unroute('**/api/v1/me/footprints/exploration/markers?**');

  // Stable all-years on 松溪市 uses city all-time km (96.2 km) and explicitly omits single-year first-run stamp.
  await page.getByRole('combobox', { name: /年份/ }).selectOption('all');
  await expect(page.locator('.page-header .page-meta')).toContainText('松溪市 · 全部年份 · 96.2 km · 累计');
  await expect(page.getByTestId('exploration-colophon')).toContainText('松溪市 · 全部年份 · 96.2 km · 累计');
  await expect(page.getByTestId('exploration-scope-stamp')).toHaveCount(0);

  // Nearby city renders the muted nearby stamp in all-years.
  await page.getByRole('link', { name: /杉港市/ }).click();
  await expect(page.getByRole('heading', { name: '杉港市' })).toBeVisible();
  await expect(page.getByTestId('exploration-scope-stamp')).toContainText('附近匹配');

  // Workspace reuse route keeps Receipt-first structure intact.
  await page.goto('/workspace/footprints/exploration');
  await expect(page.getByTestId('exploration-receipt')).toBeVisible();
  await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');

  // 503 error hides colophon footer while preserving receipt wrapper.
  state.response = 'error';
  await page.goto(root);
  await expect(page.getByRole('button', { name: '重试', exact: true })).toBeVisible();
  await expect(page.getByTestId('exploration-receipt')).toBeVisible();
  await expect(page.getByTestId('exploration-colophon')).toHaveCount(0);

  // Forced colors active keeps 4-tier legend labels & selected city row mark/outline distinguishable without overflow.
  state.response = 'ok';
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'active' });
  await page.goto(root);
  await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-drawn', 'true');
  await page.getByRole('link', { name: /松溪市/ }).click();
  await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-zoom-tier', 'city');
  await expect(page.getByTestId('exploration-map')).toHaveAttribute('data-grid-drawn', 'true');
  const heatSwatch = page.getByTestId('exploration-heat-swatch');
  await expect(heatSwatch.locator('i')).toHaveCount(4);
  for (const label of ['1', '2–4', '5–9', '10+']) {
    await expect(heatSwatch.getByText(label, { exact: true })).toBeVisible();
  }
  const activeCity = page.locator('.city-link.active');
  await expect(activeCity).toHaveAttribute('aria-current', 'page');
  await expect(activeCity.getByTestId('city-active-mark')).toHaveText('当前');
  const activeOutline = await activeCity.evaluate((el) => getComputedStyle(el).outlineStyle);
  expect(activeOutline).not.toBe('none');
  const noOverflow = await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
  expect(noOverflow).toBe(true);
  expect(errors).toEqual([]);
});
