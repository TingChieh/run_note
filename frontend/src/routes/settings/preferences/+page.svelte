<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import { invalidateAll } from '$app/navigation';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import SaveBar from '#lib/components/SaveBar.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import CompanionHealthPanel from '#lib/components/CompanionHealthPanel.svelte';
  import CompanionCachePanel from '#lib/components/CompanionCachePanel.svelte';
  import { ActivityError } from '#lib/api/activities.ts';
  import { parseUser, redirectToLogin } from '#lib/api/auth.ts';
  import { sharingWrite } from '#lib/api/sharing.ts';
  import { readOwnGoals, saveGoal, validGoal, type GoalPeriod, type RunningGoals } from '#lib/api/running-goal.ts';
  import {
    clearSessionDraft,
    readSessionDraft,
    registerSessionDraftKeeper,
    saveSessionDraft,
  } from '#lib/session-draft.ts';

  const view = useViewContext();
  const fetch = view.fetch;

  const GOAL_PERIODS: { key: GoalPeriod; label: string }[] = [
    { key: 'week', label: '每周目标' },
    { key: 'month', label: '每月目标' },
    { key: 'year', label: '年度目标' },
  ];

  // Running goals state (independent from privacy switches so one failure never blocks the other).
  let goalsLoading = $state(true);
  let goalsLoadError = $state('');
  let goalsSaving = $state(false);
  let goalsMessage = $state('');
  let goalsError = $state('');
  let goalsDraftRestored = $state(false);
  let goalsInvalidField = $state<GoalPeriod | null>(null);
  let savedGoals = $state<RunningGoals>({ week: null, month: null, year: null });
  let goalInputs = $state<Record<GoalPeriod, string>>({ week: '', month: '', year: '' });

  // Privacy & personal module switches state.
  let enabled = $state(page.data.user?.profile_is_public ?? false);
  let together = $state(page.data.user?.together_enabled ?? false);
  let wellbeing = $state(page.data.user?.wellbeing_enabled ?? false);
  let baseline = $state({
    enabled: page.data.user?.profile_is_public ?? false,
    together: page.data.user?.together_enabled ?? false,
    wellbeing: page.data.user?.wellbeing_enabled ?? false,
  });
  let privacyBusy = $state(false);
  let privacyReady = $state(false);
  let privacyMessage = $state('');
  let privacyError = $state('');
  let privacyDraftRestored = $state(false);

  const GOALS_DRAFT_KEY = 'settings-preferences-goals';
  const PRIVACY_DRAFT_KEY = 'settings-preferences-privacy';

  function parseGoalsDraft(value: unknown): Record<GoalPeriod, string> | null {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    const v = value as Record<string, unknown>;
    if (
      typeof v.week !== 'string' ||
      typeof v.month !== 'string' ||
      typeof v.year !== 'string' ||
      v.week.length > 20 ||
      v.month.length > 20 ||
      v.year.length > 20
    ) {
      return null;
    }
    return { week: v.week, month: v.month, year: v.year };
  }

  function parsePrivacyDraft(value: unknown): { enabled: boolean; together: boolean; wellbeing: boolean } | null {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    const v = value as Record<string, unknown>;
    if (typeof v.enabled !== 'boolean' || typeof v.together !== 'boolean' || typeof v.wellbeing !== 'boolean') {
      return null;
    }
    return { enabled: v.enabled, together: v.together, wellbeing: v.wellbeing };
  }

  let disposed = false;
  let goalsToken = 0;
  let messageTimer: ReturnType<typeof setTimeout> | undefined;

  const goalsDirty = $derived(
    GOAL_PERIODS.some(({ key }) => goalInputs[key].trim() !== (savedGoals[key]?.toString() ?? '')),
  );
  const privacyDirty = $derived(
    enabled !== baseline.enabled || together !== baseline.together || wellbeing !== baseline.wellbeing,
  );

  $effect(() => {
    if (privacyDirty) privacyMessage = '';
  });
  $effect(() => {
    if (goalsDirty) goalsMessage = '';
  });

  function keepDrafts() {
    const keptGoals =
      goalsDirty &&
      saveSessionDraft(GOALS_DRAFT_KEY, page.data.user?.id, {
        week: goalInputs.week,
        month: goalInputs.month,
        year: goalInputs.year,
      });
    const keptPrivacy =
      privacyDirty && saveSessionDraft(PRIVACY_DRAFT_KEY, page.data.user?.id, { enabled, together, wellbeing });
    return keptGoals || keptPrivacy;
  }

  function redirectExpired() {
    keepDrafts();
    redirectToLogin('expired');
  }

  function expired(cause: unknown): boolean {
    if (!(cause instanceof ActivityError) || cause.status !== 401) return false;
    redirectExpired();
    return true;
  }

  async function loadGoals() {
    if (!view.manage || !page.data.user) return;
    const token = ++goalsToken;
    goalsLoading = true;
    goalsLoadError = '';
    try {
      const data = await readOwnGoals(fetch);
      if (disposed || token !== goalsToken) return;
      savedGoals = data;
      const baseInputs: Record<GoalPeriod, string> = {
        week: data.week?.toString() ?? '',
        month: data.month?.toString() ?? '',
        year: data.year?.toString() ?? '',
      };
      const restored = readSessionDraft(GOALS_DRAFT_KEY, page.data.user?.id, parseGoalsDraft);
      if (restored && GOAL_PERIODS.some(({ key }) => restored[key].trim() !== baseInputs[key])) {
        goalInputs = restored;
        goalsDraftRestored = true;
      } else {
        if (restored) clearSessionDraft(GOALS_DRAFT_KEY);
        goalInputs = baseInputs;
        goalsDraftRestored = false;
      }
    } catch (cause) {
      if (disposed || token !== goalsToken || expired(cause)) return;
      goalsLoadError = cause instanceof Error ? cause.message : '暂时无法读取跑量目标';
    } finally {
      if (!disposed && token === goalsToken) goalsLoading = false;
    }
  }

  async function submitGoals(event: SubmitEvent) {
    event.preventDefault();
    if (goalsSaving || goalsLoading || !goalsDirty) return;
    goalsError = '';
    goalsMessage = '';
    goalsInvalidField = null;

    const updates: { period: GoalPeriod; label: string; value: number }[] = [];
    for (const { key, label } of GOAL_PERIODS) {
      const raw = goalInputs[key].trim();
      const previous = savedGoals[key]?.toString() ?? '';
      if (raw === previous) continue;
      if (raw === '') {
        goalsInvalidField = key;
        goalsError = `${label}暂不支持清空，请输入大于 0、最多 1 位小数的公里数（上限 100000）。`;
        document.getElementById(`pref-goal-${key}`)?.focus();
        return;
      }
      const parsed = validGoal(raw);
      if (parsed === null) {
        goalsInvalidField = key;
        goalsError = `${label}请输入大于 0、最多 1 位小数的公里数（上限 100000）。`;
        document.getElementById(`pref-goal-${key}`)?.focus();
        return;
      }
      updates.push({ period: key, label, value: parsed });
    }
    if (!updates.length) return;

    goalsSaving = true;
    ++goalsToken;
    const succeeded: { period: GoalPeriod; label: string }[] = [];
    const failed: { period: GoalPeriod; label: string; reason: string }[] = [];
    try {
      for (const { period, label, value } of updates) {
        try {
          const persisted = await saveGoal(period, value, fetch);
          if (disposed) return;
          savedGoals = { ...savedGoals, [period]: persisted };
          goalInputs[period] = persisted.toString();
          succeeded.push({ period, label });
        } catch (cause) {
          if (disposed || expired(cause)) return;
          failed.push({
            period,
            label,
            reason: cause instanceof Error ? cause.message : '保存失败，请重试',
          });
        }
      }
      if (succeeded.length > 0) {
        window.dispatchEvent(new CustomEvent('runnote-goals-changed'));
      }
      if (failed.length === 0) {
        clearSessionDraft(GOALS_DRAFT_KEY);
        goalsDraftRestored = false;
        goalsMessage = '跑量目标已保存并同步。';
      } else if (succeeded.length > 0) {
        goalsInvalidField = failed[0].period;
        goalsError = `${succeeded.map((item) => item.label).join('、')}已保存；${failed.map((item) => item.label).join('、')}保存失败（${failed[0].reason}），未保存项已保留输入，请重试。`;
      } else {
        goalsInvalidField = failed[0].period;
        goalsError = `${failed.map((item) => item.label).join('、')}保存失败：${failed[0].reason}`;
      }
    } finally {
      if (!disposed) goalsSaving = false;
    }
  }

  function discardPrivacy() {
    clearSessionDraft(PRIVACY_DRAFT_KEY);
    privacyDraftRestored = false;
    enabled = baseline.enabled;
    together = baseline.together;
    wellbeing = baseline.wellbeing;
    privacyError = '';
  }

  async function savePrivacy(event: SubmitEvent) {
    event.preventDefault();
    if (privacyBusy || !privacyDirty) return;
    privacyBusy = true;
    privacyMessage = '';
    privacyError = '';
    clearTimeout(messageTimer);
    try {
      const publicChanged = enabled !== baseline.enabled;
      const changes = {
        ...(enabled !== baseline.enabled && { profile_is_public: enabled }),
        ...(together !== baseline.together && { together_enabled: together }),
        ...(wellbeing !== baseline.wellbeing && { wellbeing_enabled: wellbeing }),
      };
      const saved = parseUser(await sharingWrite<unknown>('/api/v1/me', 'PATCH', changes));
      if (disposed) return;
      clearSessionDraft(PRIVACY_DRAFT_KEY);
      privacyDraftRestored = false;
      enabled = saved.profile_is_public;
      together = saved.together_enabled;
      wellbeing = saved.wellbeing_enabled;
      baseline = { enabled, together, wellbeing };
      await invalidateAll();
      privacyMessage = publicChanged
        ? saved.profile_is_public
          ? '隐私与功能设置已保存，主页已开启。仅公开记录进入主页。'
          : '隐私与功能设置已保存，主页已关闭。独立记录分享仍需单独撤销。'
        : '隐私与功能设置已保存。';
    } catch (cause) {
      if (disposed || expired(cause)) return;
      privacyError = cause instanceof Error ? cause.message : '保存失败，请重试';
    } finally {
      if (!disposed) {
        privacyBusy = false;
        if (privacyMessage)
          messageTimer = setTimeout(() => {
            privacyMessage = '';
          }, 6000);
      }
    }
  }

  onMount(() => {
    privacyReady = true;
    const restoredPrivacy = readSessionDraft(PRIVACY_DRAFT_KEY, page.data.user?.id, parsePrivacyDraft);
    if (restoredPrivacy) {
      const nextWellbeing = page.data.user?.wellbeing_allowed ? restoredPrivacy.wellbeing : baseline.wellbeing;
      if (
        restoredPrivacy.enabled !== baseline.enabled ||
        restoredPrivacy.together !== baseline.together ||
        nextWellbeing !== baseline.wellbeing
      ) {
        enabled = restoredPrivacy.enabled;
        together = restoredPrivacy.together;
        wellbeing = nextWellbeing;
        privacyDraftRestored = true;
      } else {
        clearSessionDraft(PRIVACY_DRAFT_KEY);
      }
    }
    void loadGoals();
    const syncGoals = () => {
      if (!goalsSaving) void loadGoals();
    };
    window.addEventListener('runnote-goals-changed', syncGoals);
    const unregisterDrafts = registerSessionDraftKeeper(keepDrafts);
    return () => {
      unregisterDrafts();
      disposed = true;
      goalsToken++;
      clearTimeout(messageTimer);
      window.removeEventListener('runnote-goals-changed', syncGoals);
    };
  });
</script>

<svelte:head><title>{pageTitle('目标与隐私', page.data.site)}</title></svelte:head>
{#if view.manage && page.data.user}
  <div class="settings-page">
    <section
      id="goals"
      class="settings-editorial-group group-first"
      aria-labelledby="goals-title"
      aria-busy={goalsLoading || goalsSaving}
    >
      <div class="settings-editorial-lead">
        <h2 id="goals-title">跑量目标</h2>
        <p class="block-hint">统一调整每周、每月与年度目标，数据汇总页与顶栏进度环同步更新。</p>
      </div>
      <div class="settings-editorial-body">
        {#if goalsLoadError}
          <FeedbackState kind="error" title={goalsLoadError}>
            <button type="button" class="button-secondary mt-3" onclick={() => void loadGoals()}>重试读取目标</button>
          </FeedbackState>
        {:else}
          <form onsubmit={submitGoals} class="goals-form" novalidate>
            {#if goalsDraftRestored}
              <p class="status-strip" role="status" data-testid="goals-draft-restored">
                已恢复登录过期前未保存的跑量目标草稿，请核对后重新保存。
              </p>
            {/if}
            <ReceiptSurface variant="well" class="goals-well">
              <div class="goal-fields-grid">
                {#each GOAL_PERIODS as item (item.key)}
                  <div class="goal-input-card goal-field-item">
                    <label class="block-field" for={`pref-goal-${item.key}`}>
                      {item.label}
                      <span class="input-suffix">
                        <input
                          id={`pref-goal-${item.key}`}
                          class="text-field goal-num-input"
                          inputmode="decimal"
                          placeholder="未设置"
                          bind:value={goalInputs[item.key]}
                          disabled={goalsLoading || goalsSaving}
                          aria-invalid={goalsInvalidField === item.key ? 'true' : undefined}
                          aria-describedby={goalsInvalidField === item.key ? 'pref-goals-error' : undefined}
                        />
                        <span class="input-suffix-unit" aria-hidden="true">km</span>
                      </span>
                    </label>
                    <p class="saved-caption">
                      已保存：{savedGoals[item.key] === null ? '未设置' : `${savedGoals[item.key]} km`}
                    </p>
                  </div>
                {/each}
              </div>
            </ReceiptSurface>
            <div class="goal-submit-row">
              <button type="submit" class="button-primary" disabled={goalsLoading || goalsSaving || !goalsDirty}>
                {goalsSaving ? '正在保存目标…' : '保存跑量目标'}
              </button>
              {#if goalsMessage}<p role="status" class="status-note">{goalsMessage}</p>{/if}
            </div>
            {#if goalsError}
              <div id="pref-goals-error" class="goal-error-row">
                <FeedbackState kind="error" title={goalsError} />
              </div>
            {/if}
          </form>
        {/if}
      </div>
    </section>

    <PerforatedDivider variant="notched" />

    <form
      id="privacy-form"
      onsubmit={savePrivacy}
      class="settings-editorial-group group-after-perforation"
      aria-labelledby="privacy-title"
      aria-busy={privacyBusy}
    >
      <div class="settings-editorial-lead">
        <h2 id="privacy-title">展示、隐私与个人模块</h2>
        <p class="block-hint">展示页始终只读；跑鞋、私人备注与身心健康永不公开。</p>
      </div>
      <div class="settings-editorial-body toggle-list">
        {#if privacyDraftRestored}
          <p class="status-strip" role="status" data-testid="privacy-draft-restored">
            已恢复登录过期前未保存的隐私与功能设置草稿，请核对后重新保存。
          </p>
        {/if}
        <div id="privacy" class="toggle-item">
          <div class="block-title-row">
            <div class="min-w-0">
              <h3>个人完整展示</h3>
              <p class="block-hint">
                由站主在用户管理中控制。开启后访客可浏览个人展示页的全部记录与完整轨迹；跑鞋、私人备注与身心健康永不公开。
              </p>
            </div>
            <Stamp
              variant="badge"
              tone={page.data.user.showcase_enabled ? 'primary' : 'muted'}
              value={page.data.user.showcase_enabled ? '已开启' : '未开启'}
            />
          </div>
          {#if page.data.user.showcase_enabled}
            <div>
              <a class="inline-link" href={`/p/${encodeURIComponent(page.data.user.username)}`}>
                查看我的个人展示（/p/{page.data.user.username}） →
              </a>
            </div>
          {/if}
        </div>

        <div class="toggle-item">
          <div class="block-title-row">
            <div class="min-w-0">
              <h3 id="public-profile-label">公开个人主页</h3>
              <p class="block-hint">仅展示主动设为公开的记录、统计和日历，不会公开历史私人记录。</p>
            </div>
            <button
              type="button"
              role="switch"
              class="rn-switch"
              aria-checked={enabled}
              aria-labelledby="public-profile-label"
              disabled={privacyBusy || !privacyReady}
              onclick={() => (enabled = !enabled)}
            >
              <span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span>
            </button>
          </div>
          <div>
            <Stamp
              variant="badge"
              tone={baseline.enabled ? 'primary' : 'muted'}
              top="已保存"
              value={baseline.enabled ? '已开启' : '已关闭'}
            />
          </div>
          <details class="block-details">
            <summary>展示与隐私说明</summary>
            <p>
              开启完整展示后，个人展示页将展示全部记录和完整路线；这里的公开主页设置仅影响旧版摘要主页。私人备注和原始文件不公开。
            </p>
            <p>
              关闭主页会立即关闭主页及其资料、统计、日历和列表接口。关闭主页不会撤销独立分享链接或单条公开记录；独立记录需到详情单独撤销链接或设为私人，已被他人保存的摘要无法收回。
            </p>
          </details>
        </div>

        <div class="toggle-item">
          <div class="block-title-row">
            <div class="min-w-0">
              <h3 id="wellbeing-label">身心健康</h3>
              <p class="block-hint">关闭后隐藏入口，记录会保留。</p>
              {#if !page.data.user.wellbeing_allowed}<p class="block-hint">已被管理员关闭。</p>{/if}
            </div>
            <button
              type="button"
              role="switch"
              class="rn-switch"
              aria-checked={wellbeing}
              aria-labelledby="wellbeing-label"
              disabled={privacyBusy || !privacyReady || !page.data.user.wellbeing_allowed}
              onclick={() => (wellbeing = !wellbeing)}
            >
              <span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span>
            </button>
          </div>
        </div>

        <div class="toggle-item">
          <div class="block-title-row">
            <div class="min-w-0">
              <h3 id="together-label">加入一起跑步</h3>
              <p class="block-hint">开启后，你的全部运动记录（含私人记录）和对应精确路线都会公开汇入一起跑步。</p>
            </div>
            <button
              type="button"
              role="switch"
              class="rn-switch"
              aria-checked={together}
              aria-labelledby="together-label"
              disabled={privacyBusy || !privacyReady}
              onclick={() => (together = !together)}
            >
              <span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span>
            </button>
          </div>
        </div>
      </div>
    </form>

    <PerforatedDivider variant="notched" />

    <CompanionHealthPanel
      accountKey={page.data.user.id}
      timezone={page.data.user.timezone}
      fetcher={fetch}
      onauthrequired={() => {
        redirectExpired();
      }}
    />

    <PerforatedDivider variant="notched" />

    <CompanionCachePanel
      userId={page.data.user.id}
      timezone={page.data.user.timezone}
      fetcher={fetch}
      onauthrequired={() => {
        redirectExpired();
      }}
    />

    <PerforatedDivider variant="notched" />

    <section id="data" class="settings-editorial-group wide-body group-after-perforation" aria-labelledby="data-title">
      <div class="settings-editorial-lead">
        <h2 id="data-title">数据与记录入口</h2>
      </div>
      <div class="settings-editorial-body data-links-list">
        <div class="data-link-row">
          <div class="min-w-0">
            <strong>导入与管理跑步记录</strong>
            <p class="block-hint">导入 GPX、TCX 或小米运动健康记录，并管理旧版单条分享链接。</p>
          </div>
          <a class="button-secondary button-compact" href={view.href('/activities')}>前往跑步记录 →</a>
        </div>
        {#if page.data.user.wellbeing_allowed && baseline.wellbeing}
          <div class="data-link-row">
            <div class="min-w-0">
              <strong>身心健康就诊报告</strong>
              <p class="block-hint">在身心健康页查看汇总并导出 CSV 报告。</p>
            </div>
            <a class="button-secondary button-compact" href={view.href('/wellbeing')}>前往身心健康 →</a>
          </div>
        {/if}
        <div class="data-link-row" data-testid="settings-privacy-deletion-card">
          <div class="min-w-0">
            <strong>隐私政策与账号删除</strong>
            <p class="block-hint">查看数据处理说明，或按指引提交账号及关联数据删除请求。</p>
          </div>
          <div class="data-link-actions">
            <a class="button-secondary button-compact" href="/privacy">隐私政策</a>
            <a
              class="button-secondary button-compact"
              href="/privacy#data-deletion"
              data-testid="settings-data-deletion-link"
            >
              账号与数据删除 →
            </a>
          </div>
        </div>
      </div>
    </section>

    <SaveBar
      form="privacy-form"
      dirty={privacyDirty}
      busy={privacyBusy}
      message={privacyMessage}
      error={privacyError}
      label="保存隐私与功能设置"
      busyLabel="正在保存隐私与功能设置…"
      ondiscard={discardPrivacy}
    />
  </div>
{/if}

<style>
  .settings-page {
    display: grid;
    min-width: 0;
  }
  .group-first,
  .group-after-perforation {
    border-top: 0;
    padding-top: 0;
  }
  .goals-form {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }
  .goals-form :global(.goals-well) {
    padding: var(--space-4);
  }
  .goal-fields-grid {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }
  @media (min-width: 640px) {
    .goal-fields-grid {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
  }
  .goal-field-item {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
    padding: 0;
    border: 0;
    border-radius: 0;
    background: none;
  }
  .input-suffix {
    position: relative;
    display: block;
  }
  .goal-num-input {
    padding-right: 2.75rem;
    font-variant-numeric: tabular-nums;
  }
  .input-suffix-unit {
    position: absolute;
    right: var(--space-3);
    top: 50%;
    transform: translateY(-50%);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    color: var(--muted-foreground);
    pointer-events: none;
  }
  .saved-caption {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    color: var(--muted-foreground);
  }
  .status-note {
    font-size: var(--text-small);
    color: var(--muted-foreground);
  }
  .toggle-list {
    gap: 0;
  }
  .toggle-item {
    display: grid;
    gap: var(--space-2);
    padding-block: var(--space-4);
    border-bottom: 1px solid var(--border);
  }
  .toggle-item:first-child {
    padding-top: 0;
  }
  .toggle-item:last-child {
    padding-bottom: 0;
    border-bottom: 0;
  }
  .toggle-item h3 {
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .inline-link {
    display: inline-flex;
    align-items: center;
    min-height: 2.75rem;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    color: var(--primary);
  }
  @media (hover: hover) {
    .inline-link:hover {
      text-decoration: underline;
      text-underline-offset: 0.2em;
    }
  }
  .goal-submit-row {
    grid-column: 1 / -1;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-3);
  }
  .goal-error-row {
    grid-column: 1 / -1;
  }
  .data-links-list {
    gap: 0;
  }
  .data-link-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3) var(--space-6);
    padding-block: var(--space-4);
    border-bottom: 1px solid var(--border);
  }
  .data-link-row:first-child {
    padding-top: 0;
  }
  .data-link-row:last-child {
    padding-bottom: 0;
    border-bottom: 0;
  }
  .data-link-row strong {
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
  }
  .data-link-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }
</style>
