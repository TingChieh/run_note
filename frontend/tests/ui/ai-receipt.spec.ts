import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner } from '../fixtures/activities.ts';
import {
  CODE_LINE,
  RICH_CONVERSATIONS,
  RICH_ID,
  RICH_MESSAGES,
  capture,
  contextData,
  endStream,
  installControllableStream,
  installRichAssistant,
  noOverflow,
  openRichConversation,
  postCount,
  push,
  setTheme,
  settle,
  sse,
  watchErrors,
} from '../fixtures/ai-receipt.ts';

// ---- Receipt-first AI assistant (item 194 slice 9) ----

const VIEWPORTS = [
  [1440, 900],
  [768, 1024],
  [390, 844],
  [320, 568],
] as const;

test('Receipt-first AI 助手在四种视口与深浅主题下完整、可读且不横向溢出', async ({ page }) => {
  test.setTimeout(240_000);
  const errors = watchErrors(page);
  await installActivities(page);
  await loginRunner(page);
  await installRichAssistant(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/ai');
  await expect(page.getByTestId('ai-assistant-workbench')).toBeVisible();
  await openRichConversation(page);

  for (const [width, height] of VIEWPORTS) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await setTheme(page, theme);
      await page.evaluate(() => window.scrollTo(0, 0));
      await settle(page);
      await expect(page.getByRole('heading', { level: 1, name: 'AI 助手', exact: true })).toBeVisible();
      await expect(page.getByRole('log', { name: '对话消息记录' }).locator('article')).toHaveCount(8);
      await expect(page.getByLabel('向 AI 助手提问')).toBeVisible();
      await expect.poll(() => noOverflow(page), `/ai overflow at ${width}x${height} ${theme}`).toBe(true);
      // Long code lines scroll inside their own well instead of widening the page.
      const code = page.getByRole('region', { name: /代码块/ });
      expect(await code.evaluate((el) => el.scrollWidth > el.clientWidth)).toBe(true);
      expect((await code.boundingBox())!.width).toBeLessThanOrEqual(width);
      await capture(page, `after-ai-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-ai-${width}-${theme}-full`, true);
    }
  }
  expect(errors).toEqual([]);
});

test('Receipt-first AI 助手首次使用、空会话与匿名访问', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  // Anonymous visitors only see the read-only notice inside the receipt.
  await page.setViewportSize({ width: 1440, height: 900 });
  await setThemeBeforeLoad(page, 'light');
  await page.goto('/ai');
  await expect(page.getByTestId('ai-anonymous-notice')).toBeVisible();
  await capture(page, 'after-ai-anonymous-1440-light');
  await page.setViewportSize({ width: 390, height: 844 });
  await capture(page, 'after-ai-anonymous-390-light');

  await installActivities(page);
  await loginRunner(page);
  for (const [width, height] of [
    [1440, 900],
    [390, 844],
  ] as const) {
    await page.setViewportSize({ width, height });
    await page.goto('/ai');
    await expect(page.getByTestId('ai-consent-card')).toBeVisible();
    await settle(page);
    await capture(page, `after-ai-consent-${width}-light`);
  }
  const card = page.getByTestId('ai-consent-card');
  await card.getByRole('checkbox').check();
  await card.getByRole('button', { name: '同意并启用 AI 助手', exact: true }).click();
  await expect(card).toHaveCount(0);
  for (const [width, height] of [
    [1440, 900],
    [390, 844],
  ] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await setTheme(page, theme);
      await page.evaluate(() => window.scrollTo(0, 0));
      await settle(page);
      await expect(page.getByTestId('ai-empty-stage')).toBeVisible();
      await expect.poll(() => noOverflow(page)).toBe(true);
      await capture(page, `after-ai-empty-${width}-${theme}`);
    }
  }
  expect(errors).toEqual([]);
});

async function setThemeBeforeLoad(page: import('@playwright/test').Page, theme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
  await page.addInitScript((t) => localStorage.setItem('runnote-theme', t), theme);
}

const ASST = 'a1a1a1a1-0000-4000-8000-0000000009a1';
const USER = 'a1a1a1a1-0000-4000-8000-0000000009b1';
const STREAM_CONV = 'a1a1a1a1-0000-4000-8000-0000000009c1';
const ids = (n: number) => ({ user: USER.replace(/1$/, String(n)), asst: ASST.replace(/1$/, String(n)) });
const meta = (n: number, remaining = 25) =>
  sse('meta', {
    conversation_id: STREAM_CONV,
    user_message_id: ids(n).user,
    assistant_message_id: ids(n).asst,
    remaining_messages_today: remaining,
    remaining_tokens_today: 146000,
    replayed: false,
  });
const done = (n: number, status: 'succeeded' | 'failed', extra: Record<string, unknown> = {}) =>
  sse('done', {
    message_id: ids(n).asst,
    status,
    finish_reason: status === 'failed' ? 'error' : 'stop',
    is_truncated: false,
    usage: { input_tokens: 100, output_tokens: 20, cached_input_tokens: 0 },
    ...extra,
  });

async function surfaces(page: Page) {
  return page.evaluate(() => {
    const shell = document.querySelector('.sport-theme.app-shell, .public-shell');
    const paper = document.querySelector('[data-testid="ai-receipt"] .receipt-paper');
    const header = document.querySelector('.receipt-ai .page-header');
    return {
      deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
      paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
      headerBg: header ? getComputedStyle(header).backgroundColor : '',
      headerBlur: header ? getComputedStyle(header).backdropFilter : '',
      paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
      contentGlass: [
        ...document.querySelectorAll('.receipt-ai :is(.rn-glass-control, .liquid-glass, .rn-glass-layer)'),
      ].filter((el) => !el.closest('[data-glass-overlay]')).length,
      // Any glass class (menus, frosted fallbacks, lens layers) or real backdrop blur on the receipt must sit in an overlay.
      strayGlass: [...document.querySelectorAll('.receipt-ai *')]
        .filter((el) => !el.closest('[data-glass-overlay]'))
        .filter(
          (el) =>
            /(^|\s)(rn-glass[\w-]*|liquid-glass|rn-frosted-glass)(\s|$)/.test(el.getAttribute('class') ?? '') ||
            getComputedStyle(el).backdropFilter !== 'none',
        )
        .map((el) => el.getAttribute('class') ?? el.tagName),
    };
  });
}

test('Receipt-first 纸面、票头、玻璃边界、轮次区分、工具账目与键盘焦点', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  await installActivities(page);
  await loginRunner(page);
  await installRichAssistant(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  for (const theme of ['light', 'dark'] as const) {
    await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
    await page.evaluate((t) => localStorage.setItem('runnote-theme', t), theme);
    await page.goto('/ai');
    await openRichConversation(page);
    const receipt = page.getByTestId('ai-receipt');
    await expect(receipt.locator('.page-header h1')).toHaveText('AI 助手');
    await expect(receipt.locator('.binder-holes')).toBeVisible();
    await expect(receipt.locator('.serrated-edge')).toBeVisible();
    await expect(page.getByTestId('ai-colophon')).toContainText('仅供参考，不构成医疗或专业训练处方');
    const surface = await surfaces(page);
    expect(surface.deskBg).not.toBe(surface.paperBg);
    expect(surface.headerBg).not.toBe(surface.paperBg);
    expect(surface.headerBlur).toBe('none');
    expect(surface.paperBlur).toBe('none');
    expect(surface.contentGlass).toBe(0);
    expect(surface.strayGlass).toEqual([]);
    for (const label of await receipt.locator('.section-eyebrow').allInnerTexts())
      expect(label.trim()).not.toMatch(/^\d{2}\s*·/);

    // User and assistant turns are distinct: right-aligned tinted slip vs flush-left printout with a role/time line.
    const userTurn = page.locator('article[data-role="user"]').first();
    const asstTurn = page.locator('article[data-role="assistant"]').first();
    await expect(userTurn.locator('.msg-role')).toHaveText('你');
    await expect(asstTurn.locator('.msg-role')).toHaveText('AI 助手');
    await expect(userTurn.locator('.msg-time')).toHaveText(/\d{1,2}\/\d{1,2}/);
    const bubble = userTurn.locator('.user-bubble');
    const printout = asstTurn.locator('.assistant-body');
    const [bubbleBox, printBox] = [(await bubble.boundingBox())!, (await printout.boundingBox())!];
    expect(bubbleBox.x).toBeGreaterThan(printBox.x + 40);
    expect(Math.abs(bubbleBox.x + bubbleBox.width - (printBox.x + printBox.width))).toBeLessThan(4);
    const [bubbleBg, printBg] = await Promise.all([
      bubble.evaluate((el) => getComputedStyle(el).backgroundColor),
      printout.evaluate((el) => getComputedStyle(el).backgroundColor),
    ]);
    expect(bubbleBg).not.toBe(printBg);
    expect(surface.paperBg).not.toBe(bubbleBg);
    // Receipt sheets carry no outer card: the printout has no box border, and structured answers sit in a well.
    expect(await printout.evaluate((el) => getComputedStyle(el).borderTopWidth)).toBe('0px');

    // Message states read as stamps; the failed turn keeps its error code legible.
    await expect(page.locator('article[data-status="cancelled"] .receipt-stamp')).toHaveText('已停止生成');
    await expect(page.locator('article[data-status="failed"] .receipt-stamp')).toHaveText('生成未完成');
    await expect(page.locator('article[data-status="failed"] .msg-code')).toHaveText('AI_PROVIDER_ERROR');
    await expect(page.locator('.receipt-stamp').filter({ hasText: '此后运动数据有更新' })).toBeVisible();

    // Completed tool calls open into a dotted-leader ledger.
    const summary = asstTurn.locator('details.tool-summary > summary');
    await expect(summary).toHaveText('已查询 2 项权威数据');
    await summary.click();
    const rows = asstTurn.locator('.tool-ledger .ledger-row');
    await expect(rows).toHaveCount(2);
    await expect(rows.nth(0)).toContainText('分析跑量与配速趋势');
    await expect(rows.nth(0)).toContainText('24 ms');
    const cancelledRows = page.locator('article[data-status="cancelled"] .tool-ledger .ledger-row');
    await expect(cancelledRows.first()).toContainText('（降级）');
    // A failed call stays a failure after completion: summary count, red 失败 value, no duration posing as success.
    const cancelledSummary = page.locator('article[data-status="cancelled"] details.tool-summary > summary');
    await expect(cancelledSummary).toHaveText('已查询 2 项权威数据（1 项失败）');
    await expect(page.locator('article[data-status="cancelled"]').getByTestId('ai-tool-summary-failed')).toHaveText(
      /对比两个时期的跑步数据\s*失败/,
    );
    await expect(
      page.locator('article[data-status="cancelled"]').getByTestId('ai-tool-summary-failed'),
    ).not.toContainText('ms');
    // The disclosure keeps a visible caret after inline-flex removes the native marker, and it flips when open.
    expect(await summary.evaluate((el) => getComputedStyle(el, '::before').content)).toContain('▾');
    expect(await cancelledSummary.evaluate((el) => getComputedStyle(el, '::before').content)).toContain('▸');
    await capture(page, `state-ai-tools-1440-${theme}`);
  }

  // Keyboard: history rows, menu triggers, tool summary, code well, composer and send are reachable with visible focus.
  const sidebar = page.getByRole('complementary', { name: '历史会话' });
  const firstConv = sidebar.locator('.conv-open').first();
  await firstConv.focus();
  await expect(firstConv).toHaveAttribute('aria-current', 'true');
  await page.keyboard.press('Tab');
  const trigger = sidebar.getByRole('button', { name: /^会话操作：四周训练复盘与配速代码/ });
  await expect(trigger).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(sidebar.locator('.conv-open').nth(1)).toBeFocused();
  for (const target of [
    firstConv,
    page.locator('details.tool-summary > summary').first(),
    page.getByRole('region', { name: /代码块/ }),
  ]) {
    await target.focus();
    await expect(target).toBeFocused();
    expect(await target.evaluate((el) => getComputedStyle(el).outlineStyle)).not.toBe('none');
  }
  const composer = page.getByLabel('向 AI 助手提问');
  await composer.focus();
  await composer.fill('键盘发送检查');
  const sendBtn = page.getByRole('button', { name: '发送', exact: true });
  await expect(sendBtn).toBeEnabled();
  for (const target of [
    ...(await sidebar.locator('.conv-open').all()).slice(0, 5),
    ...(await sidebar.getByRole('button', { name: /^会话操作：/ }).all()).slice(0, 5),
    page.getByRole('button', { name: '收起', exact: true }),
    page.getByRole('button', { name: '隐私与同意', exact: true }),
    page.getByRole('button', { name: '+ 新建会话', exact: true }),
    page.locator('details.tool-summary > summary').first(),
    sendBtn,
  ]) {
    const box = (await target.boundingBox())!;
    expect(box.height, await target.innerText()).toBeGreaterThanOrEqual(44);
  }

  // The composer stays docked in view while the long thread is scrolled to its top, on desktop and above the phone tab bar.
  await composer.fill('');
  await page.evaluate(() => window.scrollTo(0, 0));
  await settle(page);
  let dock = (await page.getByTestId('ai-composer').boundingBox())!;
  expect(dock.y + dock.height).toBeLessThanOrEqual(900);
  expect(dock.y).toBeGreaterThan(0);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.evaluate(() => window.scrollTo(0, 400));
  await settle(page);
  dock = (await page.getByTestId('ai-composer').boundingBox())!;
  const tabbar = (await page.getByRole('navigation', { name: '底部导航' }).boundingBox())!;
  expect(dock.y + dock.height).toBeLessThanOrEqual(tabbar.y + 1);
  expect(dock.height).toBeLessThan(150);
  expect(errors).toEqual([]);
});

test('Receipt-first 流式生成、工具调用、停止、失败重试与防重复发送', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  await installControllableStream(page);
  await installActivities(page);
  await loginRunner(page);
  let cancels = 0;
  await page.route('**/api/v1/ai-assistant/context', (route) =>
    route.fulfill({ json: { data: contextData(), error: null } }),
  );
  await page.route(/\/api\/v1\/ai-assistant\/conversations(\?.*)?$/, (route) =>
    route.request().method() === 'POST'
      ? route.fallback()
      : route.fulfill({ json: { data: { items: [], total: 0, limit: 20, offset: 0 }, error: null } }),
  );
  await page.route('**/api/v1/ai-assistant/conversations/*/messages/*/cancel', (route) => {
    cancels += 1;
    return route.fulfill({ json: { data: { cancelled: true, status: 'cancelled' }, error: null } });
  });
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'none' });
  await page.goto('/ai');
  await expect(page.getByTestId('ai-empty-stage')).toBeVisible();
  for (const row of await page.getByRole('group', { name: '快捷提问' }).getByRole('button').all()) {
    expect((await row.boundingBox())!.height).toBeGreaterThanOrEqual(44);
  }

  // Keyboard send: Enter submits once; the turn shows the streaming state and the stop control replaces send.
  const input = page.getByLabel('向 AI 助手提问');
  await input.fill('最近四周跑得怎么样？');
  await input.press('Enter');
  await expect.poll(() => postCount(page)).toBe(1);
  const stop = page.getByRole('button', { name: '停止生成', exact: true });
  await expect(stop).toBeVisible();
  await expect(page.getByRole('button', { name: '发送', exact: true })).toHaveCount(0);
  await push(page, meta(1) + sse('status', { stage: 'thinking', message: '正在分析问题…' }));
  await expect(page.getByTestId('ai-tool-progress')).toContainText('正在分析问题…');
  await push(page, sse('tool_start', { tool: 'get_running_summary', label: '查询跑步汇总数据' }));
  await expect(page.getByTestId('ai-tool-running')).toContainText('查询中…');
  await push(
    page,
    sse('tool_end', { tool: 'get_running_summary', label: '查询跑步汇总数据', duration_ms: 18, ok: true }),
  );
  await push(page, sse('tool_start', { tool: 'compare_periods', label: '对比两个时期的跑步数据' }));
  await push(
    page,
    sse('tool_end', { tool: 'compare_periods', label: '对比两个时期的跑步数据', duration_ms: 40, ok: false }),
  );
  await expect(page.getByTestId('ai-tool-done')).toContainText('18 ms');
  await expect(page.getByTestId('ai-tool-failed')).toContainText('失败');
  await capture(page, 'state-ai-tool-calling-1440-light');
  await push(page, sse('delta', { text: '最近四周你一共跑了 **8 次**，' }));
  await expect(page.locator('article[data-status="streaming"]')).toContainText('最近四周你一共跑了');
  await expect(page.locator('article[data-status="streaming"]')).toBeInViewport();
  await expect(page.getByTestId('ai-composer')).toBeInViewport();
  await capture(page, 'state-ai-streaming-1440-light');

  // A second Enter while streaming never posts a duplicate request.
  await input.fill('重复发送');
  await input.press('Enter');
  expect(await postCount(page)).toBe(1);

  // Stop keeps the partial answer, stamps it and restores the send control.
  await stop.click();
  await expect(page.locator('article[data-status="cancelled"] .receipt-stamp')).toHaveText('已停止生成');
  await expect(page.locator('article[data-status="cancelled"]')).toContainText('最近四周你一共跑了');
  await expect(page.getByRole('button', { name: '发送', exact: true })).toBeVisible();
  // The cancel POST follows a CSRF read, so it can land just after the stamp renders; still exactly one.
  await expect.poll(() => cancels).toBe(1);
  await capture(page, 'state-ai-stopped-1440-light');

  // Provider failure offers one explicit retry; the retry streams to completion.
  await input.fill('再分析一次');
  await page.getByRole('button', { name: '发送', exact: true }).click();
  await expect.poll(() => postCount(page)).toBe(2);
  await push(
    page,
    meta(2, 24) +
      sse('error', {
        code: 'AI_PROVIDER_ERROR',
        message: '上游模型暂时不可用',
        retryable: true,
        message_id: ids(2).asst,
      }),
  );
  await push(page, done(2, 'failed', { error_code: 'AI_PROVIDER_ERROR' }));
  await endStream(page);
  const failure = page.getByTestId('ai-send-error');
  await expect(failure).toContainText('上游模型暂时不可用');
  // The failure and its retry live in the docked composer, so they are on screen without scrolling.
  await expect(failure.getByRole('button', { name: '重新提问', exact: true })).toBeInViewport({ ratio: 1 });
  await expect(page.locator('article[data-status="failed"] .receipt-stamp')).toHaveText('生成未完成');
  await capture(page, 'state-ai-error-1440-light');
  await failure.getByRole('button', { name: '重新提问', exact: true }).click();
  await expect.poll(() => postCount(page)).toBe(3);
  await push(
    page,
    meta(3, 23) +
      sse('tool_start', { tool: 'get_running_summary', label: '查询跑步汇总数据' }) +
      sse('tool_end', { tool: 'get_running_summary', label: '查询跑步汇总数据', duration_ms: 18, ok: true }) +
      sse('tool_start', { tool: 'compare_periods', label: '对比两个时期的跑步数据' }) +
      sse('tool_end', {
        tool: 'compare_periods',
        label: '对比两个时期的跑步数据',
        duration_ms: 40,
        degraded: true,
        ok: false,
      }) +
      sse('delta', { text: '重试成功：节奏稳定，下周保持轻松跑。' }) +
      done(3, 'succeeded'),
  );
  await endStream(page);
  await expect(page.getByText('重试成功：节奏稳定，下周保持轻松跑。')).toBeVisible();
  // After done the failed (and degraded) call is still reported as 失败, not as "（降级）40 ms".
  const retried = page.locator('article[data-role="assistant"]').last();
  await expect(retried.locator('details.tool-summary > summary')).toHaveText('已查询 2 项权威数据（1 项失败）');
  await retried.locator('details.tool-summary > summary').click();
  await expect(retried.getByTestId('ai-tool-summary-failed')).toHaveText(/对比两个时期的跑步数据（降级）\s*失败/);
  await expect(retried.getByTestId('ai-tool-summary-failed')).not.toContainText('40 ms');
  await expect(retried.locator('.tool-ledger .ledger-row').first()).toContainText('18 ms');
  expect(
    await retried
      .getByTestId('ai-tool-summary-failed')
      .locator('.ledger-value')
      .evaluate((el) => getComputedStyle(el).color),
  ).not.toBe(
    await retried
      .locator('.tool-ledger .ledger-row')
      .first()
      .locator('.ledger-value')
      .evaluate((el) => getComputedStyle(el).color),
  );
  await expect(failure).toHaveCount(0);
  await expect(page.getByTestId('ai-quota-pill')).toContainText('今日剩余');
  expect(await postCount(page)).toBe(3);
  expect(await noOverflow(page)).toBe(true);
  await capture(page, 'state-ai-retried-1440-light');

  // Phone: the streaming turn and the docked composer stay visible above the tab bar.
  await page.setViewportSize({ width: 390, height: 844 });
  await setTheme(page, 'dark');
  await input.fill('手机上继续问');
  await input.press('Enter');
  await expect.poll(() => postCount(page)).toBe(4);
  await push(page, meta(4, 22) + sse('tool_start', { tool: 'get_running_trends', label: '分析跑量与配速趋势' }));
  await expect(page.getByTestId('ai-tool-running')).toBeVisible();
  await push(page, sse('delta', { text: '正在根据趋势整理建议，' }));
  await expect(page.locator('article[data-status="streaming"]')).toContainText('正在根据趋势整理建议');
  await settle(page);
  // Auto-scroll lands the newest turn above the docked composer, not underneath it.
  const turnBox = (await page.locator('article[data-status="streaming"]').boundingBox())!;
  const dockBox = (await page.getByTestId('ai-composer').boundingBox())!;
  expect(turnBox.y + turnBox.height).toBeLessThanOrEqual(dockBox.y + 2);
  await expect(page.getByTestId('ai-composer')).toBeInViewport();
  expect(await noOverflow(page)).toBe(true);
  await capture(page, 'state-ai-streaming-390-dark');
  await push(
    page,
    sse('tool_end', { tool: 'get_running_trends', label: '分析跑量与配速趋势', duration_ms: 22, ok: true }) +
      sse('delta', { text: '好的。' }) +
      done(4, 'succeeded'),
  );
  await endStream(page);
  await expect(page.getByRole('button', { name: '发送', exact: true })).toBeVisible();
  expect(errors).toEqual([]);
});

test('Receipt-first 会话切换、读取中/失败重试、长历史、强制色与 320×568 极端内容', async ({ page }) => {
  test.setTimeout(150_000);
  const errors = watchErrors(page);
  await installActivities(page);
  await loginRunner(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'none' });

  // Loading keeps the receipt sheet and ticket cap; a failed status read recovers in place.
  let release!: () => void;
  const pending = new Promise<void>((resolve) => {
    release = resolve;
  });
  let attempts = 0;
  await page.route('**/api/v1/ai-assistant/context', async (route) => {
    attempts += 1;
    if (attempts === 1) {
      await pending;
      return route.fulfill({
        status: 503,
        json: { data: null, error: { code: 'UNKNOWN_FAILURE', message: '模拟状态读取失败' } },
      });
    }
    return route.fulfill({ json: { data: contextData(), error: null } });
  });
  await installRichAssistantLists(page);
  await page.goto('/ai');
  await expect(page.getByTestId('ai-receipt')).toBeVisible();
  await expect(page.getByTestId('page-skeleton')).toBeVisible();
  await capture(page, 'state-ai-loading-1440-light');
  release();
  await expect(page.getByRole('alert').first()).toContainText('模拟状态读取失败');
  await expect(page.getByTestId('ai-receipt').locator('.page-header')).toContainText('AI 助手');
  await capture(page, 'state-ai-context-error-1440-light');
  await page.getByRole('button', { name: '重试读取', exact: true }).click();
  await expect(page.getByTestId('ai-assistant-workbench')).toBeVisible();

  // Long history pages in; switching conversations moves aria-current and a failed detail read retries in place.
  const sidebar = page.getByRole('complementary', { name: '历史会话' });
  await expect(sidebar.locator('.conv-item')).toHaveCount(20);
  await sidebar.getByRole('button', { name: '加载更多（共 24 个）', exact: true }).click();
  await expect(sidebar.locator('.conv-item')).toHaveCount(24);
  await openRichConversation(page);
  await expect(page.locator('.chat-title')).toHaveText('四周训练复盘与配速代码');
  await sidebar.getByRole('button', { name: /^合成历史会话 03/ }).click();
  await expect(page.getByRole('button', { name: '重试读取会话', exact: true })).toBeVisible();
  await expect(sidebar.locator('.conv-open[aria-current="true"]')).toContainText('合成历史会话 03');
  await capture(page, 'state-ai-detail-error-1440-light');
  await sidebar.getByRole('button', { name: /^四周训练复盘与配速代码/ }).click();
  await expect(page.getByRole('log', { name: '对话消息记录' }).locator('article')).toHaveCount(8);
  await expect(sidebar.locator('.conv-open[aria-current="true"]')).toContainText('四周训练复盘与配速代码');

  // Collapsing the ledger gives the chat the full sheet width; expanding restores it.
  await page.getByRole('button', { name: '收起', exact: true }).click();
  await expect(sidebar).toBeHidden();
  await page.getByRole('button', { name: '展开历史', exact: true }).click();
  await expect(sidebar).toBeVisible();

  // Forced colors keep turn and well boundaries, the active conversation and zero overflow.
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'active' });
  await settle(page);
  // Background tints vanish under forced colors, so turns and wells must draw real borders.
  expect(
    await page
      .locator('.user-bubble')
      .first()
      .evaluate((el) => getComputedStyle(el).borderTopWidth),
  ).not.toBe('0px');
  expect(
    await page
      .locator('.progress-strip, .user-bubble')
      .first()
      .evaluate((el) => getComputedStyle(el).borderLeftWidth),
  ).not.toBe('0px');
  expect(
    await page.getByRole('region', { name: /代码块/ }).evaluate((el) => getComputedStyle(el).borderLeftWidth),
  ).not.toBe('0px');
  expect(await page.getByTestId('ai-composer').evaluate((el) => getComputedStyle(el).borderTopWidth)).not.toBe('0px');
  expect(await noOverflow(page)).toBe(true);
  await capture(page, 'state-ai-forced-colors-1440');
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByRole('button', { name: /^会话列表/ }).click();
  const drawer = page.getByRole('dialog', { name: '历史会话' });
  await expect(drawer).toBeVisible();
  await capture(page, 'state-ai-forced-colors-390-drawer');
  await page.keyboard.press('Escape');
  await expect(drawer).toBeHidden();

  // Extreme content at 320×568: a very long title, an unbroken user message and a wide table never widen the page.
  await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'none' });
  const extremeId = RICH_CONVERSATIONS[1].id;
  const unbroken = 'Z'.repeat(360);
  const wideTable = [
    '| ' + Array.from({ length: 9 }, (_, i) => `列${i + 1}`).join(' | ') + ' |',
    '|' + ' --- |'.repeat(9),
    '| ' + Array.from({ length: 9 }, () => '123456.78 km').join(' | ') + ' |',
  ].join('\n');
  await page.route(new RegExp(`/api/v1/ai-assistant/conversations/${extremeId}(\\?.*)?$`), (route) =>
    route.fulfill({
      json: {
        data: {
          conversation: RICH_CONVERSATIONS[1],
          messages: [
            { ...baseMsg(extremeId, 'user', 1), content: unbroken },
            {
              ...baseMsg(extremeId, 'assistant', 2),
              content: `${wideTable}\n\n\`\`\`\n${CODE_LINE}\n\`\`\``,
              tool_calls_summary: [{ tool: 'compare_periods', duration_ms: 9999, truncated: true }],
            },
          ],
          total_messages: 2,
          limit: 50,
          offset: 0,
        },
        error: null,
      },
    }),
  );
  await page.setViewportSize({ width: 320, height: 568 });
  await page.getByRole('button', { name: /^会话列表/ }).click();
  await drawer.getByRole('button', { name: new RegExp(`^${RICH_CONVERSATIONS[1].title.slice(0, 8)}`) }).click();
  await expect(page.locator('.user-bubble')).toContainText('ZZZZ');
  const title = page.locator('.chat-title');
  expect(await title.evaluate((el) => el.scrollWidth > el.clientWidth)).toBe(true);
  expect(
    await page.getByRole('region', { name: '数据表格，可横向滚动' }).evaluate((el) => el.scrollWidth > el.clientWidth),
  ).toBe(true);
  expect(await noOverflow(page)).toBe(true);
  await capture(page, 'state-ai-extreme-320-light');
  await capture(page, 'state-ai-extreme-320-light-full', true);
  // The only console errors are the browser's log lines for the deliberate 503 and the missing synthetic conversation.
  expect(errors.filter((m) => !m.includes('status of 503') && !m.includes('status of 404'))).toEqual([]);
});

test('Receipt-first 普通成员在本人工作区使用同一份 AI 票据', async ({ page, browser }) => {
  await loginRunner(page);
  const username = `ui_ai_${Date.now().toString(36)}`;
  const password = 'Synthetic-member-password-2026';
  const csrf = { Origin: 'http://127.0.0.1:5191', 'X-CSRF-Token': 'ui-csrf' };
  const created = await page.request.post('/api/v1/admin/users', {
    headers: csrf,
    data: {
      email: `${username}@example.com`,
      username,
      display_name: 'AI 成员',
      timezone: 'Asia/Shanghai',
      password,
      is_active: true,
      showcase_enabled: false,
    },
  });
  expect(created.status()).toBe(201);
  const context = await browser.newContext();
  const member = await context.newPage();
  await member.goto('/admin?next=%2Fworkspace%2Fsettings');
  await member.getByLabel('邮箱', { exact: true }).fill(`${username}@example.com`);
  await member.getByLabel('密码', { exact: true }).fill(password);
  await member.getByRole('button', { name: '登录', exact: true }).click();
  await expect(member).toHaveURL(/\/workspace\/settings$/);
  await member.goto('/workspace/ai');
  await expect(member.getByTestId('ai-receipt')).toBeVisible();
  await expect(member.getByTestId('ai-assistant-workbench')).toBeVisible();
  await expect(member.getByTestId('ai-consent-card')).toBeVisible();
  const surface = await surfaces(member);
  expect(surface.deskBg).not.toBe(surface.paperBg);
  expect(surface.contentGlass).toBe(0);
  await expect(member.getByTestId('ai-anonymous-notice')).toHaveCount(0);
  await capture(member, 'state-ai-workspace-1440-light');
  await context.close();
});

function baseMsg(conversationId: string, role: 'user' | 'assistant', n: number) {
  const at = `2026-11-28T09:0${n}:00Z`;
  return {
    id: `a1a1a1a1-0000-4000-8000-0000000007${String(n).padStart(2, '0')}`,
    conversation_id: conversationId,
    role,
    status: 'succeeded',
    content: '',
    tool_calls_summary: [],
    ui_blocks: [],
    model: null,
    prompt_version: null,
    error_code: null,
    input_tokens: null,
    output_tokens: null,
    cached_input_tokens: null,
    created_at: at,
    finished_at: at,
    is_stale: false,
  };
}

/** Rich conversation list + detail without overriding /context (the caller controls it). */
async function installRichAssistantLists(page: Page) {
  await page.route(/\/api\/v1\/ai-assistant\/conversations(\?.*)?$/, (route) => {
    const url = new URL(route.request().url());
    const offset = Number(url.searchParams.get('offset') ?? 0);
    const limit = Number(url.searchParams.get('limit') ?? 20);
    return route.fulfill({
      json: {
        data: {
          items: RICH_CONVERSATIONS.slice(offset, offset + limit),
          total: RICH_CONVERSATIONS.length,
          limit,
          offset,
        },
        error: null,
      },
    });
  });
  await page.route(new RegExp(`/api/v1/ai-assistant/conversations/${RICH_ID}(\\?.*)?$`), (route) => {
    return route.fulfill({
      json: {
        data: {
          conversation: RICH_CONVERSATIONS[0],
          messages: RICH_MESSAGES,
          total_messages: RICH_MESSAGES.length,
          limit: 50,
          offset: 0,
        },
        error: null,
      },
    });
  });
}

test('Receipt-first 键盘 Tab 聚焦消息区元素时不被吸底输入区或底部 Tab 栏遮挡', async ({ page }) => {
  test.setTimeout(120_000);
  const errors = watchErrors(page);
  await installActivities(page);
  await loginRunner(page);
  await installRichAssistant(page);
  for (const [width, height] of [
    [320, 568],
    [390, 844],
  ] as const) {
    await page.setViewportSize({ width, height });
    await page.emulateMedia({ colorScheme: 'light', reducedMotion: 'reduce', forcedColors: 'none' });
    await page.goto('/ai');
    await openRichConversation(page);
    await page.evaluate(() => window.scrollTo(0, 0));
    // Walk the real Tab order from 隐私与同意 into the thread; every focused thread element must clear the dock.
    await page.getByRole('button', { name: '隐私与同意', exact: true }).focus();
    const code = page.getByRole('region', { name: /代码块/ });
    let reachedCode = false;
    const visited: string[] = [];
    for (let step = 0; step < 40 && !reachedCode; step++) {
      await page.keyboard.press('Tab');
      // Wait two frames for focus scrolling; settle() would blur the element under test.
      await page.evaluate(
        () => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))),
      );
      visited.push(
        await page.evaluate(() => {
          const el = document.activeElement as HTMLElement | null;
          return el
            ? `${el.tagName}.${el.className}:${(el.getAttribute('aria-label') ?? el.textContent ?? '').trim().slice(0, 16)}`
            : 'none';
        }),
      );
      const state = await page.evaluate(() => {
        const el = document.activeElement as HTMLElement | null;
        const dock = document.querySelector('[data-testid="ai-composer"]')!.getBoundingClientRect();
        const tabbar = document.querySelector('nav[aria-label="底部导航"]')?.getBoundingClientRect();
        if (!el || !el.closest('[role="log"]')) return null;
        const box = el.getBoundingClientRect();
        const probe = document.elementFromPoint(
          box.left + Math.min(box.width / 2, 24),
          Math.max(box.top + 4, Math.min(box.bottom - 4, box.top + box.height / 2)),
        );
        return {
          name: el.getAttribute('aria-label') ?? el.textContent?.trim().slice(0, 24) ?? el.tagName,
          bottom: box.bottom,
          top: box.top,
          dockTop: dock.top,
          tabbarTop: tabbar?.top ?? Infinity,
          hit: !!probe && (el === probe || el.contains(probe)),
          isCode: el.matches('[role="region"][aria-label*="代码块"]'),
        };
      });
      if (!state) continue;
      expect(state.bottom, `${state.name} at ${width}x${height} hides under the composer`).toBeLessThanOrEqual(
        state.dockTop - 2,
      );
      expect(state.bottom).toBeLessThanOrEqual(state.tabbarTop);
      expect(state.top).toBeGreaterThanOrEqual(0);
      expect(state.hit, `${state.name} is covered at ${width}x${height}`).toBe(true);
      reachedCode = state.isCode;
    }
    expect(reachedCode, `code block reached by Tab at ${width}x${height}: ${visited.join(' → ')}`).toBe(true);
    await expect(code).toBeFocused();
    expect(await code.evaluate((el) => getComputedStyle(el).outlineStyle)).not.toBe('none');
    const focusedBox = (await code.boundingBox())!;
    const composerBox = (await page.getByTestId('ai-composer').boundingBox())!;
    expect(focusedBox.y + focusedBox.height).toBeLessThanOrEqual(composerBox.y - 2);
    await capture(page, `state-ai-focus-code-${width}-light`);
  }
  expect(errors).toEqual([]);
});

test('Receipt-first 会话操作菜单是玻璃浮层，打开时票据内容区无越界玻璃', async ({ page }) => {
  const errors = watchErrors(page);
  await installActivities(page);
  await loginRunner(page);
  await installRichAssistant(page);
  await page.setViewportSize({ width: 1440, height: 900 });
  for (const mode of ['light', 'dark', 'forced'] as const) {
    await page.emulateMedia({
      colorScheme: mode === 'dark' ? 'dark' : 'light',
      reducedMotion: 'reduce',
      forcedColors: mode === 'forced' ? 'active' : 'none',
    });
    await page.evaluate((t) => localStorage.setItem('runnote-theme', t), mode === 'dark' ? 'dark' : 'light');
    await page.goto('/ai');
    await openRichConversation(page);
    const trigger = page.getByRole('button', { name: '会话操作：四周训练复盘与配速代码', exact: true });
    await trigger.click();
    const menu = page.getByRole('menu', { name: '会话操作：四周训练复盘与配速代码' });
    await expect(menu).toBeVisible();
    await expect(menu).toHaveAttribute('data-glass-overlay', '');
    await expect(menu.getByRole('menuitem', { name: '重命名', exact: true })).toBeVisible();
    const surface = await surfaces(page);
    expect(surface.contentGlass).toBe(0);
    expect(surface.strayGlass).toEqual([]);
    // The menu itself is the overlay: its glass layers all live inside it.
    expect(
      await page.evaluate(() =>
        [...document.querySelectorAll('.conv-action-menu [class*="rn-glass"], .conv-action-menu.rn-glass-menu')].every(
          (el) => el.closest('[data-glass-overlay]'),
        ),
      ),
    ).toBe(true);
    for (const item of await menu.getByRole('menuitem').all())
      expect((await item.boundingBox())!.height).toBeGreaterThanOrEqual(44);
    await capture(page, `state-ai-menu-1440-${mode}`);
    await page.keyboard.press('Escape');
    await expect(menu).toBeHidden();
    await expect(trigger).toBeFocused();
  }
  expect(errors).toEqual([]);
});
