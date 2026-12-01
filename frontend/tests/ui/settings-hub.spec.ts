import { expect, test, type Browser, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { loginRunner } from '../fixtures/activities.ts';

const csrf = { Origin: 'http://127.0.0.1:5191', 'X-CSRF-Token': 'ui-csrf' };

async function createAndSignInMember(page: Page, browser: Browser) {
  await loginRunner(page);
  const username = `ui_hub_${Date.now().toString(36)}`;
  const email = `${username}@example.com`;
  const password = 'Synthetic-member-password-2026';
  const created = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email,
      username,
      display_name: '普通设置用户',
      timezone: 'Asia/Shanghai',
      password,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(created.status()).toBe(201);
  const context = await browser.newContext();
  const member = await context.newPage();
  await member.goto('/admin?next=%2Fworkspace%2Fsettings');
  await member.getByLabel('邮箱', { exact: true }).fill(email);
  await member.getByLabel('密码', { exact: true }).fill(password);
  await member.getByRole('button', { name: '登录', exact: true }).click();
  await expect(member).toHaveURL(/\/workspace\/settings$/);
  await expect(member.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  return { context, member };
}

test('settings hub shows 5 underline tabs for owner with pseudo-element divider and flat Editorial Receipt layout', async ({
  page,
}) => {
  await loginRunner(page);
  await page.goto('/settings');
  const tabs = page.getByRole('navigation', { name: '设置分区' });
  await expect(tabs).toHaveClass(/underline-tabs/);
  await expect(tabs.locator('.rn-moving-copy')).toHaveCount(0);
  await expect(tabs.locator(':scope > a')).toHaveCount(5);
  // Divider is a CSS pseudo-element on .settings-tab-admin-start, never an extra indexed child.
  expect(await tabs.evaluate((el) => [...el.children].every((c) => c.tagName === 'A'))).toBe(true);
  await expect(tabs.locator('a.settings-tab-admin-start')).toHaveText('站点设置');
  await expect(tabs.getByRole('link', { name: '账户总览', exact: true })).toHaveAttribute('aria-current', 'page');

  // Hub summary strip loads shoes & goals and links cleanly to sub-tabs.
  const hub = page.getByTestId('settings-hub-strip');
  await expect(hub.getByTestId('hub-shoes')).toContainText('2 双使用中');
  await expect(hub.getByTestId('hub-shoes')).toContainText('1 双接近阈值');
  await expect(tabs.locator(':scope > a .settings-tab-badge')).toHaveText('1');

  await hub.getByTestId('hub-shoes').click();
  await expect(page).toHaveURL(/\/settings\/shoes$/);
  await expect(page.getByRole('heading', { level: 1, name: '跑鞋', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: /添加跑鞋/ })).toBeVisible();

  await tabs.getByRole('link', { name: '目标与隐私', exact: true }).click();
  await expect(page).toHaveURL(/\/settings\/preferences$/);
  await expect(page.getByRole('heading', { level: 1, name: '目标与隐私', exact: true })).toBeVisible();

  // Unrelated admin pages keep their existing PageHeader descriptions intact.
  await tabs.getByRole('link', { name: '站点设置', exact: true }).click();
  await expect(page).toHaveURL(/\/settings\/site$/);
  await expect(page.locator('.page-description')).toHaveText('管理站点名称、标语、默认外观和图标。');

  await tabs.getByRole('link', { name: '用户管理', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\/users$/);
  await expect(page.locator('.page-description')).toHaveText('管理账号、登录权限和独立个人展示链接。');

  // Legacy shoe redirects preserve query parameters for owner in both root and workspace contexts.
  const rootLegacy = await page.request.get('/activities/shoes?status=retired&id=test-id&add=1', { maxRedirects: 0 });
  expect(rootLegacy.status()).toBe(303);
  expect(rootLegacy.headers().location).toBe('/settings/shoes?status=retired&id=test-id&add=1');

  const workspaceLegacy = await page.request.get('/workspace/activities/shoes?status=retired&id=test-id', {
    maxRedirects: 0,
  });
  expect(workspaceLegacy.status()).toBe(303);
  expect(workspaceLegacy.headers().location).toBe('/workspace/settings/shoes?status=retired&id=test-id');
});

test('independent summary read failures never block profile editing on /settings or switches on /settings/preferences', async ({
  page,
}) => {
  await loginRunner(page);
  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ status: 503, json: { data: null, error: { code: 'UNAVAILABLE', message: '跑鞋服务暂不可用' } } }),
  );
  await page.route('**/api/v1/me/running-goals', (route) =>
    route.fulfill({ status: 503, json: { data: null, error: { code: 'UNAVAILABLE', message: '目标服务暂不可用' } } }),
  );

  await page.goto('/settings');
  await expect(page.getByTestId('hub-shoes')).toContainText('跑鞋摘要暂时无法读取');
  await expect(page.getByTestId('hub-goals')).toContainText('跑量目标暂时无法读取');

  // Profile & timezone editing still works cleanly.
  await page.getByLabel('昵称', { exact: true }).fill('独立降级测试');
  await page.getByLabel('时区', { exact: true }).selectOption('Asia/Tokyo');
  await page.getByRole('button', { name: '保存个人资料', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '资料已保存。' })).toBeVisible();
  await expect(page.locator('.identity-chips')).toContainText('Asia/Tokyo');

  // On /settings/preferences, a goals read failure never blocks privacy switches.
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  await expect(page.getByRole('alert')).toContainText('目标服务暂不可用');
  const toggle = page.getByRole('switch', { name: '公开个人主页' });
  await expect(toggle).toBeEnabled();
  await toggle.click();
  await page.getByRole('button', { name: '保存隐私与功能设置', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '主页已开启' })).toBeVisible();
});

test('unified running goals editing validates input, persists via PUT, and syncs to hub strip', async ({ page }) => {
  await loginRunner(page);
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');

  await page.getByLabel('每周目标').fill('-10');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText('大于 0');
  await expect(page.getByLabel('每周目标')).toHaveAttribute('aria-invalid', 'true');

  await page.getByLabel('每周目标').fill('40');
  await page.getByLabel('每月目标').fill('160.5');
  await page.getByLabel('年度目标').fill('1800');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '跑量目标已保存并同步。' })).toBeVisible();

  await page.getByRole('navigation', { name: '设置分区' }).getByRole('link', { name: '账户总览', exact: true }).click();
  await expect(page.getByTestId('hub-goals')).toContainText('周 40 km');
  await expect(page.getByTestId('hub-goals')).toContainText('月 160.5 km');
  await expect(page.getByTestId('hub-goals')).toContainText('年 1,800 km');
});

test('partial running-goals save failure reports exact saved and failed periods without misleading success', async ({
  page,
}) => {
  await loginRunner(page);
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');

  await page.route(
    '**/api/v1/me/running-goals/month',
    (route) =>
      route.fulfill({
        status: 500,
        json: { data: null, error: { code: 'SAVE_FAILED', message: '月度目标写入失败' } },
      }),
    { times: 1 },
  );

  await page.getByLabel('每周目标').fill('45');
  await page.getByLabel('每月目标').fill('180');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();

  const alert = page.getByRole('alert');
  await expect(alert).toContainText('每周目标已保存');
  await expect(alert).toContainText('每月目标保存失败');
  await expect(alert).toContainText('月度目标写入失败');
  await expect(page.getByRole('status').filter({ hasText: '跑量目标已保存并同步' })).toHaveCount(0);

  // Saved week value is reflected immediately; failed month keeps draft & invalid marker for retry.
  const weekCard = page.locator('.goal-input-card').filter({ hasText: '每周目标' });
  const monthCard = page.locator('.goal-input-card').filter({ hasText: '每月目标' });
  await expect(weekCard).toContainText('已保存：45 km');
  await expect(monthCard).toContainText('已保存：未设置');
  await expect(page.getByLabel('每月目标')).toHaveValue('180');
  await expect(page.getByLabel('每月目标')).toHaveAttribute('aria-invalid', 'true');

  // Retrying submits only the still-dirty failed period and succeeds.
  const retriedPeriods: string[] = [];
  page.on('request', (req) => {
    const match = req.url().match(/\/api\/v1\/me\/running-goals\/(week|month|year)$/);
    if (req.method() === 'PUT' && match) retriedPeriods.push(match[1]);
  });
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '跑量目标已保存并同步。' })).toBeVisible();
  await expect(monthCard).toContainText('已保存：180 km');
  expect(retriedPeriods).toEqual(['month']);
});

for (const viewport of [
  { name: 'desktop', width: 1440, height: 900 },
  { name: 'mobile', width: 390, height: 844 },
]) {
  test(`deleting a shoe focuses the enabled add-shoe header button on ${viewport.name} (${viewport.width}px)`, async ({
    page,
  }) => {
    await page.setViewportSize({ width: viewport.width, height: viewport.height });
    await loginRunner(page);
    await page.goto('/settings/shoes');
    await page.getByRole('link', { name: /间歇训练鞋/ }).click();
    await expect(page.getByRole('heading', { name: '间歇训练鞋', exact: true })).toBeVisible();

    await page.getByRole('button', { name: '删除跑鞋', exact: true }).click();
    const deleteDialog = page.getByRole('dialog', { name: '删除跑鞋？' });
    await expect(deleteDialog).toBeVisible();
    await deleteDialog.getByRole('button', { name: '确认删除', exact: true }).click();

    await expect(page.getByRole('status').filter({ hasText: '已删除跑鞋' })).toBeVisible();
    const addButton = page.locator('#add-shoe');
    await expect(addButton).toBeEnabled();
    await expect(addButton).toBeFocused();
    expect(await page.evaluate(() => document.activeElement?.id)).toBe('add-shoe');
  });
}

test('shoe reminder badge refreshes after unbinding and rebinding a shoe on activity detail via SPA navigation', async ({
  page,
}) => {
  await page.setViewportSize({ width: 1440, height: 900 });
  await loginRunner(page);
  await page.goto('/settings');
  const tabs = page.getByRole('navigation', { name: '设置分区' });
  await expect(tabs.locator(':scope > a .settings-tab-badge')).toHaveText('1');

  // Navigate via SPA links from Settings -> Shoes -> bound activity detail so root layout stays mounted.
  await tabs.getByRole('link', { name: /跑鞋/ }).click();
  await expect(page).toHaveURL(/\/settings\/shoes$/);
  await page.getByRole('link', { name: /以往训练记录/ }).click();
  await expect(page).toHaveURL(/\/activities\/34567890-1234-4567-8899-012345678903$/);

  const binding = page.getByRole('region', { name: '活动的跑鞋' });
  await expect(binding.getByRole('combobox')).toHaveValue('45d68910-3d3d-4c10-8e13-ea016883ff41');
  await binding.getByRole('combobox').selectOption('');
  await binding.getByRole('button', { name: '保存跑鞋', exact: true }).click();
  await expect(binding.getByRole('status')).toHaveText('已解绑跑鞋');

  // Return to /settings via SPA link (without ShoesPage mounted); badge must drop from 1 to hidden (0).
  await page.getByRole('button', { name: /账户菜单/ }).click();
  await page.getByRole('link', { name: '设置', exact: true }).click();
  await expect(page).toHaveURL(/\/settings$/);
  await expect(tabs.locator(':scope > a .settings-tab-badge')).toHaveCount(0);
  await expect(page.getByTestId('hub-shoes')).not.toContainText('接近阈值');

  // Navigate back to the same activity via browser history (SPA) and bind the second shoe past its 650km threshold.
  await page.goBack();
  await expect(page).toHaveURL(/\/activities\/34567890-1234-4567-8899-012345678903$/);
  await binding.getByRole('combobox').selectOption('45d68910-3d3d-4c10-8e13-ea016883ff42');
  await binding.getByRole('button', { name: '保存跑鞋', exact: true }).click();
  await expect(binding.getByRole('status')).toHaveText('已保存跑鞋');

  await page.getByRole('button', { name: /账户菜单/ }).click();
  await page.getByRole('link', { name: '设置', exact: true }).click();
  await expect(page).toHaveURL(/\/settings$/);
  await expect(tabs.locator(':scope > a .settings-tab-badge')).toHaveText('1');
});

test('shrinking /settings from 1440px to 320px after select enhancement causes zero horizontal overflow', async ({
  page,
}) => {
  await page.setViewportSize({ width: 1440, height: 1000 });
  await loginRunner(page);
  await page.goto('/settings');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  await page.locator('#profile-form .rn-select-toggle').waitFor({ state: 'attached' });
  await expect(page.locator('.underline-tabs.settings-tabs-sections')).toBeVisible();

  for (let i = 0; i < 5; i++) {
    await page.setViewportSize({ width: 1440, height: 1000 });
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    await page.setViewportSize({ width: 320, height: 844 });
    const immediate = await page.evaluate(() => ({
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
    }));
    expect(immediate.scrollWidth).toBeLessThanOrEqual(immediate.innerWidth);
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    const settled = await page.evaluate(() => ({
      scrollWidth: document.documentElement.scrollWidth,
      innerWidth: window.innerWidth,
    }));
    expect(settled.scrollWidth).toBeLessThanOrEqual(settled.innerWidth);
  }
});

test('non-admin member gets 3 personal tabs, redirects off root /settings* (blank-page regression) and legacy /activities/shoes', async ({
  page,
  browser,
}) => {
  const { context, member } = await createAndSignInMember(page, browser);
  try {
    const tabs = member.getByRole('navigation', { name: '设置分区' });
    await expect(tabs.locator(':scope > a')).toHaveCount(3);
    await expect(tabs.getByRole('link', { name: '站点设置' })).toHaveCount(0);
    await expect(tabs.getByRole('link', { name: '用户管理' })).toHaveCount(0);

    // Non-admin blank-page regression: visiting root /settings* redirects 303 to /workspace/settings* preserving query params.
    for (const [rootPath, workspacePath] of [
      ['/settings', '/workspace/settings'],
      ['/settings?from=together', '/workspace/settings?from=together'],
      ['/settings/shoes?status=retired&id=test-id', '/workspace/settings/shoes?status=retired&id=test-id'],
      ['/settings/preferences?section=goals', '/workspace/settings/preferences?section=goals'],
      [
        '/activities/shoes?status=retired&id=test-id&add=1',
        '/workspace/settings/shoes?status=retired&id=test-id&add=1',
      ],
      ['/workspace/activities/shoes?status=retired&id=test-id', '/workspace/settings/shoes?status=retired&id=test-id'],
    ]) {
      const response = await member.request.get(rootPath, { maxRedirects: 0 });
      expect(response.status(), `303 for ${rootPath}`).toBe(303);
      expect(response.headers().location).toBe(workspacePath);
    }

    await member.goto('/settings');
    await expect(member).toHaveURL(/\/workspace\/settings$/);
    await expect(member.getByLabel('昵称', { exact: true })).toBeVisible();

    // Clicking the /together empty-state link lands on /workspace/settings/preferences with visible switches.
    await member.goto('/together');
    const joinLink = member.locator('.together-stack').getByRole('link', { name: '去设置里加入' });
    await expect(joinLink).toHaveAttribute('href', '/workspace/settings/preferences');
    await joinLink.click();
    await expect(member).toHaveURL(/\/workspace\/settings\/preferences$/);
    await expect(member.getByRole('switch', { name: '加入一起跑步' })).toBeVisible();
  } finally {
    await context.close();
  }
});

test('visual QA screenshots across viewports, themes and interaction states with zero console errors', async ({
  page,
}) => {
  const outDir = process.env.RUNNOTE_SETTINGS_SCREENSHOTS;
  test.skip(!outDir, 'Set RUNNOTE_SETTINGS_SCREENSHOTS to capture visual QA screenshots');

  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  await loginRunner(page);
  // Seed goals so the hub strip shows rich realistic values.
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  await page.getByLabel('每周目标').fill('40');
  await page.getByLabel('每月目标').fill('160');
  await page.getByLabel('年度目标').fill('1800');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '跑量目标已保存并同步。' })).toBeVisible();

  const shot = async (name: string) => {
    await page.screenshot({ path: join(outDir!, `${name}.png`), animations: 'disabled' });
  };

  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
  ]) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize(viewport);
      await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);
      for (const [slug, route] of [
        ['hub', '/settings'],
        ['shoes', '/settings/shoes'],
        ['preferences', '/settings/preferences'],
        ['site', '/settings/site'],
        ['users', '/admin/users'],
      ] as const) {
        await page.goto(route);
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
        await expect(page.locator('.underline-tabs.settings-tabs-sections')).toBeVisible();
        if (slug === 'hub') {
          await expect(page.getByTestId('hub-shoes')).toContainText('双使用中');
          await expect(page.getByTestId('hub-goals')).toContainText('周 40 km');
        } else if (slug === 'shoes') {
          await expect(page.getByRole('link', { name: /长距离训练鞋/ })).toBeVisible();
        } else if (slug === 'preferences') {
          await expect(page.getByLabel('每周目标')).toHaveValue('40');
        } else if (slug === 'site') {
          await expect(page.getByLabel('站点标题', { exact: true })).toBeVisible();
        } else if (slug === 'users') {
          await expect(page.getByRole('button', { name: '新增用户', exact: true })).toBeVisible();
        }
        expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width);
        await shot(`prod-${slug}-${viewport.width}-${theme}`);
      }
    }
  }
  expect(consoleErrors).toEqual([]);

  // Interaction states at 1440x900
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));

  // 1. Validation error dialog
  await page.goto('/settings/shoes');
  await page.getByRole('button', { name: /添加跑鞋/ }).click();
  const editor = page.getByRole('dialog', { name: '添加跑鞋' });
  await editor.getByLabel('鞋名').fill('校验测试鞋');
  await editor.getByLabel('替换阈值（km）').fill('0');
  await editor.getByRole('button', { name: '保存跑鞋', exact: true }).click();
  await expect(editor.getByRole('alert')).toBeVisible();
  await shot('prod-state-validation-error-light');
  await page.keyboard.press('Escape');

  // 2. Retire confirmation dialog (dark)
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'dark'));
  await page.reload();
  await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
  await page.getByRole('button', { name: '退役跑鞋', exact: true }).click();
  await expect(page.getByRole('dialog', { name: '退役跑鞋？' })).toBeVisible();
  await shot('prod-state-retire-confirm-dark');
  await page.keyboard.press('Escape');

  // 3. Delete 409 SHOE_IN_USE dialog (light)
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.reload();
  await page.getByRole('button', { name: '删除跑鞋', exact: true }).click();
  const deleteDialog = page.getByRole('dialog', { name: '删除跑鞋？' });
  await deleteDialog.getByRole('button', { name: '确认删除' }).click();
  await expect(deleteDialog.getByRole('alert')).toContainText('关联活动');
  await shot('prod-state-delete-409-light');
  await page.keyboard.press('Escape');

  // 4. Empty shoes state
  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ json: { data: { items: [], total: 0, limit: 20, offset: 0 }, error: null } }),
  );
  await page.goto('/settings/shoes');
  await expect(page.getByText('没有使用中的跑鞋')).toBeVisible();
  await shot('prod-state-empty-shoes-light');
  await page.unroute('**/api/v1/me/shoes?*');

  // 5. Error shoes state
  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ status: 503, json: { data: null, error: { code: 'UNAVAILABLE', message: '无法读取跑鞋列表' } } }),
  );
  await page.goto('/settings/shoes');
  await expect(page.getByRole('alert')).toContainText('无法读取跑鞋列表');
  await shot('prod-state-error-shoes-light');
  await page.unroute('**/api/v1/me/shoes?*');

  // 6. Loading shoes state
  const hold = Promise.withResolvers<void>();
  await page.route('**/api/v1/me/shoes?*', async (route) => {
    await hold.promise;
    await route.abort();
  });
  await page.goto('/settings/shoes');
  await expect(page.getByText('正在读取跑鞋…')).toBeVisible();
  await shot('prod-state-loading-shoes-light');
  hold.resolve();
  await page.unroute('**/api/v1/me/shoes?*');

  // Ignore only the intentional 409/503/abort network error console messages from simulated fault tests above.
  const unexpectedConsoleErrors = consoleErrors.filter(
    (msg) => !/\b(409|503)\b|ERR_ABORTED|Failed to load resource/i.test(msg),
  );
  expect(unexpectedConsoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('mobile settings section tabs use a 2-column underline grid for 3, 4, and 5 links without affecting other switches', async ({
  page,
  browser,
}) => {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  await loginRunner(page);

  for (const theme of ['light', 'dark'] as const) {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);
    await page.goto('/admin/users');
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
    const tabs = page.locator('.underline-tabs.settings-tabs-sections');
    await expect(tabs).toBeVisible();
    await expect(tabs.locator('.rn-moving-copy')).toHaveCount(0);
    await expect(tabs.locator(':scope > a .settings-tab-badge')).toHaveText('1');
    await expect(tabs.getByRole('link', { name: '用户管理', exact: true })).toHaveAttribute('aria-current', 'page');

    const gridMetrics = await tabs.evaluate((el) => {
      const box = el.getBoundingClientRect();
      const adminStart = el.querySelector('a.settings-tab-admin-start')!;
      const active = el.querySelector(':scope > a[aria-current="page"]')!;
      const separatorStyle = getComputedStyle(adminStart, '::before');
      const links = [...el.querySelectorAll(':scope > a')].map((link) => {
        const rect = link.getBoundingClientRect();
        return {
          text: link.textContent?.trim() ?? '',
          top: Math.round(rect.top),
          left: rect.left,
          right: rect.right,
          width: rect.width,
          height: rect.height,
        };
      });
      return {
        scrollWidth: el.scrollWidth,
        clientWidth: el.clientWidth,
        boxLeft: box.left,
        boxRight: box.right,
        docOverflow: document.documentElement.scrollWidth > window.innerWidth,
        adminMarginStart: getComputedStyle(adminStart).marginInlineStart,
        separatorDisplay: separatorStyle.display,
        activeUnderlineWidth: getComputedStyle(active).borderBottomWidth,
        links,
      };
    });

    expect(gridMetrics.scrollWidth).toBeLessThanOrEqual(gridMetrics.clientWidth);
    expect(gridMetrics.docOverflow).toBe(false);
    expect(gridMetrics.adminMarginStart).toBe('0px');
    expect(gridMetrics.separatorDisplay).toBe('none');
    expect(gridMetrics.activeUnderlineWidth).toBe('2px');
    expect(new Set(gridMetrics.links.map((link) => link.top)).size).toBe(3);
    for (const link of gridMetrics.links) {
      expect(link.left).toBeGreaterThanOrEqual(gridMetrics.boxLeft - 1);
      expect(link.right).toBeLessThanOrEqual(gridMetrics.boxRight + 1);
      expect(link.height).toBeGreaterThanOrEqual(44);
    }
    // Odd 5th item spans both columns.
    expect(gridMetrics.links[4].width).toBeGreaterThan(gridMetrics.links[0].width * 1.5);
  }

  // Keyboard focus remains clearly visible with ring above the underline.
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.goto('/settings');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  const hubTabs = page.locator('.underline-tabs.settings-tabs-sections');
  await expect(hubTabs.locator(':scope > a')).toHaveCount(5);
  const firstTab = hubTabs.locator(':scope > a').first();
  await firstTab.focus();
  await page.keyboard.press('Tab');
  const secondTab = hubTabs.locator(':scope > a').nth(1);
  await expect(secondTab).toBeFocused();
  const focusStyle = await secondTab.evaluate((el) => {
    const s = getComputedStyle(el);
    return {
      outlineStyle: s.outlineStyle,
      outlineWidth: s.outlineWidth,
      outlineOffset: s.outlineOffset,
      zIndex: s.zIndex,
    };
  });
  expect(focusStyle.outlineStyle).toBe('solid');
  expect(focusStyle.outlineWidth).toBe('2px');
  expect(focusStyle.outlineOffset).toBe('3px');
  expect(focusStyle.zIndex).toBe('5');
  const outDir = process.env.RUNNOTE_SETTINGS_SCREENSHOTS;
  if (outDir) {
    await page.screenshot({ path: join(outDir, 'mobile-focus-390-light.png'), animations: 'disabled' });
  }

  // Long Chinese labels wrap cleanly without overflow, and 4 visible links form a balanced 2x2 grid.
  await page.setViewportSize({ width: 320, height: 844 });
  await page.locator('.underline-tabs.settings-tabs-sections').evaluate((el) => {
    const links = el.querySelectorAll(':scope > a');
    links[0].textContent = '账户资料与安全总览设置';
    links[4]?.remove();
  });
  await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
  const fourLinkMetrics = await page.locator('.underline-tabs.settings-tabs-sections').evaluate((el) => {
    const links = [...el.querySelectorAll(':scope > a')].map((link) => {
      const rect = link.getBoundingClientRect();
      return { top: Math.round(rect.top), width: rect.width, height: rect.height };
    });
    return {
      scrollWidth: el.scrollWidth,
      clientWidth: el.clientWidth,
      docOverflow: document.documentElement.scrollWidth > window.innerWidth,
      links,
    };
  });
  expect(fourLinkMetrics.scrollWidth).toBeLessThanOrEqual(fourLinkMetrics.clientWidth);
  expect(fourLinkMetrics.docOverflow).toBe(false);
  expect(fourLinkMetrics.links).toHaveLength(4);
  expect(new Set(fourLinkMetrics.links.map((link) => link.top)).size).toBe(2);
  expect(Math.abs(fourLinkMetrics.links[3].width - fourLinkMetrics.links[0].width)).toBeLessThan(2);
  for (const link of fourLinkMetrics.links) expect(link.height).toBeGreaterThanOrEqual(44);

  // Other underline/segmented switches remain single-row on mobile.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/settings/shoes');
  const statusSwitch = page.getByRole('group', { name: '跑鞋状态' });
  await expect(statusSwitch).toHaveClass(/underline-tabs/);
  await expect(statusSwitch).not.toHaveClass(/settings-tabs-sections/);
  const statusRows = await statusSwitch
    .locator(':scope > button')
    .evaluateAll((buttons) => new Set(buttons.map((b) => Math.round(b.getBoundingClientRect().top))).size);
  expect(statusRows).toBe(1);

  // Tablet and desktop breakpoints (480px, 768px, 1440px) keep the flex layout and admin separator.
  for (const width of [480, 768, 1440]) {
    await page.setViewportSize({ width, height: 900 });
    await page.goto('/settings');
    const desktopMetrics = await page.locator('.underline-tabs.settings-tabs-sections').evaluate((el) => {
      const adminStart = el.querySelector('a.settings-tab-admin-start')!;
      const rows = new Set([...el.querySelectorAll(':scope > a')].map((a) => Math.round(a.getBoundingClientRect().top)))
        .size;
      return {
        display: getComputedStyle(el).display,
        rows,
        separatorDisplay: getComputedStyle(adminStart, '::before').display,
        marginStart: Number.parseFloat(getComputedStyle(adminStart).marginInlineStart),
      };
    });
    expect(desktopMetrics.display).toBe('flex');
    if (width >= 768) expect(desktopMetrics.rows).toBe(1);
    expect(desktopMetrics.separatorDisplay).not.toBe('none');
    expect(desktopMetrics.marginStart).toBeGreaterThan(0);
  }

  // Non-admin member with 3 visible links renders 2 + 1 with the 3rd item spanning both columns.
  const memberUsername = `ui_mobile_tabs_${Date.now().toString(36)}`;
  const memberEmail = `${memberUsername}@example.com`;
  const memberPassword = 'Synthetic-member-password-2026';
  const created = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email: memberEmail,
      username: memberUsername,
      display_name: '普通移动端用户',
      timezone: 'Asia/Shanghai',
      password: memberPassword,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(created.status()).toBe(201);
  const context = await browser.newContext();
  const member = await context.newPage();
  try {
    await member.goto('/admin?next=%2Fworkspace%2Fsettings');
    await member.getByLabel('邮箱', { exact: true }).fill(memberEmail);
    await member.getByLabel('密码', { exact: true }).fill(memberPassword);
    await member.getByRole('button', { name: '登录', exact: true }).click();
    await expect(member).toHaveURL(/\/workspace\/settings$/);
    await expect(member.locator('header')).toHaveAttribute('data-auth-ready', 'true');
    await member.setViewportSize({ width: 390, height: 844 });
    const memberTabs = member.locator('.underline-tabs.settings-tabs-sections');
    await expect(memberTabs).toBeVisible();
    const memberMetrics = await memberTabs.evaluate((el) => {
      const links = [...el.querySelectorAll(':scope > a')].map((link) => {
        const rect = link.getBoundingClientRect();
        return { top: Math.round(rect.top), width: rect.width, height: rect.height };
      });
      return {
        scrollWidth: el.scrollWidth,
        clientWidth: el.clientWidth,
        docOverflow: document.documentElement.scrollWidth > window.innerWidth,
        links,
      };
    });
    expect(memberMetrics.links).toHaveLength(3);
    expect(memberMetrics.scrollWidth).toBeLessThanOrEqual(memberMetrics.clientWidth);
    expect(memberMetrics.docOverflow).toBe(false);
    expect(new Set(memberMetrics.links.map((link) => link.top)).size).toBe(2);
    expect(memberMetrics.links[2].width).toBeGreaterThan(memberMetrics.links[0].width * 1.5);
    for (const link of memberMetrics.links) expect(link.height).toBeGreaterThanOrEqual(44);
    if (outDir) {
      await member.screenshot({ path: join(outDir, 'member-3tabs-390-light.png'), animations: 'disabled' });
    }
  } finally {
    await context.close();
  }

  expect(consoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('Editorial Receipt settings pages use flat controls, hairline grouping, flat SaveBar and zero overflow across viewports and themes', async ({
  page,
}) => {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  await loginRunner(page);

  for (const route of ['/settings', '/settings/preferences', '/settings/shoes', '/settings/site', '/admin/users']) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto(route);
    await expect(page.locator('header').first()).toHaveAttribute('data-auth-ready', 'true');
    await expect(page.locator('.editorial-page').first()).toBeVisible();
    // Content blocks no longer use 24px .aux-panel cards; tabs have no liquid-glass lens copy.
    await expect(page.locator('main .aux-panel')).toHaveCount(0);
    await expect(page.locator('.underline-tabs.settings-tabs-sections .rn-moving-copy')).toHaveCount(0);
    // Flat content buttons inside .editorial-page do not mount .rn-glass-surface.
    expect(
      await page.evaluate(() =>
        [...document.querySelectorAll('main .editorial-page button, main .editorial-page a.button-secondary')]
          .filter((el) => !el.closest('[data-glass-overlay]'))
          .every((el) => !el.classList.contains('rn-glass-control')),
      ),
    ).toBe(true);
  }

  // Flat Editorial Receipt SaveBar (no glass backdrop-filter, 10px radius) on /settings/preferences.
  await page.goto('/settings/preferences');
  await page.getByRole('switch', { name: '公开个人主页' }).click();
  const saveBar = page.locator('.save-bar');
  await expect(saveBar).toBeVisible();
  // Wait for the 360ms unfoldBar enter transition on .save-bar-slot to finish before measuring geometry.
  await page.waitForFunction(() => {
    const slot = document.querySelector('.save-bar-slot');
    return !!slot && slot.getAnimations().length === 0;
  });
  const barStyle = await saveBar.evaluate((el) => {
    const s = getComputedStyle(el);
    return {
      radius: s.borderRadius,
      backdrop: s.backdropFilter,
      glass: el.getAttribute('data-glass'),
    };
  });
  expect(barStyle.radius).toBe('10px');
  expect(barStyle.backdrop).toBe('none');
  expect(barStyle.glass).toBeNull();
  await page.getByRole('button', { name: '放弃', exact: true }).click();
  await expect(saveBar).toHaveCount(0);

  // Zero horizontal overflow and >=44px button hit areas across 1440/768/390/320 in both light and dark modes.
  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
    { width: 320, height: 640 },
  ]) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize(viewport);
      await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);
      for (const route of ['/settings', '/settings/preferences', '/admin/users']) {
        await page.goto(route);
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
        await expect(page.locator('.editorial-page').first()).toBeVisible();
        if (route === '/admin/users') {
          await expect(page.locator('table tbody tr').first()).toBeVisible();
        }
        const overflow = await page.evaluate(() => document.documentElement.scrollWidth > window.innerWidth);
        expect(overflow, `${route} at ${viewport.width}x${viewport.height} ${theme}`).toBe(false);
        if (route === '/settings/preferences' || route === '/admin/users') {
          const undersized = await page.evaluate(() =>
            [
              ...document.querySelectorAll(
                'main .editorial-page :is(.button-primary, .button-secondary, .button-compact)',
              ),
            ]
              .filter((el) => !el.closest('[data-glass-overlay]'))
              .map((el) => ({
                text: (el.textContent ?? '').trim(),
                height: Math.round(el.getBoundingClientRect().height * 10) / 10,
                visible: el.getBoundingClientRect().width > 0 && el.getBoundingClientRect().height > 0,
              }))
              .filter((item) => item.visible && item.height < 44),
          );
          expect(undersized, `${route} buttons <44px at ${viewport.width}x${viewport.height} ${theme}`).toEqual([]);
        }
      }
    }
  }

  expect(consoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('enhanced timezone select focus-visible and preferences invalid goal border remain visible across light and dark', async ({
  page,
}) => {
  const resolveColor = (variable: string) =>
    page.evaluate((name) => {
      const host = document.querySelector('.editorial-page') ?? document.body;
      const probe = document.createElement('div');
      probe.style.border = `1px solid var(${name})`;
      host.append(probe);
      const value = getComputedStyle(probe).borderTopColor;
      probe.remove();
      return value;
    }, variable);

  await loginRunner(page);
  await page.setViewportSize({ width: 1440, height: 900 });

  for (const theme of ['light', 'dark'] as const) {
    await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);
    await page.goto('/settings');
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);

    const accent = await resolveColor('--control-accent');
    const ring = await resolveColor('--ring');
    const defaultBorder = await resolveColor('--control-border');
    const errorColor = await resolveColor('--error');
    expect(accent).not.toBe(defaultBorder);
    expect(errorColor).not.toBe(defaultBorder);

    // P2 #1: Desktop enhanced timezone select keeps a visible focus ring & green border on keyboard Tab.
    const timezoneSelect = page.locator('#profile-timezone');
    await expect(timezoneSelect).toBeVisible();
    await expect(timezoneSelect).toHaveClass(/rn-liquid-select/);

    await page.locator('#profile-bio').focus();
    await page.keyboard.press('Tab');
    await expect(timezoneSelect).toHaveCSS('border-top-color', accent);
    await expect(timezoneSelect).toHaveCSS('outline-style', 'solid');
    await expect(timezoneSelect).toHaveCSS('outline-color', ring);
    const tzFocus = await timezoneSelect.evaluate((el) => {
      const s = getComputedStyle(el);
      return {
        isActive: document.activeElement === el,
        focusVisible: el.matches(':focus-visible'),
        outlineWidth: Number.parseFloat(s.outlineWidth),
        boxShadow: s.boxShadow,
      };
    });
    expect(tzFocus.isActive, `timezone active (${theme})`).toBe(true);
    expect(tzFocus.focusVisible, `timezone :focus-visible (${theme})`).toBe(true);
    expect(tzFocus.outlineWidth, `timezone outline width (${theme})`).toBeGreaterThanOrEqual(2);
    expect(tzFocus.boxShadow, `timezone focus shadow (${theme})`).not.toBe('none');

    // P2 #2: Preferences goal input filled with -10 shows red error border and preserves keyboard focus styling.
    await page.goto('/settings/preferences');
    await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
    const weeklyInput = page.locator('#pref-goal-week');
    const monthlyInput = page.locator('#pref-goal-month');
    await expect(weeklyInput).toBeVisible();

    await weeklyInput.fill('-10');
    await page.getByRole('button', { name: '保存跑量目标' }).click();
    await expect(weeklyInput).toHaveAttribute('aria-invalid', 'true');
    await expect(page.locator('#pref-goals-error')).toBeVisible();

    await expect(weeklyInput).toHaveCSS('border-top-color', errorColor);
    const invalidUnfocusedShadow = await weeklyInput.evaluate((el) => getComputedStyle(el).boxShadow);
    expect(invalidUnfocusedShadow, `invalid weekly shadow (${theme})`).not.toBe('none');

    // Keyboard focus on invalid input keeps red border AND displays visible keyboard focus outline.
    await monthlyInput.focus();
    await page.keyboard.press('Shift+Tab');
    await expect(weeklyInput).toHaveCSS('border-top-color', errorColor);
    await expect(weeklyInput).toHaveCSS('outline-style', 'solid');
    await expect(weeklyInput).toHaveCSS('outline-color', errorColor);
    const invalidFocused = await weeklyInput.evaluate((el) => {
      const s = getComputedStyle(el);
      return {
        isActive: document.activeElement === el,
        focusVisible: el.matches(':focus-visible'),
        outlineWidth: Number.parseFloat(s.outlineWidth),
        boxShadow: s.boxShadow,
      };
    });
    expect(invalidFocused.isActive, `invalid weekly active (${theme})`).toBe(true);
    expect(invalidFocused.focusVisible, `invalid weekly :focus-visible (${theme})`).toBe(true);
    expect(invalidFocused.outlineWidth, `invalid weekly focused outline width (${theme})`).toBeGreaterThanOrEqual(2);
    expect(invalidFocused.boxShadow, `invalid weekly focused shadow (${theme})`).not.toBe('none');

    // Keyboard Tab to valid monthly input shows green accent focus border & outline.
    await page.keyboard.press('Tab');
    await expect(monthlyInput).toHaveCSS('border-top-color', accent);
    await expect(monthlyInput).toHaveCSS('outline-style', 'solid');
    await expect(monthlyInput).toHaveCSS('outline-color', ring);
    const validFocused = await monthlyInput.evaluate((el) => {
      const s = getComputedStyle(el);
      return {
        isActive: document.activeElement === el,
        focusVisible: el.matches(':focus-visible'),
        outlineWidth: Number.parseFloat(s.outlineWidth),
        boxShadow: s.boxShadow,
      };
    });
    expect(validFocused.isActive, `valid monthly active (${theme})`).toBe(true);
    expect(validFocused.focusVisible, `valid monthly :focus-visible (${theme})`).toBe(true);
    expect(validFocused.outlineWidth, `valid monthly focused outline width (${theme})`).toBeGreaterThanOrEqual(2);
    expect(validFocused.boxShadow, `valid monthly focused shadow (${theme})`).not.toBe('none');
  }
});

test('/settings/site SaveBar stays sticky within viewport at scroll 0, 0.5, and 1 across 5 viewports and light/dark', async ({
  page,
}) => {
  await loginRunner(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/settings/site');
  await expect(page.locator('#site-form')).toBeVisible();

  const titleInput = page.getByLabel('站点标题', { exact: true });
  const original = await titleInput.inputValue();
  await titleInput.fill(`${original} 预览`);

  const saveBar = page.locator('.save-bar');
  await expect(saveBar).toBeVisible();
  // Wait for the 360ms unfoldBar enter transition on .save-bar-slot to finish before measuring geometry.
  await page.waitForFunction(() => {
    const slot = document.querySelector('.save-bar-slot');
    return !!slot && slot.getAnimations().length === 0;
  });

  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 1440, height: 768 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
    { width: 320, height: 640 },
  ]) {
    await page.setViewportSize(viewport);
    for (const theme of ['light', 'dark'] as const) {
      await page.evaluate((value) => {
        localStorage.setItem('runnote-theme', value);
        document.documentElement.dataset.theme = value;
      }, theme);
      for (const ratio of [0, 0.5, 1] as const) {
        const metrics = await page.evaluate(async (r) => {
          const maxScroll = Math.max(0, document.documentElement.scrollHeight - window.innerHeight);
          window.scrollTo(0, Math.round(maxScroll * r));
          await new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve)));
          const bar = document.querySelector('.save-bar')!.getBoundingClientRect();
          const buttons = [...document.querySelectorAll('.save-bar button')].map((b) => {
            const r = b.getBoundingClientRect();
            return {
              text: (b.textContent ?? '').trim(),
              top: Math.round(r.top),
              bottom: Math.round(r.bottom),
              height: Math.round(r.height * 10) / 10,
            };
          });
          return {
            viewportHeight: window.innerHeight,
            barTop: Math.round(bar.top),
            barBottom: Math.round(bar.bottom),
            buttons,
            overflow: document.documentElement.scrollWidth > window.innerWidth,
          };
        }, ratio);
        const label = `${viewport.width}x${viewport.height} ${theme} scroll=${ratio}`;
        expect(metrics.overflow, `overflow ${label}`).toBe(false);
        expect(metrics.barTop, `barTop ${label}`).toBeGreaterThanOrEqual(0);
        expect(metrics.barBottom, `barBottom ${label}`).toBeLessThanOrEqual(metrics.viewportHeight + 1);
        expect(
          metrics.buttons.map((b) => b.text),
          `SaveBar buttons ${label}`,
        ).toEqual(['放弃', '保存站点设置']);
        for (const btn of metrics.buttons) {
          expect(btn.top, `${btn.text} top ${label}`).toBeGreaterThanOrEqual(0);
          expect(btn.bottom, `${btn.text} bottom ${label}`).toBeLessThanOrEqual(metrics.viewportHeight + 1);
          expect(btn.height, `${btn.text} height ${label}`).toBeGreaterThanOrEqual(44);
        }
      }
    }
  }

  await page.getByRole('button', { name: '放弃', exact: true }).click();
  await expect(saveBar).toHaveCount(0);
});

test('Receipt-first settings surfaces, desk/paper contrast, zero body glass, extreme values, forced-colors, and screenshots', async ({
  page,
  browser,
}) => {
  test.slow();
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  const outDir = process.env.RUNNOTE_RECEIPT_SETTINGS_SCREENSHOTS;
  if (outDir) mkdirSync(outDir, { recursive: true });
  const shot = async (target: Page, name: string, fullPage = false) => {
    if (!outDir) return;
    await target.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
  };

  await loginRunner(page);

  // Seed realistic goals so hub & preferences screenshots show populated state.
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  await page.getByLabel('每周目标').fill('40');
  await page.getByLabel('每月目标').fill('160');
  await page.getByLabel('年度目标').fill('1800');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '跑量目标已保存并同步。' })).toBeVisible();

  // 1. Verify Receipt-first structure, desk vs paper contrast, zero glass inside body, and /admin/users isolation.
  for (const theme of ['light', 'dark'] as const) {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.emulateMedia({ colorScheme: theme, forcedColors: 'none' });
    await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);

    for (const [slug, route] of [
      ['settings', '/settings'],
      ['preferences', '/settings/preferences'],
      ['shoes', '/settings/shoes'],
      ['site', '/settings/site'],
    ] as const) {
      await page.goto(route);
      await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
      const receipt = page.getByTestId('settings-receipt');
      await expect(receipt).toBeVisible();
      await expect(receipt.locator('.binder-holes')).toBeVisible();
      await expect(receipt.locator('.serrated-edge')).toBeVisible();
      await expect(page.getByTestId('settings-colophon')).toContainText('设置档案');

      if (slug === 'settings') {
        await expect(page.getByTestId('hub-shoes')).toContainText('双使用中');
        await expect(page.getByTestId('hub-goals')).toContainText('周 40 km');
        await expect(receipt.locator('.perforated-divider.is-notched').first()).toBeVisible();
      } else if (slug === 'preferences') {
        await expect(page.getByLabel('每周目标')).toHaveValue('40');
        await expect(receipt.locator('.perforated-divider.is-notched').first()).toBeVisible();
      } else if (slug === 'shoes') {
        await expect(page.getByRole('link', { name: /长距离训练鞋/ })).toBeVisible();
      } else if (slug === 'site') {
        await expect(page.getByTestId('version-info')).toContainText('v1.0.0');
      }

      const surfaces = await page.evaluate(() => {
        const shell = document.querySelector('.sport-theme.app-shell');
        const paper = document.querySelector('[data-testid="settings-receipt"] .receipt-paper');
        const header = document.querySelector('.receipt-settings .page-header');
        const bodyGlass = [
          ...document.querySelectorAll('.receipt-settings .receipt-body :is(.rn-glass-control, .liquid-glass)'),
        ].filter((el) => !el.closest('[data-glass-overlay]'));
        return {
          deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
          paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
          headerBlur: header ? getComputedStyle(header).backdropFilter : '',
          paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
          bodyGlassCount: bodyGlass.length,
        };
      });
      expect(surfaces.deskBg).not.toBe(surfaces.paperBg);
      expect(surfaces.headerBlur).toBe('none');
      expect(surfaces.paperBlur).toBe('none');
      expect(surfaces.bodyGlassCount).toBe(0);
    }

    // /admin/users now shares the unified ReceiptSurface shell with the other settings tabs.
    await page.goto('/admin/users');
    await expect(page.getByTestId('settings-receipt')).toBeVisible();
    await expect(page.locator('table tbody tr').first()).toBeVisible();
  }

  // 2. Details summary preserves list-item display and keyboard Enter/Space toggle on preferences & shoes.
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/settings/preferences');
  const prefDetails = page.locator('.settings-page details').first();
  const prefSummary = prefDetails.locator('> summary');
  expect(await prefSummary.evaluate((el) => getComputedStyle(el).display)).toBe('list-item');
  await prefSummary.focus();
  await page.keyboard.press('Enter');
  await expect(prefDetails).toHaveAttribute('open', '');
  await page.keyboard.press('Space');
  await expect(prefDetails).not.toHaveAttribute('open', '');

  // 3. Multi-viewport x light/dark overflow + screenshot sweep (1440x900, 768x1024, 390x844, 320x568).
  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
    { width: 320, height: 568 },
  ]) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize(viewport);
      await page.evaluate((value) => localStorage.setItem('runnote-theme', value), theme);
      for (const [slug, route] of [
        ['settings', '/settings'],
        ['preferences', '/settings/preferences'],
        ['shoes', '/settings/shoes'],
        ['site', '/settings/site'],
      ] as const) {
        await page.goto(route);
        await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
        await expect(page.getByTestId('settings-receipt')).toBeVisible();
        if (slug === 'settings') await expect(page.getByTestId('hub-shoes')).toContainText('双使用中');
        if (slug === 'preferences') await expect(page.getByLabel('每周目标')).toHaveValue('40');
        if (slug === 'shoes') await expect(page.getByRole('link', { name: /长距离训练鞋/ })).toBeVisible();
        if (slug === 'site') await expect(page.getByTestId('version-info')).toBeVisible();
        expect(
          await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
          `${route} overflow at ${viewport.width}x${viewport.height} ${theme}`,
        ).toBe(true);
        await shot(page, `after-${slug}-${viewport.width}-${theme}`);
        if (viewport.width === 1440 && slug !== 'shoes') {
          await shot(page, `after-${slug}-${viewport.width}-${theme}-full`, true);
        }
      }
    }
  }

  // Mobile shoe detail screenshot at 390px light.
  await page.setViewportSize({ width: 390, height: 844 });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.goto('/settings/shoes');
  await page.getByRole('link', { name: /长距离训练鞋/ }).click();
  await expect(page.getByRole('region', { name: '里程' })).toContainText('762.4');
  await shot(page, 'after-shoes-390-light-detail');

  // 4. Member /workspace/settings* routes use ReceiptSurface cleanly.
  const memberUsername = `ui_receipt_member_${Date.now().toString(36)}`;
  const memberEmail = `${memberUsername}@example.com`;
  const memberPassword = 'Synthetic-member-password-2026';
  const memberCreated = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email: memberEmail,
      username: memberUsername,
      display_name: '工作区设置测试',
      timezone: 'Asia/Shanghai',
      password: memberPassword,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(memberCreated.status()).toBe(201);
  const memberCtx = await browser.newContext();
  const member = await memberCtx.newPage();
  try {
    await member.goto('/admin?next=%2Fworkspace%2Fsettings');
    await member.getByLabel('邮箱', { exact: true }).fill(memberEmail);
    await member.getByLabel('密码', { exact: true }).fill(memberPassword);
    await member.getByRole('button', { name: '登录', exact: true }).click();
    await expect(member).toHaveURL(/\/workspace\/settings$/);
    await expect(member.locator('header')).toHaveAttribute('data-auth-ready', 'true');
    await member.setViewportSize({ width: 1440, height: 900 });
    for (const route of ['/workspace/settings', '/workspace/settings/preferences', '/workspace/settings/shoes']) {
      await member.goto(route);
      await expect(member.getByTestId('settings-receipt')).toBeVisible();
      expect(await member.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
      if (route === '/workspace/settings') {
        await expect(member.getByTestId('hub-shoes')).toBeVisible();
        await shot(member, 'state-workspace-settings-1440-light');
      }
    }
  } finally {
    await memberCtx.close();
  }

  // 5. Interaction states: SaveBar, validation error, keyboard focus, forced-colors, and shoe states/dialogs.
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));

  await page.goto('/settings');
  await page.getByLabel('昵称', { exact: true }).fill('草稿保存条状态');
  await expect(page.locator('.save-bar')).toBeVisible();
  await shot(page, 'state-settings-savebar-1440-light');
  await page.getByRole('button', { name: '放弃', exact: true }).click();

  await page.locator('.underline-tabs.settings-tabs-sections > a').nth(1).focus();
  await shot(page, 'state-settings-focus-1440-light');

  await page.goto('/settings/preferences');
  await page.locator('#pref-goal-week').fill('-10');
  await page.getByRole('button', { name: '保存跑量目标', exact: true }).click();
  await expect(page.locator('#pref-goals-error')).toBeVisible();
  await shot(page, 'state-preferences-error-1440-light');

  // Forced-colors across all 4 settings pages
  await page.emulateMedia({ forcedColors: 'active' });
  for (const route of ['/settings', '/settings/preferences', '/settings/shoes', '/settings/site']) {
    await page.goto(route);
    await expect(page.getByTestId('settings-receipt')).toBeVisible();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    if (route === '/settings') await shot(page, 'state-settings-forced-colors-1440');
  }

  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'none' });
  await page.goto('/settings/shoes');
  await page.getByRole('button', { name: /添加跑鞋/ }).click();
  const editor = page.getByRole('dialog', { name: '添加跑鞋' });
  await editor.getByLabel('鞋名').fill('校验测试鞋');
  await editor.getByLabel('替换阈值（km）').fill('0');
  await editor.getByRole('button', { name: '保存跑鞋', exact: true }).click();
  await expect(editor.getByRole('alert')).toBeVisible();
  await shot(page, 'state-shoes-dialog-add-1440-light');
  await page.keyboard.press('Escape');

  await page.evaluate(() => localStorage.setItem('runnote-theme', 'dark'));
  await page.reload();
  await page.getByRole('button', { name: '退役跑鞋', exact: true }).click();
  await expect(page.getByRole('dialog', { name: '退役跑鞋？' })).toBeVisible();
  await shot(page, 'state-shoes-dialog-retire-1440-dark');
  await page.keyboard.press('Escape');

  await page.evaluate(() => localStorage.setItem('runnote-theme', 'light'));
  await page.reload();
  await page.getByRole('button', { name: '删除跑鞋', exact: true }).click();
  const deleteDialog = page.getByRole('dialog', { name: '删除跑鞋？' });
  await deleteDialog.getByRole('button', { name: '确认删除' }).click();
  await expect(deleteDialog.getByRole('alert')).toContainText('关联活动');
  await shot(page, 'state-shoes-dialog-delete-409-1440-light');
  await page.keyboard.press('Escape');

  // Empty, error/retry, and loading shoe states
  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ json: { data: { items: [], total: 0, limit: 20, offset: 0 }, error: null } }),
  );
  await page.goto('/settings/shoes');
  await expect(page.getByText('没有使用中的跑鞋')).toBeVisible();
  await shot(page, 'state-shoes-empty-1440-light');
  await page.unroute('**/api/v1/me/shoes?*');

  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ status: 503, json: { data: null, error: { code: 'UNAVAILABLE', message: '无法读取跑鞋列表' } } }),
  );
  await page.goto('/settings/shoes');
  await expect(page.getByRole('alert')).toContainText('无法读取跑鞋列表');
  await shot(page, 'state-shoes-error-1440-light');
  await page.unroute('**/api/v1/me/shoes?*');

  const hold = Promise.withResolvers<void>();
  await page.route('**/api/v1/me/shoes?*', async (route) => {
    await hold.promise;
    await route.abort();
  });
  await page.goto('/settings/shoes');
  await expect(page.getByText('正在读取跑鞋…')).toBeVisible();
  await shot(page, 'state-shoes-loading-1440-light');
  hold.resolve();
  await page.unroute('**/api/v1/me/shoes?*');

  // 6. Extreme values / long labels at 320x568 with zero horizontal overflow.
  const extremeSuffix = Date.now().toString(36);
  const extremeUsername = `ui_extreme_${extremeSuffix}`;
  const extremeDisplayName = 'LongNoSpaceRunnerDisplayNameBoundaryCheck320pxOverflowVerification1234567890';
  const extremeEmail = `very.long.synthetic.runner.address.for.overflow.check.${extremeSuffix}@sub.example.com`;
  const extremePassword = 'Synthetic-member-password-2026';
  const extremeCreated = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email: extremeEmail,
      username: extremeUsername,
      display_name: extremeDisplayName,
      timezone: 'Asia/Shanghai',
      password: extremePassword,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(extremeCreated.status()).toBe(201);
  const extremeCtx = await browser.newContext({ viewport: { width: 320, height: 568 } });
  const extremePage = await extremeCtx.newPage();
  extremePage.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  extremePage.on('pageerror', (err) => pageErrors.push(err.message));
  try {
    await extremePage.goto('/admin?next=%2Fworkspace%2Fsettings');
    await extremePage.getByLabel('邮箱', { exact: true }).fill(extremeEmail);
    await extremePage.getByLabel('密码', { exact: true }).fill(extremePassword);
    await extremePage.getByRole('button', { name: '登录', exact: true }).click();
    await expect(extremePage).toHaveURL(/\/workspace\/settings$/);
    await expect(extremePage.locator('header')).toHaveAttribute('data-auth-ready', 'true');
    await expect(extremePage.getByTestId('settings-receipt')).toBeVisible();

    const renderedName = extremePage.locator('.identity-name');
    const renderedChips = extremePage.locator('.identity-chips');
    await expect(renderedName).toHaveText(extremeDisplayName);
    await expect(extremePage.locator('.identity-handle')).toHaveText(`@${extremeUsername}`);
    await expect(renderedChips).toContainText(extremeEmail);
    await expect(extremePage.getByLabel('昵称', { exact: true })).toHaveValue(extremeDisplayName);

    const geometry = await extremePage.evaluate(() => {
      const receipt = document.querySelector('[data-testid="settings-receipt"]');
      const receiptBody = document.querySelector('[data-testid="settings-receipt"] .receipt-body');
      const nameEl = document.querySelector('.identity-name');
      const emailEl = document.querySelector('.identity-chips .ledger-value');
      const receiptRect = receipt?.getBoundingClientRect();
      const bodyRect = receiptBody?.getBoundingClientRect();
      const nameRect = nameEl?.getBoundingClientRect();
      const emailRect = emailEl?.getBoundingClientRect();
      const getClientRectsCount = (el: Element) => {
        const range = document.createRange();
        range.selectNodeContents(el);
        return range.getClientRects().length;
      };
      return {
        scrollWidth: document.documentElement.scrollWidth,
        innerWidth: window.innerWidth,
        receiptRight: receiptRect?.right ?? -1,
        bodyRight: bodyRect?.right ?? -1,
        nameLeft: nameRect?.left ?? -1,
        nameRight: nameRect?.right ?? -1,
        nameScrollWidth: nameEl?.scrollWidth ?? -1,
        nameClientWidth: nameEl?.clientWidth ?? -1,
        nameLines: nameEl ? getClientRectsCount(nameEl) : 0,
        emailLeft: emailRect?.left ?? -1,
        emailRight: emailRect?.right ?? -1,
        emailScrollWidth: emailEl?.scrollWidth ?? -1,
        emailClientWidth: emailEl?.clientWidth ?? -1,
        emailLines: emailEl ? getClientRectsCount(emailEl) : 0,
      };
    });
    expect(geometry.scrollWidth).toBeLessThanOrEqual(geometry.innerWidth);
    expect(geometry.receiptRight).toBeLessThanOrEqual(320);
    expect(geometry.nameLeft).toBeGreaterThanOrEqual(0);
    expect(geometry.nameRight).toBeLessThanOrEqual(geometry.bodyRight + 1);
    expect(geometry.nameScrollWidth).toBeLessThanOrEqual(geometry.nameClientWidth + 1);
    expect(geometry.nameLines).toBeGreaterThan(1);
    expect(geometry.emailLeft).toBeGreaterThanOrEqual(0);
    expect(geometry.emailRight).toBeLessThanOrEqual(geometry.bodyRight + 1);
    expect(geometry.emailScrollWidth).toBeLessThanOrEqual(geometry.emailClientWidth + 1);
    expect(geometry.emailLines).toBeGreaterThan(1);

    await shot(extremePage, 'state-settings-extreme-320-light');
    await shot(extremePage, 'state-settings-extreme-320-light-full', true);
  } finally {
    await extremeCtx.close();
  }
  await page.setViewportSize({ width: 320, height: 568 });

  await page.route('**/api/v1/me/shoes*', async (route) => {
    const res = await route.fetch();
    const json = await res.json();
    if (Array.isArray(json?.data?.items) && json.data.items[0]) {
      json.data.items[0].name = '超长碳板竞速跑鞋名称边界测试极限长度版本';
      json.data.items[0].total_distance_m = '999999999.000';
    } else if (json?.data?.id) {
      json.data.name = '超长碳板竞速跑鞋名称边界测试极限长度版本';
      json.data.total_distance_m = '999999999.000';
    }
    await route.fulfill({ response: res, json });
  });
  await page.goto('/settings/shoes');
  await expect(page.getByRole('link', { name: /超长碳板竞速跑鞋/ })).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await shot(page, 'state-shoes-extreme-320-light');
  await page.unroute('**/api/v1/me/shoes*');

  const unexpectedConsoleErrors = consoleErrors.filter(
    (msg) => !/\b(409|503)\b|ERR_ABORTED|Failed to load resource/i.test(msg),
  );
  expect(unexpectedConsoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});
