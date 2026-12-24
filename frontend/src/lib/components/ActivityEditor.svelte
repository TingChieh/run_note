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
  import { redirectToLogin } from '#lib/api/auth.ts';
  import { HealthSyncError, readHealthSyncSettings } from '#lib/api/health-sync.ts';
  import { clearSessionDraft, readSessionDraft, registerSessionDraftKeeper, saveSessionDraft } from '#lib/session-draft.ts';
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
    draftRestored = $state(false),
    titleInput: HTMLInputElement,
    notesInput: HTMLTextAreaElement;
  let disposed = false,
    saveToken = 0,
    saveAbortController: AbortController | null = null,
    initialTags: string[] = [],
    initialTagText = '',
    baseline: ActivityEditDraft | null = null;

  const draftKey = () => `activity-edit:${activity.id}`;
  interface ActivityEditDraft {
    title: string;
    notes: string;
    category: string;
    tagText: string;
  }
  function parseActivityEditDraft(value: unknown): ActivityEditDraft | null {
    if (!value || typeof value !== 'object' || Array.isArray(value)) return null;
    const v = value as Record<string, unknown>;
    if (
      typeof v.title !== 'string' ||
      typeof v.notes !== 'string' ||
      typeof v.category !== 'string' ||
      typeof v.tagText !== 'string'
    )
      return null;
    if ([...v.title].length > 120 || [...v.notes].length > 5000 || [...v.category].length > 30 || [...v.tagText].length > 500)
      return null;
    return { title: v.title, notes: v.notes, category: v.category, tagText: v.tagText };
  }
  function expireWithDraft() {
    saveSessionDraft(draftKey(), page.data.user?.id, { title, notes, category, tagText });
    redirectToLogin('expired');
  }
  /** Session ended outside this form (layout check): keep the edits only when there are any. */
  function keepDraft() {
    if (
      !baseline ||
      (title === baseline.title &&
        notes === baseline.notes &&
        category === baseline.category &&
        tagText === baseline.tagText)
    )
      return false;
    return saveSessionDraft(draftKey(), page.data.user?.id, { title, notes, category, tagText });
  }
  function handleCancel() {
    clearSessionDraft(draftKey());
    draftRestored = false;
    oncancel();
  }

  onMount(() => {
    const baseTitle = activity.title;
    const baseNotes = activity.notes ?? '';
    const baseCategory = activity.category ?? '';
    const baseTagText = (activity.tags ?? []).join(', ');
    initialTags = [...(activity.tags ?? [])];
    initialTagText = baseTagText;
    baseline = { title: baseTitle, notes: baseNotes, category: baseCategory, tagText: baseTagText };
    const restored = readSessionDraft(draftKey(), page.data.user?.id, parseActivityEditDraft);
    if (
      restored &&
      (restored.title !== baseTitle ||
        restored.notes !== baseNotes ||
        restored.category !== baseCategory ||
        restored.tagText !== baseTagText)
    ) {
      title = restored.title;
      notes = restored.notes;
      category = restored.category;
      tagText = restored.tagText;
      draftRestored = true;
    } else {
      if (restored) clearSessionDraft(draftKey());
      title = baseTitle;
      notes = baseNotes;
      category = baseCategory;
      tagText = baseTagText;
      draftRestored = false;
    }
    (initialFocus === 'notes' ? notesInput : titleInput).focus();
    const unregister = registerSessionDraftKeeper(keepDraft);
    return () => {
      unregister();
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
            expireWithDraft();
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
      clearSessionDraft(draftKey());
      draftRestored = false;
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
      if (cause instanceof ActivityError && cause.status === 401) {
        expireWithDraft();
        return;
      }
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
  {#if draftRestored}
    <p class="status-strip" role="status" data-testid="activity-edit-draft-restored">
      已恢复登录过期前未保存的草稿，请核对后重新保存。
    </p>
  {/if}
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
    <button type="button" onclick={handleCancel} disabled={saving} class="button-secondary">取消编辑</button>
    <button type="submit" disabled={saving} class="button-primary save">{saving ? '保存中…' : '保存修改'}</button>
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
    justify-content: flex-end;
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
