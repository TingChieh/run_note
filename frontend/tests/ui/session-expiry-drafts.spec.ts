import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner, sampleActivity, uiOrigin } from '../fixtures/activities';

const OWNER_EMAIL = 'runner.with.a.long.email.address@example.com';
const OWNER_PASSWORD = 'Synthetic-ui-password-2026';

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

  await page.context().clearCookies();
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
