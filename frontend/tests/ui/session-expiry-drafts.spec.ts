import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner, sampleActivity, uiOrigin } from '../fixtures/activities';
import { openAccountMenu, openGoalPanel } from '../fixtures/top-navigation';

const OWNER_EMAIL = 'runner.with.a.long.email.address@example.com';
const OWNER_PASSWORD = 'Synthetic-ui-password-2026';
const OWNER_ID = '00000000-0000-4000-8000-000000000001';
const sessionCookie = { name: 'run_session', value: 'ui-runner', domain: '127.0.0.1', path: '/' };

async function signInViaForm(page: Page, email: string, password: string) {
  await page.getByLabel('邮箱', { exact: true }).fill(email);
  await page.getByLabel('密码', { exact: true }).fill(password);
  await page.getByRole('button', { name: '登录', exact: true }).click();
}

async function listDraftKeys(page: Page) {
  return page.evaluate(() => {
    const keys: string[] = [];
    for (let index = 0; index < sessionStorage.length; index++) {
      const key = sessionStorage.key(index);
      if (key && key.startsWith('runnote:session-draft:')) keys.push(key);
    }
    return keys;
  });
}

/** Writes a session draft the way `saveSessionDraft` does (same key prefix and envelope). */
async function seedDraft(page: Page, key: string, data: unknown) {
  await page.evaluate(
    ({ key, data, userId }) =>
      sessionStorage.setItem(
        `runnote:session-draft:${key}`,
        JSON.stringify({ v: 1, userId, savedAt: Date.now(), data }),
      ),
    { key, data, userId: OWNER_ID },
  );
}

/** Another tab or device saves the same wellbeing day through the API (same synthetic store). */
async function saveDayElsewhere(page: Page, day: string, body: Record<string, unknown>) {
  return page.evaluate(
    async ({ day, body }) => {
      const { csrf_token } = (await (await fetch('/api/v1/auth/csrf')).json()).data;
      const response = await fetch(`/api/v1/me/wellbeing/days/${day}/entry`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf_token },
        body: JSON.stringify(body),
      });
      return { status: response.status, body: await response.json() };
    },
    { day, body },
  );
}

test('admin login page explains expired sessions even without a next parameter (RN195-04)', async ({ page }, info) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/admin?reason=expired');
  await expect(page.getByText('请登录后继续。会话可能已过期或身份已发生变化。')).toBeVisible();
  await page.screenshot({ path: info.outputPath('rn195-04-admin-expired-notice-390.png') });
});

test('wellbeing note survives session expiry, returns to /wellbeing, and saves cleanly (RN195-04)', async ({
  page,
}, info) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await loginRunner(page);
  await page.goto('/wellbeing');

  const noteField = page.getByRole('textbox', { name: '当日备注', exact: true });
  await expect(noteField).toBeVisible();
  const noteText = '今天早晨做了十公里轻松跑，呼吸节奏很稳，晚上睡眠质量也不错，记下来方便复盘。';
  await noteField.fill(noteText);

  await page.context().clearCookies();
  await page.getByRole('button', { name: '保存今日状态', exact: true }).click();

  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  await expect(page.getByText('请登录后继续。会话可能已过期或身份已发生变化。')).toBeVisible();

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByTestId('wellbeing-draft-restored')).toBeVisible();
  await expect(page.getByRole('textbox', { name: '当日备注', exact: true })).toHaveValue(noteText);
  await page.screenshot({ path: info.outputPath('rn195-04-wellbeing-restored-390.png') });

  await page.getByRole('button', { name: '保存今日状态', exact: true }).click();
  await expect(page.getByText('已保存', { exact: true })).toBeVisible();
  await expect(page.getByTestId('wellbeing-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('running goals in /settings/preferences survive session expiry, return with next, and save (RN195-04)', async ({
  page,
}, info) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await loginRunner(page);
  await page.goto('/settings/preferences');

  const weekInput = page.getByRole('textbox', { name: '每周目标', exact: true });
  const monthInput = page.getByRole('textbox', { name: '每月目标', exact: true });
  await expect(weekInput).toBeEnabled();
  await weekInput.fill('36.5');
  await monthInput.fill('140');

  await page.context().clearCookies();
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();

  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fsettings%2Fpreferences$/);
  await expect(page.getByText('请登录后继续。会话可能已过期或身份已发生变化。')).toBeVisible();

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/settings\/preferences$/);
  await expect(page.getByTestId('goals-draft-restored')).toBeVisible();
  await expect(page.getByRole('textbox', { name: '每周目标', exact: true })).toHaveValue('36.5');
  await expect(page.getByRole('textbox', { name: '每月目标', exact: true })).toHaveValue('140');
  await page.screenshot({ path: info.outputPath('rn195-04-preferences-restored-390.png') });

  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByText('跑量目标已保存并同步。')).toBeVisible();
  await expect(page.getByTestId('goals-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('activity edit form survives session expiry, reopens editor on return, and saves cleanly (RN195-04)', async ({
  page,
}, info) => {
  const state = await installActivities(page);
  let forcePatch401 = false;
  await page.route(`**/api/v1/activities/${sampleActivity.id}`, async (route) => {
    if (route.request().method() === 'PATCH' && forcePatch401) {
      return route.fulfill({
        status: 401,
        json: { data: null, error: { code: 'AUTH_REQUIRED', message: '登录已过期' } },
      });
    }
    return route.fallback();
  });

  await loginRunner(page);
  const detailPath = `/activities/${sampleActivity.id}`;
  await page.goto(detailPath);
  await expect(page.getByRole('heading', { level: 1, name: sampleActivity.title })).toBeVisible();

  await page.getByRole('button', { name: '编辑记录', exact: true }).click();
  await page.getByLabel('标题', { exact: true }).fill('秋日清晨河畔 10K');
  await page.getByLabel('分类', { exact: true }).fill('节奏跑');
  await page.getByLabel('标签', { exact: true }).fill('河畔, 晨跑');
  await page.getByLabel('备注', { exact: true }).fill('会话过期前写下的活动复盘备注');

  forcePatch401 = true;
  await page.context().clearCookies();
  await page.getByRole('button', { name: '保存修改', exact: true }).click();

  await expect(page).toHaveURL(new RegExp(`/admin\\?reason=expired&next=${encodeURIComponent(detailPath)}$`));
  await expect(page.getByText('请登录后继续。会话可能已过期或身份已发生变化。')).toBeVisible();

  forcePatch401 = false;
  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(new RegExp(`${detailPath}$`));

  await expect(page.getByTestId('activity-edit-draft-restored')).toBeVisible();
  await expect(page.getByLabel('标题', { exact: true })).toHaveValue('秋日清晨河畔 10K');
  await expect(page.getByLabel('分类', { exact: true })).toHaveValue('节奏跑');
  await expect(page.getByLabel('标签', { exact: true })).toHaveValue('河畔, 晨跑');
  await expect(page.getByLabel('备注', { exact: true })).toHaveValue('会话过期前写下的活动复盘备注');
  await page.screenshot({ path: info.outputPath('rn195-04-activity-edit-restored-1440.png') });

  await page.getByRole('button', { name: '保存修改', exact: true }).click();
  await expect(page.getByRole('heading', { level: 1, name: '秋日清晨河畔 10K' })).toBeVisible();
  await expect(page.getByTestId('activity-edit-draft-restored')).toHaveCount(0);
  expect(state.writes.some((write) => write.method === 'PATCH')).toBe(true);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('drafts are never restored across different accounts and never store passwords (RN195-04)', async ({ page }) => {
  await loginRunner(page);
  const otherUsername = `draft_other_${Date.now().toString(36)}`;
  const otherEmail = `${otherUsername}@example.com`;
  const otherPassword = 'Other-Account-Password-2026';

  const created = await page.request.post(`${uiOrigin()}/api/v1/admin/users`, {
    headers: { Origin: uiOrigin(), 'X-CSRF-Token': 'ui-csrf' },
    data: {
      email: otherEmail,
      username: otherUsername,
      display_name: '另一位跑者',
      timezone: 'Asia/Shanghai',
      password: otherPassword,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(created.status()).toBe(201);

  // Account A writes a wellbeing note and hits session expiry.
  await page.goto('/wellbeing');
  const secretNote = '仅账号A可见的私密草稿内容';
  await page.getByRole('textbox', { name: '当日备注', exact: true }).fill(secretNote);
  await page.context().clearCookies();
  await page.getByRole('button', { name: '保存今日状态', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);

  expect((await listDraftKeys(page)).length).toBeGreaterThan(0);

  await seedDeletedEditors(page);
  expect(await listDraftKeys(page)).toEqual(
    expect.arrayContaining([
      'runnote:session-draft:wellbeing-medications',
      `runnote:session-draft:wellbeing-dose:${today()}`,
    ]),
  );

  // Account B signs in on the same browser tab: Account A's draft MUST be discarded and never shown.
  await signInViaForm(page, otherEmail, otherPassword);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByRole('textbox', { name: '当日备注', exact: true })).toHaveValue('');
  await expect(page.getByTestId('wellbeing-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);

  await expect(page.getByTestId('wellbeing-event-error')).toHaveCount(0);
  await expect(page.getByTestId('wellbeing-dose-form')).toHaveCount(0);

  // Profile form saves non-sensitive bio draft on 401, and never stores password fields in sessionStorage.
  await page.goto('/settings');
  await page.getByLabel('个人简介', { exact: true }).fill('更新后的非敏感简介');
  await page.getByRole('button', { name: '修改密码', exact: true }).click();
  const typedPassword = 'Never-Persist-This-Password-2026';
  await page.getByLabel('当前密码', { exact: true }).fill(typedPassword);
  await page.getByLabel('新密码（至少 12 位）', { exact: true }).fill('Another-Secret-Password-2026');
  await page.keyboard.press('Escape');

  // Only the save answers 401: clearing cookies here would let the layout's identity check race the click.
  await page.route('**/api/v1/me', (route) =>
    route.request().method() === 'PATCH'
      ? route.fulfill({ status: 401, json: { data: null, error: { code: 'AUTH_REQUIRED', message: '登录已过期' } } })
      : route.fallback(),
  );
  await page.getByRole('button', { name: '保存个人资料', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fworkspace%2Fsettings$/);

  const rawStorageDump = await page.evaluate(() =>
    Array.from({ length: sessionStorage.length }, (_, index) => {
      const key = sessionStorage.key(index)!;
      return `${key}=${sessionStorage.getItem(key) ?? ''}`;
    }).join('\n'),
  );
  expect(rawStorageDump).toContain('更新后的非敏感简介');
  expect(rawStorageDump).not.toContain(typedPassword);
  expect(rawStorageDump).not.toContain('Another-Secret-Password-2026');
});

test('a restored wellbeing draft never silently overwrites a newer save from another device', async ({
  page,
}, info) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await loginRunner(page);
  await page.goto('/wellbeing');
  const editor = page.getByTestId('wellbeing-editor');
  const day = (await editor.getAttribute('data-day'))!;
  expect(day).toMatch(/^\d{4}-\d{2}-\d{2}$/);
  // A saved version exists before the session runs out.
  expect((await saveDayElsewhere(page, day, { note: '设备A早上保存的版本', based_on: null })).status).toBe(200);
  await page.reload();
  const noteField = page.getByRole('textbox', { name: '当日备注', exact: true });
  await expect(noteField).toHaveValue('设备A早上保存的版本');

  const draftNote = '会话过期前在这台设备上写的草稿';
  await noteField.fill(draftNote);
  await page.context().clearCookies();
  await page.getByRole('button', { name: '保存今日状态', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);

  // Meanwhile another device saves the same day (the session cookie is still valid on the server).
  await page.context().addCookies([sessionCookie]);
  const current = await page.evaluate(
    async (day) => (await (await fetch(`/api/v1/me/wellbeing/days/${day}`)).json()).data.entry,
    day,
  );
  const newer = await saveDayElsewhere(page, day, { note: '另一台设备稍后保存的版本', based_on: current.updated_at });
  expect(newer.status).toBe(200);

  await page.goto('/wellbeing');
  await expect(noteField).toHaveValue(draftNote);
  const conflict = page.getByTestId('wellbeing-conflict');
  await expect(conflict).toContainText('这一天的记录已在其他页面或设备更新');
  await expect(page.getByTestId('wellbeing-draft-restored')).toHaveCount(0);
  await conflict.scrollIntoViewIfNeeded();
  await page.screenshot({ path: info.outputPath('wellbeing-stale-draft-390.png') });

  // Saving the stale draft is refused by the server (based_on is the draft's original version).
  const refused = page.waitForResponse(
    (response) => response.url().endsWith(`/days/${day}/entry`) && response.request().method() === 'PUT',
  );
  await page.getByRole('button', { name: '保存今日状态', exact: true }).click();
  const response = await refused;
  expect(response.status()).toBe(409);
  expect(JSON.parse(response.request().postData()!).based_on).toBe(current.updated_at);
  await expect(conflict).toContainText('为避免覆盖，没有保存');
  const stored = await page.evaluate(
    async (day) => (await (await fetch(`/api/v1/me/wellbeing/days/${day}`)).json()).data.entry,
    day,
  );
  expect(stored.note).toBe('另一台设备稍后保存的版本');

  // Reloading the latest version drops the draft so it is not restored again.
  await conflict.getByRole('button', { name: '重新读取', exact: true }).click();
  await expect(noteField).toHaveValue('另一台设备稍后保存的版本');
  await expect(conflict).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
  await page.reload();
  await expect(noteField).toHaveValue('另一台设备稍后保存的版本');
  await expect(conflict).toHaveCount(0);
});

for (const trigger of ['focus', 'visibilitychange'] as const) {
  test(`layout ${trigger} check keeps the wellbeing draft and returns with next after expiry`, async ({ page }) => {
    await loginRunner(page);
    await page.goto('/wellbeing');
    await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
    const noteField = page.getByRole('textbox', { name: '当日备注', exact: true });
    const noteText = `${trigger} 检查前写下的备注`;
    await noteField.fill(noteText);

    await page.context().clearCookies();
    await page.evaluate((trigger) => {
      if (trigger === 'focus') window.dispatchEvent(new Event('focus'));
      else document.dispatchEvent(new Event('visibilitychange'));
    }, trigger);
    await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
    expect(await listDraftKeys(page)).toHaveLength(1);

    await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
    await expect(page).toHaveURL(/\/wellbeing$/);
    await expect(page.getByTestId('wellbeing-draft-restored')).toBeVisible();
    await expect(noteField).toHaveValue(noteText);
  });
}

test('layout focus check on a public page keeps an open activity edit and returns to it', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  const detailPath = `/activities/${sampleActivity.id}`;
  await page.goto(detailPath);
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  await page.getByRole('button', { name: '编辑记录', exact: true }).click();
  await page.getByLabel('备注', { exact: true }).fill('切走前写到一半的备注');

  await page.context().clearCookies();
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page).toHaveURL(new RegExp(`/admin\\?reason=expired&next=${encodeURIComponent(detailPath)}$`));

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(new RegExp(`${detailPath}$`));
  await expect(page.getByTestId('activity-edit-draft-restored')).toBeVisible();
  await expect(page.getByLabel('备注', { exact: true })).toHaveValue('切走前写到一半的备注');
});

test('layout focus check on a public page without edits reloads in place instead of forcing a login', async ({
  page,
}) => {
  await installActivities(page);
  await loginRunner(page);
  await page.goto(`/activities/${sampleActivity.id}`);
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  await expect(page.getByRole('button', { name: '编辑记录', exact: true })).toBeVisible();

  await page.context().clearCookies();
  const reloaded = page.waitForEvent('load');
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await reloaded;
  await expect(page).toHaveURL(new RegExp(`/activities/${sampleActivity.id}$`));
  await expect(page.getByRole('heading', { level: 1, name: sampleActivity.title })).toBeVisible();
  await expect(page.getByRole('button', { name: '编辑记录', exact: true })).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

async function resumeWellbeing(page: Page) {
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  await page.context().clearCookies();
  await page.reload();
  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByTestId('wellbeing-status')).toBeVisible();
}

for (const tab of ['DayEditor', 'History', 'Medications', 'Trends', 'SideEffects', 'Report']) {
  test(`standalone ${tab} delegates 401 or redirects when no handler is supplied`, async ({ page }) => {
    await page.goto('/admin');
    await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
    await page.route('**/api/v1/me/wellbeing/**', (route) => route.fulfill({ status: 401, json: {} }));
    const mount = (withCallback: boolean) =>
      page.evaluate(
        async ({ tab, withCallback }) => {
          // Mount against the dev server's active Svelte runtime so no production test route is needed.
          const runtime = performance
            .getEntriesByType('resource')
            .find((r) => new URL(r.name).pathname.endsWith('/svelte.js'))!;
          const { mount } = await import(runtime.name);
          const { default: Component } = await import(`/src/lib/components/Wellbeing${tab}.svelte`);
          const target = document.createElement('div');
          document.body.append(target);
          const today = '2026-11-28';
          mount(Component, {
            target,
            props: {
              today,
              day: today,
              timezone: 'Asia/Shanghai',
              onrequestswitch: () => true,
              series: [{ date: today, symptom_count: 0 }],
              ...(withCallback ? { onauthrequired: () => (target.dataset.expired = 'true') } : {}),
            },
          });
        },
        { tab, withCallback },
      );
    await mount(true);
    await expect(page.locator('[data-expired="true"]')).toHaveCount(1);
    await expect(page).toHaveURL(/\/admin$/);
    await mount(false);
    await expect(page).toHaveURL(/\/admin\?reason=expired$/);
  });
}

for (const path of ['days?*', 'symptom-names', 'medications']) {
  test(`History preserves a dirty day when ${path} expires`, async ({ page }) => {
    await loginRunner(page);
    const held = Promise.withResolvers<void>();
    await page.route(
      `**/api/v1/me/wellbeing/${path}`,
      async (route) => {
        await held.promise;
        await route.fulfill({ status: 401, json: {} });
      },
      { times: 1 },
    );
    await page.goto('/wellbeing?tab=history');
    await expect(page).toHaveURL(/\/wellbeing$/);
    // Today can still be sliding out while History already shows its own day editor.
    const history = page.getByTestId('wellbeing-history');
    const day = history.getByTestId('wellbeing-day').first();
    await day.click();
    const note = history.getByRole('textbox', { name: '当日备注', exact: true });
    await note.fill('历史记录未保存');
    held.resolve();
    await resumeWellbeing(page);
    await page.getByTestId('wellbeing-tab-history').click();
    await day.click();
    await expect(history.getByTestId('wellbeing-draft-restored')).toBeVisible();
    await expect(note).toHaveValue('历史记录未保存');
  });
}

test('overlapping calendar and editor 401s keep all mounted drafts once and redirect once', async ({ page }) => {
  await loginRunner(page);
  let redirects = 0;
  page.on('request', (req) => {
    if (req.isNavigationRequest() && req.url().includes('/admin?reason=expired')) redirects++;
  });
  // Complete both fetches in the same turn before either redirect can unload the document.
  await page.addInitScript(() => {
    const original = window.fetch;
    if (location.search !== '?tab=history') return;
    window.fetch = async (input, init) => {
      if (/\/wellbeing\/(days\?|symptom-names$)/.test(String(input))) {
        sessionStorage.heldRequests = String(Number(sessionStorage.heldRequests ?? 0) + 1);
        await new Promise((resolve) => window.addEventListener('expire-both', resolve, { once: true }));
        return new Response('{}', { status: 401 });
      }
      return original(input, init);
    };
  });
  await page.goto('/wellbeing?tab=history');
  await expect(page).toHaveURL(/\/wellbeing$/);
  await page.getByTestId('wellbeing-day').first().click();
  const note = page.getByTestId('wellbeing-history').getByRole('textbox', { name: '当日备注', exact: true });
  await note.fill('历史备注');
  await page.getByTestId('wellbeing-add-dose').click();
  const dose = page.getByTestId('wellbeing-dose-form');
  await dose.getByLabel('药物名称').fill('过期前填写');
  await dose.getByLabel('其他副作用（可选）').fill('未提交的反应');
  await page.evaluate(async () => {
    const path = '/src/lib/session-draft.ts';
    const { registerSessionDraftKeeper } = await import(path);
    registerSessionDraftKeeper(() => {
      sessionStorage.keeperCalls = String(Number(sessionStorage.keeperCalls ?? 0) + 1);
      return true;
    });
  });
  expect(await page.evaluate(() => sessionStorage.heldRequests)).toBe('2');
  await page.evaluate(() => window.dispatchEvent(new Event('expire-both')));
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  expect(redirects).toBe(1);
  expect(await page.evaluate(() => sessionStorage.keeperCalls)).toBe('1');
  expect(await listDraftKeys(page)).toHaveLength(2);
  await resumeWellbeing(page);
  await page.getByTestId('wellbeing-tab-history').click();
  await page.getByTestId('wellbeing-day').first().click();
  await expect(dose.getByLabel('药物名称')).toHaveValue('过期前填写');
  await expect(dose.getByLabel('其他副作用（可选）')).toHaveValue('未提交的反应');
  await dose.getByRole('button', { name: '取消' }).click();
  await expect(note).toHaveValue('历史备注');
  expect(await listDraftKeys(page)).toHaveLength(1);
});

test('medication form survives a write 401 and clears after saving', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/wellbeing?tab=medications');
  await expect(page).toHaveURL(/\/wellbeing$/);
  await page.getByTestId('wellbeing-add-medication').click();
  const form = page.getByTestId('wellbeing-medication-form');
  await form.getByLabel('药物名称').fill('未保存药物');
  await form.getByLabel('添加副作用').fill('示例反应');
  expect(await listDraftKeys(page)).toEqual([]);
  await page.context().clearCookies();
  await form.getByRole('button', { name: '保存药物' }).click();
  await resumeWellbeing(page);
  await page.getByTestId('wellbeing-tab-medications').click();
  await expect(form.getByLabel('药物名称')).toHaveValue('未保存药物');
  await expect(form.getByTestId('wellbeing-effect-tag')).toContainText('示例反应');
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toMatch(/未保存药物|示例反应/);
  await form.getByRole('button', { name: '保存药物' }).click();
  await expect(page.getByTestId('wellbeing-medication')).toHaveCount(1);
  expect(await listDraftKeys(page)).toEqual([]);
});

for (const [tab, path] of [
  ['medications', 'medications'],
  ['trends', 'trends?*'],
  ['trends', 'days/*'],
  ['report', 'report?*'],
  ['report', 'report.csv?*'],
]) {
  test(`an outgoing ${tab} 401 from ${path} preserves the active editor`, async ({ page }) => {
    await loginRunner(page);
    const held = Promise.withResolvers<void>();
    const pending = page.waitForRequest(`**/api/v1/me/wellbeing/${path}`);
    await page.route(
      `**/api/v1/me/wellbeing/${path}`,
      async (route) => {
        await held.promise;
        await route.fulfill({ status: 401, json: {} });
      },
      { times: 1 },
    );
    await page.goto(`/wellbeing?tab=${tab}`);
    await expect(page).toHaveURL(/\/wellbeing$/);
    if (path.startsWith('report.csv')) await page.getByRole('button', { name: '状态记录 CSV' }).click();
    await pending;
    if (path === 'days/*') {
      await expect(page.locator('[data-testid^="wellbeing-chart-"] .chart[data-ready="true"]').first()).toBeAttached();
    }
    await page
      .getByTestId('wellbeing-page')
      .locator('.pane')
      .first()
      .evaluate((pane) => {
        pane.addEventListener('outrostart', () => queueMicrotask(() => pane.getAnimations().forEach((a) => a.pause())));
      });
    await page.getByTestId('wellbeing-tab-today').click();
    const note = page.getByRole('textbox', { name: '当日备注', exact: true });
    await note.fill('切回后填写');
    held.resolve();
    await resumeWellbeing(page);
    await expect(note).toHaveValue('切回后填写');
  });
}

test('a side-effect 401 keeps the saved dose id and the independent day draft exactly once', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/wellbeing');
  const note = page.getByRole('textbox', { name: '当日备注', exact: true });
  await note.fill('保留当日备注');
  await page.getByTestId('wellbeing-add-dose').click();
  const dose = page.getByTestId('wellbeing-dose-form');
  await dose.getByLabel('药物名称').fill('合成药物');
  await dose.getByLabel(/^吃了几/).fill('1.5');
  await dose.getByLabel('其他副作用（可选）').fill('合成反应');
  await page.route('**/api/v1/me/wellbeing/symptoms', (route) => route.fulfill({ status: 401, json: {} }), {
    times: 1,
  });
  await page.evaluate(() => {
    const set = Storage.prototype.setItem;
    Storage.prototype.setItem = function (key, value) {
      if (key.startsWith('runnote:session-draft:')) {
        set.call(sessionStorage, 'draftWrites', String(Number(sessionStorage.draftWrites ?? 0) + 1));
      }
      set.call(this, key, value);
    };
  });
  await dose.getByRole('button', { name: '保存服药' }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  expect(await listDraftKeys(page)).toHaveLength(2);
  expect(await page.evaluate(() => sessionStorage.draftWrites)).toBe('2');
  expect(await page.evaluate(() => JSON.stringify(localStorage))).not.toMatch(/合成药物|合成反应|保留当日备注/);
  // Only the symptom request expired. Reuse the session to retain the posted dose in the synthetic store.
  await page.goto('/wellbeing');
  await expect(dose.getByLabel('其他副作用（可选）')).toHaveValue('合成反应');
  await expect(dose.getByLabel(/^吃了几/)).toHaveValue('1.5');
  await dose.getByRole('button', { name: '保存修改' }).click();
  await expect(dose).toHaveCount(0);
  await expect(note).toHaveValue('保留当日备注');
  expect(await listDraftKeys(page)).toHaveLength(1);
  const date = await page.getByTestId('wellbeing-editor').getAttribute('data-day');
  const day = (await (await page.request.get(`/api/v1/me/wellbeing/days/${date}`)).json()).data;
  expect(day.doses).toHaveLength(1);
  expect(day.symptoms).toMatchObject([{ dose_id: day.doses[0].id, symptom: '合成反应' }]);
});

test('expiry during the first stock count resumes only the count, never creates another medicine', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/wellbeing?tab=medications');
  await expect(page).toHaveURL(/\/wellbeing$/);
  await page.getByTestId('wellbeing-add-medication').click();
  const form = page.getByTestId('wellbeing-medication-form');
  await form.getByLabel('药物名称').fill('盘点示例');
  await form.getByLabel('每盒几颗').fill('20');
  await form.getByLabel('现有几盒').fill('2');
  await page.route(
    '**/api/v1/me/wellbeing/medications/*/stock/count',
    (route) => route.fulfill({ status: 401, json: {} }),
    { times: 1 },
  );
  await form.getByRole('button', { name: '保存药物' }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  await page.goto('/wellbeing?tab=medications');
  const panel = page.getByTestId('wellbeing-panel-count');
  await expect(panel.getByLabel('盒数')).toHaveValue('2');
  await panel.getByRole('button', { name: '确认盘点' }).click();
  await expect(page.getByTestId('wellbeing-med-notice')).toContainText('已盘点');
  await expect(page.getByTestId('wellbeing-medication')).toHaveCount(1);
  expect(await listDraftKeys(page)).toEqual([]);
});

const wellbeingApi = '/api/v1/me/wellbeing';
const writeHeaders = { Origin: uiOrigin(), 'X-CSRF-Token': 'ui-csrf' };
const medicationTab = '/wellbeing?tab=medications';
const medicineName = '示例甲';
const doseDraft = (medicationId: string, id: string | null = null) => ({
  id,
  medicationId,
  name: medicineName,
  pills: '2',
  custom: false,
  byAmount: false,
  amount: '',
  amountUnit: 'mg',
  stale: false,
  time: '00:00',
  regimen: 'scheduled',
  note: '待保存修改',
  effects: [],
  other: '',
});
const today = () => new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Shanghai' }).format(new Date());

async function createMedicine(page: Page, name = medicineName): Promise<string> {
  const response = await page.request.post(`${wellbeingApi}/medications`, {
    headers: writeHeaders,
    data: { name, pills_per_box: 20, default_pills: 1 },
  });
  expect(response.status()).toBe(201);
  return (await response.json()).data.id;
}

for (const listFirst of [true, false]) {
  test(`a restored dose detaches a deleted medicine (${listFirst ? 'empty list first' : 'day first, another medicine remains'})`, async ({
    page,
  }) => {
    await loginRunner(page);
    const id = await createMedicine(page);
    const date = today();
    const saved = await page.request.post(`${wellbeingApi}/doses`, {
      headers: writeHeaders,
      data: { medication_id: id, medication_name: medicineName, pills: 1, taken_at: `${date}T00:00:00+08:00` },
    });
    expect(saved.status()).toBe(201);
    const doseId = (await saved.json()).data.id;
    await seedDraft(page, `wellbeing-dose:${date}`, doseDraft(id, doseId));
    expect((await page.request.delete(`${wellbeingApi}/medications/${id}`, { headers: writeHeaders })).ok()).toBe(true);
    if (!listFirst) await createMedicine(page, '示例乙');

    // Exercise both orders of the independent day and medication requests.
    const held = Promise.withResolvers<void>();
    const first = page.waitForResponse(`**${wellbeingApi}/${listFirst ? 'medications' : 'days/*'}`);
    await page.route(
      `**${wellbeingApi}/${listFirst ? 'days/*' : 'medications'}`,
      async (route) => {
        await held.promise;
        await route.continue();
      },
      { times: 1 },
    );
    await page.goto('/wellbeing');
    const form = page.getByTestId('wellbeing-dose-form');
    await (await first).finished();
    if (!listFirst) await expect(form).toBeVisible();
    held.resolve();
    if (!listFirst) await expect(form.getByRole('button', { name: '示例乙' })).toBeVisible();
    await expect(form.getByLabel('药物名称')).toHaveValue(medicineName);
    await form.getByLabel('药物名称').fill('保留自填名称');
    const patch = page.waitForRequest(`**${wellbeingApi}/doses/${doseId}`);
    await form.getByRole('button', { name: '保存修改' }).click();
    expect((await patch).postDataJSON()).toMatchObject({
      medication_id: null,
      medication_name: '保留自填名称',
      pills: 2,
      note: '待保存修改',
    });
    await expect(form).toHaveCount(0);
    await expect(page.getByTestId('wellbeing-dose')).toContainText('保留自填名称');
    expect(await listDraftKeys(page)).toEqual([]);
  });
}

test('a restored create survives a symptom 503 and reload without a second dose or stock deduction', async ({
  page,
}) => {
  await loginRunner(page);
  const id = await createMedicine(page);
  const counted = await page.request.post(`${wellbeingApi}/medications/${id}/stock/count`, {
    headers: writeHeaders,
    data: { boxes: 1, pills: 0 },
  });
  expect(counted.ok()).toBe(true);
  const date = today();
  await seedDraft(page, `wellbeing-dose:${date}`, { ...doseDraft(id), other: '示例反应' });
  await page.route(`**${wellbeingApi}/symptoms`, (route) => route.fulfill({ status: 503, json: {} }), { times: 1 });
  await page.goto('/wellbeing');
  const form = page.getByTestId('wellbeing-dose-form');
  await expect(form.getByRole('button', { name: medicineName })).toHaveAttribute('aria-pressed', 'true');
  await form.getByRole('button', { name: '保存服药' }).click();
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('副作用没有全部保存');
  await page.reload();
  await expect(form.getByLabel('其他副作用（可选）')).toHaveValue('示例反应');
  await expect(form.getByRole('button', { name: '保存修改' })).toBeVisible();
  await form.getByRole('button', { name: '保存修改' }).click();
  await expect(form).toHaveCount(0);
  const day = (await (await page.request.get(`${wellbeingApi}/days/${date}`)).json()).data;
  expect(day.doses).toHaveLength(1);
  expect(day.symptoms).toMatchObject([{ dose_id: day.doses[0].id, symptom: '示例反应' }]);
  expect((await (await page.request.get(`${wellbeingApi}/medications`)).json()).data).toMatchObject([
    { id, stock: { pills: 18 } },
  ]);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('a restored create survives a count 503 and remount as a count for the saved medicine', async ({ page }) => {
  await loginRunner(page);
  await page.goto(medicationTab);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await page.getByTestId('wellbeing-add-medication').click();
  const form = page.getByTestId('wellbeing-medication-form');
  await form.getByLabel('药物名称').fill(medicineName);
  await form.getByLabel('每盒几颗').fill('20');
  await form.getByLabel('现有几盒').fill('2');
  await page.route(`**${wellbeingApi}/medications`, (route) => route.fulfill({ status: 401, json: {} }), { times: 1 });
  await form.getByRole('button', { name: '保存药物' }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  await page.goto(medicationTab);
  await page.route(`**${wellbeingApi}/medications/*/stock/count`, (route) => route.fulfill({ status: 503, json: {} }), {
    times: 1,
  });
  await form.getByRole('button', { name: '保存药物' }).click();
  await expect(page.getByTestId('wellbeing-med-error')).toBeVisible();
  await page.goto(medicationTab);
  const panel = page.getByTestId('wellbeing-panel-count');
  await expect(panel.getByLabel('盒数')).toHaveValue('2');
  await expect(form).toHaveCount(0);
  await panel.getByRole('button', { name: '确认盘点' }).click();
  await expect(page.getByTestId('wellbeing-med-notice')).toContainText('已盘点');
  expect((await (await page.request.get(`${wellbeingApi}/medications`)).json()).data).toMatchObject([
    { name: medicineName, stock: { pills: 40 } },
  ]);
  expect(await listDraftKeys(page)).toEqual([]);
});

async function seedDeletedEditors(page: Page) {
  const id = '00000000-0000-4000-8000-000000000123';
  const date = today();
  await seedDraft(page, `wellbeing-dose:${date}`, doseDraft(id, '00000000-0000-4000-8000-000000000124'));
  await seedDraft(page, 'wellbeing-medications', {
    id,
    kind: 'restock',
    boxes: '3',
    pills: '1',
    start: date,
    end: date,
    times: ['08:00'],
    perDose: '1',
    note: '',
  });
}

test('restoring deleted records shows each notice and clears only the affected draft', async ({ page }) => {
  await loginRunner(page);
  await seedDeletedEditors(page);
  await page.goto('/wellbeing');
  await expect(page.getByTestId('wellbeing-event-error')).toContainText('原服药记录已删除，无法恢复修改。');
  await expect(page.getByTestId('wellbeing-dose-form')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual(['runnote:session-draft:wellbeing-medications']);
  await page.getByTestId('wellbeing-tab-medications').click();
  await expect(page.getByTestId('wellbeing-med-error')).toContainText('原药物已移除，无法恢复修改。');
  await expect(page.getByTestId('wellbeing-panel-restock')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

for (const [kind, open, field, value, save] of [
  ['edit', '编辑药物 示例甲', '药物名称', '示例新名称', '保存修改'],
  ['restock', '给 示例甲 补货', '盒数', '3', '确认补货'],
  ['batch', '补录 示例甲 多天记录', '备注（可选）', '示例补录备注', '生成记录'],
]) {
  test(`medication ${kind} resumes the interrupted write after a 401`, async ({ page }) => {
    await loginRunner(page);
    const id = await createMedicine(page);
    await page.goto(medicationTab);
    await expect(page).toHaveURL(/\/wellbeing$/);
    await page.getByRole('button', { name: open }).click();
    const editor = page.getByTestId(kind === 'edit' ? 'wellbeing-medication-form' : `wellbeing-panel-${kind}`);
    await editor.getByLabel(field).fill(value);
    const path = kind === 'batch' ? 'doses/batch' : `medications/${id}${kind === 'restock' ? '/stock' : ''}`;
    await page.route(`**${wellbeingApi}/${path}`, (route) => route.fulfill({ status: 401, json: {} }), { times: 1 });
    await editor.getByRole('button', { name: save }).click();
    await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
    expect(await listDraftKeys(page)).toEqual(['runnote:session-draft:wellbeing-medications']);
    await page.goto(medicationTab);
    await expect(editor.getByLabel(field)).toHaveValue(value);
    const retry = page.waitForResponse(`**${wellbeingApi}/${path}`);
    await editor.getByRole('button', { name: save }).click();
    const response = await retry;
    expect(response.ok()).toBe(true);
    if (kind === 'batch') expect(response.request().postDataJSON()).toMatchObject({ medication_id: id, note: value });
    await expect(page.getByTestId('wellbeing-med-notice')).toBeVisible();
    expect(await listDraftKeys(page)).toEqual([]);
  });
}

test('a device summary 401 during the switch to today preserves the new wellbeing note', async ({ page }) => {
  await loginRunner(page);
  const held = Promise.withResolvers<void>();
  await page.route('**/api/v1/me/health-sync/days?*', async (route) => {
    await held.promise;
    await route.fulfill({ status: 401, json: {} });
  });
  await page.goto('/wellbeing?tab=device');
  await expect(page).toHaveURL(/\/wellbeing$/);
  // Hold the outgoing pane so the request can finish while the new editor is dirty, even on slow CI.
  await page.getByTestId('wellbeing-device-data').evaluate((device) => {
    const pane = device.closest('.pane')!;
    pane.addEventListener('outrostart', () => queueMicrotask(() => pane.getAnimations().forEach((a) => a.pause())));
  });
  await page.getByTestId('wellbeing-tab-today').click();
  const note = page.getByRole('textbox', { name: '当日备注', exact: true });
  await note.fill('切回今日后写下的备注');
  held.resolve();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  expect(await listDraftKeys(page)).toHaveLength(1);

  await page.context().clearCookies();
  await page.reload();
  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByTestId('wellbeing-draft-restored')).toBeVisible();
  await expect(note).toHaveValue('切回今日后写下的备注');
});

test('a 401 from uploaded days keeps both goals and privacy edits in Settings', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/settings/preferences');
  await expect(page.getByTestId('health-sync-status')).toBeVisible();
  const week = page.getByRole('textbox', { name: '每周目标', exact: true });
  const toggle = page.getByRole('switch', { name: '公开个人主页', exact: true });
  await week.fill('36.5');
  const before = await toggle.isChecked();
  await toggle.click();
  await expect(toggle).toBeChecked({ checked: !before });

  // Only the expanded list expires. The panel's own settings read has already succeeded.
  await page.route('**/api/v1/me/health-sync/days?*', (route) => route.fulfill({ status: 401, json: {} }));
  await page.getByTestId('health-sync-days').getByText('查看已上传的每日汇总').click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fsettings%2Fpreferences$/);
  expect(await listDraftKeys(page)).toHaveLength(2);

  await page.context().clearCookies();
  await page.reload();
  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/settings\/preferences$/);
  await expect(page.getByTestId('goals-draft-restored')).toBeVisible();
  await expect(page.getByTestId('privacy-draft-restored')).toBeVisible();
  await expect(week).toHaveValue('36.5');
  await expect(toggle).toBeChecked({ checked: !before });
});

test('a background sync 401 keeps the privacy draft and returns to preferences after login', async ({ page }) => {
  await loginRunner(page);
  await page.route('**/api/v1/activities/sync?**', (route) =>
    route.fulfill({ status: 401, json: { data: null, error: { code: 'AUTH_REQUIRED', message: '登录已过期' } } }),
  );
  await page.goto('/settings/preferences');
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  const toggle = page.getByRole('switch', { name: '公开个人主页', exact: true });
  await expect(toggle).toBeEnabled();
  const before = await toggle.isChecked();
  await toggle.click();
  await expect(toggle).toBeChecked({ checked: !before });

  // Reconnecting triggers the background sync, whose 401 is the only expiry signal here (the session itself is valid).
  const synced = page.waitForRequest('**/api/v1/activities/sync?**');
  await page.context().setOffline(true);
  // The layout must have seen the offline state, else going back online is not a reconnect.
  await expect(page.getByTestId('offline-banner')).toBeVisible();
  await page.context().setOffline(false);
  await synced;
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fsettings%2Fpreferences$/);
  expect(await listDraftKeys(page)).toHaveLength(1);

  // The synthetic session is still valid (only the sync answered 401): end it to reach the login form.
  await page.context().clearCookies();
  await page.reload();
  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/settings\/preferences$/);
  await expect(page.getByTestId('privacy-draft-restored')).toBeVisible();
  await expect(page.getByRole('switch', { name: '公开个人主页', exact: true })).toBeChecked({ checked: !before });
});

test('profile draft is restored after expiry and cleared once saved', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/settings');
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  const bio = page.getByLabel('个人简介', { exact: true });
  await bio.fill('过期前写下的个人简介');
  // The form's own 401 path is covered above for a member; here the layout's identity check notices the expiry.
  await page.context().clearCookies();
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fsettings$/);

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/settings$/);
  await expect(page.getByTestId('profile-draft-restored')).toBeVisible();
  await expect(page.getByLabel('个人简介', { exact: true })).toHaveValue('过期前写下的个人简介');
  await page.getByRole('button', { name: '保存个人资料', exact: true }).click();
  await expect(page.getByText('资料已保存。')).toBeVisible();
  await expect(page.getByTestId('profile-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('running goal draft is restored with focus after expiry, and an unchanged draft is dropped silently', async ({
  page,
}, info) => {
  await loginRunner(page);
  await page.goto('/settings');
  let goal = await openGoalPanel(page);
  await goal.getByRole('button', { name: '设置', exact: true }).click();
  await goal.getByLabel('目标距离（km）', { exact: true }).fill('42');
  await page.context().clearCookies();
  await goal.getByRole('button', { name: '保存', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fsettings$/);

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/settings$/);
  goal = await openGoalPanel(page);
  const input = goal.getByLabel('目标距离（km）', { exact: true });
  await expect(goal.getByTestId('running-goal-draft-restored')).toHaveText(
    '已恢复登录过期前未保存的草稿，请核对后重新保存。',
  );
  await expect(input).toHaveValue('42');
  await expect(input).toBeFocused();
  await goal.screenshot({ path: info.outputPath('running-goal-restored.png') });
  await goal.getByRole('button', { name: '保存', exact: true }).click();
  await expect(goal.getByTestId('running-goal-draft-restored')).toHaveCount(0);
  await expect(goal.locator('.goal-readonly')).toContainText('42 km');
  expect(await listDraftKeys(page)).toEqual([]);

  // A draft equal to the saved goal is not worth a "restored" notice: it is dropped and the panel stays closed for editing.
  await seedDraft(page, 'running-goal', { period: 'week', input: '42' });
  await page.reload();
  goal = await openGoalPanel(page);
  await expect(goal.locator('.goal-readonly')).toContainText('42 km');
  await expect(goal.getByLabel('目标距离（km）', { exact: true })).toHaveCount(0);
  await expect(goal.getByTestId('running-goal-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('logging out clears drafts in this tab and in other open tabs', async ({ page, context }) => {
  await loginRunner(page);
  await page.goto('/wellbeing');
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  await seedDraft(page, 'settings-profile', { name: '晨跑者', bio: '本标签页草稿', timezone: 'Asia/Shanghai' });
  const second = await context.newPage();
  await second.goto('/settings');
  await expect(second.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  await seedDraft(second, 'settings-profile', { name: '晨跑者', bio: '另一个标签页草稿', timezone: 'Asia/Shanghai' });
  expect(await listDraftKeys(second)).toHaveLength(1);

  await (await openAccountMenu(page)).getByRole('button', { name: '退出登录', exact: true }).click();
  await expect(second).toHaveURL(/\/admin\?reason=changed$/);
  expect(await listDraftKeys(second)).toEqual([]);
  await expect(page).not.toHaveURL(/\/wellbeing$/);
  expect(await listDraftKeys(page)).toEqual([]);
});

test('expiry on /wellbeing with unsaved answers leaves for login without a "leave site?" prompt', async ({ page }) => {
  const dialogs: string[] = [];
  page.on('dialog', (dialog) => {
    dialogs.push(dialog.type());
    void dialog.dismiss();
  });
  await loginRunner(page);
  await page.goto('/wellbeing');
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  const noteField = page.getByRole('textbox', { name: '当日备注', exact: true });
  // A real click gives the page the user activation Chrome requires before it shows a beforeunload prompt.
  await noteField.click();
  await noteField.fill('过期时还没保存的备注');

  await page.context().clearCookies();
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  expect(dialogs).toEqual([]);
  expect(await listDraftKeys(page)).toHaveLength(1);
});

test('a login redirect cancelled at the "leave site?" prompt is retried by the next identity check', async ({
  page,
}) => {
  // Another page-level guard that asks before unloading, switched on only for the first attempt.
  await page.addInitScript(() => {
    (window as unknown as { __holdUnload: boolean }).__holdUnload = false;
    window.addEventListener('beforeunload', (event) => {
      if ((window as unknown as { __holdUnload: boolean }).__holdUnload) event.preventDefault();
    });
  });
  const dialogs: string[] = [];
  page.on('dialog', (dialog) => {
    dialogs.push(dialog.type());
    void dialog.dismiss();
  });
  await loginRunner(page);
  await page.goto('/wellbeing');
  await expect(page.locator('header[data-auth-ready]')).toHaveAttribute('data-auth-ready', 'true');
  const noteField = page.getByRole('textbox', { name: '当日备注', exact: true });
  await noteField.click();
  await noteField.fill('被“留下”挡住后仍要保留的备注');

  await page.context().clearCookies();
  await page.evaluate(() => {
    (window as unknown as { __holdUnload: boolean }).__holdUnload = true;
  });
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect.poll(() => dialogs).toEqual(['beforeunload']);
  // The visitor chose to stay: still on the page, with the draft kept.
  await expect(page).toHaveURL(/\/wellbeing$/);
  expect(await listDraftKeys(page)).toHaveLength(1);

  await page.evaluate(() => {
    (window as unknown as { __holdUnload: boolean }).__holdUnload = false;
  });
  await page.evaluate(() => window.dispatchEvent(new Event('focus')));
  await expect(page).toHaveURL(/\/admin\?reason=expired&next=%2Fwellbeing$/);
  expect(await listDraftKeys(page)).toHaveLength(1);

  await signInViaForm(page, OWNER_EMAIL, OWNER_PASSWORD);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByTestId('wellbeing-draft-restored')).toBeVisible();
  await expect(page.getByRole('textbox', { name: '当日备注', exact: true })).toHaveValue(
    '被“留下”挡住后仍要保留的备注',
  );
});
