import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, type Page } from '@playwright/test';

// Synthetic fixtures for the Receipt-first /ai slice (item 194 slice 9). Everything is in-page
// route interception: no real model backend, no database, no third-party request.

export const RICH_ID = 'a1a1a1a1-0000-4000-8000-000000000001';
const LONG_TITLE = '超长会话标题用于检查历史账簿在窄屏下的截断与换行表现以及键盘焦点可见性';
const uuid = (n: number) => `a1a1a1a1-0000-4000-8000-${String(n).padStart(12, '0')}`;

export const LONG_UNBROKEN = 'https://example.com/runnote/synthetic/' + 'pace-split-'.repeat(12) + 'end';
export const CODE_LINE =
  'const paceSecondsPerKm = (elapsedSeconds, distanceMeters) => Math.round(elapsedSeconds / (distanceMeters / 1000)); // synthetic example that is deliberately longer than any phone viewport';

export const RICH_REPLY = [
  '## 四周训练复盘',
  '',
  `最近四周共完成 **8 次** 跑步，累计 **42.12 km**，加权平均配速 \`5:42 /km\`。原始链接示例：${LONG_UNBROKEN}`,
  '',
  '- 周跑量稳定在 10–11 km',
  '- 第三周配速略慢，建议保持轻松跑',
  '',
  '| 周次 | 距离 | 次数 | 配速 |',
  '| --- | --- | --- | --- |',
  '| 9.14 | 10.00 km | 2 | 5:50 /km |',
  '| 9.21 | 11.20 km | 2 | 5:41 /km |',
  '| 9.28 | 9.80 km | 2 | 5:47 /km |',
  '| 10.05 | 11.12 km | 2 | 5:31 /km |',
  '',
  '```js',
  CODE_LINE,
  'paceSecondsPerKm(3500, 10000);',
  '```',
  '',
  '> 仅供参考，不构成医疗或专业训练处方。',
].join('\n');

function message(n: number, role: 'user' | 'assistant', minute: number, extra: Record<string, unknown> = {}) {
  const at = `2026-11-28T08:${String(minute).padStart(2, '0')}:00Z`;
  return {
    id: uuid(100 + n),
    conversation_id: RICH_ID,
    role,
    status: 'succeeded',
    content: '',
    tool_calls_summary: [],
    ui_blocks: [],
    model: role === 'assistant' ? 'deepseek-chat' : null,
    prompt_version: role === 'assistant' ? 'ai-assistant-v1' : null,
    error_code: null,
    input_tokens: null,
    output_tokens: null,
    cached_input_tokens: null,
    created_at: at,
    finished_at: at,
    is_stale: false,
    ...extra,
  };
}

export const RICH_MESSAGES = [
  message(1, 'user', 0, { content: '帮我复盘最近四周的训练，并给一段计算配速的代码示例。' }),
  message(2, 'assistant', 1, {
    content: RICH_REPLY,
    tool_calls_summary: [
      { tool: 'get_running_trends', duration_ms: 24, degraded: false, truncated: false },
      { tool: 'get_running_summary', duration_ms: 18, degraded: false, truncated: false },
    ],
  }),
  message(3, 'user', 2, { content: '那下周应该怎么安排？' }),
  message(4, 'assistant', 3, {
    status: 'cancelled',
    content: '下周可以先安排三次轻松跑，',
    tool_calls_summary: [
      { tool: 'get_streaks_and_goals', duration_ms: 31, degraded: true, truncated: false },
      { tool: 'compare_periods', duration_ms: 40, degraded: false, truncated: false, error_code: 'AI_TOOL_FAILED' },
    ],
  }),
  message(5, 'user', 4, { content: '再试一次。' }),
  message(6, 'assistant', 5, { status: 'failed', content: null, error_code: 'AI_PROVIDER_ERROR' }),
  message(7, 'user', 6, { content: '我的 10K 最佳成绩是多少？' }),
  message(8, 'assistant', 7, {
    content: '你的 10K 最佳成绩为 **52:10**（2026-03-05）。此后你的运动数据有更新，可重新提问获取最新结论。',
    is_stale: true,
    tool_calls_summary: [{ tool: 'get_personal_records', duration_ms: 12 }],
  }),
];

export const RICH_CONVERSATIONS = [
  {
    id: RICH_ID,
    title: '四周训练复盘与配速代码',
    created_at: '2026-11-28T08:00:00Z',
    updated_at: '2026-11-28T08:07:00Z',
    last_message_at: '2026-11-28T08:07:00Z',
  },
  ...Array.from({ length: 23 }, (_, i) => ({
    id: uuid(i + 2),
    title: i === 0 ? LONG_TITLE : `合成历史会话 ${String(i + 2).padStart(2, '0')}`,
    created_at: `2026-11-${String(27 - (i % 20)).padStart(2, '0')}T07:00:00Z`,
    updated_at: `2026-11-${String(27 - (i % 20)).padStart(2, '0')}T07:00:00Z`,
    last_message_at: `2026-11-${String(27 - (i % 20)).padStart(2, '0')}T07:30:00Z`,
  })),
];

export function contextData(overrides: Record<string, unknown> = {}) {
  return {
    configured: true,
    enabled: true,
    model: 'deepseek-chat',
    consent: {
      consented: true,
      consent_version: 'ai-assistant-v1',
      required_version: 'ai-assistant-v1',
      consented_at: '2026-11-22T01:00:00Z',
      revoked_at: null,
    },
    quota: {
      daily_message_limit: 30,
      messages_today: 4,
      remaining_messages_today: 26,
      daily_token_budget: 150000,
      tokens_today: 3120,
      remaining_tokens_today: 146880,
      site_daily_token_budget: 1000000,
      site_tokens_today: 3120,
      site_budget_exhausted: false,
    },
    ...overrides,
  };
}

const ok = (data: unknown, status = 200) => ({ status, json: { data, error: null, meta: { request_id: 'test' } } });

/** Rich history: 24 conversations (one with a very long title) and an 8-message conversation covering every message state. */
export async function installRichAssistant(page: Page, opts: { conversations?: typeof RICH_CONVERSATIONS } = {}) {
  const conversations = opts.conversations ?? RICH_CONVERSATIONS;
  await page.route('**/api/v1/ai-assistant/context', (route) => route.fulfill(ok(contextData())));
  await page.route(/\/api\/v1\/ai-assistant\/conversations(\?.*)?$/, (route) => {
    const url = new URL(route.request().url());
    if (route.request().method() === 'POST') return route.fallback();
    const offset = Number(url.searchParams.get('offset') ?? 0);
    const limit = Number(url.searchParams.get('limit') ?? 20);
    return route.fulfill(
      ok({ items: conversations.slice(offset, offset + limit), total: conversations.length, limit, offset }),
    );
  });
  await page.route(new RegExp(`/api/v1/ai-assistant/conversations/${RICH_ID}(\\?.*)?$`), (route) => {
    if (route.request().method() !== 'GET') return route.fallback();
    return route.fulfill(
      ok({
        conversation: conversations[0],
        messages: RICH_MESSAGES,
        total_messages: RICH_MESSAGES.length,
        limit: 50,
        offset: 0,
      }),
    );
  });
}

/** Open the rich conversation from whichever history surface the viewport shows. */
export async function openRichConversation(page: Page) {
  await expect(page.getByTestId('ai-assistant-workbench')).toBeVisible();
  const sidebar = page.getByRole('complementary', { name: '历史会话' });
  if (await sidebar.isVisible()) {
    await sidebar.getByRole('button', { name: /^四周训练复盘与配速代码/ }).click();
  } else {
    await page.getByRole('button', { name: /^会话列表/ }).click();
    await page
      .getByRole('dialog', { name: '历史会话' })
      .getByRole('button', { name: /^四周训练复盘与配速代码/ })
      .click();
  }
  await expect(page.getByText('四周训练复盘', { exact: true })).toBeVisible();
}

/**
 * Replace window.fetch for the messages POST with a stream the test feeds frame by frame,
 * so streaming / tool-calling / stopped states can be held on screen (route.fulfill sends whole bodies).
 */
export async function installControllableStream(page: Page) {
  await page.addInitScript(() => {
    const original = window.fetch.bind(window);
    const w = window as unknown as { __aiPush?: (chunk: string) => void; __aiEnd?: () => void; __aiPosts: number };
    w.__aiPosts = 0;
    window.fetch = (input: RequestInfo | URL, init?: RequestInit) => {
      const url = typeof input === 'string' ? input : input instanceof URL ? input.href : input.url;
      if (
        (init?.method ?? 'GET').toUpperCase() === 'POST' &&
        /\/ai-assistant\/conversations\/[^/]+\/messages$/.test(url)
      ) {
        w.__aiPosts += 1;
        const encoder = new TextEncoder();
        let closed = false;
        const body = new ReadableStream<Uint8Array>({
          start(controller) {
            w.__aiPush = (chunk: string) => {
              if (!closed) controller.enqueue(encoder.encode(chunk));
            };
            w.__aiEnd = () => {
              if (closed) return;
              closed = true;
              controller.close();
            };
            init?.signal?.addEventListener('abort', () => {
              if (closed) return;
              closed = true;
              controller.error(new DOMException('aborted', 'AbortError'));
            });
          },
        });
        return Promise.resolve(
          new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream; charset=utf-8' } }),
        );
      }
      return original(input, init);
    };
  });
}

export const sse = (event: string, data: unknown) => `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
export const push = (page: Page, chunk: string) =>
  page.evaluate((c) => (window as unknown as { __aiPush: (s: string) => void }).__aiPush(c), chunk);
export const endStream = (page: Page) => page.evaluate(() => (window as unknown as { __aiEnd: () => void }).__aiEnd());
export const postCount = (page: Page) => page.evaluate(() => (window as unknown as { __aiPosts: number }).__aiPosts);

export async function setTheme(page: Page, theme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
  await page.evaluate((t) => {
    localStorage.setItem('runnote-theme', t);
    document.documentElement.dataset.theme = t;
  }, theme);
}

export async function settle(page: Page) {
  await page.evaluate(() => {
    (document.activeElement as HTMLElement | null)?.blur();
  });
  await page.evaluate(() => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))));
}

/** Screenshots land in docs only when RUNNOTE_AI_SCREENSHOTS is set; prefix is "after" unless RUNNOTE_AI_SHOT_PREFIX says otherwise. */
export async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_AI_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  const prefixed = name.replace(/^after-/, `${process.env.RUNNOTE_AI_SHOT_PREFIX ?? 'after'}-`);
  // A full-page capture keeps the viewport size, so the docked composer would print mid-page; show it in flow instead.
  const flow = fullPage
    ? await page.addStyleTag({ content: '[data-testid="ai-composer"]{position:static!important}' })
    : null;
  await page.screenshot({ path: join(outDir, `${prefixed}.png`), fullPage, animations: 'disabled' });
  await flow?.evaluate((node) => (node as Element).remove());
}

export function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(m.text());
  });
  return errors;
}

export const noOverflow = (page: Page) =>
  page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
