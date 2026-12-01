import { expect, test, type Page } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';
import { openAccountMenu } from '../fixtures/top-navigation.ts';

const entries = [
  { name: '导入与管理记录', href: '/workspace/activities' },
  { name: '目标与数据汇总', href: '/workspace/dashboard' },
  { name: '账户设置', href: '/workspace/settings' },
  { name: '用户管理', href: '/admin/users' },
];

/** Desktop: the top bar's labelled links. Below 800px (the shell breakpoint) the bottom tab bar is the navigation. */
async function navigationLinks(page: Page, width: number) {
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
  if (width < 800) {
    const tabs = page.getByRole('navigation', { name: '底部导航', exact: true });
    await expect(tabs).toBeVisible();
    return tabs
      .locator(':scope > a')
      .evaluateAll((elements) =>
        elements.map((element) => ({ name: element.textContent!.trim(), href: element.getAttribute('href') })),
      );
  }
  return page
    .getByRole('navigation', { name: '主要导航', exact: true })
    .locator(':scope > a.nav-link')
    .evaluateAll((elements) =>
      elements.map((element) => ({ name: element.getAttribute('aria-label'), href: element.getAttribute('href') })),
    );
}

async function contentBounds(page: Page) {
  return page.locator('#main, .page-header').evaluateAll((elements) =>
    elements.map((element) => {
      const { x, width } = element.getBoundingClientRect();
      return { x, width };
    }),
  );
}

for (const width of [375, 390, 1440]) {
  for (const theme of ['light', 'dark'] as const) {
    test(`已登录站点管理复用应用导航与页面布局 ${width}px ${theme}`, async ({ page }) => {
      const errors: string[] = [];
      page.on('pageerror', (error) => errors.push(error.message));
      await page.setViewportSize({ width, height: 1000 });
      await page.emulateMedia({ reducedMotion: 'reduce', colorScheme: theme });
      await loginRunner(page);
      await page.goto('/dashboard');
      await expect(page.getByRole('heading', { name: '数据汇总', exact: true })).toBeVisible();
      const dashboardBounds = await contentBounds(page);
      const links = await navigationLinks(page, width);
      const account = await openAccountMenu(page);
      const accountLinks = await account
        .locator('a')
        .evaluateAll((elements) => elements.map((el) => el.getAttribute('href')));

      // Exercise both spellings; SvelteKit may canonicalize the trailing slash.
      await page.goto(theme === 'dark' ? '/admin/' : '/admin');
      await expect(page.getByRole('heading', { name: '站点管理', level: 1, exact: true })).toBeVisible();
      await expect(page.locator('.app-shell')).toHaveCount(1);
      await expect(page.locator('.public-header, #public-mobile-menu, .auth-content')).toHaveCount(0);
      await expect(page.getByRole('navigation', { name: '公开页面导航' })).toHaveCount(0);
      expect(await contentBounds(page)).toEqual(dashboardBounds);

      expect(await navigationLinks(page, width)).toEqual(links);
      await expect(page.locator('#app-navigation [aria-current="page"], .mobile-tabbar [aria-current]')).toHaveCount(0);
      const adminAccount = await openAccountMenu(page);
      expect(
        await adminAccount.locator('a').evaluateAll((elements) => elements.map((el) => el.getAttribute('href'))),
      ).toEqual(accountLinks);
      for (const entry of entries) {
        await expect(page.locator('header').getByRole('link', { name: entry.name, exact: true })).toHaveCount(0);
      }
      await page.keyboard.press('Escape');

      const card = page.getByRole('region', { name: '站点管理', exact: true });
      await expect(card).toHaveClass(/section-rule/);
      await expect(card.getByRole('navigation', { name: '管理入口' }).getByRole('link')).toHaveCount(entries.length);
      for (const entry of entries) {
        const link = card.getByRole('link', { name: entry.name, exact: true });
        await expect(link).toBeVisible();
        await expect(link).toHaveAttribute('href', entry.href);
        const box = (await link.boundingBox())!;
        expect(box.x).toBeGreaterThanOrEqual(0);
        expect(box.x + box.width).toBeLessThanOrEqual(width);
      }
      expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
      expect(await card.evaluate((el) => el.scrollWidth <= el.clientWidth)).toBe(true);
      const paperBounds = (await page.locator('[data-testid="admin-hub-receipt"] .receipt-paper').boundingBox())!;
      const cardBounds = (await card.boundingBox())!;
      const heroBounds = (await page.locator('.page-header').boundingBox())!;
      expect(paperBounds.x).toBe(heroBounds.x);
      expect(paperBounds.width).toBe(heroBounds.width);
      expect(cardBounds.x).toBeGreaterThan(paperBounds.x);
      expect(Math.abs((cardBounds.x - paperBounds.x) - (paperBounds.x + paperBounds.width - (cardBounds.x + cardBounds.width)))).toBeLessThanOrEqual(1);
      await page.screenshot({ path: `test-results/admin-unified-${width}-${theme}.png`, fullPage: true });

      const firstLink = card.getByRole('link', { name: entries[0].name, exact: true });
      await firstLink.focus();
      await expect(firstLink).toBeFocused();
      expect(await firstLink.evaluate((el) => getComputedStyle(el).outlineStyle)).toBe('solid');
      await page.keyboard.press('Tab');
      await expect(card.getByRole('link', { name: entries[1].name, exact: true })).toBeFocused();

      // Phones reach the summary through the 今天 tab; desktop through the top bar.
      const home =
        width < 800
          ? page
              .getByRole('navigation', { name: '底部导航', exact: true })
              .getByRole('link', { name: '今天', exact: true })
          : page
              .getByRole('navigation', { name: '主要导航', exact: true })
              .getByRole('link', { name: '数据汇总', exact: true });
      await home.click();
      await expect(page.getByRole('heading', { name: '数据汇总', exact: true })).toBeVisible();
      await expect(home).toHaveAttribute('aria-current', 'page');
      expect(errors).toEqual([]);
    });
  }

  test(`未登录管理页保留认证布局 ${width}px`, async ({ page }) => {
    await page.setViewportSize({ width, height: 1000 });
    await page.goto('/admin');
    await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');
    await expect(page.locator('.public-shell .public-header')).toBeVisible();
    await expect(page.locator('#main')).toHaveClass(/auth-content/);
    await expect(page.getByRole('heading', { name: '登录', exact: true })).toBeVisible();
    await expect(page.getByLabel('邮箱', { exact: true })).toBeVisible();
    const passwordInput = page.getByLabel('密码', { exact: true });
    await expect(passwordInput).toBeVisible();
    const toggleBtn = page.getByRole('button', { name: '显示密码', exact: true });
    await expect(toggleBtn).toBeVisible();
    const toggleBox = (await toggleBtn.boundingBox())!;
    expect(toggleBox.height, `显示密码按钮高度 >= 44px (${width}px)`).toBeGreaterThanOrEqual(44);
    expect(toggleBox.width, `显示密码按钮宽度 >= 44px (${width}px)`).toBeGreaterThanOrEqual(44);
    await toggleBtn.click();
    await expect(passwordInput).toHaveAttribute('type', 'text');
    await expect(page.getByRole('button', { name: '隐藏密码', exact: true })).toHaveAttribute('aria-pressed', 'true');
    await expect(page.getByRole('button', { name: '登录', exact: true })).toBeEnabled();
    await expect(page.locator('#app-navigation')).toHaveCount(0);
    if (width < 800) {
      await page.getByRole('button', { name: '打开导航', exact: true }).click();
      const menu = page.getByRole('navigation', { name: '公开页面导航' });
      await expect(menu.getByRole('link', { name: '跑步记录', exact: true })).toBeVisible();
      await expect(menu.getByRole('link', { name: '一起跑步', exact: true })).toBeVisible();
    }
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBe(true);
  });
}
