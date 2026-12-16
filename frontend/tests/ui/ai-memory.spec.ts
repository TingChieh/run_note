import { expect, test, type Page } from '@playwright/test';
import { loginRunner } from '../fixtures/activities.ts';

async function signIn(page: Page, path: string) {
  await loginRunner(page);
  await page.goto(path);
  await expect(page).toHaveURL((url) => url.pathname === path);
  await expect(page.locator('header').first()).toHaveAttribute('data-auth-ready', 'true');
}

async function consent(page: Page) {
  const card = page.getByTestId('ai-consent-card');
  await expect(card).toContainText('你在“记忆”中维护的 soul.md 与 memory.md 全文');
  await expect(card).toContainText('身心健康日记：各项评分、睡眠、症状名称与严重度、每种药物的服用次数');
  await expect(card).toContainText('所有备注与日记正文（身心健康、跑步、力量训练），以及药物剂量与服用时间');
  await card.getByRole('checkbox').check();
  await card.getByRole('button', { name: '同意并启用 AI 助手', exact: true }).click();
  await expect(card).toHaveCount(0);
}

test('memory documents are private, editable, versioned and restorable', async ({ page }) => {
  await page.goto('/ai/memory');
  await expect(page).toHaveURL(/\/admin\?next=%2Fai%2Fmemory/);

  await signIn(page, '/ai');
  await page.getByTestId('ai-memory-link').click();
  await expect(page).toHaveURL(/\/ai\/memory$/);
  await expect(page.getByRole('heading', { level: 1, name: '记忆' })).toBeVisible();

  const memory = page.getByTestId('memory-doc-memory');
  const input = memory.getByLabel('长期记忆（memory.md）');
  await expect(memory).toContainText('默认内容，尚未保存');
  await expect(input).toHaveValue(/## 身体与伤病/);
  const save = page.getByTestId('memory-save-memory');
  await expect(save).toBeDisabled();

  await input.fill('# 记忆\n\n## 目标\n- 明年春天全马破四\n');
  await save.click();
  await expect(memory.getByRole('status')).toHaveText('已保存为第 1 版');
  await expect(memory).toContainText('第 1 版 · 你');
  await input.fill('# 记忆\n\n## 目标\n- 半马 1:45\n');
  await save.click();
  await expect(memory.getByRole('status')).toHaveText('已保存为第 2 版');

  await memory.getByText('修订历史').click();
  const history = page.getByTestId('memory-history-memory');
  await expect(history.getByRole('listitem')).toHaveCount(2);
  const first = history.getByRole('listitem').filter({ hasText: '第 1 版' });
  await first.getByRole('button', { name: '查看' }).click();
  await expect(memory.locator('figure pre')).toContainText('全马破四');
  await first.getByRole('button', { name: '恢复' }).click();
  await expect(memory.getByRole('status')).toHaveText('已恢复第 1 版，保存为第 3 版');
  await expect(input).toHaveValue(/全马破四/);
  await expect(history.getByRole('listitem')).toHaveCount(3);

  const soul = page.getByTestId('memory-doc-soul');
  const soulInput = soul.getByLabel('助手设定（soul.md）');
  await soulInput.fill('字'.repeat(1001));
  await expect(soulInput).toHaveAttribute('aria-invalid', 'true');
  await expect(soul).toContainText('1,001 / 1,000 字');
  await expect(page.getByTestId('memory-save-soul')).toBeDisabled();
  await soul.getByRole('button', { name: '放弃修改' }).click();
  await expect(soulInput).toHaveValue(/教练/);
});

test('a chat turn that updates memory shows view on rev 1 and undo on rev 2+', async ({ page }) => {
  await signIn(page, '/ai');
  await consent(page);
  // First-ever assistant write creates revision 1: view link is shown without undo.
  await page.getByLabel('向 AI 助手提问').fill('记住：平时下班后训练');
  await page.getByRole('button', { name: '发送', exact: true }).click();
  const firstNote = page.getByTestId('ai-memory-updated').first();
  await expect(firstNote).toContainText('已更新记忆');
  await expect(firstNote.getByRole('link', { name: '查看' })).toBeVisible();
  await expect(firstNote.getByRole('button', { name: '撤销' })).toHaveCount(0);

  // Second update creates revision 2: undo restores revision 1 as revision 3.
  await page.getByLabel('向 AI 助手提问').fill('记住：我左膝有髂胫束问题');
  await page.getByRole('button', { name: '发送', exact: true }).click();
  const note = page.getByTestId('ai-memory-updated').nth(1);
  await expect(note).toContainText('已更新记忆');
  await expect(note.getByRole('link', { name: '查看' })).toBeVisible();
  await note.getByRole('button', { name: '撤销' }).click();
  await expect(note).toContainText('已撤销这次记忆更新');
  await expect(note.getByRole('button', { name: '撤销' })).toHaveCount(0);

  await note.getByRole('link', { name: '查看' }).click();
  await expect(page).toHaveURL(/\/ai\/memory$/);
  const memory = page.getByTestId('memory-doc-memory');
  await expect(memory).toContainText('第 3 版 · 你');
  await expect(memory.getByLabel('长期记忆（memory.md）')).not.toHaveValue(/髂胫束/);
  await memory.getByText('修订历史').click();
  await expect(page.getByTestId('memory-history-memory').getByRole('listitem').nth(1)).toContainText('第 2 版 · 助手');
});

test('the memory page fits a phone and recovers from an expired session', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await signIn(page, '/ai/memory');
  await expect(page.getByTestId('memory-doc-soul')).toBeVisible();
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth - window.innerWidth);
  expect(overflow).toBeLessThanOrEqual(0);

  await page.route('**/api/v1/ai-assistant/documents/memory', (route) =>
    route.request().method() === 'PUT'
      ? route.fulfill({ status: 401, json: { data: null, error: { code: 'AUTH_REQUIRED', message: '请先登录' } } })
      : route.fallback(),
  );
  await page.getByTestId('memory-doc-memory').getByLabel('长期记忆（memory.md）').fill('# 记忆\n');
  await page.getByTestId('memory-save-memory').click();
  await expect(page).toHaveURL(/\/admin/);
});
