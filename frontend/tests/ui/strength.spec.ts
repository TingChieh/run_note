import { expect, test, type Page } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';

const sample = '56789012-3456-4789-8abc-def012345601';

async function signIn(page: Page, path: string) {
  await loginRunner(page);
  await page.goto(path);
  await expect(page).toHaveURL((url) => url.pathname === path);
  await expect(page.locator('header').first()).toHaveAttribute('data-auth-ready', 'true');
}

test('strength training is private and reached from the run records page', async ({ page }) => {
  await page.goto('/activities');
  await expect(page.getByTestId('activities-strength-link')).toHaveCount(0);
  for (const path of ['/activities/strength', '/activities/strength/new', `/activities/strength/${sample}`]) {
    await page.goto(path);
    await expect(page).toHaveURL(/\/admin\?next=/);
  }

  await signIn(page, '/activities');
  await page.getByTestId('activities-strength-link').click();
  await expect(page).toHaveURL(/\/activities\/strength$/);
  await expect(page.getByRole('heading', { level: 1, name: '力量训练' })).toBeVisible();
  const list = page.getByTestId('strength-list');
  await expect(list.getByRole('link')).toHaveCount(1);
  await expect(list).toContainText('背部日');
  await expect(list).toContainText('11.20 周五');
  await expect(list).toContainText('坐姿划船');
  // The navigation keeps "跑步记录" current on its sub-pages.
  await expect(page.getByRole('link', { name: '跑步记录' }).first()).toHaveAttribute('aria-current', 'page');

  await list.getByRole('link').click();
  await expect(page).toHaveURL(new RegExp(`/activities/strength/${sample}$`));
  await expect(page.getByRole('heading', { level: 1, name: '背部日' })).toBeVisible();
  await expect(page.getByTestId('page-meta')).toHaveText('2026.11.20 周五 · 2 组 · 训练量 1,040 kg · 强度 7/10');
  const sets = page.getByRole('listitem');
  await expect(sets.filter({ hasText: '20 kg × 12' })).toContainText('热身');
  await expect(sets.filter({ hasText: '45 kg × 12' })).toContainText('1RM≈63 kg');
});

test('records a workout with known, timed and new exercises, then edits and deletes it', async ({ page }) => {
  await signIn(page, '/activities/strength/new');
  const blocks = page.getByTestId('strength-exercise');

  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('alert')).toHaveText('第 1 个动作需要名称');
  await expect(blocks.first().getByLabel('动作 1')).toBeFocused();

  const first = blocks.nth(0);
  await first.getByLabel('动作 1').fill('坐姿划船');
  await expect(first.getByLabel('计量方式')).toHaveCount(0);
  await first.getByLabel('第 1 组重量（kg）').fill('45');
  await first.getByLabel('第 1 组次数').fill('12');
  await first.getByRole('button', { name: '加一组' }).click();
  await expect(first.getByLabel('第 2 组重量（kg）')).toHaveValue('45');
  await first.getByLabel('第 2 组次数').fill('');
  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('alert')).toHaveText('坐姿划船第 2 组的次数需要填写');
  await expect(first.getByLabel('第 2 组次数')).toBeFocused();
  await first.getByLabel('第 2 组次数').fill('10');

  await page.getByRole('button', { name: '添加动作' }).click();
  const second = blocks.nth(1);
  await expect(second.getByLabel('动作 2')).toBeFocused();
  await second.getByLabel('动作 2').fill('平板支撑');
  await expect(second.getByLabel('第 1 组时长（秒）')).toBeVisible();
  await second.getByLabel('第 1 组时长（秒）').fill('60');

  await page.getByRole('button', { name: '添加动作' }).click();
  const third = blocks.nth(2);
  await third.getByLabel('动作 3').fill('器械推肩');
  await third.getByLabel('计量方式').selectOption({ label: '负重 × 次数' });
  await third.getByLabel('部位').selectOption({ label: '肩' });
  await third.getByLabel('第 1 组重量（kg）').fill('20');
  await third.getByLabel('第 1 组次数').fill('12');

  await page.getByLabel('主观强度').selectOption('8');
  await page.getByTestId('strength-save').click();
  await expect(page).toHaveURL(/\/activities\/strength\/[0-9a-f-]{36}$/);
  await expect(page.getByRole('heading', { level: 1, name: '晚间力量训练' })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: '器械推肩' })).toBeVisible();
  await expect(page.getByText('1:00', { exact: true })).toBeVisible();
  await expect(page.getByTestId('page-meta')).toContainText('4 组 · 训练量 1,230 kg · 强度 8/10');

  await page.getByRole('link', { name: '编辑' }).click();
  await expect(page.getByLabel('标题')).toHaveValue('晚间力量训练');
  await expect(blocks).toHaveCount(3);
  await page.getByLabel('标题').fill('上肢日');
  await blocks.nth(1).getByRole('button', { name: '删除动作' }).click();
  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('heading', { level: 1, name: '上肢日' })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: '平板支撑' })).toHaveCount(0);

  const remove = page.getByRole('button', { name: '删除', exact: true });
  await remove.click();
  const dialog = page.getByRole('dialog', { name: '删除这次训练？' });
  await dialog.getByRole('button', { name: '取消' }).click();
  await expect(remove).toBeFocused();
  await remove.click();
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await expect(page).toHaveURL(/\/activities\/strength$/);
  await expect(page.getByTestId('strength-list').getByRole('link')).toHaveCount(1);
});

test('an expired session leaves the strength pages for sign-in', async ({ page }) => {
  await signIn(page, '/activities');
  await page.route('**/api/v1/me/strength/workouts?*', (route) =>
    route.fulfill({ status: 401, json: { data: null, error: { code: 'AUTH_REQUIRED' } } }),
  );
  await page.goto('/activities/strength');
  await expect(page).toHaveURL(/\/admin\?reason=expired/);
  await expect(page.getByText('背部日')).toHaveCount(0);
});

test('fits phone width without horizontal overflow', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signIn(page, '/activities/strength/new');
  await page.getByTestId('strength-exercise').first().getByLabel('动作 1').fill('坐姿划船');
  for (const path of ['/activities/strength', '/activities/strength/new', `/activities/strength/${sample}`]) {
    await page.goto(path);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
    expect(overflow, path).toBeLessThanOrEqual(0);
  }
});
