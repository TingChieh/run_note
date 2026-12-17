import { expect, test, type Page } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';
import {
  NOW,
  TABS,
  capture,
  clockUrl,
  noOverflow,
  openTab,
  ready,
  seed,
  setTheme,
  settle,
  watchErrors,
  type Tab,
} from '../fixtures/wellbeing-receipt.ts';

// ---- Receipt-first wellbeing (item 194 slice 10) ----
// Synthetic API only (tests/fixtures/ui-wellbeing.mjs); the browser clock and the synthetic journal share one pinned "now".

test.beforeEach(async ({ page, request }) => {
  await page.clock.install({ time: NOW });
  expect((await request.put(clockUrl, { data: { time: new Date(NOW).toISOString() } })).ok()).toBe(true);
});
test.afterEach(async ({ request }) => {
  expect((await request.put(clockUrl, { data: { time: null } })).ok()).toBe(true);
});

const VIEWPORTS = [
  [1440, 900],
  [768, 1024],
  [390, 844],
  [320, 568],
] as const;

async function openSeeded(page: Page, days = 30, path = '/wellbeing') {
  await loginRunner(page);
  await seed(page, days);
  await page.goto(path);
  await expect(page.getByTestId('wellbeing-editor')).toBeVisible();
  await ready(page, 'today');
  await settle(page);
}

test('Receipt-first 身心健康在四种视口与深浅主题下完整、可读且不横向溢出', async ({ page }) => {
  test.setTimeout(300_000);
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await openSeeded(page);
  for (const [width, height] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await setTheme(page, theme);
      await page.evaluate(() => window.scrollTo(0, 0));
      await settle(page);
      await expect(page.getByRole('heading', { level: 1, name: '身心健康', exact: true })).toBeVisible();
      await expect(page.locator('section.widgets').first().locator('[data-metric]')).toHaveCount(10);
      await expect.poll(() => noOverflow(page), `/wellbeing overflow at ${width}x${height} ${theme}`).toBe(true);
      await capture(page, `after-wellbeing-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-wellbeing-${width}-${theme}-full`, true);
    }
  }
  // Every other section at desktop and phone, light and dark.
  for (const tab of TABS.filter((t) => t !== 'today')) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await openTab(page, tab);
    for (const [width, height] of [
      [1440, 900],
      [390, 844],
    ] as const) {
      for (const theme of ['light', 'dark'] as const) {
        await page.setViewportSize({ width, height });
        await setTheme(page, theme);
        await page.evaluate(() => window.scrollTo(0, 0));
        await ready(page, tab);
        await settle(page);
        await expect.poll(() => noOverflow(page), `${tab} overflow at ${width} ${theme}`).toBe(true);
        await capture(page, `after-wellbeing-${tab}-${width}-${theme}`);
      }
    }
  }
  expect(errors).toEqual([]);
});

test('Receipt-first 身心健康空白、加载与读取失败状态截图', async ({ page }) => {
  test.setTimeout(180_000);
  await page.setViewportSize({ width: 1440, height: 900 });
  await loginRunner(page);
  await setTheme(page, 'light');
  // A brand-new journal: nothing recorded yet.
  await page.goto('/wellbeing');
  await expect(page.getByTestId('wellbeing-status')).toBeAttached();
  await settle(page);
  await capture(page, 'state-wellbeing-empty-1440-light');
  await page.getByTestId('wellbeing-tab-medications').click();
  await expect(page.getByText('还没有药物')).toBeVisible();
  await settle(page);
  await capture(page, 'state-wellbeing-medications-empty-1440-light');
  await page.getByTestId('wellbeing-tab-trends').click();
  await expect(page.getByTestId('wellbeing-chart-mood-empty')).toBeVisible();
  await settle(page);
  await capture(page, 'state-wellbeing-trends-empty-1440-light');

  // Loading: the day is held back until the test lets it through.
  let release!: () => void;
  const held = new Promise<void>((resolve) => (release = resolve));
  await page.route('**/api/v1/me/wellbeing/days/*', async (route) => {
    await held;
    await route.continue();
  });
  await page.goto('/wellbeing');
  await expect(page.getByText('正在读取这一天的记录…')).toBeVisible();
  await settle(page);
  await capture(page, 'state-wellbeing-loading-1440-light');
  release();
  await expect(page.getByTestId('wellbeing-status')).toBeAttached();
  await page.unroute('**/api/v1/me/wellbeing/days/*');

  // Read failures keep a retry next to the message.
  await page.route('**/api/v1/me/wellbeing/days/*', (route) =>
    route.fulfill({
      status: 503,
      contentType: 'application/json',
      body: JSON.stringify({
        data: null,
        error: { code: 'UNAVAILABLE', message: '服务暂时不可用，请稍后重试', details: [] },
        meta: { request_id: 'ui' },
      }),
    }),
  );
  await page.goto('/wellbeing');
  await expect(page.getByTestId('wellbeing-load-error')).toBeVisible();
  await settle(page);
  await capture(page, 'state-wellbeing-error-1440-light');
  await page.unroute('**/api/v1/me/wellbeing/days/*');
});

// ---- Structure, glass boundary and focus (the migrated page only) ----

async function surfaces(page: Page) {
  // The shell's glass enhancement loads lazily; wait until it has run so a missing exclusion would show up.
  await expect
    .poll(() => page.evaluate(() => document.querySelectorAll('.rn-glass-surface').length))
    .toBeGreaterThan(0);
  await page.evaluate(() => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))));
  return page.evaluate(() => {
    const shell = document.querySelector('.sport-theme.app-shell');
    const paper = document.querySelector('[data-testid="wellbeing-receipt"] .receipt-paper');
    const header = document.querySelector('.receipt-wellbeing .page-header');
    return {
      deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
      paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
      headerBg: header ? getComputedStyle(header).backgroundColor : '',
      headerBlur: header ? getComputedStyle(header).backdropFilter : '',
      paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
      // Any glass class or real backdrop blur on the receipt must sit inside an explicit overlay.
      strayGlass: [...document.querySelectorAll('.receipt-wellbeing *')]
        .filter((el) => !el.closest('[data-glass-overlay]'))
        .filter(
          (el) =>
            /(^|\s)(rn-glass[\w-]*|liquid-glass|rn-frosted-glass)(\s|$)/.test(el.getAttribute('class') ?? '') ||
            getComputedStyle(el).backdropFilter !== 'none',
        )
        .map((el) => el.getAttribute('class') ?? el.tagName),
    };
  });
}

test('Receipt-first 纸面、票头分区、玻璃边界与隐私账目', async ({ page }) => {
  test.setTimeout(180_000);
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await openSeeded(page, 14);
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await settle(page);
    const receipt = page.getByTestId('wellbeing-receipt');
    await expect(receipt.locator('.page-header h1')).toHaveText('身心健康');
    await expect(receipt.locator('.page-header .page-meta')).toHaveText('仅作个人记录，不提供诊断或用药建议');
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    // The section tabs print in the ticket cap, under the title.
    const tabs = receipt.locator('.page-header .wellbeing-tabs');
    await expect(tabs.getByRole('button')).toHaveCount(6);
    const surface = await surfaces(page);
    expect(surface.deskBg).not.toBe(surface.paperBg);
    expect(surface.headerBg).not.toBe(surface.paperBg);
    expect(surface.headerBlur).toBe('none');
    expect(surface.paperBlur).toBe('none');
    expect(surface.strayGlass).toEqual([]);
    // Widgets print on the paper: no rounded content card and no fill of their own.
    const tile = page.locator('[data-metric="mood"]');
    const look = await tile.evaluate((el) => {
      const s = getComputedStyle(el);
      return { radius: parseFloat(s.borderTopLeftRadius), shadow: s.boxShadow };
    });
    expect(look.radius).toBeLessThanOrEqual(4);
    expect(look.shadow).toBe('none');
    // The privacy boundary is a dotted-leader ledger in the colophon, with the private stamp.
    const colophon = page.getByTestId('wellbeing-colophon');
    await colophon.locator('summary').click();
    const rows = colophon.locator('.ledger-row');
    await expect(rows).toHaveCount(4);
    await expect(rows.nth(0)).toContainText('可见范围');
    await expect(rows.nth(2)).toContainText('AI 助手与第三方');
    await expect(rows.nth(2)).toContainText('不发送');
    await expect(rows.nth(3)).toContainText('登录过期时仅在当前标签页暂存');
    await expect(rows.nth(3)).toContainText('同一账号可在 2 小时内恢复');
    await colophon.scrollIntoViewIfNeeded();
    await settle(page);
    await capture(page, `state-wellbeing-privacy-1440-${theme}`);
    await expect(colophon.locator('.receipt-stamp')).toHaveText('仅本人可见');
    await colophon.locator('summary').click();
  }
  expect(errors).toEqual([]);
});

test('Receipt-first 每个分区都在纸面上，弹窗与浮动保存栏才是玻璃浮层', async ({ page }) => {
  test.setTimeout(180_000);
  await page.setViewportSize({ width: 1440, height: 700 });
  await openSeeded(page, 14);
  for (const tab of TABS) {
    await openTab(page, tab);
    await settle(page);
    expect((await surfaces(page)).strayGlass, `glass on the ${tab} receipt`).toEqual([]);
  }
  await openTab(page, 'today');
  // The dose dialog is an overlay: it keeps its glass controls and prints on the paper colour.
  await page.getByTestId('wellbeing-add-dose').click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toHaveAttribute('data-glass-overlay', '');
  await page.keyboard.press('Escape');
  await expect(dialog).toHaveCount(0);
  // The save bar is glass only while it floats over the form; resting at its end it is a flat card with flat buttons.
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.getByRole('group', { name: /^焦虑/ }).getByRole('slider').fill('2');
  const bar = page.locator('.save-bar');
  await expect(bar).toHaveAttribute('data-glass', 'floating');
  await expect(bar).toHaveAttribute('data-glass-overlay', '');
  await expect.poll(() => bar.locator('.rn-glass-surface').count()).toBeGreaterThan(0);
  await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
  await expect(bar).toHaveAttribute('data-glass', 'docked');
  await expect(bar).not.toHaveAttribute('data-glass-overlay');
  await expect.poll(() => bar.locator('.rn-glass-surface').count()).toBe(0);
  expect((await surfaces(page)).strayGlass).toEqual([]);
});

test('Receipt-first 键盘可达、焦点可见、目标不小于 44px', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await openSeeded(page, 7);
  const tabs = page.locator('.wellbeing-tabs > button');
  for (const button of await tabs.all()) {
    const box = (await button.boundingBox())!;
    expect(box.height).toBeGreaterThanOrEqual(44);
  }
  await tabs.first().focus();
  await page.keyboard.press('Tab');
  await expect(tabs.nth(1)).toBeFocused();
  expect(await tabs.nth(1).evaluate((el) => getComputedStyle(el).outlineStyle)).not.toBe('none');
  await page.keyboard.press('Enter');
  await expect(tabs.nth(1)).toHaveAttribute('aria-pressed', 'true');
  await ready(page, 'medications');
  // The colophon disclosure is a keyboard stop with a visible ring.
  const summary = page.getByTestId('wellbeing-colophon').locator('summary');
  await summary.focus();
  await page.keyboard.press('Enter');
  await expect(page.getByTestId('wellbeing-colophon').locator('details')).toHaveAttribute('open', '');
  expect(await summary.evaluate((el) => getComputedStyle(el).outlineStyle)).not.toBe('none');
  // Back on the day: the clear button keeps a 44px touch area now that it prints flat.
  await openTab(page, 'today');
  const clear = page.locator('[data-metric="mood"] button.clear');
  // Tab on from the section tabs: the first widget's × is among the first stops on the day.
  await page.getByTestId('wellbeing-tab-today').focus();
  for (let i = 0; i < 6 && !(await clear.evaluate((el) => el === document.activeElement)); i++)
    await page.keyboard.press('Tab');
  await expect(clear).toBeFocused();
  expect(await clear.evaluate((el) => getComputedStyle(el).outlineStyle)).not.toBe('none');
  // Measured at rest: the section's slide-in transform would scale the box by a fraction of a pixel.
  await page.evaluate(() => Promise.all(document.getAnimations().map((a) => a.finished.catch(() => undefined))));
  const hit = await clear.evaluate((el) => {
    const r = el.getBoundingClientRect();
    const a = getComputedStyle(el, '::after');
    return Math.min(r.width + 2 * Math.abs(parseFloat(a.left)), r.height + 2 * Math.abs(parseFloat(a.top)));
  });
  expect(hit).toBeGreaterThanOrEqual(44);
});

test('Receipt-first 趋势范围切换只读一次、部分记录留空、图表提示可读', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await openSeeded(page, 10);
  const reads: string[] = [];
  page.on('request', (req) => {
    if (/\/api\/v1\/me\/wellbeing\/trends/.test(req.url())) reads.push(new URL(req.url()).search);
  });
  await openTab(page, 'trends');
  await expect(page.getByTestId('wellbeing-trend-summary')).toContainText('7 天中有 6 天填写了状态');
  for (const range of [14, 30] as const) {
    await page
      .getByRole('group', { name: '趋势范围' })
      .getByRole('button', { name: `近 ${range} 天` })
      .click();
    // 10 seeded days, every fifth left blank: the longer ranges are partial and say so.
    await expect(page.getByTestId('wellbeing-trend-summary')).toContainText(`${range} 天中有 8 天填写了状态`);
  }
  expect(reads).toEqual(['?days=7', '?days=14', '?days=30']);
  // Charts sit in receipt wells; axis labels and the tooltip stay legible on paper in both themes.
  const chart = page.getByTestId('wellbeing-chart-mood');
  await expect(chart.locator('.chart[data-ready="true"]')).toBeAttached();
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await settle(page);
    const plot = chart.locator('.chart');
    const box = (await plot.boundingBox())!;
    // The tooltip is drawn on the canvas (ECharts richText): hovering a day repaints the plot with it.
    const idle = await plot.screenshot();
    await page.mouse.move(box.x + box.width * 0.82, box.y + box.height * 0.5);
    await expect.poll(async () => Buffer.compare(idle, await plot.screenshot()) !== 0).toBe(true);
    // It is painted with the paper and ink tokens of the receipt: body-text contrast in both themes, unlike the plot well.
    const tokens = await plot.evaluate((el) => {
      const probe = document.createElement('span');
      el.append(probe);
      const read = (token: string) => {
        probe.style.color = `var(${token})`;
        return getComputedStyle(probe).color;
      };
      const out = {
        surface: read('--surface'),
        paper: read('--paper'),
        ink: read('--foreground'),
        well: getComputedStyle(el).backgroundColor,
      };
      probe.remove();
      return out;
    });
    expect(tokens.surface).toBe(tokens.paper);
    expect(tokens.well).not.toBe(tokens.paper);
    const lum = (c: string) => {
      const [r, g, b] = (c.match(/[\d.]+/g) ?? []).slice(0, 3).map(Number);
      const f = (v: number) => ((v /= 255) <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4);
      return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b);
    };
    const [l1, l2] = [lum(tokens.surface), lum(tokens.ink)];
    expect((Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05)).toBeGreaterThanOrEqual(4.5);
    await capture(page, `state-wellbeing-tooltip-1440-${theme}`);
    await page.mouse.move(5, 5);
  }
  // Every chart keeps its full data table as the fallback.
  await expect(page.locator('[data-testid^="wellbeing-chart-"] details.data-table')).toHaveCount(5);
  expect(errors).toEqual([]);
});

test('Receipt-first 读取失败可重试、并发编辑提示不覆盖', async ({ page }) => {
  test.setTimeout(120_000);
  await page.setViewportSize({ width: 1440, height: 900 });
  await openSeeded(page, 7);
  const fail = (route: import('@playwright/test').Route) =>
    route.fulfill({
      status: 503,
      contentType: 'application/json',
      body: JSON.stringify({
        data: null,
        error: { code: 'UNAVAILABLE', message: '服务暂时不可用，请稍后重试', details: [] },
        meta: { request_id: 'ui' },
      }),
    });
  for (const [tab, pattern, testId, retry] of [
    ['trends', '**/api/v1/me/wellbeing/trends*', 'wellbeing-trends-error', '重试读取趋势'],
    ['medications', '**/api/v1/me/wellbeing/medications', 'wellbeing-meds-load-error', '重试读取药物'],
    ['history', '**/api/v1/me/wellbeing/days?*', 'wellbeing-marks-error', '重试读取日历'],
  ] as const) {
    await page.route(pattern, fail);
    await page.getByTestId(`wellbeing-tab-${tab}`).click();
    await expect(page.getByTestId(testId)).toBeVisible();
    await settle(page);
    await capture(page, `state-wellbeing-${tab}-error-1440-light`);
    await page.unroute(pattern);
    await page.getByRole('button', { name: retry }).click();
    await expect(page.getByTestId(testId)).toHaveCount(0);
    await ready(page, tab as Tab);
  }
  // Stale: another device saved this day after it was opened; the editor says so and keeps the draft.
  await openTab(page, 'today');
  await page.getByRole('group', { name: /^焦虑/ }).getByRole('slider').fill('3');
  await page.evaluate(async () => {
    const csrf = (await (await fetch('/api/v1/auth/csrf')).json()).data.csrf_token;
    const day = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Shanghai' });
    await fetch(`/api/v1/me/wellbeing/days/${day}/entry`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
      body: JSON.stringify({ mood: 9 }),
    });
  });
  await page.getByRole('button', { name: '保存今日状态' }).click();
  await expect(page.getByTestId('wellbeing-conflict')).toBeVisible();
  await expect(page.getByRole('group', { name: /^焦虑/ }).getByRole('slider')).toHaveValue('3');
  await page.getByTestId('wellbeing-conflict').scrollIntoViewIfNeeded();
  await settle(page);
  await capture(page, 'state-wellbeing-stale-1440-light');
});

test('Receipt-first 强制色、320 极窄屏与工作区地址', async ({ page }) => {
  test.setTimeout(180_000);
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await openSeeded(page, 14);
  await page.emulateMedia({ forcedColors: 'active', reducedMotion: 'reduce' });
  await settle(page);
  const pressed = page.locator('.wellbeing-tabs > button[aria-pressed="true"]');
  expect(await pressed.evaluate((el) => getComputedStyle(el).borderBottomStyle)).toBe('solid');
  expect(await pressed.evaluate((el) => parseFloat(getComputedStyle(el).borderBottomWidth))).toBeGreaterThanOrEqual(2);
  // Only the current section is underlined: the idle tabs' underline blends into the canvas.
  const idle = page.locator('.wellbeing-tabs > button[aria-pressed="false"]').first();
  const [pressedLine, idleLine, canvas] = await Promise.all([
    pressed.evaluate((el) => getComputedStyle(el).borderBottomColor),
    idle.evaluate((el) => getComputedStyle(el).borderBottomColor),
    idle.evaluate((el) => getComputedStyle(el.closest('.page-header')!).backgroundColor),
  ]);
  expect(pressedLine).not.toBe(idleLine);
  expect(idleLine).toBe(canvas);
  await capture(page, 'state-wellbeing-forced-colors-1440');
  await openTab(page, 'trends');
  await settle(page);
  await capture(page, 'state-wellbeing-forced-colors-trends-1440');
  await page.emulateMedia({ forcedColors: 'none', reducedMotion: 'reduce' });

  // 320×568: every section and the dose dialog stay inside the screen.
  await page.setViewportSize({ width: 320, height: 568 });
  await setTheme(page, 'light');
  for (const tab of TABS) {
    await openTab(page, tab);
    await settle(page);
    await expect.poll(() => noOverflow(page), `${tab} at 320`).toBe(true);
  }
  await openTab(page, 'today');
  await page.getByTestId('wellbeing-add-dose').click();
  const box = (await page.getByRole('dialog').boundingBox())!;
  expect(box.x).toBeGreaterThanOrEqual(0);
  expect(box.x + box.width).toBeLessThanOrEqual(320);
  await settle(page);
  await capture(page, 'state-wellbeing-dialog-320-light');
  await page.keyboard.press('Escape');
  await page.evaluate(() => window.scrollTo(0, 0));
  await settle(page);
  await capture(page, 'state-wellbeing-extreme-320-light-full', true);

  // The workspace address renders the same receipt.
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/workspace/wellbeing');
  await expect(page.getByTestId('wellbeing-receipt')).toBeVisible();
  await expect(
    page.getByRole('navigation', { name: '主要导航' }).getByRole('link', { name: '身心健康' }),
  ).toHaveAttribute('href', '/workspace/wellbeing');
  await ready(page, 'today');
  await settle(page);
  await capture(page, 'state-wellbeing-workspace-1440-light');
  expect(errors).toEqual([]);
});
