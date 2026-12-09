import { readFile } from 'node:fs/promises';
import { expect, test, type Page, type Route } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';
import { NOW, capture, clockUrl, noOverflow, openTab, seed, setTheme, settle } from '../fixtures/wellbeing-receipt.ts';

// ---- Web parity with the Android wellbeing features ----
// Synthetic API only; the browser clock and the synthetic journal share one pinned "now" (2026-11-28 12:00 +08:00).

const TODAY = '2026-11-28';

test.beforeEach(async ({ page, request }) => {
  await page.clock.install({ time: NOW });
  expect((await request.put(clockUrl, { data: { time: new Date(NOW).toISOString() } })).ok()).toBe(true);
});
test.afterEach(async ({ request }) => {
  expect((await request.put(clockUrl, { data: { time: null } })).ok()).toBe(true);
});

async function open(page: Page) {
  await loginRunner(page);
  await page.goto('/wellbeing');
  await expect(page.getByTestId('wellbeing-status')).toBeAttached();
}

/** Writes through the synthetic API as the page would (same session and CSRF token). */
async function api<T>(page: Page, method: string, path: string, body?: unknown): Promise<T> {
  return page.evaluate(
    async ([m, p, b]) => {
      const csrf = (await (await fetch('/api/v1/auth/csrf')).json()).data.csrf_token;
      const response = await fetch(p as string, {
        method: m as string,
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
        ...(b === null ? {} : { body: JSON.stringify(b) }),
      });
      return (await response.json()).data;
    },
    [method, path, body ?? null] as const,
  ) as Promise<T>;
}
interface Day {
  doses: { id: string; pills: number | null; dose_amount: number | null; dose_unit: string | null }[];
  symptoms: { symptom: string }[];
}
const today = (page: Page) => api<Day>(page, 'GET', `/api/v1/me/wellbeing/days/${TODAY}`);

async function fillNewDose(page: Page, name: string) {
  await page.getByTestId('wellbeing-add-dose').click();
  const form = page.getByTestId('wellbeing-dose-form');
  await form.getByLabel('药物名称').fill(name);
  await form.getByLabel('实际服药时间', { exact: true }).fill('08:00');
  return form;
}

test('a dose can be recorded as an amount and unit, and edited the same way', async ({ page }) => {
  await open(page);
  const form = await fillNewDose(page, '示例药物');
  await form.getByRole('button', { name: '按剂量' }).click();
  await expect(form.getByLabel(/^吃了几/)).toHaveCount(0);
  await expect(form.getByText('按剂量记录不扣库存')).toBeVisible();
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('剂量需大于 0');
  await form.getByLabel('剂量', { exact: true }).fill('12.5');
  await form.getByLabel('单位', { exact: true }).fill('mg');
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(form).toHaveCount(0);
  await expect(page.getByTestId('wellbeing-dose')).toContainText('12.5 mg');
  expect((await today(page)).doses).toMatchObject([{ pills: null, dose_amount: 12.5, dose_unit: 'mg' }]);

  await page.getByRole('button', { name: '编辑 示例药物 服药记录' }).click();
  await expect(form.getByLabel('剂量', { exact: true })).toHaveValue('12.5');
  await form.getByLabel('剂量', { exact: true }).fill('25');
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(form).toHaveCount(0);
  expect((await today(page)).doses).toMatchObject([{ pills: null, dose_amount: 25, dose_unit: 'mg' }]);
});

test('a dose recorded in pills is edited in pills: the server cannot clear a pill count', async ({ page }) => {
  await open(page);
  const form = await fillNewDose(page, '示例药物');
  await form.getByLabel(/^吃了几/).fill('2');
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(form).toHaveCount(0);
  await page.getByRole('button', { name: '编辑 示例药物 服药记录' }).click();
  await expect(form.getByLabel(/^吃了几/)).toHaveValue('2');
  await expect(form.getByRole('button', { name: '按剂量' })).toHaveCount(0);
});

test('restock and stock count say what was there before and what is there now', async ({ page }) => {
  await open(page);
  await api(page, 'POST', '/api/v1/me/wellbeing/medications', { name: '甲药', pills_per_box: 28, default_pills: 1 });
  await openTab(page, 'medications');
  await page.getByRole('button', { name: '给 甲药 补货' }).click();
  const restock = page.getByTestId('wellbeing-panel-restock');
  await restock.locator('[name="boxes"]').fill('1');
  await restock.getByRole('button', { name: '确认补货' }).click();
  const notice = page.getByTestId('wellbeing-med-notice');
  await expect(notice).toHaveText('已补货：甲药 原有 还没有记录库存，现有 1 盒 0 颗（共 28 颗）');
  await page.getByRole('button', { name: '盘点 甲药' }).click();
  const count = page.getByTestId('wellbeing-panel-count');
  await count.locator('[name="boxes"]').fill('0');
  await count.locator('[name="pills"]').fill('10');
  await count.getByRole('button', { name: '确认盘点' }).click();
  await expect(notice).toHaveText('已盘点：甲药 原有 1 盒 0 颗（共 28 颗），现有 0 盒 10 颗（共 10 颗）');
});

/** A new dose with two side effects, ready to be saved. */
async function twoEffects(page: Page) {
  await open(page);
  const form = await fillNewDose(page, '示例药物');
  await form.getByLabel(/^吃了几/).fill('1');
  await form.getByRole('button', { name: '头晕', exact: true }).click();
  await form.getByRole('button', { name: '恶心', exact: true }).click();
  return form;
}
const refused = (route: Route) =>
  route.fulfill({
    status: 500,
    contentType: 'application/json',
    body: JSON.stringify({
      data: null,
      error: { code: 'INTERNAL_ERROR', message: '服务暂时不可用', details: [] },
      meta: { request_id: 'ui' },
    }),
  });
const names = (day: Day) => day.symptoms.map((s) => s.symptom).sort();

test('a side effect that fails after the dose was saved keeps the editor, and the retry writes nothing twice', async ({
  page,
}) => {
  const form = await twoEffects(page);
  let attempts = 0;
  await page.route('**/api/v1/me/wellbeing/symptoms', (route) =>
    ++attempts === 2 ? refused(route) : route.continue(),
  );
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('服药记录已保存，但副作用没有全部保存');
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('已重新读取这一天');
  await expect(form).toHaveAttribute('aria-label', '编辑服药记录');
  await expect(form.getByRole('button', { name: '头晕', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(form.getByRole('button', { name: '恶心', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(form).toHaveCount(0);
  const day = await today(page);
  expect(day.doses).toHaveLength(1);
  expect(names(day)).toEqual(['头晕', '恶心'].sort());
});

test('a side effect whose answer was lost is found on the re-read and not written again', async ({ page }) => {
  const form = await twoEffects(page);
  let attempts = 0;
  await page.route('**/api/v1/me/wellbeing/symptoms', async (route) => {
    if (++attempts !== 2) return route.continue();
    await route.fetch();
    await refused(route);
  });
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('服药记录已保存');
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(form).toHaveCount(0);
  expect(attempts).toBe(2);
  expect(names(await today(page))).toEqual(['头晕', '恶心'].sort());
});

test('when the day cannot be re-read either, the next save reads it before writing', async ({ page }) => {
  const form = await twoEffects(page);
  let offline = true;
  let attempts = 0;
  await page.route('**/api/v1/me/wellbeing/symptoms', async (route) => {
    if (++attempts !== 2) return route.continue();
    await route.fetch();
    await refused(route);
  });
  await page.route(`**/api/v1/me/wellbeing/days/${TODAY}`, (route) => (offline ? refused(route) : route.continue()));
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('再次保存前会先重新读取');
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('服务暂时不可用');
  expect(attempts).toBe(2);
  offline = false;
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(form).toHaveCount(0);
  expect(attempts).toBe(2);
  expect(names(await today(page))).toEqual(['头晕', '恶心'].sort());
});

test('the summary lists the dose before a timed side effect, its limits, and the stretch it compares with', async ({
  page,
}) => {
  await open(page);
  const dose = await api<{ id: string }>(page, 'POST', '/api/v1/me/wellbeing/doses', {
    medication_name: '甲药',
    pills: 1,
    taken_at: `${TODAY}T08:00:00+08:00`,
    regimen: 'scheduled',
  });
  await api(page, 'POST', '/api/v1/me/wellbeing/symptoms', {
    entry_date: TODAY,
    dose_id: dose.id,
    symptom: '头晕',
    onset_at: `${TODAY}T09:30:00+08:00`,
    duration_minutes: null,
    affects_daily_life: null,
  });
  await openTab(page, 'report');
  await expect(page.getByTestId('wellbeing-report-summary')).toContainText('2026-11-15 至 2026-11-21');
  const preceding = page.getByTestId('wellbeing-report-preceding');
  await preceding.locator('summary').click();
  await expect(preceding).toContainText('头晕');
  await expect(preceding).toContainText('甲药 · 1 小时 30 分钟前');
  await expect(preceding).toContainText('不代表该药物导致了该症状');
  await expect(page.getByTestId('wellbeing-report-caveats')).toContainText('7 天中有 7 天没有状态记录');
  await expect(page.getByTestId('wellbeing-report-caveats')).toContainText('不构成医学诊断');
});

test('the summary does not claim a comparison when the earlier stretch could not be read', async ({ page }) => {
  await open(page);
  await page.route('**/api/v1/me/wellbeing/report?from=2026-11-15*', refused);
  await openTab(page, 'report');
  await expect(page.getByTestId('wellbeing-report-summary')).toContainText('没有读到前一段的数据');
  await expect(page.getByTestId('wellbeing-report-summary')).not.toContainText('箭头');
});

test('a custom range says what is wrong with it, and exports the three CSV files for the shown range', async ({
  page,
}) => {
  await open(page);
  await openTab(page, 'report');
  await page.getByRole('group', { name: '总结范围' }).getByRole('button', { name: '自定义' }).click();
  const start = page.getByLabel('开始日期', { exact: true });
  await start.fill('2025-11-01');
  await start.blur();
  await expect(page.getByTestId('wellbeing-report-range-error')).toHaveText('最长 366 天，当前选了 393 天。');
  await expect(page.getByRole('button', { name: '查看', exact: true })).toBeDisabled();
  await start.fill('2026-11-01');
  await start.blur();
  await expect(page.getByTestId('wellbeing-report-range-error')).toHaveCount(0);
  await page.getByRole('button', { name: '查看', exact: true }).click();
  await expect(page.getByTestId('wellbeing-report-summary')).toContainText('2026-11-01 至 2026-11-28');
  for (const [button, kind] of [
    ['状态记录 CSV', 'entries'],
    ['服药记录 CSV', 'doses'],
    ['副作用 CSV', 'symptoms'],
  ]) {
    const [download] = await Promise.all([
      page.waitForEvent('download'),
      page.getByRole('button', { name: button }).click(),
    ]);
    expect(download.suggestedFilename()).toBe(`wellbeing-${kind}-2026-11-01_2026-11-28.csv`);
    expect(await readFile(await download.path(), 'utf8')).toContain('日期');
  }
});

test('trends: each range has five charts with a day-by-day table that keeps the gaps', async ({ page }) => {
  await open(page);
  await api(page, 'PUT', `/api/v1/me/wellbeing/days/${TODAY}/entry`, { mood: 7, sleep_wakeups: 0, based_on: null });
  await openTab(page, 'trends');
  const summary = page.getByTestId('wellbeing-trend-summary');
  for (const range of [14, 30, 7]) {
    await page.getByRole('button', { name: `近 ${range} 天` }).click();
    await expect(summary).toContainText(`${range} 天中有 1 天填写了状态`);
    for (const kind of ['mood', 'anxiety', 'energy_focus', 'functioning', 'sleep']) {
      await expect(page.getByTestId(`wellbeing-chart-${kind}`).locator('tbody tr')).toHaveCount(range);
    }
  }
  const rows = page.getByTestId('wellbeing-chart-mood').locator('tbody tr');
  await expect(rows.first().locator('td')).toContainText('当天没有记录');
  await expect(rows.last().locator('td')).toHaveText('7');
  // A range that fails to load leaves the earlier answer labelled as what it is.
  await page.route('**/api/v1/me/wellbeing/trends?days=30', refused);
  await page.getByRole('button', { name: '近 30 天' }).click();
  await expect(page.getByTestId('wellbeing-trends-error')).toContainText('服务暂时不可用');
  await expect(summary).toContainText('7 天中有 1 天填写了状态');
});

/** Opts in and uploads synthetic daily aggregates, standing in for the Android app. */
async function upload(page: Page, count: number) {
  await api(page, 'PATCH', '/api/v1/me/health-sync/settings', { enabled: true });
  const items = Array.from({ length: count }, (_, i) => ({
    summary_date: new Date(Date.parse(`${TODAY}T00:00:00Z`) - i * 86400000).toISOString().slice(0, 10),
    timezone: 'Asia/Shanghai',
    steps: i === 0 ? 0 : 8000 + i,
    sleep_minutes: 445,
    ...(i === 0 ? { resting_heart_rate_bpm: 54, weight_kg: 61.5 } : {}),
  }));
  for (let at = 0; at < items.length; at += 31)
    await api(page, 'PUT', '/api/v1/me/health-sync/days', { items: items.slice(at, at + 31) });
}
const openDevice = async (page: Page) => {
  await page.getByTestId('wellbeing-tab-device').click();
  await expect(page.getByTestId('wellbeing-device-data')).toBeVisible();
};

test('device summaries: nothing uploaded is said plainly, with no made-up figures', async ({ page }) => {
  await open(page);
  await openDevice(page);
  await expect(page.getByTestId('wellbeing-device-empty')).toContainText('还没有上传过健康汇总');
  await expect(page.getByTestId('wellbeing-device-state')).toHaveText('上传已关闭 · 已保存 0 天');
  await expect(page.getByTestId('wellbeing-device-day')).toHaveCount(0);
});

test('device summaries are read-only, show only what was uploaded and page back through older days', async ({
  page,
}) => {
  await open(page);
  await upload(page, 33);
  const writes: string[] = [];
  page.on('request', (request) => {
    if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
  });
  await openDevice(page);
  const days = page.getByTestId('wellbeing-device-day');
  await expect(days).toHaveCount(30);
  const latest = days.first();
  await expect(latest).toContainText('步数 0 步');
  await expect(latest.locator('dl')).toContainText('61.5 kg');
  await expect(latest.locator('dl')).toContainText('7 小时 25 分');
  await expect(latest.locator('dl .ledger-row')).toHaveCount(4);
  await expect(latest.locator('dl')).not.toContainText('血氧');
  await days.nth(1).locator('summary').click();
  await expect(days.nth(1).locator('dl .ledger-row')).toHaveCount(2);
  await page.getByRole('button', { name: '显示更早的日期' }).click();
  await expect(days).toHaveCount(33);
  await expect(page.getByRole('button', { name: '显示更早的日期' })).toHaveCount(0);
  const view = page.getByTestId('wellbeing-device-data');
  await expect(view.getByRole('button')).toHaveCount(0);
  await expect(view.locator('input, select, textarea')).toHaveCount(0);
  await expect(view.getByRole('link', { name: '管理上传与删除' })).toHaveAttribute(
    'href',
    '/settings/preferences#device-health',
  );
  expect(writes).toEqual([]);
});

test('device summaries: a failed read can be retried, and an ended session leaves nothing on screen', async ({
  page,
}) => {
  await open(page);
  await upload(page, 2);
  await page.route('**/api/v1/me/health-sync/days?*', refused);
  await openDevice(page);
  await expect(page.getByTestId('wellbeing-device-error')).toContainText('服务暂时不可用');
  await page.unroute('**/api/v1/me/health-sync/days?*');
  await page.getByRole('button', { name: '重试读取设备健康汇总' }).click();
  await expect(page.getByTestId('wellbeing-device-day')).toHaveCount(2);

  await openTab(page, 'trends');
  await page.route('**/api/v1/me/health-sync/**', (route) => route.fulfill({ status: 401, json: {} }));
  await page.getByTestId('wellbeing-tab-device').click();
  await expect(page).toHaveURL(/\/admin/);
});

const VIEWPORTS = [
  [1440, 900],
  [768, 1024],
  [390, 844],
] as const;

test('the new views fit three viewports in light and dark without overflow or console errors', async ({ page }) => {
  test.setTimeout(240_000);
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (message) => {
    if (message.type() === 'error') errors.push(message.text());
  });
  await page.setViewportSize({ width: 1440, height: 900 });
  await open(page);
  await seed(page, 14);
  const timed = await today(page);
  await api(page, 'POST', '/api/v1/me/wellbeing/symptoms', {
    entry_date: TODAY,
    dose_id: timed.doses[0].id,
    symptom: '很长很长很长的副作用名称很长很长很长很长',
    onset_at: `${TODAY}T09:30:00+08:00`,
    duration_minutes: null,
    affects_daily_life: null,
  });
  await upload(page, 5);
  await page.reload();
  await expect(page.getByTestId('wellbeing-status')).toBeAttached();

  const shoot = async (name: string, ready: () => Promise<void>, fullPage = true) => {
    for (const [width, height] of VIEWPORTS) {
      for (const theme of ['light', 'dark'] as const) {
        await page.setViewportSize({ width, height });
        await setTheme(page, theme);
        await ready();
        await settle(page);
        await expect.poll(() => noOverflow(page), `${name} overflow at ${width} ${theme}`).toBe(true);
        await capture(page, `after-parity-${name}-${width}-${theme}`, fullPage);
      }
    }
  };
  const visible = (id: string) => async () => {
    await expect(page.getByTestId(id).first()).toBeVisible();
  };

  await openDevice(page);
  await shoot('device', visible('wellbeing-device-day'));
  await openTab(page, 'medications');
  await page.getByRole('button', { name: '给 甲药 补货' }).click();
  await page.getByTestId('wellbeing-panel-restock').locator('[name="boxes"]').fill('1');
  await page.getByRole('button', { name: '确认补货' }).click();
  await expect(page.getByTestId('wellbeing-panel-restock')).toHaveCount(0);
  await shoot('medications', visible('wellbeing-med-notice'));
  await openTab(page, 'trends');
  await shoot('trends', visible('wellbeing-trend-summary'));
  await openTab(page, 'report');
  await page.getByTestId('wellbeing-report-preceding').locator('summary').click();
  await shoot('report', visible('wellbeing-report-caveats'));

  await openTab(page, 'today');
  await page.getByTestId('wellbeing-add-dose').click();
  const form = page.getByTestId('wellbeing-dose-form');
  await form.getByRole('button', { name: '按剂量' }).click();
  await shoot('dose-by-amount', visible('wellbeing-dose-form'), false);
  expect(errors).toEqual([]);
});
