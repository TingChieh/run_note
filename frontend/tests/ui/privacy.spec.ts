import { expect, test } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';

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
