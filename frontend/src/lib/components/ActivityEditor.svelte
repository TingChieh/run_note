<script lang="ts">
  import { useViewContext } from '#lib/view-context.ts';
  const view = useViewContext();
  const fetch = view.fetch;
  const updateActivity = view.bind(scoped_updateActivity, 2);

  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import {
    ActivityError,
    updateActivity as scoped_updateActivity,
    type Activity,
    type ActivityMetricFill,
  } from '#lib/api/activities.ts';
  import { HealthSyncError, readHealthSyncSettings } from '#lib/api/health-sync.ts';
  import ActivityHealthFillPreview from './ActivityHealthFillPreview.svelte';
  import FeedbackState from './FeedbackState.svelte';

  let {
    activity,
    initialFocus = 'title',
    onupdated,
    oncancel,
    onbusychange,
  }: {
    activity: Activity;
    initialFocus?: 'title' | 'notes';
    onupdated: (value: Activity, meta?: { healthFillSkipped?: boolean }) => void;
    oncancel: () => void;
    onbusychange?: (busy: boolean) => void;
  } = $props();
  const id = $props.id();
  let title = $state(''),
    notes = $state(''),
    category = $state(''),
    tagText = $state('');
  let pendingHealthFill = $state<ActivityMetricFill | null>(null);
  let healthFillPreview = $state<ReturnType<typeof ActivityHealthFillPreview>>();
  let saving = $state(false),
    error = $state(''),
    titleInput: HTMLInputElement,
    notesInput: HTMLTextAreaElement;
  let disposed = false,
    saveToken = 0,
    saveAbortController: AbortController | null = null,
    initialTags: string[] = [],
    initialTagText = '';

  onMount(() => {
    title = activity.title;
    notes = activity.notes ?? '';
    category = activity.category ?? '';
    tagText = (activity.tags ?? []).join(', ');
    initialTags = [...(activity.tags ?? [])];
    initialTagText = tagText;
    (initialFocus === 'notes' ? notesInput : titleInput).focus();
    return () => {
      disposed = true;
      saveToken++;
      saveAbortController?.abort();
      saveAbortController = null;
      onbusychange?.(false);
    };
  });

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (saving) return;
    error = '';
    if (!title.trim()) {
      error = '请填写标题';
      titleInput.focus();
      return;
    }
    const tags =
      tagText === initialTagText
        ? initialTags
        : [
            ...new Set(
              tagText
                .split(/[,，、\n]/)
                .map((tag) => tag.trim())
                .filter(Boolean),
            ),
          ];
    if (tags.length > 10) {
      error = '标签最多 10 个';
      return;
    }
    if (tags.some((tag) => [...tag].length > 30)) {
      error = '每个标签最多 30 字';
      return;
    }
    if ([...category.trim()].length > 30) {
      error = '分类最多 30 字';
      return;
    }
    healthFillPreview?.cancelPending();
    const token = ++saveToken;
    saveAbortController?.abort();
    const controller = new AbortController();
    saveAbortController = controller;
    saving = true;
    onbusychange?.(true);
    try {
      let fillToSend = pendingHealthFill;
      let healthFillSkippedByClient = false;
      if (fillToSend) {
        try {
          const settings = await readHealthSyncSettings(fetch, { signal: controller.signal });
          if (disposed || token !== saveToken || controller.signal.aborted) return;
          if (!settings.enabled) {
            fillToSend = null;
            pendingHealthFill = null;
            healthFillSkippedByClient = true;
            void healthFillPreview?.refreshSyncStatus(false);
          }
        } catch (cause) {
          if (
            disposed ||
            token !== saveToken ||
            controller.signal.aborted ||
            (cause instanceof HealthSyncError && cause.code === 'ABORTED')
          ) {
            return;
          }
          if (cause instanceof HealthSyncError && cause.status === 401) {
            window.location.replace('/admin?reason=expired');
            return;
          }
          // Fail closed on health fill when switch state cannot be verified, while preserving ordinary edits.
          fillToSend = null;
          pendingHealthFill = null;
          healthFillSkippedByClient = true;
          void healthFillPreview?.refreshSyncStatus(false);
        }
      }
      const result = await updateActivity(
        activity.id,
        {
          title: title.trim(),
          notes,
          category: category.trim(),
          tags,
          ...(fillToSend ? { fill_missing_metrics: fillToSend } : {}),
        },
        fetch,
        { signal: controller.signal },
      );
      if (disposed || token !== saveToken || controller.signal.aborted) return;
      const healthFillSkipped =
        healthFillSkippedByClient || result.health_fill_skipped_reason === 'health_sync_disabled';
      if (healthFillSkipped) {
        void healthFillPreview?.refreshSyncStatus(false);
      }
      pendingHealthFill = null;
      saving = false;
      onbusychange?.(false);
      onupdated(result, healthFillSkipped ? { healthFillSkipped: true } : undefined);
    } catch (cause) {
      if (
        disposed ||
        token !== saveToken ||
        controller.signal.aborted ||
        (cause instanceof ActivityError && cause.code === 'ABORTED')
      ) {
        return;
      }
      if (cause instanceof ActivityError && cause.status === 401) window.location.replace('/admin?reason=expired');
      if (cause instanceof ActivityError && cause.code === 'HEALTH_SYNC_DISABLED') {
        pendingHealthFill = null;
        void healthFillPreview?.refreshSyncStatus(false);
      }
      error = cause instanceof Error ? cause.message : '保存失败，请重试';
    } finally {
      if (saveAbortController === controller) saveAbortController = null;
      if (!disposed && token === saveToken) {
        saving = false;
        onbusychange?.(false);
      }
    }
  }
</script>

<form onsubmit={save} class="editor" aria-busy={saving}>
  <label
    >标题<input bind:this={titleInput} bind:value={title} name="title" required maxlength="120" disabled={saving} /></label
  >
  <label
    >分类<input
      bind:value={category}
      name="category"
      maxlength="30"
      list={`${id}-categories`}
      placeholder="例如：轻松跑"
      disabled={saving}
    /></label
  >
  <datalist id={`${id}-categories`}
    >{#each ['轻松跑', '节奏跑', '间歇跑', '长距离', '比赛'] as item}<option value={item}></option>{/each}</datalist
  >
  <label
    >标签<input
      bind:value={tagText}
      name="tags"
      disabled={saving}
      aria-describedby={`${id}-tags-hint`}
      placeholder="例如：清晨, 公园"
    /></label
  >
  <p id={`${id}-tags-hint`} class="hint">用逗号分隔，最多 10 个，每个 30 字。标题、分类和标签会公开展示。</p>
  <label
    >备注<textarea
      bind:this={notesInput}
      bind:value={notes}
      name="notes"
      maxlength="5000"
      rows="4"
      disabled={saving}
      aria-describedby={`${id}-notes-hint`}
    ></textarea></label
  >
  <p id={`${id}-notes-hint`} class="hint">备注仅自己可见，最多 5000 字。</p>

  <ActivityHealthFillPreview
    bind:this={healthFillPreview}
    {activity}
    accountKey={page.data.user?.id ?? 'default'}
    fetcher={fetch}
    busy={saving}
    acceptedFill={pendingHealthFill}
    onaccept={(fill) => {
      if (!disposed && !saving) pendingHealthFill = fill;
    }}
    onreject={() => {
      pendingHealthFill = null;
    }}
  />

  {#if error}<FeedbackState kind="error" title={error} />{/if}
  <div class="buttons">
    <button type="submit" disabled={saving} class="button-primary save">{saving ? '保存中…' : '保存修改'}</button><button
      type="button"
      onclick={oncancel}
      disabled={saving}
      class="button-secondary">取消编辑</button
    >
  </div>
</form>

<style>
  .editor {
    display: grid;
    gap: 0.875rem;
    margin-top: 1rem;
    min-width: 0;
  }
  label {
    min-width: 0;
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  input,
  textarea {
    display: block;
    box-sizing: border-box;
    width: 100%;
    min-width: 0;
    margin-top: 0.5rem;
    padding: 0.625rem 0.75rem;
    border: 1px solid var(--control-border, var(--border));
    border-radius: var(--radius-control);
    background: var(--surface);
    color: var(--foreground);
    font-weight: var(--weight-regular);
  }
  textarea {
    resize: vertical;
  }
  .hint {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .buttons {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 0.75rem;
  }
  .save {
    min-height: 2.75rem;
    padding: 0.625rem 1rem;
    border-radius: var(--radius-control);
    background: var(--primary);
    color: var(--primary-foreground);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  button:disabled {
    opacity: 0.5;
    cursor: wait;
  }
</style>
