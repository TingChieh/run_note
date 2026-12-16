import { randomUUID } from 'node:crypto';

const CONSENT_VERSION = 'ai-assistant-v2';
const MAX_CHARS = { soul: 1000, memory: 3000 };
const DEFAULTS = {
  soul: '# 教练\n\n你是我的私人训练教练，熟悉跑步和力量训练。\n',
  memory: '# 记忆\n\n## 关于我\n\n## 目标\n\n## 身体与伤病\n\n## 作息与偏好\n\n## 训练要点\n\n## 近期观察\n',
};

/**
 * In-memory synthetic AI assistant backend mirroring Phase 2 SSE + CRUD contract.
 * Scoped per user ID so cross-user conversation access always returns 404.
 */
export function createAIAssistant() {
  /** @type {Map<string, any>} */
  const byUser = new Map();

  /** @param {string} userId */
  function stateFor(userId) {
    let state = byUser.get(userId);
    if (!state) {
      state = {
        consented: false,
        consented_at: null,
        revoked_at: null,
        messages_today: 0,
        tokens_today: 0,
        conversations: /** @type {any[]} */ ([]),
        messages: /** @type {Map<string, any[]>} */ (new Map()),
        byRequestKey: /** @type {Map<string, any>} */ (new Map()),
        documents: /** @type {Record<string, any>} */ ({
          soul: { content: DEFAULTS.soul, revision: 0, updated_by: null, updated_at: null, revisions: [] },
          memory: { content: DEFAULTS.memory, revision: 0, updated_by: null, updated_at: null, revisions: [] },
        }),
      };
      byUser.set(userId, state);
    }
    return state;
  }

  /** @param {string} [userId] */
  function reset(userId) {
    if (userId) byUser.delete(userId);
    else byUser.clear();
  }

  /** @param {any} state */
  function consentView(state) {
    return {
      consented: state.consented,
      consent_version: state.consented || state.revoked_at ? CONSENT_VERSION : null,
      required_version: CONSENT_VERSION,
      consented_at: state.consented_at,
      revoked_at: state.revoked_at,
    };
  }

  /** @param {any} state */
  function quotaView(state) {
    const daily_message_limit = 30;
    const daily_token_budget = 150000;
    const site_daily_token_budget = 1000000;
    return {
      daily_message_limit,
      messages_today: state.messages_today,
      remaining_messages_today: Math.max(0, daily_message_limit - state.messages_today),
      daily_token_budget,
      tokens_today: state.tokens_today,
      remaining_tokens_today: Math.max(0, daily_token_budget - state.tokens_today),
      site_daily_token_budget,
      site_tokens_today: state.tokens_today,
      site_budget_exhausted: false,
    };
  }

  /**
   * @param {string} event
   * @param {unknown} data
   */
  function sse(event, data) {
    return `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
  }

  /** @param {string} prompt */
  function sampleBlocks(prompt) {
    if (/足迹|省|城市/.test(prompt)) {
      return [
        {
          type: 'footprint_summary_card',
          data: {
            scope: 'china',
            year: null,
            total_provinces: 34,
            visited_province_count: 2,
            activity_count: 8,
            located_activity_count: 7,
            cached_only: false,
            provinces: [
              { code: 330000, name: '浙江省', activity_count: 5 },
              { code: 110000, name: '北京市', activity_count: 2 },
            ],
          },
        },
      ];
    }
    if (/最佳|PB|5K|10K/i.test(prompt)) {
      return [
        {
          type: 'records_summary',
          data: {
            personal_bests: [
              {
                category: '5km',
                best: {
                  activity_id: '11111111-1111-4111-8111-111111111111',
                  activity_date: '2026-03-05',
                  distance_m: '5000.000',
                  duration_seconds: '1650.000',
                  avg_pace_seconds_per_km: '330.000',
                  qualifying_count: 4,
                },
                first: {
                  activity_id: '22222222-2222-4222-8222-222222222222',
                  activity_date: '2025-01-12',
                  distance_m: '5000.000',
                  duration_seconds: '1860.000',
                  avg_pace_seconds_per_km: '372.000',
                },
                pace_gain_seconds_per_km: '42.000',
              },
              { category: '10km', best: null, first: null, pace_gain_seconds_per_km: null },
            ],
            totals: {
              activity_count: 44,
              distance_m: '245000.000',
              activity_days: 42,
              avg_pace_seconds_per_km: '347.000',
              first_activity_date: '2025-01-12',
            },
          },
        },
      ];
    }
    return [
      {
        type: 'metrics_card',
        data: {
          scope: 'range',
          date_from: '2026-09-14',
          date_to: '2026-10-12',
          summary: {
            activity_count: 8,
            distance_m: '42123.456',
            duration_sum_seconds: '14400',
            known_duration_count: 8,
            missing_duration_count: 0,
            activity_days: 8,
            pace_eligible_count: 8,
            pace_eligible_distance_m: '42123.456',
            avg_pace_seconds_per_km: '341.8',
            quality_warning_count: 0,
            date_assignment: 'activity_local_date',
          },
          device_metrics: {
            heart_rate_record_count: 6,
            heart_rate_weighted_count: 6,
            heart_rate_weighted_duration_seconds: '10800',
            avg_heart_rate_bpm: '146.5',
            calories_record_count: 6,
            calories_kcal: 2450,
            steps_record_count: 6,
            steps: 38200,
          },
        },
      },
      {
        type: 'trend_chart',
        data: {
          period: 'week',
          date_from: '2026-09-14',
          date_to: '2026-10-12',
          date_assignment: 'activity_local_date',
          week_start: 'monday',
          buckets: [
            { bucket_start: '2026-09-14', bucket_end: '2026-09-21', is_partial: false, activity_count: 2, distance_m: '10000', duration_sum_seconds: '3500', known_duration_count: 2, missing_duration_count: 0, activity_days: 2, pace_eligible_count: 2, pace_eligible_distance_m: '10000', avg_pace_seconds_per_km: '350', quality_warning_count: 0, date_assignment: 'activity_local_date' },
            { bucket_start: '2026-09-21', bucket_end: '2026-09-28', is_partial: false, activity_count: 2, distance_m: '11200', duration_sum_seconds: '3820', known_duration_count: 2, missing_duration_count: 0, activity_days: 2, pace_eligible_count: 2, pace_eligible_distance_m: '11200', avg_pace_seconds_per_km: '341', quality_warning_count: 0, date_assignment: 'activity_local_date' },
            { bucket_start: '2026-09-28', bucket_end: '2026-10-05', is_partial: false, activity_count: 2, distance_m: '9800', duration_sum_seconds: '3400', known_duration_count: 2, missing_duration_count: 0, activity_days: 2, pace_eligible_count: 2, pace_eligible_distance_m: '9800', avg_pace_seconds_per_km: '347', quality_warning_count: 0, date_assignment: 'activity_local_date' },
            { bucket_start: '2026-10-05', bucket_end: '2026-10-12', is_partial: false, activity_count: 2, distance_m: '11123.456', duration_sum_seconds: '3680', known_duration_count: 2, missing_duration_count: 0, activity_days: 2, pace_eligible_count: 2, pace_eligible_distance_m: '11123.456', avg_pace_seconds_per_km: '331', quality_warning_count: 0, date_assignment: 'activity_local_date' },
          ],
        },
      },
    ];
  }

  /** @param {string} kind @param {any} doc */
  function documentView(kind, doc) {
    return {
      kind,
      content: doc.content,
      revision: doc.revision,
      max_chars: MAX_CHARS[/** @type {'soul' | 'memory'} */ (kind)],
      is_default: doc.revision === 0,
      updated_by: doc.updated_by,
      updated_at: doc.updated_at,
    };
  }

  /** @param {any} doc @param {string} content @param {'user' | 'assistant'} by */
  function writeDocument(doc, content, by) {
    const now = new Date().toISOString();
    doc.revision += 1;
    doc.content = content;
    doc.updated_by = by;
    doc.updated_at = now;
    doc.revisions.unshift({ revision: doc.revision, content, updated_by: by, created_at: now });
  }

  /** @param {import('node:http').IncomingMessage} req */
  async function readJson(req) {
    let body = '';
    for await (const chunk of req) body += chunk;
    return JSON.parse(body || '{}');
  }

  /**
   * @param {import('node:http').IncomingMessage} req
   * @param {URL} url
   * @param {import('node:http').ServerResponse} res
   * @param {string} userId
   * @param {(data: unknown, status?: number, message?: string, code?: string) => void} send
   */
  async function handle(req, url, res, userId, send) {
    const state = stateFor(userId);
    const sub = url.pathname.slice('/api/v1/ai-assistant'.length);

    if (sub === '/context' && req.method === 'GET') {
      return send({
        configured: true,
        enabled: true,
        model: 'deepseek-chat',
        consent: consentView(state),
        quota: quotaView(state),
      });
    }

    if (sub === '/consent' && req.method === 'PUT') {
      if (req.headers['x-csrf-token'] !== 'ui-csrf') return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      let body = '';
      for await (const chunk of req) body += chunk;
      const payload = JSON.parse(body || '{}');
      const now = new Date().toISOString();
      if (payload.consented === true) {
        state.consented = true;
        state.consented_at = now;
        state.revoked_at = null;
      } else {
        state.consented = false;
        state.revoked_at = now;
      }
      return send(consentView(state));
    }

    const docMatch = /^\/documents\/(soul|memory)(?:\/revisions(?:\/(\d+)(\/restore)?)?)?$/.exec(sub);
    if (docMatch) {
      const [, kind, revisionText, restore] = docMatch;
      const doc = state.documents[kind];
      const listing = sub.endsWith('/revisions');
      if (req.method !== 'GET' && req.headers['x-csrf-token'] !== 'ui-csrf') {
        return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      }
      if (!revisionText && !listing) {
        if (req.method === 'GET') return send(documentView(kind, doc));
        if (req.method !== 'PUT') return send(null, 405, '不支持的请求', 'METHOD_NOT_ALLOWED');
        const payload = await readJson(req);
        if (payload.base_revision !== doc.revision) {
          return send(null, 409, '文档已在别处更新，请刷新后再保存', 'DOCUMENT_CONFLICT');
        }
        const content = String(payload.content ?? '').trim() + '\n';
        if (content.length > MAX_CHARS[/** @type {'soul' | 'memory'} */ (kind)]) {
          return send(null, 422, '内容过长', 'DOCUMENT_TOO_LONG');
        }
        if (content !== doc.content || doc.revision === 0) writeDocument(doc, content, 'user');
        return send(documentView(kind, doc));
      }
      if (listing) {
        const items = doc.revisions.map((/** @type {any} */ r) => ({
          revision: r.revision,
          updated_by: r.updated_by,
          chars: r.content.length,
          created_at: r.created_at,
        }));
        return send({ items, total: items.length, limit: 50, offset: 0 });
      }
      const found = doc.revisions.find((/** @type {any} */ r) => r.revision === Number(revisionText));
      if (!found) return send(null, 404, '该版本不存在或已被清理', 'RESOURCE_NOT_FOUND');
      if (!restore) return send({ kind, ...found });
      const payload = await readJson(req);
      if (payload.base_revision !== doc.revision) {
        return send(null, 409, '文档已在别处更新，请刷新后再保存', 'DOCUMENT_CONFLICT');
      }
      writeDocument(doc, found.content, 'user');
      return send(documentView(kind, doc));
    }

    if (sub === '/conversations' && req.method === 'GET') {
      const limit = Number(url.searchParams.get('limit') ?? 20);
      const offset = Number(url.searchParams.get('offset') ?? 0);
      const sorted = [...state.conversations].sort((a, b) => b.last_message_at.localeCompare(a.last_message_at));
      return send({ items: sorted.slice(offset, offset + limit), total: sorted.length, limit, offset });
    }

    if (sub === '/conversations' && req.method === 'POST') {
      if (req.headers['x-csrf-token'] !== 'ui-csrf') return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      let body = '';
      for await (const chunk of req) body += chunk;
      const payload = JSON.parse(body || '{}');
      const now = new Date().toISOString();
      const conv = {
        id: randomUUID(),
        title: typeof payload.title === 'string' ? payload.title.trim().slice(0, 120) : '',
        created_at: now,
        updated_at: now,
        last_message_at: now,
      };
      state.conversations.unshift(conv);
      state.messages.set(conv.id, []);
      return send(conv, 201);
    }

    const cancelMatch = /^\/conversations\/([^/]+)\/messages\/([^/]+)\/cancel$/.exec(sub);
    if (cancelMatch && req.method === 'POST') {
      if (req.headers['x-csrf-token'] !== 'ui-csrf') return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      const [, convId, msgId] = cancelMatch;
      const list = state.messages.get(convId);
      if (!list) return send(null, 404, '会话不存在', 'RESOURCE_NOT_FOUND');
      const msg = list.find((/** @type {any} */ m) => m.id === msgId && m.role === 'assistant');
      if (!msg) return send(null, 404, '消息不存在', 'RESOURCE_NOT_FOUND');
      if (msg.status === 'pending' || msg.status === 'streaming') {
        msg.status = 'cancelled';
        msg.finished_at = new Date().toISOString();
        return send({ cancelled: true, status: 'cancelled' });
      }
      return send({ cancelled: false, status: msg.status });
    }

    const msgMatch = /^\/conversations\/([^/]+)\/messages$/.exec(sub);
    if (msgMatch && req.method === 'POST') {
      if (req.headers['x-csrf-token'] !== 'ui-csrf') return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      if (!state.consented) return send(null, 403, '请先阅读并同意 AI 助手数据使用说明后再提问', 'AI_CONSENT_REQUIRED');
      const convId = msgMatch[1];
      const conv = state.conversations.find((/** @type {any} */ c) => c.id === convId);
      if (!conv) return send(null, 404, '会话不存在', 'RESOURCE_NOT_FOUND');
      let body = '';
      for await (const chunk of req) body += chunk;
      const payload = JSON.parse(body || '{}');
      const content = typeof payload.content === 'string' ? payload.content.trim() : '';
      if (!content) return send(null, 422, '提问内容不能为空', 'VALIDATION_ERROR');
      const reqKey = String(req.headers['idempotency-key'] ?? randomUUID());
      const now = new Date().toISOString();
      const userMsg = {
        id: randomUUID(),
        conversation_id: convId,
        role: 'user',
        status: 'succeeded',
        content,
        tool_calls_summary: [],
        ui_blocks: [],
        model: null,
        prompt_version: null,
        error_code: null,
        input_tokens: null,
        output_tokens: null,
        cached_input_tokens: null,
        created_at: now,
        finished_at: now,
        is_stale: false,
      };
      const blocks = sampleBlocks(content);
      const replyText = '## 跑步数据分析\n\n基于权威汇总，你在最近四周共完成 **8 次** 跑步，累计 **42.12 km**，加权平均配速 `5:42 /km`。\n\n- 节奏稳定，周跑量保持在 10–11 km\n- 下周建议继续以轻松跑为主，避免突增跑量\n\n> 仅供参考，不构成医疗或专业训练处方。';
      const asstMsg = {
        id: randomUUID(),
        conversation_id: convId,
        role: 'assistant',
        status: 'succeeded',
        content: replyText,
        tool_calls_summary: [{ tool: 'get_running_summary', duration_ms: 18, degraded: false, truncated: false }],
        ui_blocks: blocks,
        model: 'deepseek-chat',
        prompt_version: 'ai-assistant-v1',
        error_code: null,
        input_tokens: 600,
        output_tokens: 180,
        cached_input_tokens: 200,
        created_at: now,
        finished_at: now,
        is_stale: false,
      };
      const list = state.messages.get(convId) ?? [];
      list.push(userMsg, asstMsg);
      state.messages.set(convId, list);
      if (!conv.title) conv.title = content.slice(0, 40);
      conv.last_message_at = now;
      conv.updated_at = now;
      state.messages_today += 1;
      state.tokens_today += 780;
      state.byRequestKey.set(reqKey, { convId, userMsg, asstMsg });

      const quota = quotaView(state);
      res.writeHead(200, {
        'Content-Type': 'text/event-stream; charset=utf-8',
        'Cache-Control': 'no-store, no-transform',
        'X-Accel-Buffering': 'no',
      });
      res.write(
        sse('meta', {
          conversation_id: convId,
          user_message_id: userMsg.id,
          assistant_message_id: asstMsg.id,
          remaining_messages_today: quota.remaining_messages_today,
          remaining_tokens_today: quota.remaining_tokens_today,
          replayed: false,
        }),
      );
      res.write(sse('status', { stage: 'thinking', message: '正在分析问题…' }));
      res.write(sse('tool_start', { tool: 'get_running_summary', label: '查询跑步汇总数据' }));
      res.write(sse('tool_end', { tool: 'get_running_summary', label: '查询跑步汇总数据', duration_ms: 18, degraded: false, truncated: false, ok: true }));
      if (content.includes('记住')) {
        const memory = state.documents.memory;
        const bullet = content.includes('髂胫束')
          ? '- 左膝髂胫束，长距离后注意\n'
          : `- ${content.replace(/^记住[:：]?\s*/, '').slice(0, 40)}\n`;
        writeDocument(memory, memory.content.replace('## 身体与伤病\n', `## 身体与伤病\n${bullet}`), 'assistant');
        res.write(sse('tool_start', { tool: 'update_memory', label: '更新长期记忆' }));
        res.write(sse('tool_end', { tool: 'update_memory', label: '更新长期记忆', duration_ms: 6, degraded: false, truncated: false, ok: true }));
        res.write(sse('memory_updated', { revision: memory.revision }));
      }
      for (const b of blocks) res.write(sse('block', b));
      res.write(sse('delta', { text: replyText.slice(0, 40) }));
      res.write(sse('delta', { text: replyText.slice(40) }));
      res.write(
        sse('done', {
          message_id: asstMsg.id,
          status: 'succeeded',
          finish_reason: 'stop',
          is_truncated: false,
          usage: { input_tokens: 600, output_tokens: 180, cached_input_tokens: 200 },
        }),
      );
      res.end();
      return;
    }

    const convMatch = /^\/conversations\/([^/]+)$/.exec(sub);
    if (convMatch) {
      const convId = convMatch[1];
      const conv = state.conversations.find((/** @type {any} */ c) => c.id === convId);
      if (!conv) return send(null, 404, '会话不存在', 'RESOURCE_NOT_FOUND');
      if (req.method === 'GET') {
        const limit = Number(url.searchParams.get('limit') ?? 50);
        const offset = Number(url.searchParams.get('offset') ?? 0);
        const all = state.messages.get(convId) ?? [];
        return send({
          conversation: conv,
          messages: all.slice(offset, offset + limit),
          total_messages: all.length,
          limit,
          offset,
        });
      }
      if (req.headers['x-csrf-token'] !== 'ui-csrf') return send(null, 403, '请求校验失败', 'CSRF_FAILED');
      if (req.method === 'PATCH') {
        let body = '';
        for await (const chunk of req) body += chunk;
        const payload = JSON.parse(body || '{}');
        const cleaned = typeof payload.title === 'string' ? payload.title.trim().slice(0, 120) : '';
        if (!cleaned) return send(null, 422, '会话标题不能为空', 'VALIDATION_ERROR');
        conv.title = cleaned;
        conv.updated_at = new Date().toISOString();
        return send(conv);
      }
      if (req.method === 'DELETE') {
        state.conversations = state.conversations.filter((/** @type {any} */ c) => c.id !== convId);
        state.messages.delete(convId);
        return send({ deleted: true });
      }
    }

    return send(null, 404, '未找到 AI 助手接口', 'RESOURCE_NOT_FOUND');
  }

  return { handle, reset };
}
