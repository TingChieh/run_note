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

  const first = blocks.nth(0);
  const tick = (block: typeof first, n: number) => block.getByRole('button', { name: `第 ${n} 组已完成` }).click();

  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('alert')).toHaveText('还没有打勾完成的组');
  await expect(first.getByRole('button', { name: '第 1 组已完成' })).toBeFocused();
  await tick(first, 1);
  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('alert')).toHaveText('第 1 个动作需要名称');
  await expect(first.getByLabel('动作 1')).toBeFocused();

  await first.getByLabel('动作 1').fill('坐姿划船');
  await expect(first.getByLabel('计量方式')).toHaveCount(0);
  await first.getByLabel('第 1 组重量（kg）').fill('45');
  await first.getByLabel('第 1 组次数').fill('12');
  await first.getByRole('button', { name: '加一组' }).click();
  await expect(first.getByLabel('第 2 组重量（kg）')).toHaveValue('45');
  await expect(first.getByRole('button', { name: '第 2 组已完成' })).toHaveAttribute('aria-pressed', 'false');
  await tick(first, 2);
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
  await tick(second, 1);

  await page.getByRole('button', { name: '添加动作' }).click();
  const third = blocks.nth(2);
  await third.getByLabel('动作 3').fill('器械推肩');
  await third.getByLabel('计量方式').selectOption({ label: '负重 × 次数' });
  await third.getByLabel('部位').selectOption({ label: '肩' });
  await third.getByLabel('第 1 组重量（kg）').fill('20');
  await third.getByLabel('第 1 组次数').fill('12');
  await tick(third, 1);

  await page.getByRole('slider', { name: '主观强度' }).fill('8');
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
  // Adding a set while editing a past workout starts ticked so it is never silently dropped on save.
  await blocks.nth(0).getByRole('button', { name: '加一组' }).click();
  await expect(blocks.nth(0).getByRole('button', { name: '第 3 组已完成' })).toHaveAttribute('aria-pressed', 'true');
  await blocks.nth(0).getByLabel('第 3 组次数').fill('8');
  await blocks.nth(1).getByRole('button', { name: '删除动作' }).click();
  await page
    .getByRole('dialog', { name: /删除动作.*平板支撑/ })
    .getByRole('button', { name: '确认删除' })
    .click();
  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('heading', { level: 1, name: '上肢日' })).toBeVisible();
  await expect(page.getByRole('heading', { level: 2, name: '平板支撑' })).toHaveCount(0);
  await expect(page.getByRole('listitem').filter({ hasText: '45 kg × 8' })).toHaveCount(1);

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

test('repeats the last session of a library exercise and marks warm-ups by the set number', async ({ page }) => {
  await signIn(page, '/activities/strength/new');
  const first = page.getByTestId('strength-exercise').first();
  await first.getByLabel('动作 1').fill('坐姿划船');
  await expect(first.getByText('上次 11.20 · 45 kg × 12，50 kg × 10')).toBeVisible();
  await first.getByRole('button', { name: '照上次' }).click();
  await expect(first.getByLabel(/^第 \d 组重量（kg）$/)).toHaveCount(3);
  await expect(first.getByLabel('第 3 组重量（kg）')).toHaveValue('50');
  await expect(first.getByLabel('第 3 组次数')).toHaveValue('10');
  await expect(first.getByRole('button', { name: '第 1 组是热身组' })).toHaveAttribute('aria-pressed', 'true');
  // Once the sets hold values, repeating would overwrite them, so the shortcut goes away.
  await expect(first.getByRole('button', { name: '照上次' })).toHaveCount(0);
  // Last time's sets are the plan for today: each is ticked off when done.
  await expect(page.getByText('已完成 0/3 组')).toBeVisible();
  for (const n of [1, 2, 3]) await first.getByRole('button', { name: `第 ${n} 组已完成` }).click();

  const second = first.getByRole('button', { name: '第 2 组是热身组' });
  await second.click();
  await expect(second).toHaveAttribute('aria-pressed', 'true');
  await expect(second).toHaveText('热');
  await second.click();
  await expect(second).toHaveText('2');
  await page.getByTestId('strength-save').click();
  await expect(page.getByTestId('page-meta')).toContainText('2 组 · 训练量 1,040 kg');
});

test('drags a set number up or down to change it, and still types on a tap', async ({ page }) => {
  await signIn(page, '/activities/strength/new');
  const first = page.getByTestId('strength-exercise').first();
  await first.getByLabel('动作 1').fill('坐姿划船');
  const weight = first.getByLabel('第 1 组重量（kg）');
  const box = (await weight.boundingBox())!;
  const [x, y] = [box.x + box.width / 2, box.y + box.height / 2];

  // 14px a step: 2.5 kg for weight, 1 for reps.
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x, y - 60, { steps: 8 });
  await page.mouse.up();
  await expect(weight).toHaveValue('10');
  await expect(weight).not.toBeFocused();
  await page.mouse.move(x, y);
  await page.mouse.down();
  await page.mouse.move(x, y + 30, { steps: 4 });
  await page.mouse.up();
  await expect(weight).toHaveValue('5');

  await weight.click();
  await expect(weight).toBeFocused();
  await page.keyboard.type('42.5');
  await expect(weight).toHaveValue('42.5');
  // Clicking inside an already-focused field positions the caret instead of re-selecting all text.
  await page.mouse.click(box.x + box.width - 6, y);
  const selected = await weight.evaluate((el: HTMLInputElement) => (el.selectionEnd ?? 0) - (el.selectionStart ?? 0));
  expect(selected).toBe(0);
  await page.keyboard.press('ArrowUp');
  await expect(weight).toHaveValue('45');

  // An empty field starts from the set above it.
  await first.getByLabel('第 1 组次数').fill('12');
  await first.getByRole('button', { name: '加一组' }).click();
  const reps = first.getByLabel('第 2 组次数');
  await reps.fill('');
  await reps.press('ArrowDown');
  await expect(reps).toHaveValue('11');
  await first.getByRole('button', { name: '减一组' }).click();
  await expect(reps).toHaveCount(0);
  await expect(first.getByRole('button', { name: '减一组' })).toHaveCount(0);
});

test('starts from a template and saves only the sets ticked off', async ({ page }) => {
  await signIn(page, '/activities/strength/new');
  await page
    .getByRole('group', { name: '训练模板' })
    .getByRole('button', { name: /背部日/ })
    .click();
  await expect(page.getByLabel('标题')).toHaveValue('背部日');
  const [row, plank] = [page.getByTestId('strength-exercise').nth(0), page.getByTestId('strength-exercise').nth(1)];
  await expect(row.getByLabel('动作 1')).toHaveValue('坐姿划船');
  await expect(row.getByLabel('第 3 组重量（kg）')).toHaveValue('50');
  await expect(page.getByText('已完成 0/5 组')).toBeVisible();

  await page.getByTestId('strength-save').click();
  await expect(page.getByRole('alert')).toHaveText('还没有打勾完成的组');
  await expect(row.getByRole('button', { name: '第 1 组已完成' })).toBeFocused();

  for (const n of [1, 2, 3]) await row.getByRole('button', { name: `第 ${n} 组已完成` }).click();
  // Tapping a template once sets are ticked asks before replacing in-progress work.
  await page
    .getByRole('group', { name: '训练模板' })
    .getByRole('button', { name: /背部日/ })
    .click();
  const replaceDialog = page.getByRole('dialog', { name: '改用模板“背部日”？' });
  await expect(replaceDialog).toBeVisible();
  await replaceDialog.getByRole('button', { name: '取消' }).click();
  await expect(row.getByRole('button', { name: '第 1 组已完成' })).toHaveAttribute('aria-pressed', 'true');

  await row.getByLabel('第 3 组次数').fill('8');
  await expect(row.getByRole('button', { name: '第 3 组已完成' })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByText('已完成 3/5 组')).toBeVisible();
  await expect(plank.getByRole('button', { name: '第 1 组已完成' })).toHaveAttribute('aria-pressed', 'false');
  const effort = page.getByRole('slider', { name: '主观强度' });
  await expect(effort).toHaveAttribute('aria-valuetext', '未填写');
  // Clicking the middle (5) on an unset loupe slider selects 5, and clearing returns focus to the slider.
  await effort.scrollIntoViewIfNeeded();
  const effortBox = (await effort.boundingBox())!;
  await page.mouse.click(effortBox.x + effortBox.width * (4 / 9), effortBox.y + effortBox.height / 2);
  await expect(effort).toHaveAttribute('aria-valuetext', '5 / 10 · 吃力');
  await page.getByRole('button', { name: '清除' }).click();
  await expect(effort).toHaveAttribute('aria-valuetext', '未填写');
  await expect(effort).toBeFocused();
  // Dragging slightly around 5 from unset also selects 5 instead of staying unset.
  const midX = effortBox.x + effortBox.width * (4 / 9);
  const midY = effortBox.y + effortBox.height / 2;
  await page.mouse.move(midX - 5, midY);
  await page.mouse.down();
  await page.mouse.move(midX, midY, { steps: 3 });
  await page.mouse.up();
  await expect(effort).toHaveAttribute('aria-valuetext', '5 / 10 · 吃力');
  await page.getByRole('button', { name: '清除' }).click();
  await expect(effort).toHaveAttribute('aria-valuetext', '未填写');
  await page.getByRole('button', { name: '提高主观强度' }).click();
  await expect(effort).toHaveAttribute('aria-valuetext', '5 / 10 · 吃力');
  await effort.fill('9');
  await page.getByRole('button', { name: '降低主观强度' }).click();
  await page.getByRole('button', { name: '降低主观强度' }).click();
  await expect(page.getByText('7 / 10 · 很吃力')).toBeVisible();
  await page.getByTestId('strength-save').click();

  await expect(page.getByRole('heading', { level: 1, name: '背部日' })).toBeVisible();
  await expect(page.getByTestId('page-meta')).toContainText('2 组 · 训练量 940 kg · 强度 7/10');
  await expect(page.getByRole('heading', { level: 2, name: '平板支撑' })).toHaveCount(0);
});

test('saves a workout as a template, asks before overwriting, and deletes templates', async ({ page }) => {
  await signIn(page, `/activities/strength/${sample}`);
  await page.getByRole('button', { name: '存为模板' }).click();
  const dialog = page.getByRole('dialog', { name: '存为训练模板' });
  await expect(dialog.getByLabel('模板名称')).toHaveValue('背部日');
  await dialog.getByRole('button', { name: '保存模板' }).click();
  await expect(dialog.getByRole('alert')).toContainText('已有模板“背部日”');
  await dialog.getByLabel('模板名称').fill('拉');
  await dialog.getByRole('button', { name: '保存模板' }).click();
  await expect(page.getByRole('status')).toContainText('已存为模板“拉”');

  await page.goto('/activities/strength');
  const list = page.getByTestId('strength-templates');
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await list.getByRole('button', { name: '删除模板“拉”' }).click();
  await page.getByRole('dialog', { name: '删除模板“拉”？' }).getByRole('button', { name: '确认删除' }).click();
  await expect(list.getByRole('listitem')).toHaveCount(1);
  // Clicking a remaining template starts a new workout pre-filled from it.
  await list.getByRole('link', { name: /背部日/ }).click();
  await expect(page).toHaveURL(/\/activities\/strength\/new\?template=/);
  await expect(page.getByLabel('标题')).toHaveValue('背部日');
  await expect(page.getByText('已完成 0/5 组')).toBeVisible();

  await page.goto(`/activities/strength/${sample}`);
  await page.getByRole('button', { name: '存为模板' }).click();
  await dialog.getByRole('button', { name: '保存模板' }).click();
  await dialog.getByRole('button', { name: '覆盖模板' }).click();
  await expect(page.getByRole('status')).toContainText('已存为模板“背部日”');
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

test.describe('on a touch phone', () => {
  test.use({ hasTouch: true, isMobile: true, viewport: { width: 390, height: 844 } });

  test('a quick vertical swipe scrolls without changing numbers, while a brief hold scrubs and a tap types', async ({
    page,
  }) => {
    await signIn(page, '/activities/strength/new');
    const weight = page.getByLabel('第 1 组重量（kg）');
    await weight.scrollIntoViewIfNeeded();
    const box = (await weight.boundingBox())!;
    const [x, y] = [box.x + box.width / 2, box.y + box.height / 2];
    const cdp = await page.context().newCDPSession(page);
    const touch = (type: 'touchStart' | 'touchMove' | 'touchEnd', at?: number) =>
      cdp.send('Input.dispatchTouchEvent', { type, touchPoints: at === undefined ? [] : [{ x, y: at }] });

    // Let the first swipe's momentum finish before measuring the second, independent gesture.
    const swipe = await page.evaluateHandle(() => ({
      start: window.scrollY,
      end: new Promise<number>((resolve) =>
        document.addEventListener('scrollend', () => resolve(window.scrollY), { once: true }),
      ),
    }));
    await touch('touchStart', y);
    for (let travel = 8; travel <= 64; travel += 8) await touch('touchMove', y - travel);
    await touch('touchEnd');
    expect(await swipe.evaluate(async ({ start, end }) => (await end) - start)).toBeGreaterThan(0);
    await swipe.dispose();
    await expect(weight).toHaveValue('');

    // Holding briefly (~200ms) enters scrubbing; dragging then changes the value without scrolling.
    await weight.scrollIntoViewIfNeeded();
    const box2 = (await weight.boundingBox())!;
    const [x2, y2] = [box2.x + box2.width / 2, box2.y + box2.height / 2];
    const touch2 = (type: 'touchStart' | 'touchMove' | 'touchEnd', at?: number) =>
      cdp.send('Input.dispatchTouchEvent', { type, touchPoints: at === undefined ? [] : [{ x: x2, y: at }] });
    const scrolled = await page.evaluate(() => window.scrollY);

    await touch2('touchStart', y2);
    await page.waitForTimeout(230);
    for (let travel = 8; travel <= 64; travel += 8) await touch2('touchMove', y2 - travel);
    await touch2('touchEnd');
    await expect(weight).toHaveValue('10');
    expect(await page.evaluate(() => window.scrollY)).toBe(scrolled);
    await expect(weight).not.toBeFocused();

    // A tap also sends a compatibility mousedown; it must still focus so the keyboard opens.
    await page.touchscreen.tap(x2, y2);
    await expect(weight).toBeFocused();
  });
});

test('Enter finishes number input without submitting a partial workout', async ({ page }) => {
  await signIn(page, '/activities/strength/new');
  await page.getByRole('button', { name: /背部日/ }).click();
  const plank = page.getByTestId('strength-exercise').nth(1);
  await plank.getByRole('button', { name: '第 1 组已完成' }).click();
  const duration = plank.getByLabel('第 2 组时长（秒）');
  await duration.fill('65');
  await duration.press('Enter');
  await expect(duration).not.toBeFocused();
  await expect(duration).toHaveValue('65');
  await expect(page.getByText('已完成 1/5 组')).toBeVisible();
  await page.getByLabel('备注').press('Enter');
  await expect(page.getByLabel('备注')).toHaveValue('\n');
  await page.getByTestId('strength-save').press('Enter');
  await expect(page).toHaveURL(/\/activities\/strength\/[0-9a-f-]{36}$/);
});

test('completed sets survive cancellation of both removal actions', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signIn(page, '/activities/strength/new');
  await page.getByRole('button', { name: /背部日/ }).click();
  const row = page.getByTestId('strength-exercise').first();
  await row.getByRole('button', { name: '第 3 组已完成' }).click();
  const minus = row.getByRole('button', { name: '减一组' });
  await minus.click();
  const dialog = page.getByRole('dialog');
  await expect(dialog).toContainText('坐姿划船');
  await page.keyboard.press('Escape');
  await expect(minus).toBeFocused();
  await expect(page.getByText('已完成 1/5 组')).toBeVisible();
  await minus.click();
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await expect(page.getByText('已完成 0/4 组')).toBeVisible();
  await row.getByRole('button', { name: '第 1 组已完成' }).click();
  await row.getByRole('button', { name: '删除动作' }).click();
  await dialog.getByRole('button', { name: '取消' }).click();
  await expect(page.getByText('已完成 1/4 组')).toBeVisible();
  await row.getByRole('button', { name: '删除动作' }).click();
  await dialog.getByRole('button', { name: '确认删除' }).click();
  await expect(page.getByText('已完成 0/2 组')).toBeVisible();
  await expect(row.getByLabel('动作 1')).toBeFocused();
});
