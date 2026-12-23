<script lang="ts">
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  const view = useViewContext();
  const fetch = view.fetch;
  const readActivities = view.bind(scoped_readActivities, 0);
  const readActivity = view.bind(scoped_readActivity, 1);
  const uploadGpx = view.bind(scoped_uploadGpx, 1);
  const uploadTcx = view.bind(scoped_uploadTcx, 1);
  const deleteActivities = view.bind(scoped_deleteActivities, 1);

  import MoreMenu from '#lib/components/MoreMenu.svelte';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import ActivityTimeline from '#lib/components/ActivityTimeline.svelte';
  import ActivityPreview from '#lib/components/ActivityPreview.svelte';
  import RoutePosterDialog from '#lib/components/RoutePosterDialog.svelte';
  import { page } from '$app/state';
  import { onMount, tick } from 'svelte';
  import { goto, snapshot } from '$app/navigation';
  import ActivityEditor from '#lib/components/ActivityEditor.svelte';
  import MifitnessImport from '#lib/components/MifitnessImport.svelte';
  import ImportBatchPanel from '#lib/components/ImportBatchPanel.svelte';
  import {
    createItems,
    detectBatchFormat,
    detectLocalTime,
    runImportQueue,
    type ImportItem,
  } from '#lib/import-queue.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    ActivityError,
    deleteActivities as scoped_deleteActivities,
    readActivities as scoped_readActivities,
    readActivity as scoped_readActivity,
    uploadGpx as scoped_uploadGpx,
    uploadTcx as scoped_uploadTcx,
    warningLabel,
    type Activity,
    type ActivityList,
  } from '#lib/api/activities.ts';
  import {
    buildCacheNamespace,
    clearPrivateOfflineCache,
    readCachedActivityPage,
    upsertCachedActivities,
  } from '#lib/offline-cache.ts';
  const cacheNamespace = $derived(buildCacheNamespace(page.data.user?.id, view.manage ? 'owner' : view.href('/')));
  let showingCachedList = $state(false);
  let cachedListSavedAt = $state<number | null>(null);
  const isNetworkFailure = (cause: unknown) =>
    (typeof navigator !== 'undefined' && navigator.onLine === false) ||
    (cause instanceof ActivityError && cause.code === 'NETWORK_ERROR');
  let records = $state<ActivityList | null>(null),
    loading = $state(true),
    busy = $state(false),
    mounted = $state(false),
    disposed = false;
  let message = $state(''),
    cancelNotice = $state(''),
    listMessage = $state(''),
    duplicateId = $state<string | null>(null),
    successId = $state<string | null>(null),
    warnings = $state<string[]>([]);
  const DEFAULT_TIME_MODE = 'local';
  let importFormat = $state<'gpx' | 'tcx'>('gpx'),
    timeMode = $state(DEFAULT_TIME_MODE),
    timeHint = $state('');
  let fileInput = $state<HTMLInputElement>(null!),
    picked = $state<File | null>(null),
    dragging = $state(false),
    pageDragging = $state(false),
    dragDepth = 0,
    title = $state(''),
    timezone = $state(''),
    activityDate = $state('');
  let pickedFiles = $state<File[]>([]),
    batchItems = $state<ImportItem[]>([]),
    batchRunning = $state(false);
  let batchController: AbortController | undefined,
    timeRequest = 0;
  const multi = $derived(pickedFiles.length > 1);
  let selected = $state<string[]>([]),
    editActivity = $state<Activity | null>(null),
    deleteIds = $state<string[]>([]);
  let editMode = $state(false);
  let editButton = $state<HTMLButtonElement>();
  let moreMenu = $state<ReturnType<typeof MoreMenu>>();
  let posterDialog = $state<ReturnType<typeof RoutePosterDialog>>();
  // Desktop shows a second pane with the chosen record's map and details; narrower screens keep the timeline alone and open the detail page.
  let wide = $state(false),
    importOpen = $state(false),
    currentId = $state<string | null>(null);
  let saving = $state(false),
    deleting = $state(false),
    deleteError = $state(''),
    lastOffset = $state(0);
  let editDialog = $state<HTMLDialogElement>(null!),
    deleteDialog = $state<HTMLDialogElement>(null!),
    recordsHeading: HTMLHeadingElement;
  let returnFocus: HTMLElement | null = null;
  let listRequest = 0;
  snapshot({
    capture: () => lastOffset,
    restore: (offset) => {
      lastOffset = offset;
      if (mounted && !disposed) void load(offset);
    },
  });
  const managing = $derived(saving || deleting);
  let mifitnessBusy = $state(false);
  const controlsBusy = $derived(busy || managing || mifitnessBusy);
  const allSelected = $derived(!!records?.items.length && selected.length === records.items.length);
  const currentActivity = $derived(records?.items.find((item) => item.id === currentId) ?? null);
  const totalPages = $derived(records ? Math.max(1, Math.ceil(records.total / 20)) : 1);
  const currentPage = $derived(records ? Math.floor(records.offset / 20) + 1 : 1);
  const headerMeta = $derived.by(() => {
    if (loading) return '正在读取…';
    if (!records) return listMessage ? '读取失败' : '—';
    return [
      `${records.total} 次`,
      totalPages > 1 ? `第 ${currentPage} / ${totalPages} 页` : '',
      showingCachedList ? '离线缓存' : '',
    ]
      .filter(Boolean)
      .join(' · ');
  });
  function syncCurrent(list: ActivityList) {
    const url = new URL(window.location.href);
    const wanted = url.searchParams.get('id') ?? currentId;
    if (url.search) {
      void goto(url.pathname, { state: page.state, shallow: true, replace: true }).catch(() => {});
    }
    currentId = list.items.find((item) => item.id === wanted)?.id ?? list.items[0]?.id ?? null;
  }
  function openRecord(activity: Activity, event: MouseEvent) {
    if (
      !wide ||
      event.defaultPrevented ||
      event.button !== 0 ||
      event.metaKey ||
      event.ctrlKey ||
      event.shiftKey ||
      event.altKey
    )
      return;
    event.preventDefault();
    currentId = activity.id;
  }
  function moveCurrent(event: KeyboardEvent) {
    if (
      !wide ||
      !records ||
      (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') ||
      !(event.target instanceof Element) ||
      !event.target.closest('.card-link')
    )
      return;
    const index = records.items.findIndex((item) => item.id === currentId),
      next = records.items[index + (event.key === 'ArrowDown' ? 1 : -1)];
    if (!next) return;
    event.preventDefault();
    currentId = next.id;
    void tick().then(() => document.querySelector<HTMLElement>(`.card-link[data-activity-id="${next.id}"]`)?.focus());
  }
  // Keep the import area open whenever something is going on or has something to say.
  $effect(() => {
    if (view.manage && records?.total === 0) importOpen = true;
  });
  $effect(() => {
    if (busy || batchRunning || mifitnessBusy || message || successId || warnings.length || batchItems.length)
      importOpen = true;
  });
  function toggleEditMode() {
    if (!view.manage || controlsBusy || loading) return;
    selected = [];
    editMode = !editMode;
  }
  // On phones 编辑 sits in the "⋯" menu and 完成 takes its place in the header, so focus moves between the two.
  async function switchEditMode() {
    moreMenu?.close();
    toggleEditMode();
    await tick();
    if (disposed) return;
    if (editButton?.offsetParent) editButton.focus();
    else moreMenu?.focus();
  }
  function select(id: string, checked: boolean) {
    if (controlsBusy || !editMode) return;
    selected = checked ? [...new Set([...selected, id])] : selected.filter((value) => value !== id);
  }
  function formatSize(bytes: number) {
    return bytes >= 1048576 ? `${(bytes / 1048576).toFixed(1)} MiB` : `${Math.max(1, Math.round(bytes / 1024))} KiB`;
  }
  function pickChanged() {
    cancelNotice = '';
    pickedFiles = Array.from(fileInput.files ?? []);
    picked = pickedFiles[0] ?? null;
    batchItems = [];
    if (pickedFiles.length > 1) {
      const detected = detectBatchFormat(pickedFiles);
      if (detected.ok) {
        importFormat = detected.format;
        message = '';
      } else message = detected.message;
    } else {
      const extension = picked?.name.split('.').at(-1)?.toLowerCase();
      if (extension === 'tcx' || extension === 'gpx') importFormat = extension;
    }
    timeMode = DEFAULT_TIME_MODE;
    timeHint = '';
    const files = pickedFiles,
      request = ++timeRequest;
    void detectLocalTime(files).then((signal) => {
      if (disposed || request !== timeRequest || !signal) return;
      timeMode = 'local';
      timeHint =
        signal === 'creator'
          ? '检测到小米运动健康导出文件，默认按当地时间解释。如时间本来就带正确偏移，请改选“遵守文件时区”。'
          : '文件结束时间晚于当前时刻，默认按当地时间解释。如时间本来就带正确偏移，请改选“遵守文件时区”。';
    });
  }
  function clearPageDrag() {
    pageDragging = false;
    dragDepth = 0;
  }
  function dropFile(event: DragEvent) {
    event.preventDefault();
    event.stopPropagation();
    dragging = false;
    clearPageDrag();
    const files = event.dataTransfer?.files;
    if (controlsBusy || !mounted || !files?.length) return;
    fileInput.files = files;
    pickChanged();
  }
  const hasDraggedFiles = (event: DragEvent) =>
    Array.from(event.dataTransfer?.types ?? []).includes('Files');
  function pageDragEnter(event: DragEvent) {
    if (!view.manage || controlsBusy || !mounted || !hasDraggedFiles(event)) return;
    dragDepth += 1;
    pageDragging = true;
  }
  function pageDragOver(event: DragEvent) {
    if (!view.manage || controlsBusy || !mounted || !hasDraggedFiles(event)) return;
    event.preventDefault();
    pageDragging = true;
  }
  function pageDragLeave(event: DragEvent) {
    if (!pageDragging || !hasDraggedFiles(event)) return;
    dragDepth = Math.max(0, dragDepth - 1);
    if (dragDepth === 0) pageDragging = false;
  }
  function pageDrop(event: DragEvent) {
    if (!view.manage || controlsBusy || !mounted || !hasDraggedFiles(event)) return;
    event.preventDefault();
    clearPageDrag();
    const files = event.dataTransfer?.files;
    if (!files?.length) return;
    importOpen = true;
    fileInput.files = files;
    pickChanged();
  }
  function rememberFocus() {
    returnFocus = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  }
  async function restoreFocus() {
    await tick();
    if (returnFocus?.isConnected) returnFocus.focus();
    else recordsHeading?.focus();
  }
  async function edit(activity: Activity) {
    if (controlsBusy) return;
    rememberFocus();
    try {
      const value = await readActivity(activity.id, fetch, true);
      if (disposed) return;
      editActivity = value;
    } catch (cause) {
      if (!disposed) fail(cause, 'list');
      return;
    }
    await tick();
    if (!disposed) editDialog.showModal();
  }
  function cancelEdit() {
    if (saving) return;
    editDialog.close();
    editActivity = null;
    void restoreFocus();
  }
  function updated(value: Activity) {
    window.dispatchEvent(new CustomEvent('runnote-activities-changed'));
    if (records) records = { ...records, items: records.items.map((item) => (item.id === value.id ? value : item)) };
    saving = false;
    cancelEdit();
  }
  function confirmDelete(ids: string[]) {
    if (controlsBusy || !ids.length) return;
    rememberFocus();
    deleteIds = [...ids];
    deleteError = '';
    deleteDialog.showModal();
  }
  function cancelDelete() {
    if (deleting) return;
    deleteDialog.close();
    deleteIds = [];
    deleteError = '';
    void restoreFocus();
  }
  async function remove() {
    if (controlsBusy || !deleteIds.length) return;
    deleting = true;
    deleteError = '';
    try {
      await deleteActivities(deleteIds);
      window.dispatchEvent(new CustomEvent('runnote-activities-changed'));
      if (disposed) return;
    } catch (cause) {
      if (!disposed) {
        if (cause instanceof ActivityError && cause.status === 401)
          redirectToLogin('expired');
        deleteError = cause instanceof Error ? cause.message : '删除失败，请重试';
        deleting = false;
      }
      return;
    }
    // The mutation succeeded. A subsequent list failure must only retry the read.
    deleteDialog.close();
    deleteIds = [];
    selected = [];
    await load(lastOffset);
    if (!disposed) {
      deleting = false;
      void restoreFocus();
    }
  }

  function fail(cause: unknown, target: 'upload' | 'list' = 'upload') {
    if (cause instanceof ActivityError && cause.status === 401) {
      records = null;
      message = '';
      listMessage = '';
      duplicateId = null;
      successId = null;
      warnings = [];
      void clearPrivateOfflineCache();
      redirectToLogin('expired');
      return;
    }
    const text = cause instanceof Error ? cause.message : '请求失败，请重试';
    if (target === 'list') listMessage = text;
    else {
      message = text;
      duplicateId = cause instanceof ActivityError ? cause.existingActivityId : null;
    }
  }
  async function load(offset = 0) {
    const request = ++listRequest;
    lastOffset = offset;
    selected = [];
    loading = true;
    records = null;
    listMessage = '';
    showingCachedList = false;
    cachedListSavedAt = null;
    const ns = cacheNamespace;
    try {
      let result = await readActivities(fetch, offset);
      if (disposed || request !== listRequest) return;
      if (!result.items.length && offset > 0) {
        const clamped = Math.max(0, Math.floor((result.total - 1) / 20) * 20);
        lastOffset = clamped;
        result = await readActivities(fetch, clamped);
      }
      if (!disposed && request === listRequest) {
        records = result;
        syncCurrent(result);
        if (!result.items.length) editMode = false;
        if (result.items.length > 0) {
          void upsertCachedActivities(ns, result.items);
        }
      }
    } catch (cause) {
      if (disposed || request !== listRequest) return;
      if (isNetworkFailure(cause)) {
        const cached = await readCachedActivityPage(ns, offset, 20);
        if (disposed || request !== listRequest) return;
        if (cached) {
          records = cached.list;
          showingCachedList = true;
          cachedListSavedAt = cached.savedAt;
          editMode = false;
          syncCurrent(cached.list);
          return;
        }
      }
      fail(cause, 'list');
    } finally {
      if (!disposed && request === listRequest) loading = false;
    }
  }
  async function runBatch(retry = false) {
    const detected = detectBatchFormat(retry ? batchItems.map((item) => item.file) : pickedFiles);
    if (!detected.ok) {
      message = detected.message;
      return;
    }
    const format = detected.format,
      mode = timeMode,
      zone = timezone.trim();
    const upload = format === 'tcx' ? uploadTcx : uploadGpx;
    const items = retry
      ? batchItems.map((item) =>
          item.status === 'failed' ? { ...item, status: 'pending' as const, message: '' } : item,
        )
      : createItems(pickedFiles);
    batchController = new AbortController();
    busy = true;
    batchRunning = true;
    batchItems = items;
    let authExpired = false;
    try {
      const outcome = await runImportQueue(items, {
        signal: batchController.signal,
        onupdate: (next) => {
          if (!disposed) batchItems = next;
        },
        importOne: async (file) => {
          const form = new FormData();
          form.append('file', file);
          if (zone) form.append('timezone', zone);
          form.append('time_mode', mode);
          const result = await upload(form);
          return { warnings: result.warnings };
        },
      });
      authExpired = outcome.authExpired;
    } finally {
      if (!disposed) {
        busy = false;
        batchRunning = false;
      }
    }
    if (disposed) return;
    // One refresh for the whole batch instead of one per file.
    window.dispatchEvent(new CustomEvent('runnote-activities-changed'));
    if (authExpired) {
      fail(new ActivityError('登录已过期，请重新登录', 401, 'AUTH_REQUIRED'));
      return;
    }
    fileInput.value = '';
    picked = null;
    pickedFiles = [];
    await load();
  }
  async function submit(event: SubmitEvent) {
    event.preventDefault();
    if (controlsBusy || !mounted) return;
    message = '';
    duplicateId = null;
    successId = null;
    warnings = [];
    if (pickedFiles.length > 1) {
      await runBatch();
      return;
    }
    const file = fileInput.files?.[0];
    if (!file || fileInput.files?.length !== 1) {
      message = '请选择一个 GPX 或 TCX 文件';
      return;
    }
    if (file.size > 10 * 1024 * 1024) {
      message = '轨迹文件不能超过 10 MiB';
      return;
    }
    const form = new FormData();
    form.append('file', file);
    if (title.trim()) form.append('title', title.trim());
    if (timezone.trim()) form.append('timezone', timezone.trim());
    if (activityDate) form.append('activity_date', activityDate);
    form.append('time_mode', timeMode);
    busy = true;
    try {
      const result = await (importFormat === 'tcx' ? uploadTcx(form) : uploadGpx(form));
      window.dispatchEvent(new CustomEvent('runnote-activities-changed'));
      if (disposed) return;
      successId = result.activity.id;
      warnings = result.warnings;
      fileInput.value = '';
      picked = null;
      title = '';
      activityDate = '';
      timeMode = DEFAULT_TIME_MODE;
      timeHint = '';
      await load();
    } catch (cause) {
      if (!disposed) fail(cause);
    } finally {
      if (!disposed) busy = false;
    }
  }
  onMount(() => {
    mounted = true;
    void load(lastOffset);
    const media = window.matchMedia('(min-width: 1024px)');
    const update = () => {
      wide = media.matches;
    };
    update();
    media.addEventListener('change', update);
    return () => {
      disposed = true;
      ++listRequest;
      batchController?.abort();
      media.removeEventListener('change', update);
    };
  });
</script>

<svelte:head><title>{pageTitle('跑步记录', page.data.site)}</title></svelte:head>
<!-- Receipt-first Run Ledger (brand.md §2, §6.7): continuous paper sheet on desk, ticket cap header,
     perforated section rules, dot-leader ledger rows, and serrated bottom edge. -->
{#snippet colophonFooter()}
  {#if records}
    <div class="receipt-colophon" data-testid="activities-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>跑步档案</span>
        <span>
          {records.total.toLocaleString('zh-CN')} 次{totalPages > 1 ? ` · 第 ${currentPage}/${totalPages} 页` : ''}
        </span>
      </div>
    </div>
  {/if}
{/snippet}

<div
  class="editorial-page activities-page receipt-activities"
  role="presentation"
  ondragenter={pageDragEnter}
  ondragover={pageDragOver}
  ondragleave={pageDragLeave}
  ondragend={clearPageDrag}
  ondrop={pageDrop}
>
  <ReceiptSurface variant="sheet" serrated punched testId="activities-receipt" footer={records ? colophonFooter : undefined}>
    {#snippet header()}
      <PageHeader title="跑步记录" meta={headerMeta}>
        {#snippet actions()}
          {#if view.manage}<a
              class="button-primary"
              href={view.href('/activities/record')}
              data-testid="activities-record-link">记录跑步</a
            ><a class="button-secondary wide-action" href={view.href('/activities/strength')} data-testid="activities-strength-link"
              >力量训练</a
            ><button
              type="button"
              class="button-secondary import-toggle"
              aria-expanded={importOpen}
              aria-controls="import-region"
              onclick={() => {
                importOpen = !importOpen;
              }}
              >导入轨迹<svg
                class="import-chevron"
                viewBox="0 0 24 24"
                width="16"
                height="16"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"><path d="m6 9 6 6 6-6" /></svg
              ></button
            ><button
              type="button"
              class="button-secondary"
              class:wide-action={!editMode}
              aria-pressed={editMode}
              disabled={controlsBusy || loading || !records?.items.length}
              bind:this={editButton}
              onclick={switchEditMode}>{editMode ? '完成' : '编辑'}</button
            >{/if}<RoutePosterDialog bind:this={posterDialog} onclosed={() => moreMenu?.focus()} />
          {#if view.manage}<MoreMenu bind:this={moreMenu} class={editMode ? 'phone-more is-editing' : 'phone-more'}>
              <a class="rn-menu-option" href={view.href('/activities/strength')}>力量训练</a>
              <button
                type="button"
                class="rn-menu-option"
                disabled={controlsBusy || loading || !records?.items.length}
                onclick={switchEditMode}>编辑记录</button
              >
              <button
                type="button"
                class="rn-menu-option"
                onclick={() => {
                  moreMenu?.close();
                  posterDialog?.openFromMenu();
                }}>生成分享图</button
              >
            </MoreMenu>{/if}
        {/snippet}
      </PageHeader>
    {/snippet}

    <section class="records-section" aria-labelledby="records-title">
      <div class="records-strip" data-dragging={pageDragging ? 'true' : 'false'}>
        <div class="records-heading-row">
          <h2 bind:this={recordsHeading} tabindex="-1" id="records-title" class="records-heading">
            我的活动{records ? `（${records.total}）` : ''}
          </h2>
          {#if editMode}<Stamp variant="badge" tone="primary" value="编辑模式" testId="edit-mode-stamp" />{/if}
          {#if showingCachedList}<Stamp variant="badge" tone="warning" value="离线缓存" testId="cached-mode-stamp" />{/if}
        </div>
        {#if view.manage}<p class="import-drop-hint">
            <svg
              viewBox="0 0 24 24"
              width="16"
              height="16"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"
              ><path d="M12 16V4m0 0L7.5 8.5M12 4l4.5 4.5M5 15v3a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-3" /></svg
            ><span>GPX / TCX 拖到页面任意位置即可导入；Mi Fitness 汇总 JSON 在「导入轨迹」中选择。</span>
          </p>{/if}
      </div>
      {#if view.manage}<div id="import-region" class="import-fold" class:open={importOpen} inert={!importOpen}>
          <div class="import-fold-inner">
            <ReceiptSurface variant="well" class="import-well">
              <section class="import-card" aria-labelledby="import-title">
                <div class="import-head">
                  <h2 id="import-title">导入 GPX / TCX</h2>
                  <span id="gpx-help" class="import-note">导入后记录与完整轨迹公开展示，私人备注和源文件不公开</span>
                </div>
          <form method="POST" enctype="multipart/form-data" onsubmit={submit} aria-busy={busy}>
            <div class="upload-primary">
              <label
                class="file-pick"
                data-filled={picked ? 'true' : 'false'}
                data-dragging={dragging}
                ondragover={(event) => {
                  event.preventDefault();
                  if (!controlsBusy && mounted) dragging = true;
                }}
                ondragleave={() => {
                  dragging = false;
                }}
                ondrop={dropFile}
              >
                <svg
                  viewBox="0 0 24 24"
                  width="20"
                  height="20"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="1.8"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                  ><path d="M12 16V4m0 0L7.5 8.5M12 4l4.5 4.5M5 15v3a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-3" /></svg
                >
                <input
                  bind:this={fileInput}
                  class="sr-only"
                  type="file"
                  name="file"
                  multiple
                  onchange={pickChanged}
                  oncancel={() => {
                    cancelNotice = '已取消选择文件。';
                  }}
                  accept=".gpx,.tcx,application/gpx+xml,application/xml,text/xml"
                  required
                  disabled={controlsBusy || !mounted}
                  aria-describedby="gpx-help"
                />
                <span class="file-pick-text">
                  {#if multi}<span class="file-pick-title">已选择 {pickedFiles.length} 个文件</span><span
                      class="file-pick-hint"
                      >{formatSize(pickedFiles.reduce((sum, f) => sum + f.size, 0))} · 依次导入，点击或拖入可更换</span
                    >
                  {:else if picked}<span class="file-pick-title">{picked.name}</span><span class="file-pick-hint"
                      >{formatSize(picked.size)} · 点击或拖入可更换</span
                    >
                  {:else}<span class="file-pick-title">选择或拖入轨迹文件</span><span class="file-pick-hint"
                      >GPX / TCX · 可多选，单个最大 10 MiB</span
                    >{/if}
                </span>
                {#if picked}<span class="file-pick-tag">{importFormat.toUpperCase()}</span>{/if}
              </label>
              <button
                disabled={controlsBusy || !mounted}
                class="button-primary"
                >{busy
                  ? batchRunning
                    ? '正在批量导入…'
                    : '正在解析与保存…'
                  : multi
                    ? `导入 ${pickedFiles.length} 个 ${importFormat.toUpperCase()}`
                    : `导入 ${importFormat.toUpperCase()}`}</button
              >
            </div>
            <div class="import-meta">
              <label class="import-format text-sm font-medium"
                >文件格式<select
                  aria-label="文件格式"
                  bind:value={importFormat}
                  onchange={() => {
                    timeMode = DEFAULT_TIME_MODE;
                    timeHint = '';
                  }}
                  disabled={controlsBusy || !mounted || multi}
                  class="import-select"
                  ><option value="gpx">GPX</option><option value="tcx">TCX</option></select
                ></label
              >
              <label class="import-time text-sm font-medium"
                >时间解释<select
                  aria-label="时间解释"
                  bind:value={timeMode}
                  disabled={controlsBusy || !mounted}
                  aria-describedby="import-time-help"
                  class="import-select"
                  ><option value="local">按当地时间解释（默认，修正误标 UTC）</option><option value="absolute"
                    >遵守文件时区（时间带正确偏移时选）</option
                  ></select
                ></label
              >
            </div>
            <p id="import-time-help" class="import-help">
              默认忽略文件里的 Z/偏移，把写的钟点当作账户时区或下方指定时区的当地时间。例如文件写
              16:15Z，实际是北京时间下午 16:15。如果文件时间带有正确的偏移（如 +08:00），请改选“遵守文件时区”。{#if timeHint}<strong
                  data-testid="import-time-hint"
                >
                  {timeHint}</strong
                >{/if}
            </p>
            <details class="import-options">
              <summary>补充导入信息</summary>
              <div class="mt-3 grid gap-3 sm:grid-cols-2">
                <label class="text-sm"
                  >标题（可选）<input
                    bind:value={title}
                    name="title"
                    maxlength="120"
                    disabled={controlsBusy || !mounted || multi}
                    class="import-input"
                    placeholder="例如：周末晨跑"
                  /></label
                >
                <label class="text-sm"
                  >时区（可选）<input
                    bind:value={timezone}
                    name="timezone"
                    disabled={controlsBusy || !mounted}
                    class="import-input"
                    placeholder="例如：Asia/Shanghai"
                  /></label
                >
                <label class="text-sm"
                  >补录日期（可选）<input
                    bind:value={activityDate}
                    name="activity_date"
                    type="date"
                    disabled={controlsBusy || !mounted || multi}
                    aria-describedby="import-date-help"
                    class="import-input"
                  /></label
                >
                {#if multi}<p class="import-help sm:col-span-2">
                    批量导入时标题和补录日期不可用，沿用文件里的信息；时区仍会应用到每个文件。
                  </p>{/if}
                <p id="import-date-help" class="import-help self-end">
                  未指定时区时使用账户时区。缺失时间的轨迹可补录日期；日期与轨迹时间冲突时会提示。
                </p>
              </div>
            </details>
          </form>
          {#if busy && !batchRunning}<div class="mt-4">
              <FeedbackState kind="loading" title="正在上传、解析并保存"
                ><p>较大文件可能需要数十秒，请勿重复提交。</p></FeedbackState
              >
            </div>{/if}
          {#if batchItems.length}<ImportBatchPanel
              items={batchItems}
              running={batchRunning}
              onstop={() => batchController?.abort()}
              onretry={() => void runBatch(true)}
            />{/if}
          {#if cancelNotice && !busy && !message && !successId && !batchItems.length}<p
              class="mt-4"
              role="status"
              data-testid="import-cancel-notice"
            >
              {cancelNotice}
            </p>{/if}
          {#if message}<div class="mt-4">
              <FeedbackState kind="error" title={message}
                >{#if duplicateId}<a href={view.href(`/activities/${duplicateId}`)} class="text-primary underline"
                    >查看已有活动</a
                  >{:else}<p>可以重试当前文件；若格式有误，请选择修正后的 GPX 或 TCX。</p>{/if}</FeedbackState
              >
            </div>{/if}
          {#if successId}<div class="mt-4">
              <FeedbackState kind="success" title="导入成功。"
                ><a href={view.href(`/activities/${successId}`)} class="text-primary underline">查看活动与路线</a><span
                  aria-hidden="true"
                >
                  ·
                </span><a href={view.href('/activities/wall')} class="text-primary underline"
                  >足迹卡片已生成，查看足迹墙</a
                ></FeedbackState
              >
            </div>{/if}
          {#if warnings.length}<div class="import-warnings status-strip">
              <p class="font-medium">导入完成，部分数据需要留意</p>
              <ul class="mt-2 list-inside list-disc text-sm">
                {#each warnings as warning}<li>{warningLabel(warning)}</li>{/each}
              </ul>
            </div>{/if}
        </section>
        <MifitnessImport
          disabled={busy || managing}
          ondrophandled={clearPageDrag}
          onbusy={(value) => {
            mifitnessBusy = value;
          }}
            onimported={() => {
              window.dispatchEvent(new CustomEvent('runnote-activities-changed'));
              void load();
            }}
            onauthrequired={(cause) => fail(cause)}
          />
            </ReceiptSurface>
          </div>
        </div>{/if}
  {#if loading}<div class="page-loading mt-4"><PageSkeleton title="正在读取活动…" /></div>
  {:else if records}
    <div class="content-reveal">
      {#if showingCachedList}<div class="mt-4" data-testid="activities-offline-cache-notice">
          <FeedbackState
            kind="empty"
            title={`离线缓存视图 · 已缓存 ${records.total} 条记录${cachedListSavedAt ? `（同步于 ${new Intl.DateTimeFormat('zh-CN', { timeZone: page.data.showcase?.timezone ?? 'Asia/Shanghai', month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit' }).format(new Date(cachedListSavedAt))}）` : ''}`}
          >
            <p>离线时仅供只读查看，编辑与导入需联网后进行。</p>
            <button type="button" class="button-secondary mt-3" onclick={() => void load(lastOffset)}>重新同步列表</button>
          </FeedbackState>
        </div>{/if}
      {#if !records.items.length}<div class="mt-4">
          <FeedbackState kind="empty" title="暂无跑步记录。"
            ><p>
              {view.manage ? '选择上方文件并导入，开始积累跑步记录。' : '这里将展示站主的运动记录。'}
            </p></FeedbackState
          >
        </div>
      {:else}
        {#if editMode}<div class="selection-toolbar" aria-label="批量管理记录">
            <label
              ><input
                type="checkbox"
                aria-label="全选本页"
                checked={allSelected}
                indeterminate={selected.length > 0 && !allSelected}
                disabled={controlsBusy}
                onchange={(event) =>
                  (selected = event.currentTarget.checked ? records!.items.map((item) => item.id) : [])}
              />全选本页</label
            >
            <span class="selected-count" aria-live="polite">已选 {selected.length} 条</span>
            <button
              type="button"
              class="button-secondary"
              disabled={!selected.length || controlsBusy}
              onclick={() => (selected = [])}>清除选择</button
            >
            <button
              type="button"
              class="button-secondary delete-button"
              disabled={!selected.length || controlsBusy}
              onclick={() => confirmDelete(selected)}>删除所选</button
            >
          </div>{/if}
        <div class="records-layout" class:two-pane={wide && currentActivity} class:is-editing={editMode}>
          <div class="records-list" role="presentation" onkeydown={moveCurrent}>
            <ActivityTimeline
              appearance="ledger"
              items={records.items}
              offset={records.offset}
              total={records.total}
              {editMode}
              selectedIds={selected}
              disabled={controlsBusy}
              currentId={wide ? currentId : null}
              onselect={select}
              onedit={(activity) => void edit(activity)}
              ondelete={(activity) => confirmDelete([activity.id])}
              onopen={openRecord}
            />
          </div>
          {#if wide && currentActivity}<aside class="records-preview" aria-label="记录预览">
              <ActivityPreview
                appearance="ledger"
                activity={currentActivity}
                manage={view.manage}
                busy={controlsBusy}
                onedit={() => void edit(currentActivity!)}
                ondelete={() => confirmDelete([currentActivity!.id])}
              />
            </aside>{/if}
        </div>
      {/if}
      {#if records.total > 0}
        <PerforatedDivider class="pagination-divider" />
        <div class="pagination">
          <button
            type="button"
            disabled={records.offset === 0 || controlsBusy}
            onclick={() => {
              void load(Math.max(0, records!.offset - 20));
            }}
            class="button-secondary">上一页</button
          ><span class="pagination-status"
            >第 {Math.floor(records.offset / 20) + 1} 页 / {Math.ceil(records.total / 20)} 页</span
          ><button
            type="button"
            disabled={records.offset + records.items.length >= records.total || controlsBusy}
            onclick={() => {
              void load(records!.offset + 20);
            }}
            class="button-secondary">下一页</button
          >
        </div>{/if}
    </div>
  {:else if listMessage}<div class="mt-4">
      <FeedbackState kind="error" title={listMessage}
        ><button type="button" onclick={() => void load(lastOffset)} class="button-secondary">重新读取活动</button></FeedbackState
      >
    </div>{/if}
  </section>
  </ReceiptSurface>
</div>
{#if view.manage}
  <dialog
    bind:this={editDialog}
    aria-labelledby="edit-record-title"
    oncancel={(event) => {
      event.preventDefault();
      cancelEdit();
    }}
  >
    <h2 id="edit-record-title" class="text-xl font-semibold">编辑跑步记录</h2>
    {#if editActivity}<ActivityEditor
        activity={editActivity}
        onupdated={updated}
        oncancel={cancelEdit}
        onbusychange={(value) => (saving = value)}
      />{/if}
  </dialog>
  <dialog
    bind:this={deleteDialog}
    aria-labelledby="delete-records-title"
    aria-describedby="delete-records-hint"
    oncancel={(event) => {
      event.preventDefault();
      cancelDelete();
    }}
  >
    <h2 id="delete-records-title" class="text-xl font-semibold">删除 {deleteIds.length} 条跑步记录？</h2>
    <p id="delete-records-hint" class="dialog-hint">
      所选记录、关联轨迹和导入文件将永久删除，分享链接随之失效。此操作无法撤销。
    </p>
    {#if deleteError}<FeedbackState kind="error" title={deleteError} />{/if}
    <div class="dialog-buttons">
      <button class="button-secondary" disabled={deleting} onclick={cancelDelete}>取消</button><button
        class="delete-confirm"
        disabled={deleting}
        onclick={() => void remove()}>{deleting ? '删除中…' : '确认删除'}</button
      >
    </div>
  </dialog>
{/if}

<style>
  .activities-page :global(.receipt-body) {
    padding-top: clamp(1rem, 2vw, 1.75rem);
  }
  .activities-page :global(.page-actions) {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
    flex-shrink: 1;
    min-width: 0;
    max-width: 100%;
  }
  .activities-page :global(.file-pick:not([data-dragging='true']):not([data-filled='true']):not(:hover)) {
    border-color: var(--control-border);
    background: var(--surface);
  }
  .records-section {
    margin-top: 0;
    min-width: 0;
  }
  .records-strip {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    padding: 0 0 var(--space-3);
    border-bottom: 1px solid var(--border);
    transition:
      border-color var(--transition-control),
      background-color var(--transition-control);
  }
  .records-strip[data-dragging='true'] {
    padding: var(--space-2) var(--space-3);
    border: 1px dashed var(--primary);
    border-radius: var(--radius-well);
    background: var(--primary-soft);
  }
  .records-heading-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-3);
  }
  .records-heading {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-title);
    font-variant-numeric: tabular-nums;
  }
  .import-drop-hint {
    display: inline-flex;
    align-items: center;
    gap: var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-heading);
  }
  .import-drop-hint svg {
    flex: none;
    color: var(--primary);
  }
  .selection-toolbar {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: var(--space-2) var(--space-3);
    padding: var(--space-2) var(--space-3);
    margin-top: var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-well);
    background: var(--receipt-well);
  }
  .selection-toolbar label {
    display: flex;
    align-items: center;
    gap: var(--space-2);
    min-height: 2.75rem;
    font-size: var(--text-small);
    cursor: pointer;
  }
  .selection-toolbar input {
    width: 1.125rem;
    height: 1.125rem;
    accent-color: var(--primary);
  }
  .selected-count {
    flex: 1;
    color: var(--muted-foreground);
    white-space: nowrap;
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .delete-button {
    color: var(--error);
  }
  .delete-confirm {
    min-height: 2.75rem;
    padding: 0.625rem 0.875rem;
    border-radius: 0.75rem;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    background: var(--error);
    color: white;
    border: 1px solid var(--error);
  }
  button:disabled {
    opacity: 0.45;
    cursor: not-allowed;
  }
  dialog {
    margin: auto;
    width: min(34rem, calc(100vw - 2rem));
    max-height: calc(100dvh - 2rem);
    overflow-y: auto;
    padding: 1.5rem;
    border: 1px solid var(--border);
    border-radius: var(--radius-card);
    background: var(--surface);
    color: var(--foreground);
  }
  dialog::backdrop {
    background: var(--surface-backdrop);
  }
  .dialog-hint {
    margin-top: 1rem;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .dialog-buttons {
    display: flex;
    flex-wrap: wrap;
    gap: 0.75rem;
    justify-content: flex-end;
    margin-top: 1.5rem;
  }
  .import-card {
    margin-top: 0;
    padding: 0;
    border-top: 0;
  }
  .import-head {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-1) var(--space-4);
    margin-bottom: var(--space-3);
  }
  .import-head h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
  }
  .import-note,
  .import-help {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .import-help {
    margin-top: var(--space-2);
  }
  .upload-primary {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: stretch;
    gap: var(--space-3);
  }
  .import-meta {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-6);
    margin-top: var(--space-3);
  }
  .import-format,
  .import-time {
    display: flex;
    width: fit-content;
    max-width: 100%;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
  }
  .import-select,
  .import-input {
    min-height: 2.75rem;
    padding: var(--space-2) var(--space-3);
    border: 1px solid var(--control-border);
    border-radius: var(--radius-control);
    background: var(--surface);
    color: var(--foreground);
    font-size: var(--text-small);
  }
  .import-input {
    display: block;
    width: 100%;
    margin-top: var(--space-1);
    font-size: var(--text-body);
  }
  .import-options {
    margin-top: var(--space-3);
  }
  .import-warnings {
    margin-top: var(--space-4);
  }
  .import-toggle {
    gap: var(--space-2);
  }
  /* Phones keep 记录跑步 and 导入轨迹 in the header; the rest moves into the "⋯" menu so the row stays one line. */
  .activities-page :global(.phone-more) {
    display: none;
  }
  @media (max-width: 639px) {
    /* 320px: the two buttons and the menu still share one line. */
    .activities-page :global(.page-actions) {
      gap: 0.375rem;
    }
    .activities-page :global(.page-actions > :is(.button-primary, .button-secondary)) {
      padding-inline: var(--space-3);
    }
    .activities-page :global(.phone-more) {
      display: inline-flex;
    }
    .wide-action,
    .activities-page :global(.phone-more.is-editing),
    .activities-page :global(.page-actions:has(.phone-more) > .poster-trigger) {
      display: none;
    }
  }
  .import-chevron {
    flex: none;
    transition: transform var(--motion-fold);
  }
  .import-toggle[aria-expanded='true'] .import-chevron {
    transform: rotate(180deg);
  }
  /* The import area opens and closes by height: the grid row goes 0fr <-> 1fr, so the list below slides with it. Closed it is also invisible and inert, so nothing in it can be focused. It is taller than other folds and pops at --motion-fold's 320ms, so it keeps its own 420ms. */
  .import-fold {
    display: grid;
    grid-template-rows: 0fr;
    visibility: hidden;
    opacity: 0;
    transition:
      grid-template-rows 420ms var(--ease-standard),
      opacity var(--motion-reveal),
      visibility 0s linear 420ms;
  }
  .import-fold.open {
    grid-template-rows: 1fr;
    visibility: visible;
    opacity: 1;
    transition:
      grid-template-rows 420ms var(--ease-standard),
      opacity var(--motion-reveal),
      visibility 0s;
  }
  .import-fold-inner {
    min-height: 0;
    overflow: hidden;
    margin: -0.25rem;
    padding: 0.25rem;
  }
  .import-fold.open .import-fold-inner {
    padding-top: var(--space-3);
    padding-bottom: var(--space-3);
    border-bottom: 0;
  }
  @media (prefers-reduced-motion: reduce) {
    .import-fold,
    .import-fold.open,
    .import-chevron,
    .records-strip {
      transition: none;
    }
  }
  .records-layout {
    margin-top: var(--space-3);
    min-width: 0;
  }
  .records-layout.two-pane {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 23.75rem;
    align-items: start;
    gap: var(--space-8);
  }
  .records-list {
    min-width: 0;
  }
  /* The preview starts level with the first record: below the 1.75rem column header + 3rem month header (see activity-timeline.css). */
  .two-pane .records-preview {
    margin-top: 4.75rem;
  }
  .two-pane.is-editing .records-preview {
    margin-top: 3rem;
  }
  .records-preview {
    position: sticky;
    top: calc(var(--top-navigation-offset) + var(--top-navigation-height) + var(--space-4));
    min-width: 0;
  }
  .activities-page :global(.pagination-divider) {
    margin-block: var(--space-6) var(--space-4);
  }
  .pagination {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: center;
    gap: var(--space-3);
    margin-top: 0;
    padding-top: 0;
    border-top: 0;
  }
  .pagination-status {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    color: var(--muted-foreground);
    font-variant-numeric: tabular-nums;
  }
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .receipt-colophon :global(.colophon-rule) {
    margin-block: 0;
  }
  .colophon-meta {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-1) var(--space-4);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    font-variant-numeric: tabular-nums;
  }
  @media (max-width: 1279px) {
    .records-layout.two-pane {
      grid-template-columns: minmax(0, 1fr) 20.5rem;
      gap: var(--space-6);
    }
  }
  @media (max-width: 639px) {
    .upload-primary {
      grid-template-columns: 1fr;
    }
    .upload-primary button {
      width: 100%;
    }
  }
</style>
