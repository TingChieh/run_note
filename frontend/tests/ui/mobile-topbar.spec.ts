import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner } from '../fixtures/activities';

// Below the 800px shell breakpoint a floating top bar (brand, theme, 登录 for visitors, menu) replaces the desktop bar; there is no bottom bar.
const bar = (page: Page) => page.getByTestId('mobile-bar');
const menu = (page: Page) => page.locator('#app-navigation');
const nav = (page: Page) => page.getByRole('navigation', { name: '主要导航' });
const openMenu = (page: Page) => page.getByRole('button', { name: '打开导航' }).click();
async function ready(page: Page) {
  await expect(page.locator('header[data-auth-ready="true"]')).toHaveCount(1);
}
async function noOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
}
async function scrollBy(page: Page, dy: number) {
  await page.mouse.wheel(0, dy);
  await page.waitForTimeout(450);
}
function collectErrors(page: Page) {
  const errors: string[] = [];
  page.on('console', (message) => {
    if (message.type() === 'error') errors.push(message.text());
  });
  page.on('pageerror', (error) => errors.push(error.message));
  return errors;
}

test.describe('signed-in site owner', () => {
  test.beforeEach(async ({ page }) => {
    await installActivities(page);
    await loginRunner(page);
    await page.setViewportSize({ width: 390, height: 844 });
  });

  test('the menu reaches every section, 开跑, settings and sign-out', async ({ page }) => {
    const errors = collectErrors(page);
    await page.goto('/');
    await ready(page);
    await expect(nav(page)).toBeHidden();
    await openMenu(page);
    await expect(nav(page).getByRole('link')).toHaveText([
      '数据汇总',
      '个人记录',
      '跑步记录',
      '一起跑步',
      '个人足迹',
      '常跑路线',
      'AI 助手',
      '身心健康',
    ]);
    await expect(nav(page).getByRole('link', { name: '数据汇总' })).toHaveAttribute('aria-current', 'page');
    await expect(menu(page).getByRole('link', { name: '开跑', exact: true })).toHaveAttribute(
      'href',
      '/activities/record',
    );
    await expect(menu(page).getByRole('button', { name: '退出登录', exact: true })).toBeVisible();
    await menu(page).getByRole('link', { name: '设置', exact: true }).click();
    await expect(page).toHaveURL(/\/settings$/);
    await expect(nav(page), 'navigating closes the menu').toBeHidden();
    await openMenu(page);
    await nav(page).getByRole('link', { name: '个人足迹' }).click();
    await expect(page).toHaveURL(/\/footprints$/);
    await expect(nav(page)).toBeHidden();
    await noOverflow(page);
    expect(errors).toEqual([]);
  });

  test('Escape and a tap outside close the menu; Escape hands focus back to its button', async ({ page }) => {
    await page.goto('/');
    await ready(page);
    await openMenu(page);
    await expect(nav(page)).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(nav(page)).toBeHidden();
    await expect(page.getByRole('button', { name: '打开导航' })).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(nav(page)).toBeVisible();
    await page.mouse.click(195, 830);
    await expect(nav(page)).toBeHidden();
    await expect(page).toHaveURL(/\/$/);
  });

  test('scrolling down tucks the bar away, scrolling up brings it back, and nothing sits at the bottom', async ({
    page,
  }) => {
    await page.goto('/');
    await ready(page);
    await expect(page.getByTestId('annual-distance')).toBeVisible();
    await scrollBy(page, 700);
    await expect(bar(page)).toBeHidden();
    // The development-only glass tuner floats bottom right; production builds have none.
    const bottom = await page.evaluate(
      () =>
        [20, 195, 370]
          .map((x) => document.elementFromPoint(x, innerHeight - 24))
          .filter((el) => {
            for (let node = el; node; node = node.parentElement)
              if (getComputedStyle(node).position === 'fixed' && !node.closest('.glass-tuner')) return true;
            return false;
          }).length,
    );
    expect(bottom, 'no fixed bar over the bottom edge').toBe(0);
    await scrollBy(page, -60);
    await expect(bar(page)).toBeVisible();
  });

  test('targets are at least 44px and nothing overflows at 320, 390 and 768, menu open', async ({ page }) => {
    for (const [width, height] of [
      [320, 568],
      [390, 844],
      [768, 1024],
    ] as const) {
      await page.setViewportSize({ width, height });
      await page.goto('/');
      await ready(page);
      await openMenu(page);
      await expect(nav(page)).toBeVisible();
      const small = await page.evaluate(() =>
        [...document.querySelectorAll<HTMLElement>('.mobile-bar :is(a, button), #app-navigation :is(a, button)')]
          .filter((el) => el.offsetWidth && (el.offsetHeight < 44 || el.offsetWidth < 44))
          .map((el) => el.textContent),
      );
      expect(small, `${width}px`).toEqual([]);
      const box = (await menu(page).boundingBox())!;
      expect(box.y + box.height, `${width}px: the menu fits the screen`).toBeLessThanOrEqual(height);
      await menu(page).getByRole('button', { name: '退出登录', exact: true }).scrollIntoViewIfNeeded();
      await expect(menu(page).getByRole('button', { name: '退出登录', exact: true })).toBeInViewport();
      await noOverflow(page);
    }
  });

  test('safe-area insets pad the bar and the page once, without doubling', async ({ page }) => {
    const cdp = await page.context().newCDPSession(page);
    await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: 47, bottom: 34 } });
    await page.goto('/');
    await ready(page);
    expect(await page.locator('meta[name="viewport"]').getAttribute('content')).toContain('viewport-fit=cover');
    const metrics = await page.evaluate(() => {
      const box = document.querySelector('.mobile-bar')!.getBoundingClientRect();
      return {
        barTop: box.top,
        headerGap: document.querySelector('.page-header')!.getBoundingClientRect().top - box.bottom,
        contentPadding: parseFloat(getComputedStyle(document.querySelector('.content-column')!).paddingBottom),
      };
    });
    expect(metrics.barTop, 'the bar floats 8px below the status bar').toBeCloseTo(47 + 8, 0);
    expect(metrics.headerGap, 'the page starts right below the bar').toBeGreaterThanOrEqual(8);
    expect(metrics.headerGap).toBeLessThanOrEqual(24);
    expect(metrics.contentPadding, 'content clears the gesture area once').toBeCloseTo(34, 0);
  });

  test('a keyboard user never lands under the bar when tabbing back up', async ({ page }) => {
    await page.goto('/settings');
    await ready(page);
    await expect(page.getByRole('heading', { level: 1, name: '设置', exact: true })).toBeVisible();
    await page.addStyleTag({ content: '.glass-tuner { display: none !important; }' });
    await page.locator('.app-footer a').last().focus();
    for (let i = 0; i < 25; i++) {
      await page.keyboard.press('Shift+Tab');
      const covered = await page.evaluate(() => {
        const el = document.activeElement as HTMLElement;
        const header = document.querySelector('.mobile-bar')!;
        if (el === document.body || el.matches('.skip-link') || header.closest('header')!.contains(el)) return null;
        if (getComputedStyle(header).visibility === 'hidden') return null;
        return el.getBoundingClientRect().bottom <= header.getBoundingClientRect().bottom ? el.textContent : null;
      });
      expect(covered).toBeNull();
    }
  });

  test('the recorder has no top bar and keeps primary action and page content above safe-area-inset-bottom', async ({
    page,
  }) => {
    const cdp = await page.context().newCDPSession(page);
    const cases = [
      { label: 'pkt110-logical', width: 347, height: 754, top: 39, bottom: 16 },
      { label: 'phone-390', width: 390, height: 844, top: 47, bottom: 34 },
      { label: 'tablet-768', width: 768, height: 1024, top: 24, bottom: 20 },
    ] as const;

    for (const vp of cases) {
      await page.setViewportSize({ width: vp.width, height: vp.height });
      await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: vp.top, bottom: vp.bottom } });
      await page.goto('/activities/record');
      await ready(page);
      await expect(page.getByTestId('mobile-bar')).toHaveCount(0);
      await expect(page.locator('.app-shell')).not.toHaveAttribute('data-mobile-bar');
      await expect(page.getByTestId('recording-start-btn')).toBeVisible();
      await noOverflow(page);

      const initial = await page.evaluate(() => {
        const startBtn = document.querySelector('[data-testid="recording-start-btn"]')!.getBoundingClientRect();
        const contentPadding = parseFloat(getComputedStyle(document.querySelector('.content-column')!).paddingBottom);
        const scrollPadBottom = parseFloat(getComputedStyle(document.documentElement).scrollPaddingBottom);
        return {
          startBottom: startBtn.bottom,
          innerHeight: window.innerHeight,
          contentPadding,
          scrollPadBottom,
        };
      });
      expect(initial.contentPadding, `${vp.label}: content clears bottom safe area once`).toBeCloseTo(vp.bottom, 0);
      expect(
        initial.scrollPadBottom,
        `${vp.label}: root scroll-padding clears bottom safe area`,
      ).toBeGreaterThanOrEqual(vp.bottom);
      expect(
        initial.startBottom,
        `${vp.label}: 开始跑步 stays above the system gesture area at initial scroll`,
      ).toBeLessThanOrEqual(initial.innerHeight - vp.bottom);

      await expect
        .poll(
          () =>
            page.evaluate(() => {
              window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'instant' });
              const footer = document.querySelector('.app-footer')!.getBoundingClientRect();
              return window.innerHeight - footer.bottom;
            }),
          `${vp.label}: scrolled footer clears bottom safe area`,
        )
        .toBeGreaterThanOrEqual(vp.bottom - 1);
    }

    // Native WebView fallback: Capacitor SystemBars injects --safe-area-inset-bottom; it applies when env() is 0 and never doubles when both match.
    await page.setViewportSize({ width: 390, height: 844 });
    await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: 0, bottom: 0 } });
    await page.evaluate(() => document.documentElement.style.setProperty('--safe-area-inset-bottom', '28px'));
    expect(
      await page.evaluate(() => parseFloat(getComputedStyle(document.querySelector('.content-column')!).paddingBottom)),
      'Capacitor --safe-area-inset-bottom fallback pads content when env() is 0',
    ).toBeCloseTo(28, 0);
    await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: 0, bottom: 28 } });
    expect(
      await page.evaluate(() => parseFloat(getComputedStyle(document.querySelector('.content-column')!).paddingBottom)),
      'env() and --safe-area-inset-bottom do not double-count',
    ).toBeCloseTo(28, 0);
  });

  test('desktop keeps its own bar and shows none of the phone chrome', async ({ page }) => {
    await page.setViewportSize({ width: 1440, height: 900 });
    await page.goto('/');
    await ready(page);
    await expect(nav(page)).toBeVisible();
    await expect(bar(page)).toBeHidden();
    await expect(menu(page).getByRole('link', { name: '开跑', exact: true })).toBeHidden();
  });
});

test('visitors get 登录 in the bar and only the public sections in the menu', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/activities');
  await ready(page);
  await expect(bar(page).getByRole('link', { name: '登录', exact: true })).toHaveAttribute('href', '/admin');
  await openMenu(page);
  await expect(nav(page).getByRole('link')).toHaveText([
    '数据汇总',
    '个人记录',
    '跑步记录',
    '一起跑步',
    '个人足迹',
    '常跑路线',
  ]);
  await expect(menu(page).getByRole('link', { name: '开跑', exact: true })).toHaveCount(0);
  await noOverflow(page);
});

test('public-shell routes (/admin, /privacy) keep content above safe-area-inset-bottom', async ({ page }) => {
  const cdp = await page.context().newCDPSession(page);
  for (const [width, height, bottom] of [
    [390, 844, 34],
    [768, 1024, 20],
  ] as const) {
    await page.setViewportSize({ width, height });
    await cdp.send('Emulation.setSafeAreaInsetsOverride', { insets: { top: 47, bottom } });
    for (const path of ['/admin', '/privacy']) {
      await page.goto(path);
      await ready(page);
      await expect(page.locator('.public-shell')).toHaveCount(1);
      await expect(page.getByTestId('mobile-bar')).toHaveCount(0);
      await noOverflow(page);
      const contentPadding = await page.evaluate(() =>
        parseFloat(getComputedStyle(document.querySelector('.content-column')!).paddingBottom),
      );
      expect(contentPadding, `${width}px ${path}: content clears bottom safe area`).toBeCloseTo(bottom, 0);
      await expect
        .poll(
          () =>
            page.evaluate(() => {
              window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'instant' });
              const footer = document.querySelector('.app-footer')!.getBoundingClientRect();
              return window.innerHeight - footer.bottom;
            }),
          `${width}px ${path}: scrolled footer clears bottom safe area`,
        )
        .toBeGreaterThanOrEqual(bottom - 1);
    }
  }
});

test('a tap on the menu button before the page is interactive opens the menu once it is', async ({ page }) => {
  const ready = Promise.withResolvers<void>();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.route(
    (url) => /generated\/client\/app\.js|_app\/immutable\/entry/.test(url.pathname),
    async (route) => {
      await ready.promise;
      await route.continue();
    },
  );
  await page.goto('/dashboard', { waitUntil: 'commit' });
  await page.getByRole('button', { name: '打开导航' }).click();
  await expect(page.locator('#app-navigation')).not.toHaveClass(/nav-open/);
  ready.resolve();
  await expect(page.getByRole('button', { name: '关闭导航' })).toHaveAttribute('aria-expanded', 'true');
  await expect(page.locator('#app-navigation').getByRole('link', { name: '跑步记录', exact: true })).toBeVisible();
});

test('every page starts at the same height: bar and title line up on signed-in, login and privacy pages', async ({
  page,
  browser,
}) => {
  // Entrance animations would shift the header while it is measured.
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await installActivities(page);
  await loginRunner(page);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/dashboard');
  await ready(page);
  const cap = (target: Page) =>
    target.locator('.page-header').evaluate((el) => {
      const top = (node: Element) => Math.round(node.getBoundingClientRect().top + window.scrollY);
      return { bar: top(document.querySelector('.mobile-bar, .public-header')!), cap: top(el) };
    });
  const own = await cap(page);
  const context = await browser.newContext({
    viewport: { width: 390, height: 844 },
    reducedMotion: 'reduce',
    baseURL: new URL(page.url()).origin,
  });
  try {
    const visitor = await context.newPage();
    for (const path of ['/admin', '/privacy']) {
      await visitor.goto(path);
      await ready(visitor);
      await expect(visitor.locator('.page-header')).toBeVisible();
      await expect(visitor.locator('.page-header .page-description')).toHaveCount(0);
      const other = await cap(visitor);
      expect(Math.abs(other.bar - own.bar), `${path} bar`).toBeLessThanOrEqual(1);
      expect(Math.abs(other.cap - own.cap), `${path} header`).toBeLessThanOrEqual(2);
    }
  } finally {
    await context.close();
  }
});

test('the way back is one link above the title, top left, on every child page', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  await page.setViewportSize({ width: 390, height: 844 });
  for (const [path, label, href] of [
    ['/footprints/exploration', '运动足迹', '/footprints'],
    ['/ai/memory', 'AI 助手', '/ai'],
    ['/activities/strength', '跑步记录', '/activities'],
    ['/activities/strength/new', '力量训练', '/activities/strength'],
    ['/workspace/records/recap', '个人记录', '/workspace/records'],
    ['/privacy', '展示页面', '/'],
  ] as const) {
    await page.goto(path);
    const back = page.getByRole('link', { name: `返回${label}`, exact: true });
    await expect(back, path).toHaveAttribute('href', new RegExp(`${href}$`));
    await expect(back, path).toHaveCount(1);
    const [link, title] = await Promise.all([back.boundingBox(), page.locator('h1').first().boundingBox()]);
    expect(link!.height, path).toBeGreaterThanOrEqual(44);
    expect(link!.x, path).toBeLessThan(60);
    expect(link!.y, path).toBeLessThan(title!.y);
  }
});

test('phone headers keep the main actions on one line and put the rest in the ⋯ menu', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  for (const width of [390, 320]) {
    await page.setViewportSize({ width, height: 844 });
    await page.goto('/activities');
    await ready(page);
    const header = page.locator('.page-header');
    const actions = header.locator('.page-actions');
    await expect(actions.getByRole('link', { name: '记录跑步' })).toBeVisible();
    await expect(actions.getByRole('button', { name: '导入轨迹' })).toBeVisible();
    for (const name of ['编辑', '生成分享图'])
      await expect(actions.getByRole('button', { name, exact: true })).toBeHidden();
    expect((await actions.boundingBox())!.height, `${width}px`).toBeLessThanOrEqual(48);
    await noOverflow(page);
  }

  const more = page.locator('.page-actions').getByRole('button', { name: '更多' });
  await more.click();
  const panel = page.getByRole('group', { name: '更多操作' });
  await expect(panel.getByRole('link', { name: '力量训练' })).toHaveAttribute('href', '/activities/strength');

  // 编辑 hands its place to 完成, and focus follows.
  await panel.getByRole('button', { name: '编辑记录' }).click();
  const done = page.locator('.page-actions').getByRole('button', { name: '完成', exact: true });
  await expect(done).toBeFocused();
  await expect(more).toBeHidden();
  await done.click();
  await expect(more).toBeFocused();

  // The share dialog opens from the menu and gives focus back to it.
  await more.click();
  await panel.getByRole('button', { name: '生成分享图' }).click();
  const dialog = page.getByRole('dialog', { name: '生成分享图' });
  await expect(dialog).toBeVisible();
  await expect(panel).toBeHidden();
  await dialog.getByRole('button', { name: '关闭' }).click();
  await expect(more).toBeFocused();

  await page.setViewportSize({ width: 1024, height: 800 });
  await expect(more).toBeHidden();
  await expect(page.locator('.page-actions').getByRole('button', { name: '生成分享图' })).toBeVisible();
});

test('the AI page keeps 记忆 and 隐私与同意 in the ⋯ menu on phones', async ({ page }) => {
  await loginRunner(page);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/ai');
  const toolbar = page.locator('.toolbar-actions');
  await expect(toolbar).toBeVisible();
  expect((await toolbar.boundingBox())!.height).toBeLessThanOrEqual(48);
  await toolbar.getByRole('button', { name: '更多' }).click();
  const panel = page.getByRole('group', { name: '更多操作' });
  await expect(panel.getByRole('link', { name: '记忆' })).toHaveAttribute('href', '/ai/memory');
  await panel.getByRole('button', { name: '隐私与同意' }).click();
  await expect(page.getByRole('dialog', { name: '隐私与数据使用同意' })).toBeVisible();
});

test('phone goals read as one table: week, month, year, with figures on shared columns', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  for (const width of [390, 320]) {
    await page.setViewportSize({ width, height: 844 });
    await page.goto('/dashboard');
    const rows = page.locator('.goal-card:not(.streak-card)');
    await expect(rows.locator('.goal-value strong')).toHaveCount(3);
    expect(
      await page.locator('.goal-card').evaluateAll((all) => all.map((el) => (el as HTMLElement).dataset.period)),
    ).toEqual(['week', 'month', 'year', 'streak']);
    const boxes = await rows.evaluateAll((all) =>
      all.map((el) => ({
        height: el.getBoundingClientRect().height,
        right: Math.round(el.querySelector('.goal-value strong')!.getBoundingClientRect().right),
      })),
    );
    for (const box of boxes) expect(box.height, `${width}px`).toBeLessThanOrEqual(112);
    expect(new Set(boxes.map((box) => box.right)).size, `${width}px`).toBe(1);
    await noOverflow(page);

    // Editing gives the field and both buttons their own room.
    await page.getByRole('button', { name: /(设置|调整)周目标/ }).click();
    const field = page.getByLabel('周目标距离（km）');
    await expect(field).toBeFocused();
    await expect(page.getByRole('button', { name: '保存周目标' })).toBeVisible();
    await noOverflow(page);
  }
});
