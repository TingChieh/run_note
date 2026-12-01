import { expect, test, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { installActivities, loginRunner } from '../fixtures/activities.ts';

// ---- Receipt-first admin (item 194 slice 11) ----
// Synthetic API only (tests/fixtures/ui-api.mjs); isolated accounts created per test.

const csrf = { Origin: 'http://127.0.0.1:5191', 'X-CSRF-Token': 'ui-csrf' };
const VIEWPORTS = [
  [1440, 900],
  [768, 1024],
  [390, 844],
  [320, 568],
] as const;

async function setTheme(page: Page, theme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
  await page.evaluate((t) => {
    localStorage.setItem('runnote-theme', t);
    document.documentElement.dataset.themePreference = t;
    document.documentElement.dataset.theme = t;
    window.dispatchEvent(new Event('runnote-theme-change'));
  }, theme);
}

async function settle(page: Page) {
  await page.evaluate(() => (document.activeElement as HTMLElement | null)?.blur());
  await page.evaluate(() =>
    Promise.all(document.getAnimations().map((animation) => animation.finished.catch(() => undefined))),
  );
  await page.evaluate(() => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))));
}

async function closeDialogByEscape(page: Page, dialog: ReturnType<Page['getByRole']>) {
  const handle = await dialog.elementHandle();
  expect(handle).not.toBeNull();
  try {
    await handle!.evaluate((el) => {
      (el as HTMLElement & { __closed?: Promise<void> }).__closed = new Promise<void>((resolve) => {
        el.addEventListener('close', () => resolve(), { once: true });
      });
    });
    await page.keyboard.press('Escape');
    await handle!.evaluate(async (el) => {
      await (el as HTMLElement & { __closed?: Promise<void> }).__closed;
      delete (el as HTMLElement & { __closed?: Promise<void> }).__closed;
    });
  } finally {
    await handle!.dispose();
  }
  await expect(dialog).not.toBeVisible();
}

async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_ADMIN_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  await page.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
}

function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (m) => {
    if (m.type() !== 'error') return;
    if (m.location().url.startsWith('https://tiles.openfreemap.org/')) return;
    errors.push(m.text());
  });
  return errors;
}

const noOverflow = (page: Page) =>
  page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);

async function assertDisjointAndHitTestable(
  page: Page,
  scopeSelector: string,
  specs: Array<{
    name: string;
    selector: string;
    require44?: boolean;
    hitTest?: boolean;
  }>,
  disjointPairs: Array<[string, string]>,
  contextLabel: string,
) {
  const result = await page.evaluate(
    ({ scopeSel, items, pairs }) => {
      const scope = document.querySelector<HTMLElement>(scopeSel);
      if (!scope) return { errors: [`missing scope ${scopeSel}`] };
      scope.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
      const errors: string[] = [];
      const found = new Map<string, { el: HTMLElement; rect: DOMRect }>();
      for (const item of items) {
        const el = scope.querySelector<HTMLElement>(item.selector);
        if (!el) {
          errors.push(`missing ${item.name} (${item.selector})`);
          continue;
        }
        const rect = el.getBoundingClientRect();
        found.set(item.name, { el, rect });
        const pe = getComputedStyle(el).pointerEvents;
        if (pe === 'none') errors.push(`${item.name} has pointer-events: none`);
        if (item.require44 && (rect.width < 44 || rect.height < 44)) {
          errors.push(`${item.name} size ${rect.width.toFixed(1)}x${rect.height.toFixed(1)} < 44x44`);
        }
      }
      for (const [aName, bName] of pairs) {
        const a = found.get(aName);
        const b = found.get(bName);
        if (!a || !b) continue;
        const iw = Math.max(0, Math.min(a.rect.right, b.rect.right) - Math.max(a.rect.left, b.rect.left));
        const ih = Math.max(0, Math.min(a.rect.bottom, b.rect.bottom) - Math.max(a.rect.top, b.rect.top));
        if (iw > 0.5 && ih > 0.5) {
          errors.push(`${aName} overlaps ${bName} by ${iw.toFixed(1)}x${ih.toFixed(1)}px`);
        }
      }
      for (const item of items) {
        if (!item.hitTest) continue;
        const entry = found.get(item.name);
        if (!entry) continue;
        entry.el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
        const rect = entry.el.getBoundingClientRect();
        const cx = rect.left + rect.width / 2;
        const cy = rect.top + rect.height / 2;
        const hit = document.elementFromPoint(cx, cy);
        if (!hit || !entry.el.contains(hit)) {
          const hitDesc = hit
            ? `${hit.tagName.toLowerCase()}.${[...hit.classList].join('.')}[${(hit.getAttribute('aria-label') || hit.textContent || '').trim().slice(0, 24)}]`
            : 'null';
          errors.push(`${item.name} center (${cx.toFixed(1)},${cy.toFixed(1)}) hit ${hitDesc}`);
        }
      }
      return { errors };
    },
    { scopeSel: scopeSelector, items: specs, pairs: disjointPairs },
  );
  expect(result.errors, `${contextLabel} disjoint & hit-test`).toEqual([]);
}

/**
 * Checks every visible interactive element inside `rootSelector` meets the >= 44x44 CSS px touch target requirement.
 * - Native checkboxes inside `.select-hit` / `.checkbox-field` are measured by their enclosing `<label>` hit wrapper.
 * - Explicit exemptions (third-party / visually-hidden native controls):
 *   1. MapLibre internal zoom/attribution controls (`.maplibregl-ctrl-group`, `.maplibregl-ctrl-attrib`).
 *   2. `BasemapPicker`'s 1px visually-hidden native `<select aria-label="底图样式">` (backed by the visible `图层` button, which is still checked).
 */
async function assertAllInteractiveTargets(page: Page, rootSelector: string, contextLabel: string) {
  const failures = await page.evaluate(
    ({ rootSel }) => {
      const root = document.querySelector(rootSel);
      if (!root) return [`missing root ${rootSel}`];
      const nodes = [...root.querySelectorAll<HTMLElement>('a, button, input, select, textarea, summary')];
      const bad: string[] = [];
      for (const node of nodes) {
        if (node.closest('.maplibregl-ctrl-group, .maplibregl-ctrl-attrib')) continue;
        if (node.matches('select[aria-label="底图样式"]')) continue;
        const style = getComputedStyle(node);
        if (style.display === 'none' || style.visibility === 'hidden') continue;
        if (node.classList.contains('sr-only')) continue;
        const target =
          node.matches('input[type="checkbox"]') && node.closest('label.select-hit, label.checkbox-field')
            ? node.closest<HTMLElement>('label.select-hit, label.checkbox-field')!
            : node;
        const rect = target.getBoundingClientRect();
        if (rect.width === 0 && rect.height === 0) continue;
        if (rect.width < 44 || rect.height < 44) {
          const label = (
            node.getAttribute('aria-label') ||
            node.textContent?.trim() ||
            node.getAttribute('name') ||
            node.tagName
          ).slice(0, 40);
          bad.push(`${node.tagName.toLowerCase()}[${label}]: ${rect.width.toFixed(1)}x${rect.height.toFixed(1)}`);
        }
      }
      return bad;
    },
    { rootSel: rootSelector },
  );
  expect(failures, `${contextLabel} interactive targets >= 44x44px`).toEqual([]);
}

async function provision(
  page: Page,
  options: {
    username: string;
    display_name: string;
    timezone?: string;
    is_active?: boolean;
    showcase_enabled?: boolean;
    email?: string;
  },
) {
  const response = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email: options.email ?? `${options.username}@example.com`,
      username: options.username,
      display_name: options.display_name,
      timezone: options.timezone ?? 'Asia/Shanghai',
      password: 'Synthetic-only-password',
      is_active: options.is_active ?? true,
      showcase_enabled: options.showcase_enabled ?? false,
    },
  });
  expect(response.status()).toBe(201);
  return (await response.json()).data;
}

async function scanSurfaces(page: Page, rootSelector: string, receiptTestId: string) {
  await expect
    .poll(() => page.evaluate(() => document.querySelectorAll('.rn-glass-surface').length))
    .toBeGreaterThan(0);
  await page.evaluate(() => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))));
  return page.evaluate(
    ({ rootSel, testId }) => {
      const shell = document.querySelector('.sport-theme.app-shell, .sport-theme.public-shell');
      const paper = document.querySelector(`[data-testid="${testId}"] .receipt-paper`);
      const header = document.querySelector(`${rootSel} .page-header`);
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBg: header ? getComputedStyle(header).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
        strayGlass: [...document.querySelectorAll(`${rootSel} *`)]
          .filter((el) => !el.closest('[data-glass-overlay]'))
          .filter(
            (el) =>
              /(^|\s)(rn-glass[\w-]*|liquid-glass|rn-frosted-glass)(\s|$)/.test(el.getAttribute('class') ?? '') ||
              getComputedStyle(el).backdropFilter !== 'none',
          )
          .map((el) => el.getAttribute('class') ?? el.tagName),
      };
    },
    { rootSel: rootSelector, testId: receiptTestId },
  );
}

test('Receipt-first 管理页在四种视口与深浅主题下完整、可读且不横向溢出', async ({ page }) => {
  test.setTimeout(300_000);
  const errors = watchErrors(page);
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());

  // 1. Unauthenticated /admin sign-in sheet
  await page.goto('/admin');
  await expect(page.getByTestId('admin-auth-receipt')).toBeVisible();
  await expect(page.getByRole('button', { name: '登录', exact: true })).toBeEnabled();
  for (const [w, h] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      await expect(page.getByRole('heading', { level: 1, name: '登录', exact: true })).toBeVisible();
      await expect.poll(() => noOverflow(page), `/admin login overflow at ${w}x${h} ${theme}`).toBe(true);
      await capture(page, `after-admin-login-${w}-${theme}`);
    }
  }

  // 2. Authenticated /admin hub + seed realistic accounts for /admin/users & read-only inspection
  await page.setViewportSize({ width: 1440, height: 900 });
  await loginRunner(page);
  const suffix = Date.now().toString(36);
  const subject = await provision(page, {
    username: `readonly_after_${suffix}`,
    display_name: '林晨',
    timezone: 'Asia/Shanghai',
    is_active: true,
    showcase_enabled: true,
  });
  await provision(page, {
    username: `paused_after_${suffix}`,
    display_name: '周远',
    timezone: 'UTC',
    is_active: false,
    showcase_enabled: false,
  });

  await page.goto('/admin');
  await expect(page.getByTestId('admin-hub-receipt')).toBeVisible();
  for (const [w, h] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      await expect(page.getByRole('heading', { level: 1, name: '站点管理', exact: true })).toBeVisible();
      await expect.poll(() => noOverflow(page), `/admin hub overflow at ${w}x${h} ${theme}`).toBe(true);
      await capture(page, `after-admin-hub-${w}-${theme}`);
    }
  }

  // 3. /admin/users
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/admin/users');
  await expect(page.getByTestId('settings-receipt')).toBeVisible();
  await expect(page.getByRole('rowheader', { name: new RegExp(`@readonly_after_${suffix} `) })).toBeVisible();
  for (const [w, h] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      await expect(page.getByRole('heading', { level: 1, name: '用户管理', exact: true })).toBeVisible();
      await expect.poll(() => noOverflow(page), `/admin/users overflow at ${w}x${h} ${theme}`).toBe(true);
      await capture(page, `after-admin-users-${w}-${theme}`);
      if (w === 1440) await capture(page, `after-admin-users-${w}-${theme}-full`, true);
    }
  }

  // 4. /admin/users/[id]/activities (list)
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto(`/admin/users/${subject.id}/activities`);
  await expect(page.getByTestId('admin-readonly-receipt')).toBeVisible();
  await expect(page.getByText('合成河畔晨跑')).toBeVisible();
  for (const [w, h] of [
    [1440, 900],
    [390, 844],
    [320, 568],
  ] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      await expect.poll(() => noOverflow(page), `/admin/users/[id]/activities overflow at ${w} ${theme}`).toBe(true);
      await capture(page, `after-admin-readonly-${w}-${theme}`);
    }
  }

  // 5. /admin/users/[id]/activities/[activityId] (detail)
  await page.setViewportSize({ width: 1440, height: 900 });
  await setTheme(page, 'light');
  await page.goto(`/admin/users/${subject.id}/activities/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa`);
  await expect(page.getByTestId('route-map-ready')).toBeVisible({ timeout: 20000 });
  await expect(page.getByRole('button', { name: '重试底图', exact: true })).toBeVisible({ timeout: 20000 });
  for (const [w, h] of [
    [1440, 900],
    [390, 844],
    [320, 568],
  ] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      await expect.poll(() => noOverflow(page), `/admin readonly detail overflow at ${w} ${theme}`).toBe(true);
      await capture(page, `after-admin-readonly-detail-${w}-${theme}`);
      if (w <= 390) await capture(page, `after-admin-readonly-detail-${w}-${theme}-full`, true);
    }
  }

  expect(errors).toEqual([]);
});

test('Receipt-first 纸面结构、票头、印章与严格玻璃边界（仅浮层带玻璃）', async ({ page }) => {
  test.setTimeout(180_000);
  const errors = watchErrors(page);
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());
  await page.setViewportSize({ width: 1440, height: 900 });

  // Unauthenticated /admin login sheet
  await page.goto('/admin');
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await settle(page);
    const receipt = page.getByTestId('admin-auth-receipt');
    await expect(receipt.locator('.page-header h1')).toHaveText('登录');
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(page.getByTestId('admin-auth-colophon').locator('.receipt-stamp')).toHaveText('受管账号');
    const surface = await scanSurfaces(page, '.receipt-admin', 'admin-auth-receipt');
    expect(surface.deskBg).not.toBe(surface.paperBg);
    expect(surface.headerBg).not.toBe(surface.paperBg);
    expect(surface.headerBlur).toBe('none');
    expect(surface.paperBlur).toBe('none');
    expect(surface.strayGlass).toEqual([]);
  }

  // Authenticated /admin hub
  await loginRunner(page);
  const subject = await provision(page, {
    username: `readonly_struct_${Date.now().toString(36)}`,
    display_name: '结构核对用户',
    is_active: true,
    showcase_enabled: false,
  });
  await page.goto('/admin');
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await settle(page);
    const receipt = page.getByTestId('admin-hub-receipt');
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(receipt.locator('.ledger-row')).toHaveCount(4);
    await expect(receipt.locator('.receipt-stamp')).toHaveText('站主');
    const surface = await scanSurfaces(page, '.receipt-admin', 'admin-hub-receipt');
    expect(surface.deskBg).not.toBe(surface.paperBg);
    expect(surface.headerBg).not.toBe(surface.paperBg);
    expect(surface.headerBlur).toBe('none');
    expect(surface.paperBlur).toBe('none');
    expect(surface.strayGlass).toEqual([]);
  }

  // /admin/users sheet + [data-glass-overlay] dialogs
  await page.goto('/admin/users');
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await settle(page);
    const receipt = page.getByTestId('settings-receipt');
    await expect(receipt.locator('.page-header h1')).toHaveText('用户管理');
    await expect(receipt.locator('.page-header .page-meta')).toContainText('站主管理 · 共');
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(page.getByTestId('settings-colophon')).toContainText('用户管理');
    const surface = await scanSurfaces(page, '.receipt-settings', 'settings-receipt');
    expect(surface.deskBg).not.toBe(surface.paperBg);
    expect(surface.headerBg).not.toBe(surface.paperBg);
    expect(surface.headerBlur).toBe('none');
    expect(surface.paperBlur).toBe('none');
    expect(surface.strayGlass).toEqual([]);
  }
  // All three dialogs carry explicit data-glass-overlay
  await page.getByRole('button', { name: '新增用户', exact: true }).click();
  await expect(page.getByRole('dialog', { name: '新增用户', exact: true })).toHaveAttribute('data-glass-overlay', '');
  await page.keyboard.press('Escape');

  const row = page.getByRole('row').filter({ has: page.getByRole('rowheader', { name: /结构核对用户/ }) });
  await row.getByRole('button', { name: '重置密码 结构核对用户', exact: true }).click();
  await expect(page.getByRole('dialog', { name: '重置用户密码', exact: true })).toHaveAttribute(
    'data-glass-overlay',
    '',
  );
  await page.keyboard.press('Escape');

  await row.getByRole('checkbox').check();
  await page.getByRole('button', { name: '删除所选', exact: true }).click();
  await expect(page.getByRole('dialog', { name: /永久删除 1 个用户/ })).toHaveAttribute('data-glass-overlay', '');
  await page.keyboard.press('Escape');

  // /admin/users/[id]/activities detail (map controls stay [data-glass-overlay], paper has zero stray glass)
  await page.goto(`/admin/users/${subject.id}/activities/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa`);
  await expect(page.getByTestId('route-map-ready')).toBeVisible({ timeout: 20000 });
  const detailSurface = await scanSurfaces(page, '.receipt-admin', 'admin-readonly-receipt');
  expect(detailSurface.deskBg).not.toBe(detailSurface.paperBg);
  expect(detailSurface.headerBg).not.toBe(detailSurface.paperBg);
  expect(detailSurface.headerBlur).toBe('none');
  expect(detailSurface.paperBlur).toBe('none');
  expect(detailSurface.strayGlass).toEqual([]);

  expect(errors).toEqual([]);
});

test('筛选、分页、无重复请求、空/加载/错误重试与破坏性确认状态', async ({ page }) => {
  test.setTimeout(180_000);
  await page.setViewportSize({ width: 1440, height: 900 });
  await loginRunner(page);
  await setTheme(page, 'light');

  // 1. Single initial load (no duplicate GET /api/v1/admin/users)
  let initialLoads = 0;
  const countListener = (req: { method: () => string; url: () => string }) => {
    if (req.method() === 'GET' && new URL(req.url()).pathname === '/api/v1/admin/users') initialLoads++;
  };
  page.on('request', countListener);
  await page.goto('/admin/users');
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();
  await settle(page);
  expect(initialLoads).toBe(1);
  page.off('request', countListener);

  // 2. Pagination (page 1 -> page 2 -> page 1) with synthetic 25-account response
  const mkUser = (i: number) => ({
    id: `20000000-0000-4000-8000-${String(i).padStart(12, '0')}`,
    email: `page_user_${i}@example.com`,
    username: `page_user_${i}`,
    display_name: `分页用户 ${i}`,
    timezone: 'Asia/Shanghai',
    bio: '',
    created_at: '2026-10-16T00:00:00Z',
    profile_is_public: false,
    is_admin: false,
    is_active: i % 2 === 0,
    showcase_enabled: false,
    together_allowed: false,
    together_enabled: false,
    wellbeing_allowed: true,
    wellbeing_enabled: true,
  });
  const syntheticAll = Array.from({ length: 25 }, (_, i) => mkUser(i + 1));
  await page.route('**/api/v1/admin/users?*', (route) => {
    const url = new URL(route.request().url());
    const offset = Number(url.searchParams.get('offset') ?? 0);
    const limit = Number(url.searchParams.get('limit') ?? 20);
    const search = (url.searchParams.get('search') ?? '').toLowerCase();
    const active = url.searchParams.get('is_active');
    const filtered = syntheticAll.filter(
      (u) =>
        (!search || u.email.includes(search) || u.username.includes(search)) &&
        (active === null || u.is_active === (active === 'true')),
    );
    return route.fulfill({
      json: {
        data: { items: filtered.slice(offset, offset + limit), total: filtered.length, limit, offset },
        error: null,
        meta: { request_id: 'ui' },
      },
    });
  });
  await page.goto('/admin/users');
  const pager = page.getByRole('navigation', { name: '用户分页' });
  await expect(pager).toContainText('第 1 / 2 页');
  await expect(pager.getByRole('button', { name: '上一页', exact: true })).toBeDisabled();
  await expect(pager.getByRole('button', { name: '下一页', exact: true })).toBeEnabled();
  await expect(page.getByTestId('admin-users-count')).toHaveText('共 25 位');

  await pager.getByRole('button', { name: '下一页', exact: true }).click();
  await expect(pager).toContainText('第 2 / 2 页');
  await expect(page.getByRole('rowheader', { name: /@page_user_25 / })).toBeVisible();
  await expect(pager.getByRole('button', { name: '上一页', exact: true })).toBeEnabled();
  await expect(pager.getByRole('button', { name: '下一页', exact: true })).toBeDisabled();

  // Filter by status resets to page 1
  await page.getByRole('group', { name: '登录状态' }).getByRole('button', { name: '已禁用', exact: true }).click();
  await expect(page.getByTestId('admin-users-count')).toHaveText('共 13 位');
  await expect(pager).toContainText('第 1 / 1 页');

  // Destructive confirm dialog screenshots (light & dark)
  await page.getByRole('row').nth(1).getByRole('checkbox').check();
  await page.getByRole('button', { name: '删除所选', exact: true }).click();
  const deleteDialog = page.getByRole('dialog', { name: '永久删除 1 个用户？', exact: true });
  await expect(deleteDialog).toBeVisible();
  await expect(deleteDialog.locator('.receipt-stamp')).toHaveText('不可恢复');
  await settle(page);
  await capture(page, 'state-admin-users-delete-1440-light');
  await setTheme(page, 'dark');
  await settle(page);
  await capture(page, 'state-admin-users-delete-1440-dark');
  await page.keyboard.press('Escape');
  await setTheme(page, 'light');

  // Editor dialog screenshot
  await page.getByRole('button', { name: '新增用户', exact: true }).click();
  await expect(page.getByRole('dialog', { name: '新增用户', exact: true })).toBeVisible();
  await settle(page);
  await capture(page, 'state-admin-users-editor-1440-light');
  await page.keyboard.press('Escape');
  await page.unroute('**/api/v1/admin/users?*');

  // 3. Empty state
  await page.route('**/api/v1/admin/users?*', (route) =>
    route.fulfill({
      json: { data: { items: [], total: 0, limit: 20, offset: 0 }, error: null, meta: { request_id: 'ui' } },
    }),
  );
  await page.goto('/admin/users');
  await expect(page.getByText('没有符合条件的用户。')).toBeVisible();
  await settle(page);
  await capture(page, 'state-admin-users-empty-1440-light');
  await page.unroute('**/api/v1/admin/users?*');

  // 4. Loading state (held > 250ms)
  let release!: () => void;
  const held = new Promise<void>((resolve) => (release = resolve));
  await page.route(
    '**/api/v1/admin/users?*',
    async (route) => {
      await held;
      await route.continue();
    },
    { times: 1 },
  );
  await page.goto('/admin/users');
  await expect(page.getByText('正在读取用户…')).toBeVisible();
  await settle(page);
  await capture(page, 'state-admin-users-loading-1440-light');
  release();
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();
  await page.unroute('**/api/v1/admin/users?*');

  // 5. Error + retry recovery on /admin/users
  await page.route(
    '**/api/v1/admin/users?*',
    (route) =>
      route.fulfill({
        status: 503,
        json: { data: null, error: { code: 'UNAVAILABLE', message: '用户服务暂时不可用' }, meta: { request_id: 'ui' } },
      }),
    { times: 1 },
  );
  await page.goto('/admin/users');
  await expect(page.getByRole('alert')).toContainText('用户服务暂时不可用');
  await settle(page);
  await capture(page, 'state-admin-users-error-1440-light');
  await page.getByRole('button', { name: '重新读取用户', exact: true }).click();
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();

  // 6. Error + retry recovery on /admin/users/[id]/activities
  const subject = await provision(page, {
    username: `readonly_retry_${Date.now().toString(36)}`,
    display_name: '重试核对用户',
  });
  await page.route(
    `**/api/v1/admin/users/${subject.id}`,
    (route) =>
      route.fulfill({
        status: 503,
        json: { data: null, error: { code: 'UNAVAILABLE', message: '无法读取用户信息' }, meta: { request_id: 'ui' } },
      }),
    { times: 1 },
  );
  await page.goto(`/admin/users/${subject.id}/activities`);
  await expect(page.getByRole('alert')).toContainText('无法读取用户信息');
  await page.getByRole('button', { name: '重试', exact: true }).click();
  await expect(page.getByText('合成河畔晨跑')).toBeVisible();
});

test('角色权限隔离、403 无权访问、强制色、键盘焦点、44px 目标与 320px 极端值', async ({ page, browser }) => {
  test.setTimeout(180_000);
  await loginRunner(page);
  const suffix = Date.now().toString(36);

  // 1. Ordinary member role-gated visibility & 403 permission denied
  const member = await provision(page, {
    username: `member_gate_${suffix}`,
    display_name: '普通成员核对',
    is_active: true,
    showcase_enabled: false,
  });
  const memberCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const memberPage = await memberCtx.newPage();
  try {
    await memberPage.goto('/admin');
    await memberPage.getByLabel('邮箱', { exact: true }).fill(`member_gate_${suffix}@example.com`);
    await memberPage.getByLabel('密码', { exact: true }).fill('Synthetic-only-password');
    await memberPage.getByRole('button', { name: '登录', exact: true }).click();
    await expect(memberPage).toHaveURL(/\/workspace\/dashboard$/);

    await memberPage.goto('/admin');
    await setTheme(memberPage, 'light');
    await settle(memberPage);
    await expect(memberPage.getByRole('heading', { level: 1, name: '我的工作区', exact: true })).toBeVisible();
    await expect(memberPage.getByTestId('admin-hub-receipt').locator('.receipt-stamp')).toHaveText('个人账号');
    await expect(memberPage.getByRole('navigation', { name: '管理入口' }).getByRole('link')).toHaveCount(3);
    await expect(memberPage.getByRole('link', { name: '用户管理', exact: true })).toHaveCount(0);
    await capture(memberPage, 'state-admin-hub-member-1440-light');

    const forbiddenUsers = await memberPage.goto('/admin/users');
    expect(forbiddenUsers?.status()).toBe(403);
    await expect(memberPage.getByRole('heading', { level: 1, name: '无权访问', exact: true })).toBeVisible();
    await expect(memberPage.getByTestId('error-page')).toContainText('当前账号没有权限查看此页面');
    await settle(memberPage);
    await capture(memberPage, 'state-admin-forbidden-1440-light');

    const forbiddenReadonly = await memberPage.goto(`/admin/users/${member.id}/activities`);
    expect(forbiddenReadonly?.status()).toBe(403);
  } finally {
    await memberCtx.close();
  }

  // 2. Forced-colors across admin login, hub, users, readonly
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.emulateMedia({ forcedColors: 'active', reducedMotion: 'reduce' });
  await page.goto('/admin');
  await expect(page.getByTestId('admin-hub-receipt')).toBeVisible();
  expect(await noOverflow(page)).toBe(true);

  await page.goto('/admin/users');
  await expect(page.getByTestId('settings-receipt')).toBeVisible();
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();
  expect(await noOverflow(page)).toBe(true);
  await settle(page);
  await capture(page, 'state-admin-users-forced-colors-1440');

  const anonCtx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const anonPage = await anonCtx.newPage();
  try {
    await anonPage.emulateMedia({ forcedColors: 'active', reducedMotion: 'reduce' });
    await anonPage.goto('/admin');
    await expect(anonPage.getByTestId('admin-auth-receipt')).toBeVisible();
    expect(await noOverflow(anonPage)).toBe(true);
    await settle(anonPage);
    await capture(anonPage, 'state-admin-login-forced-colors-1440');
  } finally {
    await anonCtx.close();
  }

  // 3. Above-the-fold hub links at 320x568 & 390x844, keyboard focus-visible rings, disclosure summary, and >=44x44px targets across all admin routes
  await page.emulateMedia({ forcedColors: 'none', colorScheme: 'light', reducedMotion: 'reduce' });
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());

  // 3a. /admin hub: primary links (first link + 用户管理) visible in initial viewport above mobile tab bar at 320x568 & 390x844
  for (const [w, h] of [
    [320, 568],
    [390, 844],
  ] as const) {
    await page.setViewportSize({ width: w, height: h });
    await setTheme(page, 'light');
    await page.goto('/admin');
    await expect(page.getByTestId('admin-hub-receipt')).toBeVisible();
    await settle(page);
    const tabBarBox = (await page.getByRole('navigation', { name: '底部导航', exact: true }).boundingBox())!;
    for (const linkName of ['导入与管理记录', '用户管理']) {
      const box = (await page.getByRole('link', { name: linkName, exact: true }).boundingBox())!;
      expect(box.y, `${linkName} top inside viewport at ${w}x${h}`).toBeGreaterThanOrEqual(0);
      expect(
        box.y + box.height,
        `${linkName} bottom above mobile tab bar (${tabBarBox.y}px) at ${w}x${h}`,
      ).toBeLessThanOrEqual(tabBarBox.y);
    }
    await assertAllInteractiveTargets(page, '[data-testid="admin-hub-receipt"]', `/admin hub ${w}x${h}`);
  }

  // 3b. Unauthenticated /admin login sheet targets at 390x844
  const anonTargetCtx = await browser.newContext({ viewport: { width: 390, height: 844 } });
  const anonTargetPage = await anonTargetCtx.newPage();
  try {
    await anonTargetPage.goto('/admin');
    await expect(anonTargetPage.getByRole('button', { name: '登录', exact: true })).toBeEnabled();
    await assertAllInteractiveTargets(anonTargetPage, '[data-testid="admin-auth-receipt"]', '/admin login 390x844');
  } finally {
    await anonTargetCtx.close();
  }

  // 3c. /admin/users targets (toolbar, tabs, checkboxes, switches, row actions, batch bar, pager, details summary, dialogs) + keyboard focus
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto('/admin/users');
  await expect(page.getByRole('rowheader', { name: /· 站主/ })).toBeVisible();
  await assertAllInteractiveTargets(page, '[data-testid="settings-receipt"]', '/admin/users 390x844');

  // Verify checkbox hit target works via enclosing 44x44 label and batch selection toolbar targets also meet >=44x44
  await page.getByRole('checkbox', { name: '全选本页', exact: true }).check();
  await expect(page.getByRole('region', { name: '批量管理用户' })).toBeVisible();
  await assertAllInteractiveTargets(page, '.selection-toolbar', '/admin/users selection-toolbar 390x844');
  await page.getByRole('button', { name: '删除所选', exact: true }).click();
  const deleteDialog = page.getByRole('dialog', { name: /永久删除/ });
  await expect(deleteDialog).toBeVisible();
  await assertAllInteractiveTargets(page, 'dialog[open]', '/admin/users delete-dialog 390x844');
  await closeDialogByEscape(page, deleteDialog);

  await page.getByRole('button', { name: '新增用户', exact: true }).click();
  const createDialog = page.getByRole('dialog', { name: '新增用户', exact: true });
  await expect(createDialog).toBeVisible();
  await assertAllInteractiveTargets(page, 'dialog[open]', '/admin/users create-dialog 390x844');
  await closeDialogByEscape(page, createDialog);

  const memberRow = page
    .getByRole('row')
    .filter({ has: page.getByRole('rowheader', { name: new RegExp(`@member_gate_${suffix} `) }) });
  const resetTrigger = memberRow.getByRole('button', { name: '重置密码 普通成员核对', exact: true });
  await resetTrigger.click();
  const resetDialog = page.getByRole('dialog', { name: '重置用户密码', exact: true });
  await expect(resetDialog).toBeVisible();
  await assertAllInteractiveTargets(page, 'dialog[open]', '/admin/users reset-dialog 390x844');
  await settle(page);
  await capture(page, 'state-admin-users-reset-390-light');
  await closeDialogByEscape(page, resetDialog);
  await expect(resetTrigger).toBeFocused();

  const searchInput = page.getByLabel('邮箱或用户名', { exact: true });
  await searchInput.focus();
  await expect(searchInput).toBeFocused();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Tab');
  const firstTab = page.locator('.user-state-tabs > button').first();
  await expect(firstTab).toBeFocused();
  expect(await firstTab.evaluate((el) => getComputedStyle(el).outlineStyle)).toBe('solid');
  expect(await firstTab.evaluate((el) => parseFloat(getComputedStyle(el).outlineWidth))).toBeGreaterThanOrEqual(2);

  const noteDetails = page.locator('details.user-note');
  const noteSummary = noteDetails.locator('> summary');
  expect(await noteSummary.evaluate((el) => getComputedStyle(el).display)).toBe('list-item');
  await noteSummary.focus();
  await page.keyboard.press('Enter');
  await expect(noteDetails).toHaveAttribute('open', '');
  await page.keyboard.press('Space');
  await expect(noteDetails).not.toHaveAttribute('open', '');

  // 3d. /admin/users/[id]/activities list & detail targets (including RouteMap retry/privacy and disclosure summaries) at 390x844 and 320x568
  const readonlySubject = await provision(page, {
    username: `readonly_targets_${suffix}`,
    display_name: '触控核对用户',
    is_active: true,
    showcase_enabled: false,
  });
  await page.goto(`/admin/users/${readonlySubject.id}/activities`);
  await expect(page.getByText('合成河畔晨跑')).toBeVisible();
  await assertAllInteractiveTargets(page, '[data-testid="admin-readonly-receipt"]', '/admin readonly list 390x844');
  await page.goto(`/admin/users/${readonlySubject.id}/activities/aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa`);
  await expect(page.getByTestId('route-map-ready')).toBeVisible({ timeout: 20000 });
  const retryBasemap = page.getByRole('button', { name: '重试底图', exact: true });
  await expect(retryBasemap).toBeVisible({ timeout: 20000 });
  for (const [w, h] of [
    [390, 844],
    [320, 568],
  ] as const) {
    await page.setViewportSize({ width: w, height: h });
    await settle(page);
    expect(await noOverflow(page), `/admin readonly detail overflow at ${w}x${h}`).toBe(true);
    await assertAllInteractiveTargets(
      page,
      '[data-testid="admin-readonly-receipt"]',
      `/admin readonly detail ${w}x${h}`,
    );
    for (const label of ['地图与隐私说明', '数据质量与指标说明', '心率数据表']) {
      const summary = page.locator('summary', { hasText: label });
      expect(await summary.evaluate((el) => getComputedStyle(el).display)).toBe('list-item');
      const box = (await summary.boundingBox())!;
      expect(box.height, `${label} summary height >= 44px at ${w}x${h}`).toBeGreaterThanOrEqual(44);
      expect(box.width, `${label} summary width >= 44px at ${w}x${h}`).toBeGreaterThanOrEqual(44);
    }
    await assertDisjointAndHitTestable(
      page,
      '.readonly-map-well',
      [
        { name: 'recenter', selector: 'button[aria-label="回到路线"]', require44: true, hitTest: true },
        { name: 'retry', selector: 'button.basemap-retry', require44: true, hitTest: true },
        { name: 'privacy', selector: 'details.route-privacy-details > summary', require44: true, hitTest: true },
      ],
      [
        ['recenter', 'retry'],
        ['recenter', 'privacy'],
        ['retry', 'privacy'],
      ],
      `/admin readonly detail RouteMap ${w}x${h}`,
    );
  }
  await retryBasemap.focus();
  await expect(retryBasemap).toBeFocused();
  const privacyDetails = page.locator('details.route-privacy-details');
  const privacySummary = privacyDetails.locator('> summary');
  await privacySummary.focus();
  await expect(privacySummary).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(privacyDetails).toHaveAttribute('open', '');
  await page.keyboard.press('Space');
  await expect(privacyDetails).not.toHaveAttribute('open', '');

  // 4. Extreme long values at 320x568 with zero document overflow
  const extremeUsername = `ext_${suffix}`;
  await provision(page, {
    username: extremeUsername,
    display_name: 'LongNoSpaceAdminBoundaryCheckRunnerName320pxVerification1234567890',
    email: `very.long.synthetic.admin.user.overflow.boundary.${suffix}@sub.example.com`,
    timezone: 'America/Argentina/ComodRivadavia',
    is_active: true,
    showcase_enabled: true,
  });
  await page.setViewportSize({ width: 320, height: 568 });
  await setTheme(page, 'light');
  await page.goto('/admin/users');
  await page.getByLabel('邮箱或用户名', { exact: true }).fill(extremeUsername);
  await page.getByRole('button', { name: '搜索', exact: true }).click();
  await expect(page.getByRole('rowheader', { name: new RegExp(`@${extremeUsername} `) })).toBeVisible();
  await settle(page);
  expect(await noOverflow(page), '320px extreme /admin/users document overflow').toBe(true);
  await capture(page, 'state-admin-users-extreme-320-light', true);
});

test('共享嵌入态 RouteMap 在 320px 与 390px 底图失败时无重叠且中心命中各自控件', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  await installActivities(page);
  await page.route('https://tiles.openfreemap.org/**', (route) => route.abort());
  await loginRunner(page);

  await page.goto('/workspace/dashboard');
  const explorerRegion = page.getByRole('region', { name: '运动足迹', exact: true });
  await explorerRegion.scrollIntoViewIfNeeded();
  await expect(explorerRegion.getByTestId('route-map-ready')).toBeVisible({ timeout: 20000 });
  await expect(explorerRegion.getByRole('button', { name: '重试底图', exact: true })).toBeVisible({ timeout: 20000 });

  for (const [w, h] of [
    [320, 568],
    [390, 844],
  ] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width: w, height: h });
      await setTheme(page, theme);
      await settle(page);
      expect(await noOverflow(page), `/workspace/dashboard embedded RouteMap overflow at ${w}x${h} ${theme}`).toBe(
        true,
      );
      await assertDisjointAndHitTestable(
        page,
        '.explorer-route',
        [
          { name: 'recenter', selector: 'button[aria-label="回到路线"]', require44: true, hitTest: true },
          { name: 'notice', selector: '.map-basemap', hitTest: false },
          { name: 'noticeCopy', selector: '.map-basemap-copy', hitTest: true },
          { name: 'retry', selector: 'button.basemap-retry', require44: true, hitTest: true },
          { name: 'privacy', selector: 'details.route-privacy-details > summary', require44: true, hitTest: true },
          { name: 'prevArrow', selector: 'button.record-previous', require44: true, hitTest: false },
          { name: 'nextArrow', selector: 'button.record-next', require44: true, hitTest: false },
          { name: 'attrib', selector: '.maplibregl-ctrl-attrib', hitTest: false },
        ],
        [
          ['recenter', 'notice'],
          ['recenter', 'retry'],
          ['noticeCopy', 'retry'],
          ['notice', 'prevArrow'],
          ['notice', 'nextArrow'],
          ['notice', 'attrib'],
          ['recenter', 'privacy'],
          ['notice', 'privacy'],
        ],
        `/workspace/dashboard embedded RouteMap ${w}x${h} ${theme}`,
      );
      await explorerRegion
        .locator('.explorer-route')
        .evaluate((el) => el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' }));
      await settle(page);
      await capture(page, `state-embedded-routemap-basemap-failed-${w}-${theme}`);
    }
  }

  expect(errors).toEqual([]);
});
