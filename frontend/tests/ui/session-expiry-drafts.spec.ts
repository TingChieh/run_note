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

  // Account B signs in on the same browser tab: Account A's draft MUST be discarded and never shown.
  await signInViaForm(page, otherEmail, otherPassword);
  await expect(page).toHaveURL(/\/wellbeing$/);
  await expect(page.getByRole('textbox', { name: '当日备注', exact: true })).toHaveValue('');
  await expect(page.getByTestId('wellbeing-draft-restored')).toHaveCount(0);
  expect(await listDraftKeys(page)).toEqual([]);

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
