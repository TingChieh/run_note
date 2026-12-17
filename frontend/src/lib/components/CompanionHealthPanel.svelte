<script lang="ts">
  import { onMount } from 'svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import MetricSummary from '#lib/components/MetricSummary.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import WellbeingDeviceData from '#lib/components/WellbeingDeviceData.svelte';
  import { formatDistance } from '#lib/api/activities.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    HealthSyncError,
    deleteAllHealthDailySummaries,
    deleteHealthDailySummary,
    readHealthDailySummaries,
    readHealthSyncSettings,
    updateHealthSyncSettings,
    uploadHealthDailySummaries,
    type HealthSyncSettings,
  } from '#lib/api/health-sync.ts';
  import {
    createHealthClient,
    formatSleepClock,
    formatSleepMinutes,
    HEALTH_METRIC_LABELS,
    HEALTH_METRICS,
    type HealthAvailability,
    type HealthMetricId,
    type HealthPermissionSnapshot,
    type HealthProviderAdapter,
    type HealthSummaryResult,
  } from '#lib/capacitor-health.ts';
  import {
    installForegroundRefresh,
    type ForegroundRefreshController,
  } from '#lib/components/companion-health-lifecycle.ts';

  let {
    accountKey = 'default',
    timezone = 'Asia/Shanghai',
    fetcher = fetch,
    clientFactory,
    onauthrequired,
  }: {
    accountKey?: string;
    timezone?: string;
    fetcher?: typeof fetch;
    clientFactory?: () => HealthProviderAdapter;
    onauthrequired?: () => void;
  } = $props();

  let loading = $state(true);
  let busy = $state(false);
  let availability = $state<HealthAvailability | null>(null);
  let permissions = $state<HealthPermissionSnapshot | null>(null);
  let summary = $state<HealthSummaryResult | null>(null);
  let errorMessage = $state('');
  let actionNotice = $state('');
  /** The uploaded days are read (GET only) when this is first opened, and again whenever the upload state changes. */
  let uploadedOpen = $state(false);

  interface TimezoneConflictDay {
    id: string;
    summary_date: string;
    stored_timezone: string;
    incoming_timezone: string;
  }

  // Opt-in daily aggregate upload state (strictly default off, foreground-only).
  let syncLoading = $state(true);
  let toggleBusy = $state(false);
  let uploadBusy = $state(false);
  let syncSettings = $state<HealthSyncSettings | null>(null);
  let syncError = $state('');
  let syncNotice = $state('');
  let timezoneConflicts = $state<TimezoneConflictDay[]>([]);
  let lastAttemptedDays: Array<{ summary_date: string; timezone: string }> = [];
  let deletingDay = $state<string | null>(null);
  let deleteDialog = $state<HTMLDialogElement>(null!);
  let deleteBusy = $state(false);
  let deleteError = $state('');

  let disposed = false;
  let requestToken = 0;
  let settingsToken = 0;
  let toggleToken = 0;
  let uploadToken = 0;
  let deleteToken = 0;
  let deleteDayToken = 0;
  let backgroundEpoch = 0;
  let lifecycle: ForegroundRefreshController | null = null;
  let uploadAbortController: AbortController | null = null;

  function isForegroundNow(): boolean {
    if (typeof document !== 'undefined' && document.visibilityState === 'hidden') return false;
    return lifecycle ? lifecycle.isForeground() : true;
  }

  function isUploadAllowed(token: number, epoch: number): boolean {
    return !disposed && token === uploadToken && epoch === backgroundEpoch && isForegroundNow();
  }

  function resolveClient(): HealthProviderAdapter {
    return clientFactory ? clientFactory() : createHealthClient({ accountKey });
  }

  function handleSyncAuth(cause: unknown): boolean {
    if (cause instanceof HealthSyncError && cause.status === 401) {
      if (onauthrequired) onauthrequired();
      else redirectToLogin('expired');
      return true;
    }
    return false;
  }

  const metricItems = $derived.by(() => {
    if (!summary || summary.status !== 'ok' || !permissions || permissions.granted.length === 0) return [];
    const granted = new Set<HealthMetricId>(permissions.granted);
    const m = summary.metrics;
    const items: {
      label: string;
      value: string;
      icon?: 'distance' | 'duration' | 'pace' | 'heart' | 'calories' | 'steps';
      testId?: string;
    }[] = [];
    if (granted.has('steps') && m.steps !== null) {
      items.push({
        label: '近 7 天步数',
        value: `${m.steps.toLocaleString('zh-CN')} 步`,
        icon: 'steps',
        testId: 'health-steps',
      });
    }
    if (granted.has('distance') && m.distanceMeters !== null) {
      items.push({
        label: '近 7 天距离',
        value: formatDistance(m.distanceMeters),
        icon: 'distance',
        testId: 'health-distance',
      });
    }
    if (granted.has('active_calories') && m.activeCaloriesKcal !== null) {
      items.push({
        label: '活动热量',
        value: `${m.activeCaloriesKcal.toLocaleString('zh-CN')} kcal`,
        icon: 'calories',
        testId: 'health-calories',
      });
    }
    if (granted.has('heart_rate') && m.heartRate && m.heartRate.avgBpm !== null) {
      items.push({
        label: '平均心率',
        value: `${m.heartRate.avgBpm} bpm`,
        icon: 'heart',
        testId: 'health-heart-rate',
      });
    }
    if (granted.has('resting_heart_rate') && m.restingHeartRateBpm !== null) {
      items.push({
        label: '静息心率',
        value: `${m.restingHeartRateBpm} bpm`,
        icon: 'heart',
        testId: 'health-resting-hr',
      });
    }
    if (granted.has('sleep') && m.sleepMinutes !== null) {
      items.push({
        label: '睡眠时长',
        value: formatSleepMinutes(m.sleepMinutes),
        icon: 'duration',
        testId: 'health-sleep',
      });
    }
    return items;
  });

  const recoveryMetricItems = $derived.by(() => {
    if (!summary || summary.status !== 'ok' || !permissions || permissions.granted.length === 0) return [];
    const granted = new Set<HealthMetricId>(permissions.granted);
    const m = summary.metrics;
    const items: { label: string; value: string; testId?: string }[] = [];
    if (granted.has('heart_rate_variability') && m.hrvRmssdMs !== null) {
      items.push({ label: '心率变异性 (HRV)', value: `${m.hrvRmssdMs} ms`, testId: 'health-hrv' });
    }
    if (granted.has('oxygen_saturation') && m.oxygenSaturationPct !== null) {
      items.push({ label: '血氧饱和度', value: `${m.oxygenSaturationPct} %`, testId: 'health-spo2' });
    }
    if (granted.has('vo2_max') && m.vo2MaxMlKgMin !== null) {
      items.push({ label: '最大摄氧量', value: `${m.vo2MaxMlKgMin} mL/kg/min`, testId: 'health-vo2max' });
    }
    if (granted.has('weight') && m.weightKg !== null) {
      items.push({ label: '体重', value: `${m.weightKg} kg`, testId: 'health-weight' });
    }
    if (granted.has('body_fat') && m.bodyFatPct !== null) {
      items.push({ label: '体脂率', value: `${m.bodyFatPct} %`, testId: 'health-body-fat' });
    }
    if (granted.has('exercise_sessions') && m.exerciseSessionsCount !== null) {
      items.push({
        label: '近 7 天运动记录',
        value: `${m.exerciseSessionsCount} 次`,
        testId: 'health-exercise-sessions',
      });
    }
    return items;
  });

  const sleepGranted = $derived(!!permissions?.granted.includes('sleep'));
  const sleepDetail = $derived(sleepGranted && summary?.status === 'ok' ? summary.metrics.sleepDetail : null);

  const sleepStageRows = $derived.by(() => {
    if (!sleepDetail || !sleepDetail.hasStages) return [];
    const s = sleepDetail.stages;
    const denom = Math.max(
      1,
      s.deepMinutes + s.lightMinutes + s.remMinutes + s.awakeInBedMinutes + s.awakeMinutes,
    );
    return [
      { key: 'deep', label: '深睡', minutes: s.deepMinutes, pct: Math.round((s.deepMinutes / denom) * 100) },
      { key: 'light', label: '浅睡', minutes: s.lightMinutes, pct: Math.round((s.lightMinutes / denom) * 100) },
      { key: 'rem', label: '快速眼动 (REM)', minutes: s.remMinutes, pct: Math.round((s.remMinutes / denom) * 100) },
      {
        key: 'awake_in_bed',
        label: '卧床清醒',
        minutes: s.awakeInBedMinutes,
        pct: Math.round((s.awakeInBedMinutes / denom) * 100),
      },
      { key: 'awake', label: '清醒', minutes: s.awakeMinutes, pct: Math.round((s.awakeMinutes / denom) * 100) },
    ];
  });

  const sleepStageAriaLabel = $derived.by(() => {
    if (!sleepDetail) return '暂无睡眠分期明细';
    const bed = formatSleepClock(sleepDetail.bedtime, timezone);
    const wake = formatSleepClock(sleepDetail.wakeTime, timezone);
    const dur = formatSleepMinutes(sleepDetail.totalSleepMinutes);
    if (!sleepDetail.hasStages) {
      return `最近一次睡眠 ${bed} 至 ${wake}，总时长 ${dur}，设备未提供分期明细`;
    }
    const eff = sleepDetail.efficiencyPct !== null ? `睡眠效率 ${sleepDetail.efficiencyPct}%` : '睡眠效率缺失';
    const breakdown = sleepStageRows.map((row) => `${row.label} ${row.minutes} 分钟`).join('，');
    return `最近一次睡眠 ${bed} 至 ${wake}，总时长 ${dur}，${eff}；${breakdown}`;
  });

  const statusBadge = $derived.by(() => {
    if (loading) return { label: '检测中…', tone: 'muted' as const };
    if (!availability) return { label: '不可用', tone: 'muted' as const };
    if (availability.status === 'web_unavailable') return { label: '仅移动端可用', tone: 'muted' as const };
    if (availability.status === 'provider_update_required')
      return { label: '需更新 Health Connect', tone: 'warning' as const };
    if (availability.status === 'unsupported') return { label: '设备不支持', tone: 'muted' as const };
    if (permissions?.status === 'granted') return { label: '已授权', tone: 'primary' as const };
    if (permissions?.status === 'partial') return { label: '部分授权', tone: 'primary' as const };
    if (permissions?.status === 'revoked') return { label: '权限已撤销', tone: 'warning' as const };
    if (permissions?.status === 'denied') return { label: '未授权', tone: 'warning' as const };
    return { label: '未连接', tone: 'muted' as const };
  });

  const platformLabel = $derived(
    availability?.platform === 'ios'
      ? 'Apple HealthKit'
      : availability?.platform === 'android'
        ? 'Android Health Connect'
        : 'Health Connect / HealthKit',
  );

  const canUploadDaily = $derived(
    !!syncSettings?.enabled &&
      !!availability?.available &&
      !!permissions &&
      permissions.granted.some((m) => m !== 'exercise_sessions'),
  );

  async function loadSyncSettings() {
    const token = ++settingsToken;
    syncLoading = true;
    syncError = '';
    try {
      const next = await readHealthSyncSettings(fetcher);
      if (disposed || token !== settingsToken) return;
      syncSettings = next;
    } catch (cause) {
      if (disposed || token !== settingsToken || handleSyncAuth(cause)) return;
      syncError = cause instanceof Error ? cause.message : '无法读取每日汇总上传设置';
    } finally {
      if (!disposed && token === settingsToken) syncLoading = false;
    }
  }

  async function toggleDailyUpload() {
    if (toggleBusy || uploadBusy || deleteBusy || syncLoading || !syncSettings) return;
    const targetEnabled = !syncSettings.enabled;
    const token = ++toggleToken;
    toggleBusy = true;
    syncError = '';
    syncNotice = '';
    try {
      const updated = await updateHealthSyncSettings(targetEnabled, fetcher);
      if (disposed || token !== toggleToken) return;
      syncSettings = updated;
      if (!updated.enabled) timezoneConflicts = [];
      syncNotice = updated.enabled
        ? '已开启每日健康汇总上传（仅在前台手动上传，不上传原始样本或 GPS）。'
        : '已关闭每日健康汇总上传，后续不再向服务端发送数据。';
    } catch (cause) {
      if (disposed || token !== toggleToken || handleSyncAuth(cause)) return;
      syncError = cause instanceof Error ? cause.message : '更新上传开关失败，请重试';
    } finally {
      if (!disposed && token === toggleToken) toggleBusy = false;
    }
  }

  async function fetchTimezoneConflicts(
    attemptedDays: Array<{ summary_date: string; timezone: string }>,
  ): Promise<TimezoneConflictDay[]> {
    if (attemptedDays.length === 0) return [];
    const dates = attemptedDays.map((item) => item.summary_date).sort();
    const incomingByDate = new Map(attemptedDays.map((item) => [item.summary_date, item.timezone]));
    const stored = await readHealthDailySummaries(
      { from: dates[0], to: dates[dates.length - 1], limit: 31 },
      fetcher,
    );
    return stored.items
      .filter((row) => {
        const incomingTz = incomingByDate.get(row.summary_date);
        return incomingTz !== undefined && row.timezone !== incomingTz;
      })
      .map((row) => ({
        id: row.id,
        summary_date: row.summary_date,
        stored_timezone: row.timezone,
        incoming_timezone: incomingByDate.get(row.summary_date) ?? timezone,
      }))
      .sort((a, b) => b.summary_date.localeCompare(a.summary_date));
  }

  async function resolveTimezoneConflicts(
    attemptedDays: Array<{ summary_date: string; timezone: string }>,
    token: number,
    epoch: number,
  ) {
    if (attemptedDays.length === 0) return;
    try {
      const next = await fetchTimezoneConflicts(attemptedDays);
      if (!isUploadAllowed(token, epoch)) return;
      timezoneConflicts = next;
    } catch {
      // Keep the server's 409 message visible even if listing stored days fails.
    }
  }

  async function uploadDailyNow() {
    if (uploadBusy || toggleBusy || deleteBusy || deletingDay !== null || !canUploadDaily || !permissions || !isForegroundNow()) {
      return;
    }
    const token = ++uploadToken;
    const epoch = backgroundEpoch;
    uploadAbortController?.abort();
    const abortController = new AbortController();
    uploadAbortController = abortController;
    uploadBusy = true;
    syncError = '';
    syncNotice = '';
    timezoneConflicts = [];
    let attemptedDays: Array<{ summary_date: string; timezone: string }> = [];
    try {
      const client = resolveClient();
      const metricsToRead = permissions.granted.filter((m) => m !== 'exercise_sessions');
      const daily = await client.readDailyAggregates({ timezone, metrics: metricsToRead });
      if (!isUploadAllowed(token, epoch)) return;
      if (daily.status === 'revoked' || daily.status === 'denied') {
        syncError = daily.message ?? '健康数据权限不足，已停止上传。';
        return;
      }
      if (daily.status === 'error' || daily.status === 'unsupported') {
        syncError = daily.message ?? '无法读取设备每日健康汇总。';
        return;
      }
      if (daily.status === 'empty' || daily.days.length === 0) {
        syncNotice = '近 7 天暂无可上传的每日健康汇总。';
        return;
      }
      attemptedDays = daily.days.map((day) => ({ summary_date: day.summary_date, timezone: day.timezone }));
      lastAttemptedDays = attemptedDays;
      const result = await uploadHealthDailySummaries(daily.days, fetcher, {
        signal: abortController.signal,
        shouldContinue: () => isUploadAllowed(token, epoch),
      });
      if (!isUploadAllowed(token, epoch)) return;
      const refreshed = await readHealthSyncSettings(fetcher);
      if (!isUploadAllowed(token, epoch)) return;
      syncSettings = refreshed;
      timezoneConflicts = [];
      syncNotice = `已同步 ${result.synced_count} 天每日健康汇总（新增 ${result.created_count} 天，更新 ${result.updated_count} 天）。`;
    } catch (cause) {
      if (
        !isUploadAllowed(token, epoch) ||
        (cause instanceof HealthSyncError && cause.code === 'ABORTED') ||
        handleSyncAuth(cause)
      ) {
        return;
      }
      syncError = cause instanceof Error ? cause.message : '上传每日健康汇总失败，请稍后重试';
      if (cause instanceof HealthSyncError && cause.code === 'HEALTH_SYNC_TIMEZONE_CONFLICT') {
        await resolveTimezoneConflicts(attemptedDays, token, epoch);
      }
    } finally {
      if (uploadAbortController === abortController) uploadAbortController = null;
      if (!disposed && token === uploadToken) uploadBusy = false;
    }
  }

  async function deleteConflictDay(item: TimezoneConflictDay) {
    if (deletingDay !== null || deleteBusy || uploadBusy) return;
    const token = ++deleteDayToken;
    deletingDay = item.summary_date;
    syncNotice = '';
    try {
      await deleteHealthDailySummary(item.summary_date, item.id, fetcher);
      if (disposed || token !== deleteDayToken) return;
      timezoneConflicts = timezoneConflicts.filter((entry) => entry.summary_date !== item.summary_date);
      if (timezoneConflicts.length === 0) {
        syncError = '';
      }
      const refreshed = await readHealthSyncSettings(fetcher);
      if (disposed || token !== deleteDayToken) return;
      syncSettings = refreshed;
      syncNotice = `已删除 ${item.summary_date} 的旧时区汇总，可点击上方按钮重新上传。`;
    } catch (cause) {
      if (disposed || token !== deleteDayToken || handleSyncAuth(cause)) return;
      if (
        cause instanceof HealthSyncError &&
        (cause.code === 'HEALTH_SYNC_DAY_STALE' || cause.status === 404)
      ) {
        try {
          const [refreshedConflicts, refreshedSettings] = await Promise.all([
            fetchTimezoneConflicts(lastAttemptedDays),
            readHealthSyncSettings(fetcher),
          ]);
          if (disposed || token !== deleteDayToken) return;
          timezoneConflicts = refreshedConflicts;
          syncSettings = refreshedSettings;
          const stillConflicting = refreshedConflicts.some(
            (entry) => entry.summary_date === item.summary_date,
          );
          if (stillConflicting) {
            syncError = `${item.summary_date} 的云端汇总已被其他操作更新，已刷新冲突列表，请重新确认后再删除。`;
          } else {
            if (refreshedConflicts.length === 0) syncError = '';
            syncNotice = `${item.summary_date} 的旧冲突已消除，可点击上方按钮重新上传。`;
          }
        } catch {
          if (!disposed && token === deleteDayToken) {
            syncError = cause.message;
          }
        }
        return;
      }
      syncError = cause instanceof Error ? cause.message : `删除 ${item.summary_date} 汇总失败，请稍后重试`;
    } finally {
      if (!disposed && token === deleteDayToken) deletingDay = null;
    }
  }

  function openDeleteDialog() {
    if (uploadBusy || toggleBusy || deleteBusy || deletingDay !== null) return;
    deleteError = '';
    deleteDialog?.showModal();
  }

  async function confirmDeleteCloud(disableAfter: boolean) {
    if (deleteBusy) return;
    const token = ++deleteToken;
    deleteBusy = true;
    deleteError = '';
    syncError = '';
    syncNotice = '';
    try {
      const deletedCount = await deleteAllHealthDailySummaries({ disable: disableAfter }, fetcher);
      if (disposed || token !== deleteToken) return;
      const refreshed = await readHealthSyncSettings(fetcher);
      if (disposed || token !== deleteToken) return;
      syncSettings = refreshed;
      timezoneConflicts = [];
      deleteDialog?.close();
      syncNotice = disableAfter
        ? `已删除云端 ${deletedCount} 天健康汇总，并关闭后续上传。`
        : `已删除云端 ${deletedCount} 天健康汇总。`;
    } catch (cause) {
      if (disposed || token !== deleteToken || handleSyncAuth(cause)) return;
      deleteError = cause instanceof Error ? cause.message : '删除云端健康汇总失败，请重试';
    } finally {
      if (!disposed && token === deleteToken) deleteBusy = false;
    }
  }

  async function refreshAll() {
    const token = ++requestToken;
    loading = true;
    summary = null;
    errorMessage = '';
    actionNotice = '';
    try {
      const client = resolveClient();
      const nextAvailability = await client.getAvailability();
      if (disposed || token !== requestToken) return;
      availability = nextAvailability;
      if (!nextAvailability.available) {
        permissions = null;
        summary = null;
        return;
      }
      const nextPerms = await client.checkPermissions();
      if (disposed || token !== requestToken) return;
      permissions = nextPerms;
      if (nextPerms.granted.length > 0) {
        const nextSummary = await client.readSummary({ metrics: nextPerms.granted });
        if (disposed || token !== requestToken) return;
        if (nextSummary.status === 'revoked') {
          summary = null;
          permissions = { ...nextPerms, status: 'revoked', granted: [], revoked: nextPerms.granted };
        } else {
          summary = nextSummary;
        }
      } else {
        summary = null;
      }
    } catch {
      if (!disposed && token === requestToken) {
        errorMessage = '检测设备健康数据状态失败，请稍后重试。';
      }
    } finally {
      if (!disposed && token === requestToken) {
        loading = false;
        lifecycle?.notifyIdle();
      }
    }
  }

  async function authorize() {
    if (busy || !availability?.available) return;
    const token = ++requestToken;
    const epoch = backgroundEpoch;
    busy = true;
    errorMessage = '';
    actionNotice = '';
    try {
      const client = resolveClient();
      const nextPerms = await client.requestPermissions();
      if (disposed || token !== requestToken) return;
      if (epoch !== backgroundEpoch || lifecycle?.hasPending()) {
        summary = null;
        return;
      }
      permissions = nextPerms;
      if (nextPerms.granted.length > 0) {
        const nextSummary = await client.readSummary({ metrics: nextPerms.granted });
        if (disposed || token !== requestToken) return;
        if (epoch !== backgroundEpoch || lifecycle?.hasPending()) {
          summary = null;
          return;
        }
        if (nextSummary.status === 'revoked') {
          summary = null;
          permissions = { ...nextPerms, status: 'revoked', granted: [], revoked: nextPerms.granted };
        } else {
          summary = nextSummary;
          actionNotice =
            nextPerms.status === 'partial'
              ? `已授权 ${nextPerms.granted.length} / ${HEALTH_METRICS.length} 项只读指标。`
              : `已授权全部 ${HEALTH_METRICS.length} 项只读健康指标。`;
        }
      } else {
        summary = null;
      }
    } catch {
      if (!disposed && token === requestToken && epoch === backgroundEpoch && !lifecycle?.hasPending()) {
        errorMessage = '发起健康数据授权失败，请在系统 Health Connect 设置中检查权限。';
      }
    } finally {
      if (!disposed && token === requestToken) {
        busy = false;
        lifecycle?.notifyIdle();
      }
    }
  }

  async function readLatest() {
    if (busy || !availability?.available) return;
    const token = ++requestToken;
    const epoch = backgroundEpoch;
    busy = true;
    errorMessage = '';
    actionNotice = '';
    try {
      const client = resolveClient();
      const nextPerms = await client.checkPermissions();
      if (disposed || token !== requestToken) return;
      if (epoch !== backgroundEpoch || lifecycle?.hasPending()) {
        summary = null;
        return;
      }
      permissions = nextPerms;
      if (nextPerms.granted.length === 0) {
        summary = null;
        return;
      }
      const nextSummary = await client.readSummary({ metrics: nextPerms.granted });
      if (disposed || token !== requestToken) return;
      if (epoch !== backgroundEpoch || lifecycle?.hasPending()) {
        summary = null;
        return;
      }
      if (nextSummary.status === 'revoked') {
        summary = null;
        permissions = { ...nextPerms, status: 'revoked', granted: [], revoked: nextPerms.granted };
      } else {
        summary = nextSummary;
        if (nextSummary.status === 'ok') {
          actionNotice = '已刷新最近 7 天设备健康摘要。';
        }
      }
    } catch {
      if (!disposed && token === requestToken && epoch === backgroundEpoch && !lifecycle?.hasPending()) {
        errorMessage = '读取设备健康数据失败，请稍后重试。';
      }
    } finally {
      if (!disposed && token === requestToken) {
        busy = false;
        lifecycle?.notifyIdle();
      }
    }
  }

  async function openHealthSettings() {
    actionNotice = '';
    const opened = await resolveClient().openSettings();
    if (!disposed && !opened) {
      actionNotice = '无法直接打开系统健康设置，请在系统设置中搜索 Health Connect 手动管理权限。';
    }
  }

  onMount(() => {
    void refreshAll();
    void loadSyncSettings();
    const controller = installForegroundRefresh({
      onForeground: () => {
        if (!toggleBusy && !deleteBusy && deletingDay === null && !syncLoading) {
          void loadSyncSettings();
        }
        if (availability?.status === 'web_unavailable') return;
        return refreshAll();
      },
      onBackground: () => {
        backgroundEpoch++;
        // Only cancel foreground daily-aggregate uploads on background; keep settings/toggle/delete
        // tokens intact so in-flight loads or deletions settle and clear their busy flags cleanly.
        uploadToken++;
        uploadAbortController?.abort();
        uploadAbortController = null;
        if (uploadBusy) uploadBusy = false;
        summary = null;
        if (loading) {
          requestToken++;
          loading = false;
        }
      },
      isBusy: () => loading || busy,
    });
    lifecycle = controller;
    return () => {
      disposed = true;
      requestToken++;
      settingsToken++;
      toggleToken++;
      uploadToken++;
      deleteToken++;
      deleteDayToken++;
      uploadAbortController?.abort();
      uploadAbortController = null;
      lifecycle = null;
      controller.destroy();
    };
  });
</script>

<section
  id="device-health"
  class="settings-editorial-group wide-body group-after-perforation"
  aria-labelledby="device-health-title"
  data-testid="companion-health-panel"
>
  <div class="settings-editorial-lead">
    <h2 id="device-health-title">设备健康数据（只读）</h2>
    <p class="block-hint">
      通过 {platformLabel} 仅以只读方式读取最近 7 天运动与恢复摘要（共 {HEALTH_METRICS.length} 项权限），不写入设备数据。
    </p>
    <div class="health-status">
      <Stamp variant="badge" tone={statusBadge.tone} value={statusBadge.label} testId="health-status-badge" />
    </div>
  </div>

  <div class="settings-editorial-body">
    {#if loading}
      <FeedbackState kind="loading" title="正在检测设备健康数据支持状态…" />
    {:else if errorMessage}
      <FeedbackState kind="error" title={errorMessage}>
        <button type="button" class="button-secondary mt-3" onclick={() => void refreshAll()}>重新检测</button>
      </FeedbackState>
    {:else if availability?.status === 'web_unavailable'}
      <div data-testid="health-web-unavailable">
        <FeedbackState kind="empty" title="请在 RunNote 移动客户端连接设备健康数据">
          <p>Android 端使用 Health Connect 只读读取，后续 iOS 端通过同一接口对接 HealthKit；网页端不访问本机健康库。</p>
        </FeedbackState>
      </div>
    {:else if availability?.status === 'provider_update_required'}
      <div data-testid="health-provider-update">
        <FeedbackState kind="error" title={availability.reason ?? 'Health Connect 需要安装或更新'}>
          <div class="health-actions mt-3">
            <button type="button" class="button-primary" onclick={() => void openHealthSettings()}>
              安装或更新 Health Connect
            </button>
            <button type="button" class="button-secondary" onclick={() => void refreshAll()}>重新检测</button>
          </div>
        </FeedbackState>
      </div>
    {:else if availability?.status === 'unsupported'}
      <div data-testid="health-unsupported">
        <FeedbackState kind="empty" title={availability.reason ?? '当前设备不支持 Health Connect'}>
          <p>升级系统或安装受支持的 Health Connect 服务后即可使用只读读取。</p>
        </FeedbackState>
      </div>
    {:else if availability?.available}
      {#if permissions?.status === 'revoked'}
        <div data-testid="health-revoked">
          <FeedbackState kind="error" title="设备健康数据权限已被撤销">
            <p>你之前授权的只读权限已在系统设置中关闭，RunNote 已停止读取。如需恢复，请重新授权或前往系统设置开启。</p>
            <div class="health-actions mt-3">
              <button type="button" class="button-primary" disabled={busy} onclick={() => void authorize()}>
                {busy ? '申请中…' : '重新授权'}
              </button>
              <button type="button" class="button-secondary" disabled={busy} onclick={() => void openHealthSettings()}>
                打开系统权限设置
              </button>
            </div>
          </FeedbackState>
        </div>
      {:else if permissions?.status === 'denied'}
        <div data-testid="health-denied">
          <FeedbackState kind="error" title="未授予设备健康数据只读权限">
            <p>未授权不影响使用 RunNote 其余功能。如需查看设备健康摘要，可重新申请或前往系统设置开启。</p>
            <div class="health-actions mt-3">
              <button type="button" class="button-primary" disabled={busy} onclick={() => void authorize()}>
                {busy ? '申请中…' : '重新申请授权'}
              </button>
              <button type="button" class="button-secondary" disabled={busy} onclick={() => void openHealthSettings()}>
                打开系统权限设置
              </button>
            </div>
          </FeedbackState>
        </div>
      {:else if permissions?.status === 'not_requested'}
        <div class="health-intro" data-testid="health-not-requested">
          <p class="block-hint">
            只读范围（{HEALTH_METRICS.length} 项）：{HEALTH_METRICS.map((id) => HEALTH_METRIC_LABELS[id]).join(
              '、',
            )}（零写入、零后台读取、不读轨迹/血压/体温）。
          </p>
          <div class="health-actions">
            <button type="button" class="button-primary" disabled={busy} onclick={() => void authorize()}>
              {busy ? '正在请求授权…' : '授权只读健康数据'}
            </button>
          </div>
        </div>
      {:else}
        {#if permissions?.status === 'partial'}
          <p class="block-hint" data-testid="health-partial-note">
            当前已授权 {permissions.granted.length} / {HEALTH_METRICS.length} 项：{permissions.granted
              .map((id) => HEALTH_METRIC_LABELS[id])
              .join('、')}；未授权项已跳过。
          </p>
        {/if}
        {#if summary?.status === 'ok' && (metricItems.length > 0 || recoveryMetricItems.length > 0)}
          {#if metricItems.length > 0}
            <div data-testid="health-summary-metrics">
              <MetricSummary items={metricItems} appearance="receipt" />
            </div>
          {/if}
          {#if recoveryMetricItems.length > 0}
            <div class="health-subsection" data-testid="health-recovery-metrics">
              <h3>恢复与身体指标</h3>
              <MetricSummary items={recoveryMetricItems} appearance="receipt" />
            </div>
          {/if}
        {:else if summary?.status === 'empty'}
          <div data-testid="health-empty">
            <FeedbackState kind="empty" title="最近 7 天暂无可读健康数据">
              <p>已获得只读权限，但设备健康库在当前时间窗口内没有相应记录。如依赖第三方同步工具，请检查其同步状态。</p>
            </FeedbackState>
          </div>
        {:else if summary?.status === 'error'}
          <FeedbackState kind="error" title={summary.message ?? '读取健康数据失败'} />
        {/if}

        {#if sleepGranted && (summary?.status === 'ok' || summary?.status === 'empty')}
          <div class="health-subsection" data-testid="health-sleep-detail">
            <div class="block-title-row">
              <h3>睡眠分期</h3>
              {#if sleepDetail}
                <span class="sleep-meta" data-testid="health-sleep-range">
                  {formatSleepClock(sleepDetail.bedtime, timezone)} – {formatSleepClock(sleepDetail.wakeTime, timezone)}
                  · {formatSleepMinutes(sleepDetail.totalSleepMinutes)}
                  {#if sleepDetail.efficiencyPct !== null}
                    · 效率 {sleepDetail.efficiencyPct}%
                  {/if}
                </span>
              {/if}
            </div>

            {#if sleepDetail && sleepDetail.hasStages}
              <ReceiptSurface variant="well" class="sleep-well">
                <div class="sleep-bar" role="img" aria-label={sleepStageAriaLabel} data-testid="health-sleep-bar">
                  {#each sleepStageRows as row (row.key)}
                    {#if row.minutes > 0}
                      <span class={`sleep-seg seg-${row.key}`} style:flex-grow={row.minutes}></span>
                    {/if}
                  {/each}
                </div>
                <dl class="sleep-legend" data-testid="health-sleep-stages">
                  {#each sleepStageRows as row (row.key)}
                    <div class="sleep-legend-row">
                      <dt>
                        <span class={`sleep-dot seg-${row.key}`} aria-hidden="true"></span>
                        {row.label}
                      </dt>
                      <dd>{row.minutes} <span class="figure-unit">min</span> ({row.pct}%)</dd>
                    </div>
                  {/each}
                </dl>
              </ReceiptSurface>
              <details class="block-details">
                <summary>睡眠分期数据表</summary>
                <table class="sleep-table">
                  <caption>最近一次睡眠分期明细</caption>
                  <thead>
                    <tr>
                      <th scope="col">阶段</th>
                      <th scope="col">时长（分钟）</th>
                      <th scope="col">占比</th>
                    </tr>
                  </thead>
                  <tbody>
                    {#each sleepStageRows as row (row.key)}
                      <tr>
                        <th scope="row">{row.label}</th>
                        <td>{row.minutes}</td>
                        <td>{row.pct}%</td>
                      </tr>
                    {/each}
                  </tbody>
                </table>
              </details>
            {:else if sleepDetail}
              <p class="block-hint" data-testid="health-sleep-partial">
                当前睡眠记录不含分期明细，仅展示总睡眠时长（睡眠效率：—<span class="sr-only">缺失</span>）。
              </p>
            {:else}
              <p class="block-hint" data-testid="health-sleep-empty">
                最近 7 天暂无睡眠记录；如使用第三方健康同步工具，请确认近期同步正常。
              </p>
            {/if}
          </div>
        {/if}

        <div class="health-actions">
          <button type="button" class="button-secondary" disabled={busy} onclick={() => void readLatest()}>
            {busy ? '刷新中…' : '刷新健康数据'}
          </button>
          {#if permissions?.status === 'partial'}
            <button type="button" class="button-secondary" disabled={busy} onclick={() => void authorize()}>
              补充授权
            </button>
          {/if}
          <button type="button" class="button-secondary" disabled={busy} onclick={() => void openHealthSettings()}>
            系统权限设置
          </button>
        </div>
      {/if}
    {/if}

    {#if actionNotice}
      <p class="block-hint" role="status" data-testid="health-action-notice">{actionNotice}</p>
    {/if}

    <div class="health-subsection" data-testid="health-cloud-sync">
      <div class="block-title-row">
        <div class="min-w-0">
          <h3 id="health-sync-label">每日健康汇总上传（可选）</h3>
          <p class="block-hint">
            默认关闭。开启后仅在前台操作时上传每日汇总数值，绝不上传原始采样点、GPS 轨迹或运动会话明细。
          </p>
        </div>
        <button
          type="button"
          role="switch"
          class="rn-switch"
          aria-checked={syncSettings?.enabled ?? false}
          aria-labelledby="health-sync-label"
          disabled={syncLoading || toggleBusy || uploadBusy || deleteBusy || !syncSettings}
          onclick={() => void toggleDailyUpload()}
          data-testid="health-sync-toggle"
        >
          <span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span>
        </button>
      </div>

      {#if syncLoading}
        <p class="block-hint" data-testid="health-sync-loading">正在读取云端汇总状态…</p>
      {:else if syncSettings}
        <p class="settings-status-label" class:on={syncSettings.enabled} data-testid="health-sync-status">
          {syncSettings.enabled ? '已开启' : '已关闭'} · 云端已保存 {syncSettings.stored_days} 天汇总{#if syncSettings.latest_date}（最新
            {syncSettings.latest_date}）{/if}
        </p>
        <div class="health-actions">
          {#if canUploadDaily}
            <button
              type="button"
              class="button-secondary"
              disabled={uploadBusy || toggleBusy || deleteBusy || deletingDay !== null}
              onclick={() => void uploadDailyNow()}
              data-testid="health-sync-upload-btn"
            >
              {uploadBusy ? '上传中…' : '立即上传近 7 天汇总'}
            </button>
          {/if}
          {#if syncSettings.stored_days > 0}
            <button
              type="button"
              class="button-secondary"
              disabled={uploadBusy || toggleBusy || deleteBusy || deletingDay !== null}
              onclick={openDeleteDialog}
              data-testid="health-sync-delete-btn"
            >
              删除云端健康汇总
            </button>
          {/if}
        </div>
        <!-- Also reachable when the 身心健康 page is turned off: the same read-only list as its 设备 tab. -->
        <details class="uploaded-days" bind:open={uploadedOpen} data-testid="health-sync-days">
          <summary>查看已上传的每日汇总</summary>
          {#if uploadedOpen}
            {#key syncSettings}<WellbeingDeviceData {timezone} embedded {onauthrequired} />{/key}
          {/if}
        </details>
      {/if}

      {#if syncNotice}
        <p class="block-hint" role="status" data-testid="health-sync-notice">{syncNotice}</p>
      {/if}
      {#if syncError}
        <FeedbackState kind="error" title={syncError} />
      {/if}
      {#if timezoneConflicts.length > 0}
        <div class="tz-conflict-panel" data-testid="health-sync-tz-conflicts">
          <p class="tz-conflict-title">以下日期存在跨时区冲突，删除对应单日后可重新上传（其他日期不受影响）：</p>
          <ul class="tz-conflict-list">
            {#each timezoneConflicts as item (item.summary_date)}
              <li class="tz-conflict-item" data-testid={`health-sync-conflict-${item.summary_date}`}>
                <span>
                  {item.summary_date}（云端：{item.stored_timezone} → 当前：{item.incoming_timezone}）
                </span>
                <button
                  type="button"
                  class="button-secondary"
                  disabled={deletingDay !== null || deleteBusy || uploadBusy}
                  onclick={() => void deleteConflictDay(item)}
                  data-testid={`health-sync-delete-day-${item.summary_date}`}
                >
                  {deletingDay === item.summary_date ? '删除中…' : '删除该日'}
                </button>
              </li>
            {/each}
          </ul>
        </div>
      {/if}
    </div>

    <details class="block-details">
      <summary>隐私与数据最小化说明</summary>
      <p>
        RunNote 仅读取上述 {HEALTH_METRICS.length} 项只读健康指标用于本机展示，以及在你预览确认后补全单次跑步记录的缺失字段（永不覆盖已有
        GPS 距离或其他既有数值）。绝不向 Health Connect / HealthKit 写入数据，也不读取后台健康数据、运动 GPS
        轨迹、血压或体温。
      </p>
      <p>
        每日健康汇总上传默认关闭；即使开启，服务端也仅保存按日聚合数值，不包含原始采样点或路线，不会公开展示，也不会发送给
        AI 助手或任何第三方。你可以在系统健康设置中随时撤销权限，或在上方随时关闭上传并删除全部云端汇总。
      </p>
    </details>
    <p class="block-hint health-privacy-links" data-testid="health-privacy-links">
      <a class="text-primary underline" href="/privacy">隐私政策</a>
      <span aria-hidden="true">·</span>
      <a class="text-primary underline" href="/privacy#data-deletion" data-testid="health-data-deletion-link">
        账号与数据删除申请
      </a>
    </p>
  </div>
</section>

<dialog
  bind:this={deleteDialog}
  data-glass-overlay
  aria-labelledby="delete-health-sync-title"
  aria-describedby="delete-health-sync-desc"
  data-testid="health-sync-delete-dialog"
  oncancel={(event) => {
    if (deleteBusy) event.preventDefault();
  }}
>
  <h2 id="delete-health-sync-title">删除云端每日健康汇总？</h2>
  <p id="delete-health-sync-desc" class="block-hint mt-2">
    将从 RunNote 服务器永久删除你已上传的 {syncSettings?.stored_days ?? 0} 天每日健康汇总记录。不会影响你设备本机的
    Health Connect 数据或跑步记录。
  </p>
  {#if deleteError}
    <div class="mt-3"><FeedbackState kind="error" title={deleteError} /></div>
  {/if}
  <div class="dialog-buttons">
    <button type="button" class="button-secondary" disabled={deleteBusy} onclick={() => deleteDialog?.close()}>
      取消
    </button>
    <button
      type="button"
      class="button-secondary"
      disabled={deleteBusy}
      onclick={() => void confirmDeleteCloud(false)}
      data-testid="health-sync-confirm-delete-only"
    >
      {deleteBusy ? '删除中…' : '仅删除数据'}
    </button>
    <button
      type="button"
      class="delete-confirm"
      disabled={deleteBusy}
      onclick={() => void confirmDeleteCloud(true)}
      data-testid="health-sync-confirm-delete-disable"
    >
      {deleteBusy ? '处理中…' : '删除并关闭上传'}
    </button>
  </div>
</dialog>

<style>
  .group-after-perforation {
    border-top: 0;
    padding-top: 0;
  }
  .health-status {
    margin-top: var(--space-2);
  }
  .health-intro {
    display: grid;
    gap: var(--space-3);
  }
  .health-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
    align-items: center;
  }
  .uploaded-days > summary {
    padding-block: var(--space-2);
    color: var(--primary);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    cursor: pointer;
  }
  .uploaded-days > summary:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .uploaded-days[open] > summary {
    margin-bottom: var(--space-2);
  }
  .health-subsection {
    display: grid;
    gap: var(--space-3);
    padding-top: var(--space-4);
    border-top: 1px solid var(--border);
    min-width: 0;
  }
  .health-subsection :global(.sleep-well) {
    display: grid;
    gap: var(--space-3);
  }
  .health-subsection h3 {
    margin: 0;
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .sleep-meta {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    color: var(--muted-foreground);
  }
  .sleep-bar {
    display: flex;
    gap: 2px;
    height: 0.75rem;
    border-radius: var(--radius-sheet);
    overflow: hidden;
    background: var(--muted);
  }
  .sleep-seg {
    min-width: 2px;
  }
  .seg-deep {
    background: var(--well-sleep-quality);
  }
  .seg-light {
    background: var(--well-sleep);
  }
  .seg-rem {
    background: var(--well-mood);
  }
  .seg-awake_in_bed {
    background: var(--well-energy);
  }
  .seg-awake {
    background: var(--well-anxiety);
  }
  .sleep-legend {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(10rem, 1fr));
    gap: var(--space-2) var(--space-4);
    margin: 0;
  }
  .sleep-legend-row {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .sleep-legend-row dt {
    display: inline-flex;
    align-items: center;
    gap: var(--space-2);
    color: var(--muted-foreground);
  }
  .sleep-legend-row dd {
    margin: 0;
    font-weight: var(--weight-semibold);
  }
  .sleep-dot {
    width: 0.5rem;
    height: 0.5rem;
    border-radius: var(--radius-pill);
    flex-shrink: 0;
  }
  .sleep-table {
    width: 100%;
    margin-top: var(--space-2);
    border-collapse: collapse;
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
    text-align: left;
  }
  .sleep-table caption {
    text-align: left;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    margin-bottom: var(--space-1);
  }
  .sleep-table th,
  .sleep-table td {
    padding: var(--space-2) var(--space-3) var(--space-2) 0;
    border-top: 1px solid var(--border);
  }
  .health-privacy-links {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
  }
  .tz-conflict-panel {
    display: grid;
    gap: var(--space-2);
    padding: var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
    background: var(--receipt-well);
  }
  .tz-conflict-title {
    margin: 0;
    font-size: var(--text-small);
    color: var(--foreground);
  }
  .tz-conflict-list {
    list-style: none;
    margin: 0;
    padding: 0;
    display: grid;
    gap: var(--space-2);
  }
  .tz-conflict-item {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    padding-top: var(--space-2);
    border-top: 1px solid var(--border);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  dialog {
    margin: auto;
    width: min(28rem, calc(100% - 2rem));
    max-height: calc(100svh - 2rem);
    overflow-y: auto;
    padding: var(--space-6);
    border: 1px solid var(--border);
    border-radius: var(--radius-card);
    background: var(--surface);
    color: var(--foreground);
  }
  dialog::backdrop {
    background: var(--surface-backdrop);
  }
  dialog h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
  }
  .dialog-buttons {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: flex-end;
    gap: var(--space-2);
    margin-top: var(--space-6);
  }
  .delete-confirm {
    min-height: 2.75rem;
    padding: 0.625rem 1rem;
    border-radius: var(--radius-control);
    background: var(--error);
    color: white;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
</style>
