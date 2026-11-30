import { expect, test, type Page } from '@playwright/test';
import { join } from 'node:path';

const activity = '34567890-1234-4567-8899-012345678901';
const sampleShoe = '45d68910-3d3d-4c10-8e13-ea016883ff41';

async function signIn(page: Page, path: string) {
  await page.goto('/admin?next=' + encodeURIComponent(path));
  await page.getByLabel('邮箱', { exact: true }).fill('runner@example.com');
  await page.getByLabel('密码', { exact: true }).fill('Synthetic-ui-password-2026');
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await expect(page).toHaveURL((url) => url.pathname === path);
  await expect(page.locator('header').first()).toHaveAttribute('data-auth-ready', 'true');
}

test('moves shoes into settings, removes the activities button, redirects legacy URLs, and handles session expiry', async ({
  page,
  request,
}) => {
  await page.goto('/activities');
  await expect(page.getByRole('link', { name: '跑鞋', exact: true })).toHaveCount(0);
  await page.goto('/activities/shoes');
  await expect(page).toHaveURL(/\/admin\?next=/);
  await page.goto('/settings/shoes');
  await expect(page).toHaveURL(/\/admin\?next=/);

  await signIn(page, '/activities');
  await expect(page.getByRole('link', { name: '跑鞋', exact: true })).toHaveCount(0);

  // Legacy /activities/shoes redirects 303 to /settings/shoes preserving query parameters.
  const redirect = await page.request.get('/activities/shoes?status=retired&add=1', { maxRedirects: 0 });
  expect(redirect.status()).toBe(303);
  expect(redirect.headers().location).toBe('/settings/shoes?status=retired&add=1');
  expect((await request.get('/settings/shoes', { maxRedirects: 0 })).status()).toBe(303);

  await page.goto('/settings');
  const tabs = page.getByRole('navigation', { name: '设置分区' });
  await tabs.getByRole('link', { name: /跑鞋/ }).click();
  await expect(page).toHaveURL(/\/settings\/shoes$/);
  await expect(page.getByRole('heading', { level: 1, name: '跑鞋', exact: true })).toBeVisible();

  await page.goto('/p/runner/activities');
  await expect(page.getByRole('link', { name: '跑鞋', exact: true })).toHaveCount(0);

  await page.route('**/api/v1/me/shoes?*', (route) =>
    route.fulfill({ status: 401, json: { data: null, error: { code: 'AUTH_REQUIRED' } } }),
  );
  await page.goto('/settings/shoes');
  await expect(page).toHaveURL(/\/admin\?reason=expired/);
  await expect(page.getByText('长距离训练鞋')).toHaveCount(0);
});

test('a delayed list response cannot replace the selected shoe group', async ({ page }) => {
  await signIn(page, '/settings/shoes');
  const list = page.getByRole('region', { name: '跑鞋列表' });
  const active = list.getByRole('button', { name: '使用中', exact: true });
  const retired = list.getByRole('button', { name: '已退役', exact: true });
  const activeCards = list.locator('.shoe-card:not([href*="status=retired"])');
  const retiredCards = list.locator('.shoe-card[href*="status=retired"]');
  await expect(activeCards).toHaveCount(2);

  for (const { target, visited, group, expected, unexpected, expectedCount, wrongCard } of [
    {
      target: active,
      visited: retired,
      group: 'retired',
      expected: activeCards,
      unexpected: retiredCards,
      expectedCount: 2,
      wrongCard: '.shoe-card[href*="status=retired"]',
    },
    {
      target: retired,
      visited: active,
      group: 'active',
      expected: retiredCards,
      unexpected: activeCards,
      expectedCount: 1,
      wrongCard: '.shoe-card:not([href*="status=retired"])',
    },
  ]) {
    await target.click();
    await expect(expected).toHaveCount(expectedCount);
    const matches = (url: URL) => url.pathname === '/api/v1/me/shoes' && url.searchParams.get('status') === group;
    const held = Promise.withResolvers<void>();
    await page.route(
      matches,
      async (route) => {
        await held.promise;
        await route.fallback();
      },
      { times: 1 },
    );
    const started = page.waitForRequest((request) => matches(new URL(request.url())));
    await visited.click();
    await started;
    await expect(visited).toHaveAttribute('aria-pressed', 'true');
    await target.click();
    await expect(target).toHaveAttribute('aria-pressed', 'true');
    await expect(expected).toHaveCount(expectedCount);

    const monitor = await list.evaluateHandle((element, selector) => {
      let flashed = false;
      const observer = new MutationObserver(() => {
        flashed ||= !!element.querySelector(selector);
      });
      observer.observe(element, { childList: true, subtree: true });
      return () => {
        observer.disconnect();
        return flashed;
      };
    }, wrongCard);
    const response = page.waitForResponse((result) => matches(new URL(result.url())));
    held.resolve();
    await (await response).finished();
    await expect(list).toHaveAttribute('aria-busy', 'false');
    await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
    await expect(target).toHaveAttribute('aria-pressed', 'true');
    await expect(unexpected).toHaveCount(0);
    await expect(expected).toHaveCount(expectedCount);
    expect(await monitor.evaluate((stop) => stop())).toBe(false);
  }
});

test('header and list counts stay aligned with the active filter across loading, 503 errors, and out-of-order responses', async ({
  page,
}) => {
  await signIn(page, '/settings/shoes');
  const headerMeta = page.getByTestId('page-meta');
  const colophon = page.getByTestId('settings-colophon');
  const list = page.getByRole('region', { name: '跑鞋列表' });
  const listCount = list.locator('.inventory-count');
  const active = list.getByRole('button', { name: '使用中', exact: true });
  const retired = list.getByRole('button', { name: '已退役', exact: true });
  const isShoesList = (url: URL, group: 'active' | 'retired') =>
    url.pathname === '/api/v1/me/shoes' && url.searchParams.get('status') === group;

  // 1. Success on both filters updates header meta, colophon, and list count.
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(colophon).toContainText('跑鞋档案 · 2 双使用中');
  await expect(listCount).toHaveText('2 双');

  await retired.click();
  await expect(retired).toHaveAttribute('aria-pressed', 'true');
  await expect(headerMeta).toHaveText('1 双已退役');
  await expect(colophon).toContainText('跑鞋档案 · 1 双已退役');
  await expect(listCount).toHaveText('1 双');

  await active.click();
  await expect(active).toHaveAttribute('aria-pressed', 'true');
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(listCount).toHaveText('2 双');

  // 2. Loading with a previous count clears/neutralizes the count instead of showing a stale total.
  const holdRetired = Promise.withResolvers<void>();
  await page.route(
    (url) => isShoesList(url, 'retired'),
    async (route) => {
      await holdRetired.promise;
      await route.fallback();
    },
    { times: 1 },
  );
  const retiredStarted = page.waitForRequest((req) => isShoesList(new URL(req.url()), 'retired'));
  await retired.click();
  await retiredStarted;
  await expect(retired).toHaveAttribute('aria-pressed', 'true');
  await expect(list).toHaveAttribute('aria-busy', 'true');
  await expect(headerMeta).toHaveText('装备档案 · 跑鞋里程与提醒');
  await expect(headerMeta).not.toContainText('双');
  await expect(colophon).not.toContainText('双');
  await expect(listCount).toHaveCount(0);

  holdRetired.resolve();
  await expect(list).toHaveAttribute('aria-busy', 'false');
  await expect(headerMeta).toHaveText('1 双已退役');
  await expect(listCount).toHaveText('1 双');

  // Return to active (2 双使用中) for the 503 repro.
  await active.click();
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(listCount).toHaveText('2 双');

  // 3. Switching to retired with a suspended 503 leaves no stale count in header, colophon, or list.
  const hold503 = Promise.withResolvers<void>();
  await page.route(
    (url) => isShoesList(url, 'retired'),
    async (route) => {
      await hold503.promise;
      await route.fulfill({
        status: 503,
        json: { data: null, error: { code: 'UNAVAILABLE', message: '无法读取跑鞋列表' } },
      });
    },
    { times: 1 },
  );
  const errorStarted = page.waitForRequest((req) => isShoesList(new URL(req.url()), 'retired'));
  await retired.click();
  await errorStarted;
  await expect(headerMeta).toHaveText('装备档案 · 跑鞋里程与提醒');
  await expect(listCount).toHaveCount(0);

  hold503.resolve();
  await expect(list.getByRole('alert')).toContainText('无法读取跑鞋列表');
  await expect(list).toHaveAttribute('aria-busy', 'false');
  await expect(headerMeta).toHaveText('装备档案 · 跑鞋里程与提醒');
  await expect(headerMeta).not.toContainText('双');
  await expect(colophon).not.toContainText('双');
  await expect(listCount).toHaveCount(0);
  await expect(list.locator('.shoe-card')).toHaveCount(0);

  // Retry recovers cleanly to the retired count.
  await list.getByRole('button', { name: '重试', exact: true }).click();
  await expect(headerMeta).toHaveText('1 双已退役');
  await expect(listCount).toHaveText('1 双');

  // 4. Rapid filter switches and out-of-order responses never clobber the current filter count.
  await active.click();
  await expect(headerMeta).toHaveText('2 双使用中');

  const staleRetired = Promise.withResolvers<void>();
  await page.route(
    (url) => isShoesList(url, 'retired'),
    async (route) => {
      await staleRetired.promise;
      await route.fulfill({
        status: 200,
        json: { data: { items: [], total: 99, limit: 20, offset: 0 }, error: null },
      });
    },
    { times: 1 },
  );
  const firstRetiredReq = page.waitForRequest((req) => isShoesList(new URL(req.url()), 'retired'));
  await retired.click();
  await firstRetiredReq;
  await expect(headerMeta).toHaveText('装备档案 · 跑鞋里程与提醒');

  // Rapidly switch back to active, then to retired (fresh request completes while stale first request is still held).
  await active.click();
  await expect(headerMeta).toHaveText('2 双使用中');
  await retired.click();
  await expect(headerMeta).toHaveText('1 双已退役');
  await expect(listCount).toHaveText('1 双');

  // Release the stale first retired response; its outdated token must not overwrite total=1 with 99.
  const staleRetiredRes = page.waitForResponse((res) => isShoesList(new URL(res.url()), 'retired'));
  staleRetired.resolve();
  await staleRetiredRes;
  await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
  await expect(headerMeta).toHaveText('1 双已退役');
  await expect(listCount).toHaveText('1 双');

  // Also verify an out-of-order 503 after switching away to active leaves 2 双使用中 intact.
  await active.click();
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(listCount).toHaveText('2 双');
  const stale503 = Promise.withResolvers<void>();
  await page.route(
    (url) => isShoesList(url, 'retired'),
    async (route) => {
      await stale503.promise;
      await route.fulfill({
        status: 503,
        json: { data: null, error: { code: 'UNAVAILABLE', message: '过期错误' } },
      });
    },
    { times: 1 },
  );
  const secondRetiredReq = page.waitForRequest((req) => isShoesList(new URL(req.url()), 'retired'));
  await retired.click();
  await secondRetiredReq;
  await expect(headerMeta).toHaveText('装备档案 · 跑鞋里程与提醒');
  await active.click();
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(listCount).toHaveText('2 双');

  const stale503Response = page.waitForResponse(
    (res) => isShoesList(new URL(res.url()), 'retired') && res.status() === 503,
  );
  stale503.resolve();
  await stale503Response;
  await page.evaluate(() => new Promise((resolve) => requestAnimationFrame(() => requestAnimationFrame(resolve))));
  await expect(list).toHaveAttribute('aria-busy', 'false');
  await expect(headerMeta).toHaveText('2 双使用中');
  await expect(listCount).toHaveText('2 双');
  await expect(list.getByRole('alert')).toHaveCount(0);
});

test('creates a shoe at 320px, restores dialog focus, confirms retire, and recovers a referenced shoe', async ({
  page,
}) => {
  await page.setViewportSize({ width: 320, height: 800 });
  await signIn(page, '/settings/shoes');
  const add = page.getByRole('button', { name: /添加跑鞋/ });
  await add.focus();
  await page.keyboard.press('Enter');
  const dialog = page.getByRole('dialog', { name: '添加跑鞋' });
  await expect(dialog.getByLabel('鞋名')).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(add).toBeFocused();
  await add.click();
  const title = 'LONG'.repeat(20);
  await dialog.getByLabel('鞋名').fill(title);
  await dialog.getByLabel('初始里程（km）').fill('999999.999999');
  await dialog.getByRole('button', { name: '保存跑鞋', exact: true }).click();
  await expect(page.getByRole('heading', { name: title, exact: true })).toBeVisible();
  await expect(page.getByRole('region', { name: '里程' })).toContainText('1,000,000.0 km');
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(320);

  await page.getByRole('link', { name: /跑鞋列表/ }).click();
  await page.getByRole('link', { name: /长距离训练鞋/ }).click();
  await expect(page.getByRole('heading', { name: '长距离训练鞋' })).toBeFocused();
  await page.getByRole('link', { name: /跑鞋列表/ }).click();
  await expect(page.getByRole('link', { name: /长距离训练鞋/ })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: '长距离训练鞋' })).toBeFocused();

  await page.getByRole('button', { name: '删除跑鞋', exact: true }).click();
  const deleteDialog = page.getByRole('dialog', { name: '删除跑鞋？' });
  await deleteDialog.getByRole('button', { name: '确认删除' }).click();
  await expect(deleteDialog.getByRole('alert')).toContainText('关联活动');
  await page.keyboard.press('Escape');
  await expect(page.getByRole('button', { name: '删除跑鞋', exact: true })).toBeFocused();

  const retireButton = page.getByRole('button', { name: '退役跑鞋', exact: true });
  await retireButton.click();
  const retireDialog = page.getByRole('dialog', { name: '退役跑鞋？' });
  await expect(retireDialog).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(retireButton).toBeFocused();
  await retireButton.click();
  await retireDialog.getByRole('button', { name: '确认退役', exact: true }).click();
  await expect(page.getByRole('status').filter({ hasText: '跑鞋已退役' })).toBeVisible();
  await expect(page.getByRole('region', { name: '里程' })).not.toContainText('替换里程');
  await page.getByRole('button', { name: '恢复使用', exact: true }).click();
  await expect(page.getByRole('region', { name: '里程' })).toContainText('接近替换里程');
});

test('the activity exposes the retired current binding, links back to settings, and supports unbinding', async ({
  page,
}) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signIn(page, '/settings/shoes');
  await page.getByRole('link', { name: /长距离训练鞋/ }).click();
  await page.getByRole('button', { name: '退役跑鞋', exact: true }).click();
  await page.getByRole('dialog', { name: '退役跑鞋？' }).getByRole('button', { name: '确认退役', exact: true }).click();
  await expect(page.getByRole('button', { name: '恢复使用' })).toBeVisible();

  await page.goto('/activities/' + activity);
  const binding = page.getByRole('region', { name: '活动的跑鞋' });
  const manageLink = binding.getByRole('link', { name: /管理跑鞋/ });
  await expect(manageLink).toHaveAttribute('href', `/settings/shoes?status=retired&id=${sampleShoe}`);
  const picker = binding.getByRole('combobox');
  await expect(picker).toHaveValue(sampleShoe);
  await expect(binding).toContainText('长距离训练鞋（已退役）');
  await picker.selectOption('');
  await binding.getByRole('button', { name: '保存跑鞋' }).click();
  await expect(binding.getByRole('status')).toHaveText('已解绑跑鞋');
  await expect(picker.getByRole('option', { name: /长距离训练鞋/ })).toHaveCount(0);
  await page.goto('/p/runner/activities/' + activity);
  await expect(binding).toHaveCount(0);
});

for (const viewport of [
  { width: 1440, height: 900 },
  { width: 768, height: 1024 },
  { width: 390, height: 844 },
]) {
  for (const theme of ['light', 'dark']) {
    test('renders ' + viewport.width + 'px ' + theme + ' without overflow', async ({ page }, info) => {
      await page.setViewportSize(viewport);
      await page.addInitScript((value) => localStorage.setItem('runnote-theme', value), theme);
      await signIn(page, '/settings/shoes');
      await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
      await expect(page.getByRole('link', { name: /长距离训练鞋/ })).toBeVisible();
      const prefix = 'shoes-' + viewport.width + '-' + theme;
      const directory = process.env.RUNNOTE_SHOE_SCREENSHOTS;
      const screenshot = (name: string) =>
        page.screenshot({
          path: directory ? join(directory, name + '.png') : info.outputPath(name + '.png'),
          animations: 'disabled',
        });
      if (viewport.width >= 1024) {
        await expect(page.getByRole('region', { name: '里程' })).toContainText('762.4 km');
      } else {
        await expect(page.getByRole('region', { name: '跑鞋详情' })).toBeHidden();
      }
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width);
      await screenshot(prefix);
      if (viewport.width < 1024) {
        await page.getByRole('link', { name: /长距离训练鞋/ }).click();
        await expect(page.getByRole('region', { name: '里程' })).toContainText('762.4 km');
        await expect(page.getByRole('link', { name: /周末长距离/ })).toBeVisible();
        await screenshot(prefix + '-detail');
      }
      if (viewport.width === 390) {
        await page.goto('/activities/' + activity);
        await expect(page.getByRole('combobox')).toHaveValue(sampleShoe);
        await page.getByRole('region', { name: '活动的跑鞋' }).scrollIntoViewIfNeeded();
        await screenshot(prefix + '-binding');
      }
    });
  }
}
