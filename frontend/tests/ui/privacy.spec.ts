import { expect, test, type Locator, type Page } from '@playwright/test';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { loginRunner } from '../fixtures/activities.ts';

const VIEWPORTS = [
  [1440, 900],
  [768, 1024],
  [390, 844],
  [320, 640],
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

async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_PRIVACY_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  await page.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
}

function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (err) => errors.push(err.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') errors.push(msg.text());
  });
  return errors;
}

async function contrastRatio(locator: Locator) {
  return locator.evaluate((el) => {
    const style = getComputedStyle(el);
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 1;
    const context = canvas.getContext('2d')!;
    const parse = (color: string) => {
      context.clearRect(0, 0, 1, 1);
      context.fillStyle = color;
      context.fillRect(0, 0, 1, 1);
      return [...context.getImageData(0, 0, 1, 1).data];
    };
    const over = (color: number[], background: number[]) =>
      color.slice(0, 3).map((channel, i) => (channel * color[3]) / 255 + background[i] * (1 - color[3] / 255));
    const layers: number[][] = [];
    for (let node: Element | null = el; node; node = node.parentElement) {
      layers.push(parse(getComputedStyle(node).backgroundColor));
    }
    const backgroundRGB = layers.reverse().reduce((bg, color) => over(color, bg), [255, 255, 255]);
    const luminance = (color: number[]) => {
      const rgb = color.map((n) => {
        const v = n / 255;
        return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
      });
      return rgb[0] * 0.2126 + rgb[1] * 0.7152 + rgb[2] * 0.0722;
    };
    const background = luminance(backgroundRGB);
    const foreground = luminance(over(parse(style.color), backgroundRGB));
    return (Math.max(background, foreground) + 0.05) / (Math.min(background, foreground) + 0.05);
  });
}

test('public /privacy route renders without login, includes required disclosures, and is reachable from footer', async ({
  page,
  request,
}) => {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  const ssr = await request.get('/privacy', { maxRedirects: 0 });
  expect(ssr.status()).toBe(200);
  const ssrHtml = await ssr.text();
  expect(ssrHtml).toContain('tingchieh77@outlook.com');
  expect(ssrHtml).toContain('RunNote 账号删除请求');
  expect(ssrHtml).toContain('id="data-deletion"');

  // Reachable from public footer without login.
  await page.goto('/');
  const footerPrivacyLink = page.locator('.app-footer').getByRole('link', { name: '隐私政策', exact: true });
  await expect(footerPrivacyLink).toHaveAttribute('href', '/privacy');
  await footerPrivacyLink.click();
  await expect(page).toHaveURL(/\/privacy$/);
  await expect(page.getByRole('heading', { level: 1, name: '隐私政策', exact: true })).toBeVisible();

  const main = page.locator('#main');
  await expect(main).toContainText('RunNote（个人项目）');
  await expect(main).toContainText('tingchieh77@outlook.com');
  await expect(main).toContainText('Health Connect');
  for (const metric of [
    '步数',
    '距离',
    '活动热量',
    '心率',
    '静息心率',
    '睡眠时长与分期',
    '运动记录',
    '心率变异性',
    '血氧饱和度',
    '最大摄氧量',
    '体重',
    '体脂率',
  ]) {
    await expect(main).toContainText(metric);
  }
  await expect(main).toContainText('默认仅本机读取；云端健康保存默认关闭');
  await expect(main).toContainText('每日健康汇总');
  await expect(main).toContainText('绝不上传原始采样点');
  await expect(main).toContainText('活动缺失指标填充');
  await expect(main).toContainText('活动填充不随「删除云端健康汇总」一并删除');
  await expect(main).toContainText('随活动元数据缓存于按账号隔离的本机 IndexedDB');
  await expect(main).toContainText('不出售你的个人数据');
  // UI assertions verify policy disclosure copy presence only and do not replace backend outbound data-flow tests.
  await expect(main).toContainText('当前会话中实际纳入的近期历史（可能按上下文限制裁剪）原样发送');
  for (const field of [
    '单次活动标识',
    '活动日期',
    '时区',
    '运动类别',
    '省份/城市名称',
    '足迹覆盖的国家/地区/城市名称',
  ]) {
    await expect(main).toContainText(field);
  }
  await expect(main).toContainText('含标记为私人或不公开的记录');
  await expect(main).toContainText('不能保证所有历史备份中的旧副本均按固定周期自动过期清除');
  await expect(main).toContainText('未成年人');

  const deletionSection = page.getByTestId('data-deletion-section');
  await expect(deletionSection).toHaveAttribute('id', 'data-deletion');
  await expect(deletionSection).toContainText('RunNote 账号删除请求');
  await expect(deletionSection).toContainText('tingchieh77@outlook.com');
  await expect(deletionSection).toContainText('身份核验');
  await expect(deletionSection).toContainText('站主账号受系统保护，不适用上述普通删除流程');
  await expect(deletionSection).toContainText('通过同一邮箱联系运营方单独处理');
  await expect(deletionSection).toContainText('7 个工作日时限亦不适用于站主账号或特殊类别请求');
  await expect(deletionSection).toContainText('历史备份留存说明');
  await expect(deletionSection).toContainText('不能保证所有历史备份中的旧数据均按固定周期自动过期');
  await expect(deletionSection).toContainText('安全与法律保留例外');
  await expect(page.getByTestId('deletion-email-link')).toHaveAttribute(
    'href',
    /^mailto:tingchieh77@outlook\.com\?subject=/,
  );
  await expect(page.getByTestId('deletion-mailto-cta')).toHaveAttribute(
    'href',
    /^mailto:tingchieh77@outlook\.com\?subject=/,
  );
  // Request-based deletion only: no public web form asking for personal data.
  await expect(deletionSection.locator('form')).toHaveCount(0);

  expect(consoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('in-app settings privacy area and health panel link to /privacy#data-deletion', async ({ page }) => {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  await loginRunner(page);
  await page.goto('/settings/preferences');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');

  const settingsLink = page.getByTestId('settings-data-deletion-link');
  await expect(settingsLink).toBeVisible();
  await expect(settingsLink).toHaveAttribute('href', '/privacy#data-deletion');

  const healthLink = page.getByTestId('health-data-deletion-link');
  await expect(healthLink).toBeVisible();
  await expect(healthLink).toHaveAttribute('href', '/privacy#data-deletion');

  await settingsLink.click();
  await expect(page).toHaveURL(/\/privacy#data-deletion$/);
  await expect(page.getByRole('heading', { level: 2, name: '账号与数据删除申请', exact: true })).toBeVisible();

  expect(consoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('/privacy is responsive at 1440x900, 768x1024, 390x844, and 320x640 in light and dark themes with zero console errors', async ({
  page,
}) => {
  const consoleErrors: string[] = [];
  const pageErrors: string[] = [];
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });
  page.on('pageerror', (err) => pageErrors.push(err.message));

  for (const viewport of [
    { width: 1440, height: 900 },
    { width: 768, height: 1024 },
    { width: 390, height: 844 },
    { width: 320, height: 640 },
  ]) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize(viewport);
      await page.emulateMedia({ colorScheme: theme });
      await page.goto('/privacy#data-deletion');
      await page.evaluate((value) => {
        localStorage.setItem('runnote-theme', value);
        document.documentElement.dataset.theme = value;
      }, theme);
      await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
      await expect(page.getByTestId('data-deletion-section')).toBeVisible();

      const metrics = await page.evaluate(() => ({
        scrollWidth: document.documentElement.scrollWidth,
        innerWidth: window.innerWidth,
      }));
      expect(metrics.scrollWidth, `overflow at ${viewport.width}x${viewport.height} ${theme}`).toBeLessThanOrEqual(
        metrics.innerWidth,
      );
    }
  }

  expect(consoleErrors).toEqual([]);
  expect(pageErrors).toEqual([]);
});

test('/privacy Receipt-first 纸面结构、票头、撕裂线、印章、对比度与玻璃边界（四视口 × 浅深色）', async ({ page }) => {
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/privacy');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');

  // Wait for shell glass enhancement to initialize so any missing .editorial-page exclusion surfaces.
  await expect
    .poll(() => page.evaluate(() => document.querySelectorAll('.rn-glass-surface').length))
    .toBeGreaterThan(0);

  const receipt = page.getByTestId('privacy-receipt');
  await expect(receipt).toBeVisible();
  await expect(receipt.locator('.serrated-edge')).toBeVisible();
  await expect(receipt.locator('.perforated-divider.is-notched')).toHaveCount(1);
  await expect(page.getByTestId('privacy-colophon')).toBeVisible();
  await expect(receipt.locator('.receipt-stamp')).toHaveCount(2);
  await expect(receipt.locator('.receipt-stamp').nth(0)).toHaveText('生效日期：2026-12-25');
  await expect(receipt.locator('.receipt-stamp').nth(1)).toHaveText('邮件核验处理');
  // The assistant reads wellbeing and daily health after consent, so the policy must not deny it.
  await expect(receipt).toContainText('备注、剂量与服用时间不会发送');
  await expect(receipt).toContainText('仅对未登录访客记录访问的页面类型');
  await expect(receipt).toContainText('撤回后不再发送');
  await expect(receipt).not.toContainText('永不进入');

  for (const [width, height] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await setTheme(page, theme);
      await page.evaluate(() => window.scrollTo({ top: 0, behavior: 'instant' }));
      await settle(page);

      const surface = await page.evaluate(() => {
        const shell = document.querySelector('.sport-theme.public-shell');
        const paper = document.querySelector('[data-testid="privacy-receipt"] .receipt-paper');
        const header = document.querySelector('.receipt-privacy .page-header');
        const holes = document.querySelector('[data-testid="privacy-receipt"] .binder-holes');
        return {
          overflow: document.documentElement.scrollWidth > document.documentElement.clientWidth,
          deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
          paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
          headerBg: header ? getComputedStyle(header).backgroundColor : '',
          headerBlur: header ? getComputedStyle(header).backdropFilter : '',
          paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
          holesDisplay: holes ? getComputedStyle(holes).display : '',
          strayGlass: [...document.querySelectorAll('.receipt-privacy *')]
            .filter((el) => !el.closest('[data-glass-overlay]'))
            .filter(
              (el) =>
                /(^|\s)(rn-glass[\w-]*|liquid-glass|rn-frosted-glass)(\s|$)/.test(el.getAttribute('class') ?? '') ||
                getComputedStyle(el).backdropFilter !== 'none',
            )
            .map((el) => el.getAttribute('class') ?? el.tagName),
        };
      });

      expect(surface.overflow, `horizontal overflow at ${width}x${height} ${theme}`).toBe(false);
      expect(surface.deskBg, `desk vs paper at ${width} ${theme}`).not.toBe(surface.paperBg);
      expect(surface.headerBg, `header vs paper at ${width} ${theme}`).not.toBe(surface.paperBg);
      expect(surface.headerBlur).toBe('none');
      expect(surface.paperBlur).toBe('none');
      expect(surface.strayGlass, `stray glass inside receipt at ${width} ${theme}`).toEqual([]);
      expect(surface.holesDisplay).toBe(width >= 1280 ? 'flex' : 'none');

      if (width === 1440) {
        expect(
          await contrastRatio(receipt.locator('.page-header h1')),
          `h1 contrast on ticket cap (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
        expect(
          await contrastRatio(receipt.locator('.page-header .page-meta')),
          `meta contrast on ticket cap (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
        expect(
          await contrastRatio(receipt.locator('#privacy-overview-title')),
          `h2 contrast on paper (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
        expect(
          await contrastRatio(receipt.locator('.privacy-meta-well .privacy-ledger-link')),
          `email link contrast on well (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
        expect(
          await contrastRatio(page.getByTestId('deletion-mailto-cta')),
          `primary CTA contrast (${theme})`,
        ).toBeGreaterThanOrEqual(4.5);
      }

      await capture(page, `after-privacy-${width}-${theme}`);
      if (width === 1440 || width === 390) {
        await page.evaluate(() => {
          document.getElementById('data-deletion')?.scrollIntoView({ block: 'start', behavior: 'instant' });
        });
        await settle(page);
        await capture(page, `after-privacy-deletion-${width}-${theme}`);
      }
      if (width === 1440) {
        await page.evaluate(() => {
          window.scrollTo({ top: document.documentElement.scrollHeight, behavior: 'instant' });
        });
        await settle(page);
        await capture(page, `after-privacy-colophon-${width}-${theme}`);
      }
    }
  }

  expect(errors).toEqual([]);
});

test('/privacy 标题层级、页内锚点、返回链接、链接目标、键盘焦点、reduced-motion、forced-colors 与 ≥44×44 命中区', async ({
  page,
}) => {
  const errors = watchErrors(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/privacy');
  await expect(page.locator('header')).toHaveAttribute('data-auth-ready', 'true');

  // 1. Heading hierarchy (single h1, no skipped levels, all sections labelled)
  const headingCheck = await page.evaluate(() => {
    const root = document.querySelector('.receipt-privacy')!;
    const headings = [...root.querySelectorAll('h1, h2, h3, h4, h5, h6')].map((h) => ({
      level: Number(h.tagName.slice(1)),
      text: h.textContent?.trim() ?? '',
    }));
    let skipped = false;
    for (let i = 1; i < headings.length; i++) {
      if (headings[i].level > headings[i - 1].level + 1) skipped = true;
    }
    const unlabelledSections = [...root.querySelectorAll('section')].filter(
      (s) => !s.getAttribute('aria-labelledby') && !s.getAttribute('aria-label'),
    ).length;
    return {
      h1Count: headings.filter((h) => h.level === 1).length,
      h2Count: headings.filter((h) => h.level === 2).length,
      skipped,
      unlabelledSections,
    };
  });
  expect(headingCheck).toEqual({ h1Count: 1, h2Count: 9, skipped: false, unlabelledSections: 0 });

  // 2. Link target integrity (all mailto links and in-page anchors point to valid targets)
  const linkAudit = await page.evaluate(() => {
    const root = document.querySelector('.receipt-privacy')!;
    const links = [...root.querySelectorAll<HTMLAnchorElement>('a[href]')].map((a) => ({
      href: a.getAttribute('href') ?? '',
      text: a.textContent?.trim() ?? '',
    }));
    const badMailto = links.filter(
      (l) => l.href.startsWith('mailto:') && !l.href.startsWith('mailto:tingchieh77@outlook.com'),
    );
    const brokenAnchors = links.filter((l) => l.href.startsWith('#') && !document.getElementById(l.href.slice(1)));
    return { total: links.length, badMailto, brokenAnchors };
  });
  expect(linkAudit.total).toBeGreaterThanOrEqual(7);
  expect(linkAudit.badMailto).toEqual([]);
  expect(linkAudit.brokenAnchors).toEqual([]);

  // 3. >= 44x44px touch targets & hit-test on all standalone interactive controls (1440 / 390 / 320)
  for (const [width, height] of [
    [1440, 900],
    [390, 844],
    [320, 640],
  ] as const) {
    await page.setViewportSize({ width, height });
    await setTheme(page, 'light');
    await settle(page);

    const targetFailures = await page.evaluate(() => {
      const root = document.querySelector('.receipt-privacy')!;
      const controls = [...root.querySelectorAll<HTMLElement>('a, button')];
      const bad: string[] = [];
      for (const el of controls) {
        // Inline sentence links inside prose paragraphs follow WCAG 2.2 SC 2.5.8 inline exception;
        // verify they remain visible and non-zero while standalone controls enforce >= 44x44px.
        const isInlineProseLink = el.matches('p a.privacy-link:not(.privacy-ledger-link)');
        el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'instant' });
        const rect = el.getBoundingClientRect();
        if (rect.width === 0 || rect.height === 0) {
          bad.push(`zero-size: ${el.textContent?.trim()}`);
          continue;
        }
        if (!isInlineProseLink && (rect.width < 44 || rect.height < 44)) {
          bad.push(`${el.textContent?.trim()}: ${rect.width.toFixed(1)}x${rect.height.toFixed(1)}`);
        }
        const hit = document.elementFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2);
        if (!hit || !el.contains(hit)) {
          bad.push(`occluded: ${el.textContent?.trim()}`);
        }
      }
      return bad;
    });
    expect(targetFailures, `touch targets & occlusion at ${width}x${height}`).toEqual([]);
  }

  // 4. In-page anchor navigation (#data-deletion from header CTA, #health-connect direct) without header occlusion
  for (const [width, height] of [
    [1440, 900],
    [390, 844],
  ] as const) {
    await page.setViewportSize({ width, height });
    await page.goto('/privacy');
    await page.locator('.receipt-privacy .page-header a[href="#data-deletion"]').click();
    await expect(page).toHaveURL(/\/privacy#data-deletion$/);
    const deletionTop = await page.evaluate(() => {
      const target = document.getElementById('data-deletion')!.getBoundingClientRect();
      const header = document.querySelector('.public-shell > header')!.getBoundingClientRect();
      const headerSticky = getComputedStyle(document.querySelector('.public-shell > header')!).position === 'sticky';
      return { targetTop: target.top, headerBottom: headerSticky ? header.bottom : 0 };
    });
    expect(deletionTop.targetTop, `#data-deletion clear of header at ${width}`).toBeGreaterThanOrEqual(
      deletionTop.headerBottom - 1,
    );

    await page.goto('/privacy#health-connect');
    const healthTop = await page.evaluate(() => {
      const target = document.getElementById('health-connect')!.getBoundingClientRect();
      const header = document.querySelector('.public-shell > header')!.getBoundingClientRect();
      const headerSticky = getComputedStyle(document.querySelector('.public-shell > header')!).position === 'sticky';
      return { targetTop: target.top, headerBottom: headerSticky ? header.bottom : 0 };
    });
    expect(healthTop.targetTop, `#health-connect clear of header at ${width}`).toBeGreaterThanOrEqual(
      healthTop.headerBottom - 1,
    );
  }

  // 5. Real keyboard Tab focus visibility inside .receipt-privacy
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/privacy');
  const headerCta = page.locator('.receipt-privacy .page-header a[href="#data-deletion"]');
  await headerCta.focus();
  await page.keyboard.press('Tab');
  await page.keyboard.press('Shift+Tab');
  await expect(headerCta).toBeFocused();
  const focusChecks = await page.evaluate(() => {
    const active = document.activeElement as HTMLElement | null;
    if (!active) return null;
    const style = getComputedStyle(active);
    return { outlineStyle: style.outlineStyle, outlineWidth: parseFloat(style.outlineWidth) };
  });
  expect(focusChecks?.outlineStyle).not.toBe('none');
  expect(focusChecks?.outlineWidth).toBeGreaterThanOrEqual(2);

  // Tab through to the overview mailto link and verify visible focus ring
  await page.keyboard.press('Tab');
  const focusedHref = await page.evaluate(() => {
    const el = document.activeElement as HTMLAnchorElement | null;
    const style = el ? getComputedStyle(el) : null;
    return {
      href: el?.getAttribute('href') ?? '',
      outlineStyle: style?.outlineStyle ?? 'none',
      outlineWidth: style ? parseFloat(style.outlineWidth) : 0,
    };
  });
  expect(focusedHref.href).toBe('mailto:tingchieh77@outlook.com');
  expect(focusedHref.outlineStyle).not.toBe('none');
  expect(focusedHref.outlineWidth).toBeGreaterThanOrEqual(2);

  // 6. Forced-colors & reduced-motion integrity
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'active' });
  await settle(page);
  const fcOverflow = await page.evaluate(
    () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
  );
  expect(fcOverflow).toBe(false);
  await capture(page, 'state-privacy-forced-colors-1440');
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'none' });

  // 7. The header's back link returns to /
  const backLink = page.locator('.page-header').getByRole('link', { name: '返回展示页面', exact: true });
  await expect(backLink).toHaveAttribute('href', '/');
  await backLink.click();
  await expect(page).toHaveURL(/\/$/);

  expect(errors).toEqual([]);
});
