<script lang="ts">
  import { onMount, tick } from 'svelte';
  import { page } from '$app/state';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import {
    AssistantError,
    cancelAssistantMessage,
    createConversation,
    deleteConversation,
    listConversations,
    readAssistantContext,
    readConversation,
    renameConversation,
    restoreAgentDocumentRevision,
    streamAssistantMessage,
    updateAssistantConsent,
    type AssistantContext,
    type ConversationList,
    type ConversationView,
    type MessageView,
    type StreamEvent,
  } from '#lib/api/ai-assistant.ts';
  import { QUICK_PROMPTS } from '#lib/ai/quick-prompts.ts';
  import { createComposerImeGuard } from '#lib/ai/composer-ime.ts';
  import FeedbackState from '../FeedbackState.svelte';
  import PageSkeleton from '../PageSkeleton.svelte';
  import LedgerRow from '../LedgerRow.svelte';
  import Stamp from '../Stamp.svelte';
  import AssistantConsentCard from './AssistantConsentCard.svelte';
  import AssistantMarkdown from './AssistantMarkdown.svelte';
  import AssistantBlocks from './AssistantBlocks.svelte';
  import ConversationActionMenu from './ConversationActionMenu.svelte';
  import MoreMenu from '../MoreMenu.svelte';

  const view = useViewContext();
  const fetcher = view.fetch;

  const TOOL_LABELS: Record<string, string> = {
    get_running_summary: '查询跑步汇总数据',
    get_running_trends: '分析跑量与配速趋势',
    get_period_report: '读取周期统计报告',
    compare_periods: '对比两个时期的跑步数据',
    get_personal_records: '查询个人最佳与历史总览',
    get_streaks_and_goals: '查询连续记录与跑量目标',
    search_activities: '检索跑步记录摘要',
    get_activity_detail: '查看单次跑步权威指标',
    get_footprint_summary: '汇总省市与全球跑步足迹',
    get_frequent_routes: '查询常跑路线统计',
    get_strength_summary: '汇总力量训练',
    get_exercise_history: '查询动作历史',
    search_strength_workouts: '检索力量训练记录',
    get_daily_health: '读取每日健康数据',
    get_wellbeing: '读取身心健康日记',
    update_memory: '更新长期记忆',
  };

  interface LiveToolStep {
    tool: string;
    label: string;
    done: boolean;
    durationMs?: number;
    degraded?: boolean;
    truncated?: boolean;
    ok?: boolean;
  }

  let context = $state<AssistantContext | null>(null);
  let contextLoading = $state(true);
  let contextError = $state('');

  let conversations = $state<ConversationList | null>(null);
  let listLoading = $state(false);
  let listError = $state('');

  let activeId = $state<string | null>(null);
  let activeConversation = $state<ConversationView | null>(null);
  let messages = $state<MessageView[]>([]);
  let messagesOffset = $state(0);
  let totalMessages = $state(0);
  let detailLoading = $state(false);
  let earlierLoading = $state(false);
  let detailError = $state('');

  let streaming = $state(false);
  let activeStreamConvId = $state<string | null>(null);
  let activeStreamMsgId = $state<string | null>(null);
  let streamStatus = $state('');
  let liveTools = $state<LiveToolStep[]>([]);
  let truncatedMsgIds = $state<Record<string, boolean>>({});
  // memory.md revisions written by update_memory during a turn, keyed by assistant message id.
  let memoryEdits = $state<
    Record<
      string,
      {
        first: number;
        last: number;
        interleaved: boolean;
        state: 'saved' | 'undoing' | 'undone' | 'conflict' | 'error';
      }
    >
  >({});
  let streamAbort: AbortController | null = null;
  let stopRequested = false;

  let draft = $state('');
  const imeGuard = createComposerImeGuard();
  let sendError = $state('');
  let sendErrorCode = $state('');
  let pendingRetry = $state<{ conversationId: string; content: string; key: string } | null>(null);
  let lastFailedPrompt = $state<string | null>(null);

  let consentBusy = $state(false);
  let consentError = $state('');
  let consentNotice = $state('');
  let consentDialogOpen = $state(false);
  let historyDialogOpen = $state(false);

  let sidebarCollapsed = $state(false);
  let renamingId = $state<string | null>(null);
  let renameDraft = $state('');
  let convBusy = $state(false);
  let convNotice = $state('');
  let convError = $state('');

  let sidebarEl = $state<HTMLElement | undefined>();
  let historyDialog = $state<HTMLDialogElement | undefined>();
  let consentDialog = $state<HTMLDialogElement | undefined>();
  let moreMenu = $state<ReturnType<typeof MoreMenu>>();
  function openConsent() {
    consentDialogOpen = true;
    consentDialog?.showModal();
  }
  let composerInput = $state<HTMLTextAreaElement | undefined>();
  let threadBottom = $state<HTMLDivElement | undefined>();
  let composerHeight = $state(0);

  // The docked composer covers the bottom of the viewport, so keyboard focus scrolling and scrollIntoView must
  // stop above it: html scroll-padding-bottom (see the :global rule below) reads this height from the root.
  $effect(() => {
    const root = document.documentElement;
    root.style.setProperty('--ai-composer-dock', `${composerHeight}px`);
    return () => root.style.removeProperty('--ai-composer-dock');
  });

  let disposed = false;
  let contextToken = 0;
  let listToken = 0;
  let detailToken = 0;

  const canSend = $derived(
    !!context &&
      context.configured &&
      context.enabled &&
      context.consent.consented &&
      !context.quota.site_budget_exhausted &&
      context.quota.remaining_messages_today > 0 &&
      context.quota.remaining_tokens_today > 0 &&
      !streaming,
  );

  const unavailableReason = $derived.by(() => {
    if (!context) return '';
    if (!context.configured) return 'AI 助手尚未配置，历史会话仍可只读查看；运动记录和统计不受影响。';
    if (!context.enabled) return 'AI 助手暂未开启，历史会话仍可只读查看。';
    if (context.quota.site_budget_exhausted) return '今日站点 AI 额度已达上限，将于明日恢复。';
    if (context.quota.remaining_messages_today <= 0) return '今日个人提问次数已达上限（按 UTC 日期重置）。';
    if (context.quota.remaining_tokens_today <= 0) return '今日个人 AI 额度已用完（按 UTC 日期重置）。';
    return '';
  });

  async function undoMemoryEdit(messageId: string) {
    const edit = memoryEdits[messageId];
    if (!edit || edit.interleaved || (edit.state !== 'saved' && edit.state !== 'error')) return;
    memoryEdits = { ...memoryEdits, [messageId]: { ...edit, state: 'undoing' } };
    try {
      await restoreAgentDocumentRevision('memory', edit.first - 1, edit.last, fetcher);
      if (!disposed) memoryEdits = { ...memoryEdits, [messageId]: { ...edit, state: 'undone' } };
    } catch (cause) {
      if (disposed) return;
      if (cause instanceof AssistantError && cause.status === 401) {
        handleAuthExpired();
        return;
      }
      const conflict = cause instanceof AssistantError && cause.code === 'DOCUMENT_CONFLICT';
      memoryEdits = { ...memoryEdits, [messageId]: { ...edit, state: conflict ? 'conflict' : 'error' } };
    }
  }

  function handleAuthExpired() {
    disposed = true;
    streamAbort?.abort();
    streamAbort = null;
    context = null;
    conversations = null;
    messages = [];
    activeConversation = null;
    redirectToLogin('expired');
  }

  function errorMessage(cause: unknown, fallback = '操作失败，请稍后重试'): string {
    if (cause instanceof AssistantError && cause.status === 401) {
      handleAuthExpired();
      return '';
    }
    return cause instanceof Error ? cause.message : fallback;
  }

  function formatTime(iso: string): string {
    try {
      return new Date(iso).toLocaleString('zh-CN', {
        month: 'numeric',
        day: 'numeric',
        hour: '2-digit',
        minute: '2-digit',
      });
    } catch {
      return iso;
    }
  }

  function formatTokens(n: number): string {
    if (n >= 10000) return `${(n / 1000).toFixed(1)}k`;
    return String(n);
  }

  function scrollThreadToBottom() {
    void tick().then(() => {
      if (disposed) return;
      threadBottom?.scrollIntoView({ behavior: 'auto', block: 'end' });
    });
  }

  async function loadContext(silent = false) {
    const token = ++contextToken;
    if (!silent) {
      contextLoading = true;
      contextError = '';
    }
    try {
      const value = await readAssistantContext(fetcher);
      if (!disposed && token === contextToken) context = value;
    } catch (cause) {
      if (!disposed && token === contextToken && !silent)
        contextError = errorMessage(cause, '暂时无法读取 AI 助手状态');
    } finally {
      if (!disposed && token === contextToken && !silent) contextLoading = false;
    }
  }

  async function loadConversations(offset = 0, append = false) {
    const token = ++listToken;
    listLoading = true;
    listError = '';
    try {
      const result = await listConversations(offset, 20, fetcher);
      if (!disposed && token === listToken) {
        if (append && conversations) {
          const seen = new Set(conversations.items.map((c) => c.id));
          const merged = [...conversations.items, ...result.items.filter((c) => !seen.has(c.id))];
          conversations = { ...result, items: merged };
        } else {
          conversations = result;
        }
      }
    } catch (cause) {
      if (!disposed && token === listToken) listError = errorMessage(cause, '暂时无法读取会话列表');
    } finally {
      if (!disposed && token === listToken) listLoading = false;
    }
  }

  const MESSAGE_PAGE_SIZE = 50;

  async function openConversation(id: string) {
    if (streaming) return;
    const token = ++detailToken;
    activeId = id;
    detailLoading = true;
    earlierLoading = false;
    detailError = '';
    sendError = '';
    sendErrorCode = '';
    pendingRetry = null;
    lastFailedPrompt = null;
    convError = '';
    historyDialog?.close();
    try {
      let detail = await readConversation(id, 0, MESSAGE_PAGE_SIZE, fetcher);
      if (disposed || token !== detailToken) return;
      // Backend orders messages oldest-first; jump to the latest page when history exceeds one page.
      if (detail.total_messages > detail.messages.length) {
        const latestOffset = Math.max(0, detail.total_messages - MESSAGE_PAGE_SIZE);
        detail = await readConversation(id, latestOffset, MESSAGE_PAGE_SIZE, fetcher);
        if (disposed || token !== detailToken) return;
      }
      activeConversation = detail.conversation;
      messages = detail.messages;
      messagesOffset = detail.offset;
      totalMessages = detail.total_messages;
      scrollThreadToBottom();
    } catch (cause) {
      if (!disposed && token === detailToken) detailError = errorMessage(cause, '暂时无法读取该会话');
    } finally {
      if (!disposed && token === detailToken) detailLoading = false;
    }
  }

  async function loadEarlierMessages() {
    if (!activeId || earlierLoading || detailLoading || streaming || messagesOffset <= 0) return;
    const token = detailToken;
    const targetId = activeId;
    const nextOffset = Math.max(0, messagesOffset - MESSAGE_PAGE_SIZE);
    const nextLimit = messagesOffset - nextOffset;
    earlierLoading = true;
    detailError = '';
    try {
      const earlier = await readConversation(targetId, nextOffset, nextLimit, fetcher);
      if (disposed || token !== detailToken) return;
      const existingIds = new Set(messages.map((m) => m.id));
      const prepended = earlier.messages.filter((m) => !existingIds.has(m.id));
      messages = [...prepended, ...messages];
      messagesOffset = earlier.offset;
      totalMessages = Math.max(totalMessages, earlier.total_messages);
    } catch (cause) {
      if (!disposed && token === detailToken) detailError = errorMessage(cause, '暂时无法加载更早的消息');
    } finally {
      if (!disposed && token === detailToken) earlierLoading = false;
    }
  }

  function startNewConversation() {
    if (streaming) return;
    ++detailToken;
    detailLoading = false;
    earlierLoading = false;
    activeId = null;
    activeConversation = null;
    messages = [];
    messagesOffset = 0;
    totalMessages = 0;
    detailError = '';
    sendError = '';
    sendErrorCode = '';
    pendingRetry = null;
    lastFailedPrompt = null;
    historyDialog?.close();
    void tick().then(() => composerInput?.focus());
  }

  async function handleConsentChange(consented: boolean) {
    if (consentBusy) return;
    consentBusy = true;
    consentError = '';
    consentNotice = '';
    try {
      const updated = await updateAssistantConsent(consented, fetcher);
      if (disposed) return;
      if (context) context = { ...context, consent: updated };
      consentNotice = consented ? '已同意数据使用说明，可以开始提问。' : '已撤回数据使用同意。历史会话仍可只读查看。';
      if (consented) {
        consentDialog?.close();
        void tick().then(() => composerInput?.focus());
      }
    } catch (cause) {
      if (!disposed) consentError = errorMessage(cause, '更新同意状态失败，请重试');
    } finally {
      if (!disposed) consentBusy = false;
    }
  }

  function activeHistoryContainer(): HTMLElement | undefined {
    return historyDialog?.open ? historyDialog : sidebarEl;
  }

  function beginRename(conv: ConversationView) {
    renamingId = conv.id;
    renameDraft = conv.title || '新会话';
    convError = '';
    void tick().then(() => {
      if (disposed || renamingId !== conv.id) return;
      const input = activeHistoryContainer()?.querySelector<HTMLInputElement>('input.rename-input');
      input?.focus();
      input?.select();
    });
  }

  function cancelRename(convId?: string) {
    renamingId = null;
    convError = '';
    if (!convId) return;
    void tick().then(() => {
      if (disposed) return;
      const row = activeHistoryContainer()?.querySelector<HTMLElement>(`.conv-item[data-conv-id="${convId}"]`);
      row?.querySelector<HTMLButtonElement>('.conv-menu-trigger')?.focus();
    });
  }

  async function submitRename(convId: string) {
    if (convBusy) return;
    const cleaned = renameDraft.trim();
    if (!cleaned) {
      convError = '会话标题不能为空';
      return;
    }
    convBusy = true;
    convError = '';
    try {
      const updated = await renameConversation(convId, cleaned, fetcher);
      if (disposed) return;
      renamingId = null;
      if (conversations) {
        conversations = {
          ...conversations,
          items: conversations.items.map((item) => (item.id === convId ? updated : item)),
        };
      }
      if (activeConversation?.id === convId) activeConversation = updated;
    } catch (cause) {
      if (!disposed) convError = errorMessage(cause, '重命名失败');
    } finally {
      if (!disposed) convBusy = false;
    }
  }

  async function removeConversation(conv: ConversationView) {
    if (convBusy || streaming) return;
    if (!window.confirm(`删除会话“${conv.title || '未命名会话'}”？消息内容将立即清空，当日已用额度不返还。`)) return;
    convBusy = true;
    convError = '';
    convNotice = '';
    try {
      await deleteConversation(conv.id, fetcher);
      if (disposed) return;
      if (conversations) {
        conversations = {
          ...conversations,
          items: conversations.items.filter((item) => item.id !== conv.id),
          total: Math.max(0, conversations.total - 1),
        };
      }
      if (activeId === conv.id) {
        activeId = null;
        activeConversation = null;
        messages = [];
        messagesOffset = 0;
        totalMessages = 0;
      }
      convNotice = '会话已删除，已使用的当日额度不返还。';
    } catch (cause) {
      if (!disposed) convError = errorMessage(cause, '删除会话失败');
    } finally {
      if (!disposed) convBusy = false;
    }
  }

  async function sendMessage(rawText?: string, replay?: { conversationId: string; content: string; key: string }) {
    const text = (replay?.content ?? rawText ?? draft).trim();
    if (!text || !context || streaming) return;
    if (!context.consent.consented) {
      draft = text;
      return;
    }
    if (!canSend) return;

    sendError = '';
    sendErrorCode = '';
    convNotice = '';
    consentNotice = '';
    lastFailedPrompt = null;
    if (!replay) {
      pendingRetry = null;
      draft = '';
    }

    streaming = true;
    streamStatus = '正在连接助手…';
    liveTools = [];
    stopRequested = false;
    const controller = new AbortController();
    streamAbort = controller;

    const cleanupOrphanConversation = (orphanId: string) => {
      void deleteConversation(orphanId, fetcher).catch(() => {
        /* Best-effort cleanup so stopped or unmounted creation does not leave an orphan empty conversation. */
      });
    };

    let convId = replay?.conversationId ?? activeId;
    let createdConvId: string | null = null;
    try {
      if (!convId) {
        const created = await createConversation(text.slice(0, 40), fetcher, controller.signal);
        if (disposed || stopRequested || controller.signal.aborted) {
          cleanupOrphanConversation(created.id);
          if (!disposed) {
            streaming = false;
            streamAbort = null;
            stopRequested = false;
            streamStatus = '';
            if (!replay) draft = text;
          }
          return;
        }
        createdConvId = created.id;
        convId = created.id;
        activeId = created.id;
        activeConversation = created;
        if (conversations) {
          conversations = {
            ...conversations,
            items: [created, ...conversations.items.filter((c) => c.id !== created.id)],
            total: conversations.total + 1,
          };
        } else {
          conversations = { items: [created], total: 1, limit: 20, offset: 0 };
        }
      }
    } catch (cause) {
      if (!disposed) {
        streaming = false;
        streamAbort = null;
        stopRequested = false;
        streamStatus = '';
        if (!replay) draft = text;
        if (!(cause instanceof AssistantError && cause.code === 'ABORTED')) {
          sendError = errorMessage(cause, '无法创建会话，请稍后重试');
        }
      }
      return;
    }

    if (disposed || stopRequested || controller.signal.aborted) {
      if (createdConvId) cleanupOrphanConversation(createdConvId);
      if (!disposed) {
        streaming = false;
        streamAbort = null;
        stopRequested = false;
        streamStatus = '';
        if (!replay) draft = text;
      }
      return;
    }

    const requestKey = replay?.key ?? crypto.randomUUID();
    const nowIso = new Date().toISOString();
    let userMsgId = `local-user-${requestKey}`;
    let assistantMsgId = `local-asst-${requestKey}`;

    activeStreamConvId = convId;
    activeStreamMsgId = null;

    if (!replay) {
      messages = [
        ...messages,
        {
          id: userMsgId,
          conversation_id: convId,
          role: 'user',
          status: 'succeeded',
          content: text,
          tool_calls_summary: [],
          ui_blocks: [],
          model: null,
          prompt_version: null,
          error_code: null,
          input_tokens: null,
          output_tokens: null,
          cached_input_tokens: null,
          created_at: nowIso,
          finished_at: nowIso,
          is_stale: false,
        },
        {
          id: assistantMsgId,
          conversation_id: convId,
          role: 'assistant',
          status: 'streaming',
          content: '',
          tool_calls_summary: [],
          ui_blocks: [],
          model: context.model,
          prompt_version: null,
          error_code: null,
          input_tokens: null,
          output_tokens: null,
          cached_input_tokens: null,
          created_at: nowIso,
          finished_at: null,
          is_stale: false,
        },
      ];
    } else {
      // Replay reuses the last assistant placeholder or appends one if cleared.
      const last = messages.at(-1);
      if (last && last.role === 'assistant' && last.status !== 'succeeded') {
        assistantMsgId = last.id;
        messages = messages.map((m) =>
          m.id === assistantMsgId ? { ...m, status: 'streaming', content: '', ui_blocks: [], error_code: null } : m,
        );
      } else {
        messages = [
          ...messages,
          {
            id: assistantMsgId,
            conversation_id: convId,
            role: 'assistant',
            status: 'streaming',
            content: '',
            tool_calls_summary: [],
            ui_blocks: [],
            model: context.model,
            prompt_version: null,
            error_code: null,
            input_tokens: null,
            output_tokens: null,
            cached_input_tokens: null,
            created_at: nowIso,
            finished_at: null,
            is_stale: false,
          },
        ];
      }
    }
    scrollThreadToBottom();

    const updateAssistant = (patcher: (msg: MessageView) => MessageView) => {
      messages = messages.map((msg) => (msg.id === assistantMsgId ? patcher(msg) : msg));
    };

    const handleEvent = (event: StreamEvent) => {
      if (disposed) return;
      switch (event.event) {
        case 'meta': {
          const oldUserId = userMsgId;
          const oldAsstId = assistantMsgId;
          userMsgId = event.data.user_message_id;
          assistantMsgId = event.data.assistant_message_id;
          activeStreamMsgId = assistantMsgId;
          const nextMessages: MessageView[] = [];
          const seen = new Set<string>();
          for (const msg of messages) {
            const next =
              msg.id === oldUserId
                ? { ...msg, id: userMsgId }
                : msg.id === oldAsstId
                  ? { ...msg, id: assistantMsgId }
                  : msg;
            if (!seen.has(next.id)) {
              seen.add(next.id);
              nextMessages.push(next);
            }
          }
          messages = nextMessages;
          if (context) {
            context = {
              ...context,
              quota: {
                ...context.quota,
                remaining_messages_today: event.data.remaining_messages_today,
                remaining_tokens_today: event.data.remaining_tokens_today,
              },
            };
          }
          break;
        }
        case 'status': {
          streamStatus = event.data.message;
          break;
        }
        case 'tool_start': {
          streamStatus = `${event.data.label}…`;
          liveTools = [...liveTools, { tool: event.data.tool, label: event.data.label, done: false }];
          break;
        }
        case 'tool_end': {
          let matched = false;
          liveTools = liveTools.map((step) => {
            if (!matched && step.tool === event.data.tool && !step.done) {
              matched = true;
              return {
                ...step,
                done: true,
                durationMs: event.data.duration_ms,
                degraded: event.data.degraded,
                truncated: event.data.truncated,
                ok: event.data.ok,
              };
            }
            return step;
          });
          if (!matched) {
            liveTools = [
              ...liveTools,
              {
                tool: event.data.tool,
                label: event.data.label,
                done: true,
                durationMs: event.data.duration_ms,
                degraded: event.data.degraded,
                truncated: event.data.truncated,
                ok: event.data.ok,
              },
            ];
          }
          streamStatus = '正在整理回答…';
          break;
        }
        case 'block': {
          updateAssistant((msg) => ({ ...msg, ui_blocks: [...msg.ui_blocks, event.data] }));
          scrollThreadToBottom();
          break;
        }
        case 'memory_updated': {
          const previous = memoryEdits[assistantMsgId];
          const interleaved = Boolean(
            previous && (previous.interleaved || event.data.revision !== previous.last + 1),
          );
          memoryEdits = {
            ...memoryEdits,
            [assistantMsgId]: {
              first: previous?.first ?? event.data.revision,
              last: event.data.revision,
              interleaved,
              state: 'saved',
            },
          };
          break;
        }
        case 'delta': {
          streamStatus = '';
          updateAssistant((msg) => ({ ...msg, content: (msg.content ?? '') + event.data.text }));
          scrollThreadToBottom();
          break;
        }
        case 'error': {
          sendError = event.data.message;
          sendErrorCode = event.data.code;
          if (event.data.retryable) lastFailedPrompt = text;
          updateAssistant((msg) => ({ ...msg, status: 'failed', error_code: event.data.code }));
          break;
        }
        case 'done': {
          const finalTools = liveTools.map((step) => ({
            tool: step.tool,
            duration_ms: step.durationMs ?? 0,
            degraded: step.degraded ?? false,
            truncated: step.truncated ?? false,
            ok: step.ok !== false,
          }));
          if (event.data.is_truncated) {
            truncatedMsgIds = { ...truncatedMsgIds, [event.data.message_id]: true };
          }
          updateAssistant((msg) => ({
            ...msg,
            id: event.data.message_id,
            status: event.data.status,
            error_code: event.data.error_code ?? msg.error_code,
            tool_calls_summary: finalTools.length ? finalTools : msg.tool_calls_summary,
            input_tokens: event.data.usage.input_tokens,
            output_tokens: event.data.usage.output_tokens,
            cached_input_tokens: event.data.usage.cached_input_tokens,
            finished_at: new Date().toISOString(),
          }));
          if (event.data.status === 'failed') lastFailedPrompt = text;
          pendingRetry = null;
          break;
        }
        case 'ping':
          break;
      }
    };

    try {
      const { receivedDone } = await streamAssistantMessage(
        convId,
        text,
        requestKey,
        handleEvent,
        controller.signal,
        fetcher,
      );
      if (disposed) return;
      if (!receivedDone) {
        pendingRetry = { conversationId: convId, content: text, key: requestKey };
        sendError = '流式响应意外提前结束，结果尚未确认。可同步最新会话记录，或按原请求标识重试。';
        sendErrorCode = 'STREAM_INTERRUPTED';
        updateAssistant((msg) =>
          msg.status === 'streaming' ? { ...msg, status: 'failed', error_code: 'STREAM_INTERRUPTED' } : msg,
        );
      } else {
        void loadConversations(0);
      }
    } catch (cause) {
      if (disposed) return;
      if (cause instanceof AssistantError && cause.code === 'ABORTED') {
        updateAssistant((msg) => (msg.status === 'streaming' ? { ...msg, status: 'cancelled' } : msg));
      } else if (cause instanceof AssistantError && cause.status === 401) {
        handleAuthExpired();
        return;
      } else {
        const msgText = errorMessage(cause, '请求失败，请稍后重试');
        const code = cause instanceof AssistantError ? cause.code : 'REQUEST_FAILED';
        sendError = msgText;
        sendErrorCode = code;
        if (code === 'NETWORK_ERROR' || code === 'STREAM_INTERRUPTED') {
          pendingRetry = { conversationId: convId, content: text, key: requestKey };
        } else if (code === 'AI_PROVIDER_ERROR' || code === 'AI_TIMEOUT' || code === 'AI_OUTPUT_INVALID') {
          lastFailedPrompt = text;
        } else if (
          code === 'AI_IN_PROGRESS' ||
          code === 'AI_RATE_LIMITED' ||
          code === 'AI_QUOTA_EXCEEDED' ||
          code === 'AI_BUDGET_EXHAUSTED'
        ) {
          // Preserve unsent draft when rejected before running.
          if (!replay && !messages.some((m) => m.id === assistantMsgId && m.content)) {
            draft = text;
            messages = messages.filter((m) => m.id !== userMsgId && m.id !== assistantMsgId);
          }
        }
        updateAssistant((m) => (m.status === 'streaming' ? { ...m, status: 'failed', error_code: code } : m));
      }
    } finally {
      if (!disposed) {
        streaming = false;
        streamAbort = null;
        stopRequested = false;
        activeStreamConvId = null;
        activeStreamMsgId = null;
        streamStatus = '';
        liveTools = [];
        void loadContext(true);
      }
    }
  }

  async function stopStreaming() {
    if (!streaming) return;
    stopRequested = true;
    const convId = activeStreamConvId;
    const msgId = activeStreamMsgId;
    streamStatus = '正在停止生成…';
    if (convId && msgId) {
      // Tell backend explicitly before aborting so upstream stream terminates immediately.
      void cancelAssistantMessage(convId, msgId, fetcher).catch(() => {
        /* Abort below still cancels the stream and backend disconnect handler persists cancelled. */
      });
    }
    streamAbort?.abort();
  }

  function handleQuickPrompt(prompt: string) {
    if (streaming || !canSend) return;
    void sendMessage(prompt);
  }

  function handleComposerKeydown(event: KeyboardEvent) {
    if (imeGuard.shouldSubmitOnKeydown(event)) {
      event.preventDefault();
      if (canSend && draft.trim()) void sendMessage();
    }
  }

  function toolLedger(entry: Record<string, unknown>): { label: string; value: string; failed: boolean } {
    const name = typeof entry.tool === 'string' ? entry.tool : '';
    const base = TOOL_LABELS[name] ?? '查询运动数据';
    const suffix = entry.degraded === true ? '（降级）' : entry.truncated === true ? '（已截断）' : '';
    // Stored summaries mark a failed call with error_code; a just-finished stream carries the live ok flag.
    const failed = entry.ok === false || (typeof entry.error_code === 'string' && entry.error_code !== '');
    const value = failed ? '失败' : typeof entry.duration_ms === 'number' ? `${entry.duration_ms} ms` : '完成';
    return { label: `${base}${suffix}`, value, failed };
  }

  function liveToolValue(step: LiveToolStep): string {
    if (!step.done) return '查询中…';
    if (step.ok === false) return '失败';
    return step.durationMs !== undefined ? `${step.durationMs} ms` : '完成';
  }

  onMount(() => {
    void Promise.allSettled([loadContext(false), loadConversations(0)]);
    return () => {
      disposed = true;
      contextToken++;
      listToken++;
      detailToken++;
      stopRequested = true;
      streamAbort?.abort();
      streamAbort = null;
      imeGuard.reset();
      context = null;
      conversations = null;
      messages = [];
      activeConversation = null;
    };
  });
</script>

{#snippet historyPanelContent(scope: 'sidebar' | 'dialog')}
  <div class="history-top">
    <button type="button" class="button-primary new-chat-btn" disabled={streaming} onclick={startNewConversation}>
      + 新建会话
    </button>
  </div>
  {#if convError}
    <FeedbackState kind="error" title={convError} />
  {/if}
  {#if convNotice}
    <p role="status" class="sidebar-notice">{convNotice}</p>
  {/if}
  {#if listLoading && !conversations}
    <FeedbackState kind="loading" title="正在读取会话…" />
  {:else if listError}
    <FeedbackState kind="error" title={listError}>
      <button type="button" class="button-secondary button-compact" onclick={() => void loadConversations(0)}
        >重试</button
      >
    </FeedbackState>
  {:else if conversations && conversations.items.length === 0}
    <p class="sidebar-empty">暂无历史会话，点击快捷提问或下方输入框即可开始。</p>
  {:else if conversations}
    <ul class="conv-list" aria-label="会话列表">
      {#each conversations.items as conv (conv.id)}
        <li class="conv-item" class:active={conv.id === activeId} data-conv-id={conv.id}>
          {#if renamingId === conv.id}
            <form
              class="rename-form"
              onsubmit={(event) => {
                event.preventDefault();
                void submitRename(conv.id);
              }}
            >
              <label class="sr-only" for={`rename-${scope}-${conv.id}`}>新会话标题</label>
              <input
                id={`rename-${scope}-${conv.id}`}
                class="text-field rename-input"
                bind:value={renameDraft}
                maxlength="120"
                disabled={convBusy}
                required
                onkeydown={(event) => {
                  if (event.key === 'Escape') {
                    event.preventDefault();
                    event.stopPropagation();
                    cancelRename(conv.id);
                  }
                }}
              />
              <div class="rename-actions">
                <button type="submit" class="button-secondary button-compact" disabled={convBusy}>保存</button>
                <button
                  type="button"
                  class="button-secondary button-compact"
                  disabled={convBusy}
                  onclick={() => cancelRename(conv.id)}>取消</button
                >
              </div>
            </form>
          {:else}
            <button
              type="button"
              class="conv-open"
              aria-current={conv.id === activeId ? 'true' : undefined}
              disabled={streaming}
              onclick={() => void openConversation(conv.id)}
            >
              <span class="conv-title">{conv.title || '未命名会话'}</span>
              <span class="conv-time">{formatTime(conv.last_message_at)}</span>
            </button>
            <ConversationActionMenu
              title={conv.title || '未命名会话'}
              disabled={streaming || convBusy}
              onrename={() => beginRename(conv)}
              ondelete={() => void removeConversation(conv)}
            />
          {/if}
        </li>
      {/each}
    </ul>
    {#if conversations.items.length < conversations.total}
      <button
        type="button"
        class="button-secondary button-compact load-more"
        disabled={listLoading}
        onclick={() => void loadConversations(conversations!.items.length, true)}
      >
        {listLoading ? '加载中…' : `加载更多（共 ${conversations.total} 个）`}
      </button>
    {/if}
  {/if}
{/snippet}

{#if contextLoading}
  <div class="workbench-state"><PageSkeleton title="正在加载 AI 助手…" /></div>
{:else if contextError && !context}
  <div class="workbench-state">
    <FeedbackState kind="error" title={contextError}>
      <button type="button" class="button-secondary" onclick={() => void loadContext(false)}>重试读取</button>
    </FeedbackState>
  </div>
{:else if context}
  <div class="assistant-layout" class:sidebar-collapsed={sidebarCollapsed} data-testid="ai-assistant-workbench">
    <aside bind:this={sidebarEl} class="history-sidebar" aria-label="历史会话">
      <div class="sidebar-header">
        <div class="heading-stack">
          <h2>历史会话</h2>
        </div>
        <button
          type="button"
          class="button-secondary button-compact"
          aria-expanded={!sidebarCollapsed}
          onclick={() => {
            sidebarCollapsed = true;
          }}
        >
          收起
        </button>
      </div>
      {@render historyPanelContent('sidebar')}
    </aside>

    <section class="chat-shell" aria-label="AI 跑步助手对话">
      <div class="chat-toolbar">
        <div class="heading-stack chat-heading">
          <h2 class="chat-title">{activeConversation?.title || '新会话'}</h2>
          <p class="quota-line" data-testid="ai-quota-pill">
            今日剩余 {context.quota.remaining_messages_today}/{context.quota.daily_message_limit} 次 · 额度 {formatTokens(
              context.quota.remaining_tokens_today,
            )}
          </p>
        </div>
        <div class="toolbar-actions">
          <button
            type="button"
            class="button-secondary button-compact mobile-history-btn"
            onclick={() => {
              historyDialogOpen = true;
              historyDialog?.showModal();
            }}
          >
            会话列表{#if conversations && conversations.total > 0}（{conversations.total}）{/if}
          </button>
          {#if sidebarCollapsed}
            <button
              type="button"
              class="button-secondary button-compact desktop-expand-btn"
              onclick={() => {
                sidebarCollapsed = false;
              }}
            >
              展开历史
            </button>
          {/if}
          <button
            type="button"
            class="button-secondary button-compact mobile-new-btn"
            disabled={streaming}
            onclick={startNewConversation}
          >
            新建会话
          </button>
          <a class="button-secondary button-compact wide-action" href={view.href('/ai/memory')} data-testid="ai-memory-link">记忆</a
          >
          <button
            type="button"
            class="button-secondary button-compact consent-btn wide-action"
            onclick={openConsent}
          >
            隐私与同意
          </button>
          <MoreMenu bind:this={moreMenu} class="phone-more">
            <a class="rn-menu-option" href={view.href('/ai/memory')}>记忆</a>
            <button
              type="button"
              class="rn-menu-option"
              onclick={() => {
                moreMenu?.close();
                openConsent();
              }}>隐私与同意</button
            >
          </MoreMenu>
        </div>
      </div>

      {#if consentNotice}
        <FeedbackState kind="success" title={consentNotice} />
      {/if}

      {#if unavailableReason}
        <div
          class="status-strip unavailable-banner"
          data-tone="warning"
          role="note"
          data-testid="ai-unavailable-banner"
        >
          <p>{unavailableReason}</p>
          <div class="unavailable-links">
            <a class="button-secondary button-compact" href={view.href('/dashboard')}>数据汇总</a>
            <a class="button-secondary button-compact" href={view.href('/records')}>个人记录</a>
          </div>
        </div>
      {/if}

      {#if detailLoading}
        <FeedbackState kind="loading" title="正在读取会话消息…" />
      {:else if detailError}
        <FeedbackState kind="error" title={detailError}>
          <button
            type="button"
            class="button-secondary"
            onclick={() => {
              if (activeId) void openConversation(activeId);
            }}
          >
            重试读取会话
          </button>
        </FeedbackState>
      {:else}
        <div class="thread" role="log" aria-live="polite" aria-relevant="additions" aria-label="对话消息记录">
          {#if messages.length === 0 && !context.consent.consented}
            <!-- Nothing to ask before consent: the notice below comes first, the prompts appear once it is accepted. -->
          {:else if messages.length === 0}
            <div class="empty-stage" data-testid="ai-empty-stage">
              <h2>问问你的训练</h2>
              <div class="prompt-grid" role="group" aria-label="快捷提问">
                {#each QUICK_PROMPTS as item (item.id)}
                  <button
                    type="button"
                    class="prompt-pill"
                    disabled={streaming ||
                      !context.configured ||
                      !context.enabled ||
                      context.quota.site_budget_exhausted}
                    onclick={() => handleQuickPrompt(item.prompt)}
                  >
                    <span class="prompt-label">{item.label}</span>
                    <span class="prompt-text">{item.prompt}</span>
                  </button>
                {/each}
              </div>
            </div>
          {:else}
            {#if messagesOffset > 0}
              <div class="earlier-bar">
                <button
                  type="button"
                  class="button-secondary button-compact"
                  disabled={earlierLoading || streaming}
                  onclick={() => void loadEarlierMessages()}
                >
                  {earlierLoading ? '正在加载更早消息…' : `加载更早消息（还有 ${messagesOffset} 条）`}
                </button>
              </div>
            {/if}
            {#each messages as msg (msg.id)}
              <article
                class="msg"
                class:msg-user={msg.role === 'user'}
                class:msg-assistant={msg.role === 'assistant'}
                data-role={msg.role}
                data-status={msg.status}
              >
                <p class="msg-meta">
                  <span class="msg-role">{msg.role === 'user' ? '你' : 'AI 助手'}</span>
                  {#if msg.role === 'assistant' && msg.status === 'streaming'}
                    <span class="msg-time">生成中</span>
                  {:else}
                    <time class="msg-time" datetime={msg.finished_at ?? msg.created_at}
                      >{formatTime(msg.finished_at ?? msg.created_at)}</time
                    >
                  {/if}
                </p>
                {#if msg.role === 'user'}
                  <div class="user-bubble">
                    <p>{msg.content ?? ''}</p>
                  </div>
                {:else}
                  <div class="assistant-body">
                    {#if msg.status === 'streaming' && (streamStatus || liveTools.length > 0)}
                      <div class="progress-strip" role="status" data-testid="ai-tool-progress">
                        {#if streamStatus}
                          <span class="progress-stage">{streamStatus}</span>
                        {/if}
                        {#if liveTools.length > 0}
                          <ul class="tool-ledger" aria-label="数据查询进度">
                            {#each liveTools as step, sIdx (`${step.tool}-${sIdx}`)}
                              <LedgerRow
                                as="li"
                                label={`${step.label}${step.degraded ? '（降级）' : ''}`}
                                value={liveToolValue(step)}
                                rowTestId={step.done
                                  ? step.ok === false
                                    ? 'ai-tool-failed'
                                    : 'ai-tool-done'
                                  : 'ai-tool-running'}
                              />
                            {/each}
                          </ul>
                        {/if}
                      </div>
                    {:else if msg.tool_calls_summary.length > 0}
                      {@const rows = msg.tool_calls_summary.map(toolLedger)}
                      {@const failedCount = rows.filter((row) => row.failed).length}
                      <details class="tool-summary">
                        <summary
                          >已查询 {rows.length} 项权威数据{#if failedCount}<span class="tool-failed-count"
                              >（{failedCount} 项失败）</span
                            >{/if}</summary
                        >
                        <ul class="tool-ledger">
                          {#each rows as row, eIdx (eIdx)}
                            <LedgerRow
                              as="li"
                              label={row.label}
                              value={row.value}
                              rowTestId={row.failed ? 'ai-tool-summary-failed' : undefined}
                            />
                          {/each}
                        </ul>
                      </details>
                    {/if}

                    {#if msg.ui_blocks.length > 0}
                      <AssistantBlocks blocks={msg.ui_blocks} onauthrequired={handleAuthExpired} />
                    {/if}

                    {#if msg.content}
                      <AssistantMarkdown content={msg.content} />
                    {:else if msg.status === 'streaming'}
                      <p class="streaming-placeholder" role="status">正在生成回答…</p>
                    {:else if msg.status === 'cancelled'}
                      <p class="msg-meta-note">已停止生成，本次未产生文本内容。</p>
                    {/if}

                    {#if memoryEdits[msg.id]}
                      {@const edit = memoryEdits[msg.id]}
                      <p class="memory-note" data-testid="ai-memory-updated">
                        {edit.state === 'undone'
                          ? '已撤销这次记忆更新'
                          : edit.state === 'conflict'
                            ? '记忆已在别处修改，未能撤销'
                            : edit.state === 'error'
                              ? '撤销失败，请稍后重试'
                              : '已更新记忆'}
                        · <a href={view.href('/ai/memory')}>查看</a>
                        {#if edit.first > 1 && !edit.interleaved && (edit.state === 'saved' || edit.state === 'undoing' || edit.state === 'error')}
                          · <button
                            type="button"
                            class="memory-undo"
                            disabled={edit.state === 'undoing'}
                            onclick={() => undoMemoryEdit(msg.id)}>{edit.state === 'error' ? '重试撤销' : '撤销'}</button
                          >
                        {/if}
                      </p>
                    {/if}

                    {#if msg.status === 'cancelled' || msg.status === 'failed' || truncatedMsgIds[msg.id] || msg.is_stale}
                      <div class="msg-badges">
                        {#if msg.status === 'cancelled'}
                          <Stamp variant="badge" tone="warning" value="已停止生成" />
                        {/if}
                        {#if msg.status === 'failed'}
                          <Stamp variant="badge" tone="error" value="生成未完成" />
                          {#if msg.error_code}<span class="msg-code">{msg.error_code}</span>{/if}
                        {/if}
                        {#if truncatedMsgIds[msg.id]}
                          <Stamp variant="badge" tone="warning" value="内容较长，已按上限截断" />
                        {/if}
                        {#if msg.is_stale}
                          <Stamp variant="badge" tone="muted" value="此后运动数据有更新" />
                        {/if}
                      </div>
                    {/if}
                  </div>
                {/if}
              </article>
            {/each}
          {/if}
          <div bind:this={threadBottom}></div>
        </div>
      {/if}

      {#if !context.consent.consented}
        <AssistantConsentCard
          consent={context.consent}
          model={context.model}
          busy={consentBusy}
          error={consentError}
          compact
          ongrant={() => void handleConsentChange(true)}
          onrevoke={() => void handleConsentChange(false)}
        />
      {/if}

      <form
        class="composer"
        class:docked={context.consent.consented}
        data-testid="ai-composer"
        bind:offsetHeight={composerHeight}
        onsubmit={(event) => {
          event.preventDefault();
          void sendMessage();
        }}
      >
        {#if sendError}
          <div class="error-strip" data-testid="ai-send-error">
            <FeedbackState kind="error" title={sendError}>
              <div class="error-actions">
                {#if pendingRetry}
                  <button
                    type="button"
                    class="button-secondary button-compact"
                    disabled={streaming}
                    onclick={() => void openConversation(pendingRetry!.conversationId)}
                  >
                    同步最新记录
                  </button>
                  <button
                    type="button"
                    class="button-secondary button-compact"
                    disabled={!canSend}
                    onclick={() => void sendMessage(undefined, pendingRetry!)}
                  >
                    按原请求重试（防重复）
                  </button>
                {:else if lastFailedPrompt && canSend}
                  <button
                    type="button"
                    class="button-secondary button-compact"
                    onclick={() => {
                      const retryText = lastFailedPrompt;
                      if (retryText) void sendMessage(retryText);
                    }}
                  >
                    重新提问
                  </button>
                {/if}
              </div>
            </FeedbackState>
          </div>
        {/if}
        <label class="sr-only" for="ai-composer-input">向 AI 助手提问</label>
        <textarea
          bind:this={composerInput}
          id="ai-composer-input"
          class="text-field composer-input"
          rows="2"
          maxlength="4000"
          placeholder={context.consent.consented
            ? '输入关于训练、恢复或计划的问题，Enter 发送，Shift+Enter 换行…'
            : '请先同意上方数据使用说明后即可提问…'}
          bind:value={draft}
          disabled={!canSend && !streaming}
          oncompositionstart={() => imeGuard.onCompositionStart()}
          oncompositionend={() => imeGuard.onCompositionEnd()}
          onkeydown={handleComposerKeydown}></textarea>
        <div class="composer-bar">
          <span class="composer-hint">
            {#if draft.length > 3200}
              {draft.length} / 4000 字
            {:else if context.model}
              <span class="hint-model">模型：{context.model} · </span>不发送标题、备注与轨迹
            {:else}
              不发送标题、备注与轨迹
            {/if}
          </span>
          <div class="composer-actions">
            {#if streaming}
              <button type="button" class="button-secondary stop-btn" onclick={() => void stopStreaming()}>
                停止生成
              </button>
            {:else}
              <button
                type="submit"
                class="button-primary bg-primary text-primary-foreground"
                disabled={!canSend || !draft.trim()}
              >
                发送
              </button>
            {/if}
          </div>
        </div>
      </form>
    </section>
  </div>

  <dialog
    bind:this={historyDialog}
    class="sheet-dialog"
    data-glass-overlay
    aria-labelledby="mobile-history-title"
    onclose={() => {
      historyDialogOpen = false;
    }}
  >
    <div class="dialog-head">
      <h2 id="mobile-history-title">历史会话</h2>
      <button type="button" class="button-secondary button-compact" onclick={() => historyDialog?.close()}>关闭</button>
    </div>
    <div class="dialog-body">
      {#if historyDialogOpen}
        {@render historyPanelContent('dialog')}
      {/if}
    </div>
  </dialog>

  <dialog
    bind:this={consentDialog}
    class="sheet-dialog consent-dialog"
    data-glass-overlay
    aria-labelledby="consent-dialog-title"
    onclose={() => {
      consentDialogOpen = false;
    }}
  >
    <div class="dialog-head">
      <h2 id="consent-dialog-title">隐私与数据使用同意</h2>
      <button
        type="button"
        class="button-secondary button-compact"
        onclick={() => {
          consentDialogOpen = false;
          consentDialog?.close();
        }}>关闭</button
      >
    </div>
    <div class="dialog-body">
      {#if consentDialogOpen}
        <AssistantConsentCard
          consent={context.consent}
          model={context.model}
          busy={consentBusy}
          error={consentError}
          compact
          ongrant={() => void handleConsentChange(true)}
          onrevoke={() => void handleConsentChange(false)}
        />
      {/if}
      {#if page.data.user}
        <p class="dialog-foot-note">当前对话与会话历史仅归属当前登录账号，不会对外展示。</p>
      {/if}
    </div>
  </dialog>
{/if}

<style>
  /* Receipt-first assistant (brand.md §4, §8.1): the workbench sits on the page's receipt sheet, so it draws
     no outer card; history is a ledger column, turns are printed lines, and only dialogs/menus keep glass. */
  .workbench-state {
    min-width: 0;
  }
  .assistant-layout {
    display: grid;
    grid-template-columns: 17.5rem minmax(0, 1fr);
    gap: var(--space-6);
    align-items: start;
    min-width: 0;
  }
  .assistant-layout.sidebar-collapsed {
    grid-template-columns: minmax(0, 1fr);
  }
  .assistant-layout.sidebar-collapsed .history-sidebar {
    display: none;
  }
  .heading-stack {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
  }
  .history-sidebar {
    display: grid;
    gap: var(--space-3);
    min-width: 0;
    padding-right: var(--space-6);
    border-right: 1px solid var(--border);
    max-height: calc(100dvh - 8rem);
    overflow-y: auto;
    position: sticky;
    top: calc(var(--top-navigation-height) + var(--top-navigation-offset) + var(--space-3));
  }
  .sidebar-header {
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-2);
    padding-bottom: var(--space-3);
    border-bottom: 1px solid var(--border);
  }
  .sidebar-header h2,
  .chat-title {
    margin: 0;
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  .history-top {
    display: grid;
  }
  .new-chat-btn {
    width: 100%;
    justify-content: center;
  }
  .sidebar-empty,
  .sidebar-notice {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .sidebar-notice {
    color: var(--success);
  }
  .conv-list {
    margin: 0;
    padding: 0;
    list-style: none;
    display: grid;
    gap: 0;
  }
  .conv-item {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-1);
    padding: var(--space-1) 0 var(--space-1) var(--space-2);
    border: 0;
    border-bottom: 1px solid var(--border);
    border-left: 3px solid transparent;
    border-radius: 0;
    background: transparent;
    min-width: 0;
    transition:
      border-color var(--transition-control),
      background-color var(--transition-control);
  }
  .conv-item:has(.rename-form) {
    grid-template-columns: minmax(0, 1fr);
    padding: var(--space-2);
  }
  @media (hover: hover) {
    .conv-item:not(.active):not(:has(.rename-form)):hover {
      background: var(--receipt-well);
    }
  }
  .conv-item.active {
    border-left-color: var(--primary);
    background: var(--receipt-well);
  }
  .conv-open {
    display: grid;
    gap: 0.125rem;
    align-content: center;
    min-height: 2.75rem;
    text-align: left;
    background: transparent;
    border: 0;
    border-radius: 0;
    padding: var(--space-1);
    color: var(--foreground);
    cursor: pointer;
    min-width: 0;
  }
  :global(.sport-theme) .conv-open.conv-open.conv-open.conv-open {
    background-color: transparent !important;
    background-image: none !important;
    box-shadow: none !important;
    border-color: transparent !important;
    -webkit-backdrop-filter: none !important;
    backdrop-filter: none !important;
  }
  .conv-open > :global(.rn-glass-surface) {
    display: none !important;
  }
  .conv-open:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }
  .conv-title {
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .conv-item.active .conv-title {
    font-weight: var(--weight-semibold);
  }
  .conv-time {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
  }
  .rename-form {
    display: grid;
    gap: var(--space-2);
  }
  .rename-actions {
    display: flex;
    gap: var(--space-2);
  }
  .load-more {
    justify-self: stretch;
  }
  .earlier-bar {
    display: flex;
    justify-content: center;
    padding-bottom: var(--space-3);
    border-bottom: 1px solid var(--border);
  }

  .chat-shell {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .chat-toolbar {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-3);
    padding-bottom: var(--space-3);
    border-bottom: 1px solid var(--border);
  }
  .chat-heading {
    flex: 1 1 14rem;
  }
  .chat-title {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .quota-line {
    margin: 0;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  .toolbar-actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
    min-width: 0;
    max-width: 100%;
  }
  .mobile-history-btn,
  .mobile-new-btn,
  .toolbar-actions :global(.phone-more) {
    display: none;
  }
  .unavailable-banner {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
  }
  .unavailable-banner p {
    margin: 0;
  }
  .unavailable-links {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }

  .thread {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-6);
    min-width: 0;
    align-content: start;
  }
  /* Room for the first answer; before consent there is no conversation to hold room for. */
  .thread:has(.empty-stage, .msg) {
    min-height: 16rem;
  }
  /* Before consent the empty log takes no room, and the notice follows the head's own rule instead of drawing a second one. */
  .thread:not(:has(.empty-stage, .msg)) {
    display: none;
  }
  .thread:not(:has(.empty-stage, .msg)) + :global(.consent-card) {
    padding-top: 0;
    border-top: 0;
  }
  .empty-stage {
    display: grid;
    gap: var(--space-4);
    padding: var(--space-2) 0;
  }
  .empty-stage h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  /* Quick prompts read as a printed menu: hairline rows, no boxed tiles. */
  .prompt-grid {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    column-gap: var(--space-6);
    border-top: 1px solid var(--border);
  }
  .prompt-pill {
    display: grid;
    gap: var(--space-1);
    min-height: 3.5rem;
    align-content: center;
    text-align: left;
    padding: var(--space-3) var(--space-2);
    border: 0;
    border-bottom: 1px solid var(--border);
    border-radius: 0;
    background: transparent;
    color: var(--foreground);
    cursor: pointer;
    transition: background-color var(--transition-control);
  }
  @media (hover: hover) {
    .prompt-pill:hover:enabled {
      background: var(--receipt-well);
    }
  }
  .prompt-pill:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: -2px;
  }
  .prompt-pill:disabled {
    opacity: 0.5;
    cursor: not-allowed;
  }
  .prompt-label {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    color: var(--primary);
  }
  .prompt-text {
    font-size: var(--text-small);
    color: var(--muted-foreground);
    line-height: var(--line-height-body);
  }

  /* Turns: a mono role/time line, then the user's slip (right, well tint) or the assistant's printout (flush left). */
  .msg {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-2);
    min-width: 0;
  }
  .msg-user {
    justify-items: end;
  }
  .msg-meta {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: var(--space-2);
    margin: 0;
    font-size: var(--text-caption);
  }
  .msg-role {
    color: var(--foreground);
    font-weight: var(--weight-bold);
  }
  .msg-assistant .msg-role {
    color: var(--primary);
  }
  .msg-time {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
  }
  .user-bubble {
    max-width: min(44rem, 100%);
    padding: var(--space-3) var(--space-4);
    border-right: 3px solid var(--primary);
    border-radius: var(--radius-sheet);
    background: var(--receipt-well);
    color: var(--foreground);
    font-size: var(--text-body);
    line-height: var(--line-height-body);
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
  .user-bubble p {
    margin: 0;
  }
  .assistant-body {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
    min-width: 0;
    padding-left: var(--space-4);
    border-left: 1px solid var(--border);
  }
  .progress-strip {
    display: grid;
    gap: var(--space-1);
    padding: var(--space-2) var(--space-3);
    border-left: 3px solid var(--primary);
    border-radius: 0;
    background: var(--receipt-well);
    font-size: var(--text-small);
    color: var(--muted-foreground);
  }
  .progress-stage {
    font-weight: var(--weight-medium);
    color: var(--foreground);
  }
  .tool-ledger {
    margin: 0;
    padding: 0;
    list-style: none;
    display: grid;
    min-width: 0;
  }
  .tool-ledger :global(.ledger-value) {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
  }
  .tool-summary {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .tool-summary summary {
    display: inline-flex;
    align-items: center;
    gap: var(--space-1);
    min-height: 2.75rem;
    cursor: pointer;
    font-weight: var(--weight-semibold);
  }
  /* inline-flex drops the native disclosure marker; print a closed/open caret instead (hidden from readers,
     which already announce the details expanded state). */
  .tool-summary summary::before {
    content: '▸' / '';
    font-family: var(--font-mono);
  }
  .tool-summary[open] summary::before {
    content: '▾' / '';
  }
  .tool-failed-count,
  .tool-ledger :global([data-testid$='-failed'] .ledger-value) {
    color: var(--error);
  }
  .tool-summary summary:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .tool-summary .tool-ledger {
    padding: 0 0 var(--space-2) var(--space-3);
    border-left: 3px solid var(--border);
  }
  .streaming-placeholder,
  .msg-meta-note {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .msg-badges {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
    min-width: 0;
  }
  .msg-badges :global(.receipt-stamp.badge) {
    max-width: 100%;
    white-space: normal;
  }
  .msg-code {
    color: var(--error);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    overflow-wrap: anywhere;
  }

  .error-strip {
    min-width: 0;
  }
  .error-actions {
    margin-top: var(--space-2);
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }

  /* The composer stays reachable while long histories scroll: it docks to the viewport bottom
     (above the gesture bar via --bottom-chrome) on the paper colour, never on glass. */
  .composer {
    display: grid;
    gap: var(--space-2);
    padding-top: var(--space-3);
    padding-bottom: var(--space-2);
    border-top: 1px solid var(--border);
    background: var(--paper);
  }
  .composer.docked {
    position: sticky;
    bottom: var(--bottom-chrome, 0px);
    z-index: 2;
    padding-bottom: var(--space-3);
  }
  /* Tab focus, auto-scroll and scrollIntoView stop above the docked composer , never under it.
     This extends the shell's own root scroll-padding-bottom rule in app.css by the measured composer height. */
  :global(html:has(.receipt-ai .composer.docked)) {
    scroll-padding-bottom: calc(var(--ai-composer-dock, 0px) + var(--space-4) + var(--safe-bottom));
  }
  .composer-input {
    width: 100%;
    min-height: 4.5rem;
    max-height: 14rem;
    resize: vertical;
    padding: var(--space-3);
    font-size: var(--text-body);
    line-height: var(--line-height-body);
  }
  .composer-bar {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
  }
  .composer-hint {
    flex: 1 1 12rem;
    min-width: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    line-height: var(--line-height-body);
  }
  .composer-actions {
    display: flex;
    gap: var(--space-2);
    margin-left: auto;
  }
  .stop-btn {
    border-color: var(--error-border);
    color: var(--error);
  }

  .sheet-dialog {
    width: min(32rem, calc(100vw - 2rem));
    max-height: calc(100dvh - 3rem);
    margin: auto;
    padding: var(--space-4);
    border: 1px solid var(--border);
    border-radius: var(--radius-control);
    background: var(--surface);
    color: var(--foreground);
  }
  .sheet-dialog::backdrop {
    background: var(--surface-backdrop);
  }
  .consent-dialog {
    width: min(46rem, calc(100vw - 2rem));
  }
  .dialog-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
    padding-bottom: var(--space-3);
    margin-bottom: var(--space-3);
    border-bottom: 1px solid var(--border);
  }
  .dialog-head h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  .dialog-body {
    display: grid;
    gap: var(--space-3);
  }
  .dialog-foot-note {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
  }

  @media (max-width: 1023px) {
    .assistant-layout {
      grid-template-columns: minmax(0, 1fr);
    }
    .history-sidebar {
      display: none;
    }
    .mobile-history-btn,
    .mobile-new-btn {
      display: inline-flex;
    }
    .desktop-expand-btn {
      display: none;
    }
  }
  @media (max-width: 639px) {
    .wide-action {
      display: none;
    }
    .toolbar-actions :global(.phone-more) {
      display: inline-flex;
    }
    .prompt-grid {
      grid-template-columns: minmax(0, 1fr);
    }
    .assistant-body {
      padding-left: var(--space-3);
    }
    .user-bubble {
      max-width: calc(100% - var(--space-6));
    }
    /* Phones dock a compact composer: input and send share a row, the privacy line sits underneath. */
    .composer {
      grid-template-columns: minmax(0, 1fr) auto;
      grid-template-areas:
        'error error'
        'input actions'
        'hint hint';
      align-items: end;
      column-gap: var(--space-2);
      row-gap: var(--space-1);
      padding-top: var(--space-2);
    }
    .composer-bar {
      display: contents;
    }
    .composer-input {
      grid-area: input;
      height: 2.75rem;
      min-height: 2.75rem;
      padding: var(--space-2) var(--space-3);
      resize: none;
    }
    .composer-input:focus,
    .composer-input:not(:placeholder-shown) {
      height: 6rem;
    }
    .composer-actions {
      grid-area: actions;
    }
    .composer-hint {
      grid-area: hint;
    }
    .error-strip {
      grid-area: error;
    }
    .hint-model {
      display: none;
    }
  }
  @media (forced-colors: active) {
    .user-bubble,
    .progress-strip {
      border: 1px solid CanvasText;
    }
    .conv-item.active {
      border-left-color: Highlight;
    }
    .composer {
      background: Canvas;
    }
  }
  .memory-note {
    margin: var(--space-2) 0 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .memory-note a,
  .memory-undo {
    color: var(--primary);
    text-decoration: underline;
  }
  .memory-undo {
    padding: 0;
    border: 0;
    background: none;
    font: inherit;
    cursor: pointer;
  }
  .memory-undo:disabled {
    color: var(--muted-foreground);
    cursor: default;
  }
</style>
