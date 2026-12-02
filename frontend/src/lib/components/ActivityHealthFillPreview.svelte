<script lang="ts">
  import { onMount } from 'svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import type { Activity, ActivityMetricFill } from '#lib/api/activities.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { HealthSyncError, readHealthSyncSettings } from '#lib/api/health-sync.ts';
  import { createHealthClient, type HealthAvailability, type HealthProviderAdapter } from '#lib/capacitor-health.ts';
  import {
    activityHasMissingHealthFields,
    buildActivityQueryWindow,
    computeMissingActivityFill,
    matchHealthCandidates,
    type ActivityMatchCandidate,
  } from '#lib/health-activity-align.ts';

  let {
    activity,
    accountKey = 'default',
    fetcher = fetch,
    clientFactory,
    busy = false,
    acceptedFill = null,
    onaccept,
    onreject,
  }: {
    activity: Pick<
      Activity,
      | 'id'
      | 'activity_date'
      | 'timezone'
      | 'started_at'
      | 'ended_at'
      | 'distance_m'
      | 'has_route'
      | 'calories_kcal'
      | 'steps'
      | 'avg_heart_rate_bpm'
      | 'max_heart_rate_bpm'
      | 'min_heart_rate_bpm'
      | 'elapsed_seconds'
      | 'timer_seconds'
    >;
    accountKey?: string;
    fetcher?: typeof fetch;
    clientFactory?: () => HealthProviderAdapter;
    busy?: boolean;
    acceptedFill?: ActivityMetricFill | null;
    onaccept: (fill: ActivityMetricFill) => void;
    onreject?: () => void;
  } = $props();

  let availability = $state<HealthAvailability | null>(null);
  let syncEnabled = $state<boolean | null>(null);
  let matching = $state(false);
  let confirming = $state(false);
  let errorMessage = $state('');
  let emptyNotice = $state('');
  let staleDisabledNotice = $state('');
  let candidates = $state<ActivityMatchCandidate[]>([]);
  let selectedId = $state<string | null>(null);
  let ambiguous = $state(false);
  let previewOpen = $state(false);
  let disposed = false;
  let requestToken = 0;
  let settingsAbortController: AbortController | null = null;

  const hasMissing = $derived(activityHasMissingHealthFields(activity));
  const selectedCandidate = $derived(selectedId ? (candidates.find((item) => item.id === selectedId) ?? null) : null);
  const plan = $derived(computeMissingActivityFill(activity, selectedCandidate));

  function resolveClient(): HealthProviderAdapter {
    return clientFactory ? clientFactory() : createHealthClient({ accountKey });
  }

  function abortPendingSettingsRequest() {
    settingsAbortController?.abort();
    settingsAbortController = null;
  }

  export function cancelPending(): void {
    requestToken++;
    abortPendingSettingsRequest();
    matching = false;
    confirming = false;
  }

  function applySyncDisabled(notice = '') {
    syncEnabled = false;
    previewOpen = false;
    candidates = [];
    selectedId = null;
    ambiguous = false;
    if (notice) staleDisabledNotice = notice;
    onreject?.();
  }

  async function verifySyncEnabled(token: number, disabledNotice = ''): Promise<boolean> {
    abortPendingSettingsRequest();
    const controller = new AbortController();
    settingsAbortController = controller;
    try {
      const settings = await readHealthSyncSettings(fetcher, { signal: controller.signal });
      if (disposed || token !== requestToken || controller.signal.aborted) return false;
      if (!settings.enabled) {
        applySyncDisabled(disabledNotice);
        return false;
      }
      syncEnabled = true;
      staleDisabledNotice = '';
      return true;
    } catch (cause) {
      if (
        disposed ||
        token !== requestToken ||
        controller.signal.aborted ||
        (cause instanceof HealthSyncError && cause.code === 'ABORTED')
      ) {
        return false;
      }
      if (cause instanceof HealthSyncError && cause.status === 401) {
        redirectToLogin('expired');
        return false;
      }
      applySyncDisabled(disabledNotice);
      return false;
    } finally {
      if (settingsAbortController === controller) settingsAbortController = null;
    }
  }

  export async function refreshSyncStatus(knownEnabled?: boolean, disabledNotice = ''): Promise<boolean> {
    const token = ++requestToken;
    abortPendingSettingsRequest();
    if (knownEnabled !== undefined) {
      if (knownEnabled) {
        syncEnabled = true;
        staleDisabledNotice = '';
        return true;
      }
      applySyncDisabled(disabledNotice);
      return false;
    }
    return verifySyncEnabled(token, disabledNotice);
  }

  async function detect() {
    const token = ++requestToken;
    try {
      const avail = await resolveClient().getAvailability();
      if (disposed || token !== requestToken) return;
      availability = avail;
      if (!avail.available) {
        syncEnabled = false;
        return;
      }
      await verifySyncEnabled(token);
    } catch {
      if (!disposed && token === requestToken) {
        availability = null;
        syncEnabled = false;
      }
    }
  }

  async function matchFromHealthConnect() {
    if (matching || confirming || busy || !availability?.available || syncEnabled !== true) return;
    const token = ++requestToken;
    matching = true;
    errorMessage = '';
    emptyNotice = '';
    staleDisabledNotice = '';
    candidates = [];
    selectedId = null;
    ambiguous = false;
    previewOpen = false;
    try {
      const stillEnabled = await verifySyncEnabled(
        token,
        '云端健康数据上传已关闭，无法补全活动缺失指标（常规字段编辑不受影响）。',
      );
      if (!stillEnabled || disposed || busy || token !== requestToken) return;
      const client = resolveClient();
      const queryWindow = buildActivityQueryWindow(activity);
      const result = await client.readActivityWindow(queryWindow);
      if (disposed || busy || token !== requestToken) return;
      if (result.status === 'denied' || result.status === 'revoked') {
        errorMessage = result.message ?? '尚未授予运动记录或健康指标只读权限，请在「设置 → 目标与隐私」中授权。';
        return;
      }
      if (result.status === 'error' || result.status === 'unsupported') {
        errorMessage = result.message ?? '无法读取 Health Connect 运动数据。';
        return;
      }
      const aligned = matchHealthCandidates(activity, result);
      if (aligned.candidates.length === 0) {
        emptyNotice = '未在 Health Connect 找到与本次跑步时间匹配的运动记录或指标，不会自动创建新记录。';
        return;
      }
      candidates = aligned.candidates;
      selectedId = aligned.ambiguous ? null : (aligned.selected?.id ?? null);
      ambiguous = aligned.ambiguous;
      previewOpen = true;
    } catch {
      if (!disposed && token === requestToken) {
        errorMessage = '匹配 Health Connect 数据失败，请稍后重试。';
      }
    } finally {
      if (!disposed && token === requestToken) matching = false;
    }
  }

  async function acceptPreview() {
    if (confirming || matching || busy || syncEnabled !== true || !selectedCandidate || !plan.hasFillable) return;
    const fillPayload = { ...plan.fill };
    const token = ++requestToken;
    confirming = true;
    try {
      const stillEnabled = await verifySyncEnabled(
        token,
        '云端健康数据上传已关闭，本次健康缺失指标未保存；如需补全请先重新开启上传开关。',
      );
      if (!stillEnabled || disposed || busy || token !== requestToken) return;
      previewOpen = false;
      onaccept(fillPayload);
    } finally {
      if (!disposed && token === requestToken) confirming = false;
    }
  }

  function rejectPreview() {
    requestToken++;
    abortPendingSettingsRequest();
    matching = false;
    confirming = false;
    previewOpen = false;
    candidates = [];
    selectedId = null;
    ambiguous = false;
    onreject?.();
  }

  onMount(() => {
    void detect();
    const onVisibility = () => {
      if (
        document.visibilityState === 'visible' &&
        !disposed &&
        availability?.available &&
        !matching &&
        !confirming &&
        !busy
      ) {
        void refreshSyncStatus();
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      disposed = true;
      requestToken++;
      abortPendingSettingsRequest();
      document.removeEventListener('visibilitychange', onVisibility);
    };
  });
</script>

{#if availability?.available && hasMissing}
  <section class="health-fill-box" aria-label="Health Connect 缺失指标补全" data-testid="health-fill-section">
    <div class="fill-head">
      <div class="min-w-0">
        <h3>从 Health Connect 补全缺失指标</h3>
        <p class="fill-hint">仅补全空白字段并需你预览确认；已有数据（尤其是 GPS 距离）永不覆盖，且不新建重复记录。</p>
      </div>
      <button
        type="button"
        class="button-secondary"
        disabled={matching || confirming || busy || syncEnabled !== true}
        onclick={() => void matchFromHealthConnect()}
        data-testid="health-fill-match-btn"
      >
        {matching ? '匹配中…' : '匹配设备健康数据'}
      </button>
    </div>

    {#if syncEnabled === false}
      {#if staleDisabledNotice}
        <p class="fill-hint" role="status" data-testid="health-fill-stale-disabled">{staleDisabledNotice}</p>
      {/if}
      <p class="fill-hint" role="status" data-testid="health-fill-sync-disabled">
        云端健康数据保存已关闭，当前仅限本机展示。如需保存活动缺失指标，请先在
        <a class="text-primary underline" href="/settings/preferences#device-health">设置 → 目标与隐私</a>
        开启健康上传开关（常规字段编辑不受影响）。
      </p>
    {:else if errorMessage}
      <FeedbackState kind="error" title={errorMessage} />
    {:else if emptyNotice}
      <p class="fill-hint" role="status" data-testid="health-fill-empty">{emptyNotice}</p>
    {/if}

    {#if acceptedFill && !previewOpen}
      <div class="fill-accepted" role="status" data-testid="health-fill-accepted">
        <span>已确认待填入缺失指标（将在保存时写入，不覆盖已有字段）。</span>
        <button
          type="button"
          class="button-text"
          disabled={busy}
          onclick={() => onreject?.()}
          data-testid="health-fill-clear-accepted"
        >
          撤销填入
        </button>
      </div>
    {/if}

    {#if previewOpen && candidates.length > 0}
      <div class="fill-preview" data-testid="health-fill-preview">
        {#if selectedCandidate}
          <p class="fill-match-reason" data-testid="health-fill-reason">
            {selectedCandidate.label} · {selectedCandidate.reason}
          </p>
        {/if}

        {#if ambiguous && candidates.length > 1}
          <fieldset class="fill-candidates" data-testid="health-fill-candidates">
            <legend>检测到多条候选运动记录，请先手动选择一条后再确认填入：</legend>
            {#each candidates as item (item.id)}
              <label class="candidate-option">
                <input
                  type="radio"
                  name={`hc-match-${activity.id}`}
                  value={item.id}
                  checked={selectedId === item.id}
                  onchange={() => (selectedId = item.id)}
                />
                <span>{item.label}（{item.reason}）</span>
              </label>
            {/each}
          </fieldset>
        {/if}

        {#if !selectedCandidate}
          <p class="fill-hint" role="status" data-testid="health-fill-select-prompt">
            存在多条接近的候选记录，请先选择对应的一条以预览并确认补全字段。
          </p>
        {:else if plan.hasFillable}
          <dl class="fill-table" data-testid="health-fill-rows">
            {#each plan.previewRows as row (row.field)}
              <div class="fill-row" data-testid={`health-fill-row-${row.field}`}>
                <dt>{row.label}（缺失 → 补全）</dt>
                <dd>{row.previewValue}</dd>
              </div>
            {/each}
          </dl>
        {:else}
          <p class="fill-hint" data-testid="health-fill-no-fillable">
            匹配记录中暂无可补全的新增缺失字段，已有指标保持不变。
          </p>
        {/if}

        {#if selectedCandidate && plan.protectedRows.length > 0}
          <div class="fill-protected" data-testid="health-fill-protected">
            <p class="fill-protected-title">以下已有字段受保护，不会被覆盖：</p>
            <ul>
              {#each plan.protectedRows as item (item.field)}
                <li>{item.label}：{item.existingValue}（{item.reason}）</li>
              {/each}
            </ul>
          </div>
        {/if}

        {#if selectedCandidate && plan.skippedInconsistent.length > 0}
          <ul class="fill-hint">
            {#each plan.skippedInconsistent as note}<li>{note}</li>{/each}
          </ul>
        {/if}

        <div class="fill-actions">
          {#if !selectedCandidate || plan.hasFillable}
            <button
              type="button"
              class="button-primary"
              disabled={busy || confirming || !selectedCandidate || !plan.hasFillable}
              onclick={() => void acceptPreview()}
              data-testid="health-fill-accept"
            >
              {confirming ? '校验中…' : '确认填入预览值'}
            </button>
          {/if}
          <button
            type="button"
            class="button-secondary"
            disabled={busy}
            onclick={rejectPreview}
            data-testid="health-fill-reject"
          >
            放弃预览
          </button>
        </div>
      </div>
    {/if}
  </section>
{/if}

<style>
  .health-fill-box {
    display: grid;
    gap: var(--space-3);
    padding-top: var(--space-4);
    border-top: 1px solid var(--border);
    min-width: 0;
  }
  .fill-head {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
  }
  .health-fill-box h3 {
    margin: 0;
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .fill-hint {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .fill-accepted {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    padding: var(--space-3);
    border-left: 3px solid var(--primary);
    background: var(--primary-soft);
    font-size: var(--text-small);
  }
  .fill-preview {
    display: grid;
    gap: var(--space-3);
    padding: var(--space-4);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
    background: var(--paper, var(--surface));
  }
  .fill-match-reason {
    margin: 0;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .fill-candidates {
    display: grid;
    gap: var(--space-2);
    margin: 0;
    padding: var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
  }
  .fill-candidates legend {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
    padding-inline: var(--space-1);
  }
  .candidate-option {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    font-size: var(--text-small);
    font-weight: var(--weight-regular);
  }
  .fill-table {
    display: grid;
    gap: 0;
    margin: 0;
  }
  .fill-row {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2);
    padding-block: var(--space-2);
    border-top: 1px solid var(--border);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .fill-row dt {
    color: var(--muted-foreground);
  }
  .fill-row dd {
    margin: 0;
    font-weight: var(--weight-semibold);
    color: var(--primary);
  }
  .fill-protected {
    padding-top: var(--space-2);
    border-top: 1px solid var(--border);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .fill-protected-title {
    margin: 0 0 var(--space-1);
    font-weight: var(--weight-medium);
  }
  .fill-protected ul {
    margin: 0;
    padding-inline-start: 1.1rem;
    display: grid;
    gap: var(--space-1);
  }
  .fill-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
    align-items: center;
  }
</style>
