import { expect, test } from '@playwright/test';
import { installActivities, loginRunner, sampleActivity } from '../fixtures/activities';

const SECTIONS = [
  '跑步统计',
  '单次跑步',
  '地图与足迹',
  '城市探索',
  '力量训练',
  '实时记录',
  '展示与隐私',
  '设备健康数据',
  '身心健康',
  '离线缓存',
];

test('the guide lists every section, its index jumps to them, and account management is for the site owner', async ({
  page,
}) => {
  await page.goto('/guide');
  await expect(page.getByRole('heading', { level: 1, name: '数据说明', exact: true })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(SECTIONS);
  const index = page.getByRole('navigation', { name: '数据说明目录' });
  await expect(index.getByRole('link')).toHaveText(SECTIONS);
  await index.getByRole('link', { name: '力量训练' }).click();
  await expect(page).toHaveURL(/#strength$/);
  await expect(page.getByRole('heading', { name: '力量训练' })).toBeInViewport();

  await installActivities(page);
  await loginRunner(page);
  await page.goto('/guide');
  await expect(page.getByRole('heading', { level: 2 })).toHaveText([...SECTIONS, '账号管理']);
});

test('what reaches the AI service is stated as it is, for wellbeing and device data', async ({ page }) => {
  await page.goto('/guide');
  for (const id of ['wellbeing', 'health'])
    await expect(page.locator(`#${id}`)).toContainText(/同意 AI 数据使用后.*发送给站点配置的 AI 服务/);
  await expect(page.locator('#wellbeing')).toContainText('备注、剂量与服用时间永不发送');
});

test('pages link to their section instead of carrying their own notes', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  for (const [path, section] of [
    ['/', 'statistics'],
    [`/activities/${sampleActivity.id}`, 'activity'],
    ['/footprints', 'map'],
    ['/settings/preferences', 'visibility'],
    ['/admin/users', 'accounts'],
  ]) {
    await page.goto(path);
    const link = page.getByTestId(`guide-link-${section}`);
    await expect(link, path).toBeVisible();
    expect((await link.boundingBox())!.height, path).toBeGreaterThanOrEqual(44);
    await link.click();
    await expect(page).toHaveURL(new RegExp(`/guide#${section}$`));
    // The section heading lands in view, clear of the floating navigation.
    const heading = page.locator(`#${section} h2`);
    await expect(heading).toBeInViewport();
    await expect
      .poll(() =>
        heading.evaluate((el) => {
          const box = el.getBoundingClientRect();
          const hit = document.elementFromPoint(box.left + 8, box.top + box.height / 2);
          return !!hit && el.contains(hit);
        }),
      )
      .toBe(true);
  }
});

test('the guide keeps the reader in the view they came from', async ({ page }) => {
  await installActivities(page);
  await loginRunner(page);
  await page.goto('/workspace/dashboard');
  await page.locator('.app-footer').getByRole('link', { name: '数据说明', exact: true }).click();
  await expect(page).toHaveURL(/\/workspace\/guide$/);
  await expect(page.getByRole('heading', { level: 1, name: '数据说明', exact: true })).toBeVisible();
});

for (const [width, height] of [
  [320, 568],
  [390, 844],
  [768, 1024],
  [1440, 900],
] as const)
  test(`${width}px: fits in light and dark, with 44px index links`, async ({ page }) => {
    await page.setViewportSize({ width, height });
    for (const colorScheme of ['light', 'dark'] as const) {
      await page.emulateMedia({ colorScheme, reducedMotion: 'reduce' });
      await page.goto('/guide');
      const links = page.getByRole('navigation', { name: '数据说明目录' }).getByRole('link');
      await expect(links.first()).toBeVisible();
      expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBeLessThanOrEqual(0);
      const heights = await links.evaluateAll((els) => els.map((el) => el.getBoundingClientRect().height));
      expect(Math.min(...heights)).toBeGreaterThanOrEqual(44);
      await page.screenshot({ path: test.info().outputPath(`guide-${width}-${colorScheme}.png`), fullPage: true });
    }
  });
