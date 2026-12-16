<script lang="ts">
  import { onMount } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/state';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import StrengthSheet from './StrengthSheet.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    createTemplate,
    deleteWorkout,
    getWorkout,
    listTemplates,
    replaceTemplate,
    templateFromWorkout,
    muscleGroupLabels,
    recordLabels,
    setLabel,
    StrengthError,
    volumeLabel,
    weightLabel,
    type WorkoutView,
  } from '#lib/api/strength.ts';
  import { fullDayLabel } from './format.ts';

  let { id }: { id: string } = $props();

  const view = useViewContext();
  const uid = $props.id();
  let workout = $state.raw<WorkoutView | null>(null);
  let loadError = $state('');
  let busy = $state(false);
  let deleteError = $state('');
  let dialog = $state<HTMLDialogElement>(null!);
  let opener: HTMLElement | null = null;
  let templateDialog = $state<HTMLDialogElement>(null!);
  let templateName = $state('');
  let templateError = $state('');
  let templateSaved = $state('');
  let existingTemplateNames = $state.raw<string[]>([]);
  /** The same-named template the next save overwrites, once the user has been told about it. */
  let overwrite = $state<{ id: string; name: string } | null>(null);
  let disposed = false;
  let request = 0;

  const meta = $derived.by(() => {
    if (!workout) return undefined;
    const parts = [
      fullDayLabel(workout.workout_date),
      `${workout.working_set_count} 组`,
      `训练量 ${volumeLabel(workout.volume_kg)} kg`,
    ];
    if (workout.perceived_effort !== null) parts.push(`强度 ${workout.perceived_effort}/10`);
    return parts.join(' · ');
  });

  function exerciseTotal(entry: WorkoutView['exercises'][number]): string {
    const parts = [`${entry.working_set_count} 组`];
    if (Number(entry.volume_kg) > 0) parts.push(`训练量 ${volumeLabel(entry.volume_kg)} kg`);
    if (entry.best_e1rm_kg) parts.push(`估算 1RM ${weightLabel(entry.best_e1rm_kg)} kg`);
    return parts.join(' · ');
  }

  function expired(cause: unknown): boolean {
    if (!(cause instanceof StrengthError) || cause.status !== 401) return false;
    workout = null;
    templateName = '';
    templateSaved = '';
    templateError = '';
    overwrite = null;
    existingTemplateNames = [];
    if (dialog?.open) dialog.close();
    if (templateDialog?.open) templateDialog.close();
    redirectToLogin('expired');
    return true;
  }

  onMount(() => {
    const token = ++request;
    getWorkout(id)
      .then((value) => {
        if (!disposed && token === request) workout = value;
      })
      .catch((cause) => {
        if (disposed || token !== request || expired(cause)) return;
        loadError = cause instanceof Error ? cause.message : '暂时读不到这次训练';
      });
    return () => {
      disposed = true;
      request++;
    };
  });

  async function remove() {
    if (busy) return;
    const token = ++request;
    busy = true;
    deleteError = '';
    try {
      await deleteWorkout(id);
      if (disposed || token !== request) return;
      dialog.close();
      await goto(view.href('/activities/strength'));
    } catch (cause) {
      if (disposed || token !== request || expired(cause)) return;
      deleteError = cause instanceof Error ? cause.message : '暂时无法删除';
    } finally {
      if (!disposed && token === request) busy = false;
    }
  }

  function openTemplateDialog(trigger: HTMLElement) {
    opener = trigger;
    // Workout titles allow 120 characters, while template names allow 60; slice by code points to stay valid.
    templateName = [...(workout?.title ?? '')].slice(0, 60).join('');
    templateError = templateSaved = '';
    overwrite = null;
    templateDialog.showModal();
    void listTemplates()
      .then((items) => {
        if (!disposed) existingTemplateNames = items.map((item) => item.name);
      })
      .catch((cause) => {
        if (!disposed) expired(cause);
      });
  }

  async function saveTemplate(event: SubmitEvent) {
    event.preventDefault();
    if (busy || !workout) return;
    const name = templateName.trim();
    if (!name) {
      templateError = '请填写模板名称';
      return;
    }
    if ([...name].length > 60) {
      templateError = '模板名称最多 60 个字符';
      return;
    }
    const token = ++request;
    busy = true;
    templateError = '';
    try {
      const body = templateFromWorkout(name, workout);
      if (overwrite?.name.toLowerCase() === name.toLowerCase()) {
        await replaceTemplate(overwrite.id, body);
      } else {
        const list = await listTemplates();
        if (disposed || token !== request) return;
        existingTemplateNames = list.map((item) => item.name);
        const existing = list.find((item) => item.name.toLowerCase() === name.toLowerCase());
        if (existing) {
          overwrite = { id: existing.id, name: existing.name };
          templateError = `已有模板“${existing.name}”，再点一次“覆盖模板”会用这次训练替换它。`;
          return;
        }
        await createTemplate(body);
      }
      if (disposed || token !== request) return;
      templateSaved = `已存为模板“${name}”`;
      templateDialog.close();
    } catch (cause) {
      if (disposed || token !== request || expired(cause)) return;
      templateError = cause instanceof Error ? cause.message : '暂时无法保存模板';
    } finally {
      if (!disposed && token === request) busy = false;
    }
  }
</script>

<svelte:head><title>{pageTitle(workout?.title ?? '力量训练', page.data.site)}</title></svelte:head>

{#snippet detailHeader()}
  {#if workout}
    <PageHeader title={workout.title} {meta}>
      {#snippet actions()}
        <a class="button-secondary" href={view.href(`/activities/strength/${id}/edit`)}>编辑</a>
        <button type="button" class="button-secondary" onclick={(event) => openTemplateDialog(event.currentTarget)}
          >存为模板</button
        >
        <button
          type="button"
          class="button-secondary danger"
          onclick={(event) => {
            opener = event.currentTarget;
            deleteError = '';
            dialog.showModal();
          }}>删除</button
        >
      {/snippet}
    </PageHeader>
  {:else}
    <PageHeader title="力量训练" />
  {/if}
{/snippet}

<StrengthSheet narrow header={detailHeader} testId="strength-detail-receipt">
  <div class="workout-detail">
    {#if templateSaved}<p role="status" class="template-saved">
        {templateSaved}，下次在<a class="text-primary underline" href={view.href('/activities/strength/new')}
          >记录训练</a
        >里点它即可。
      </p>{/if}
    {#if workout}
      {#each workout.exercises as entry, index (index)}
        <section class="section-hairline exercise" aria-labelledby={`exercise-${index}`}>
          <div class="section-head">
            <h2 id={`exercise-${index}`}>{entry.exercise.name}</h2>
            <span class="section-meta">{muscleGroupLabels[entry.exercise.muscle_group]}</span>
          </div>
          {#if entry.new_records.length}
            <div class="records">
              {#each entry.new_records as kind (kind)}<Stamp
                  variant="badge"
                  tone="mark"
                  value={`新纪录 · ${recordLabels[kind]}`}
                />{/each}
            </div>
          {/if}
          <ol class="sets">
            {#each entry.sets as item (item.id)}
              <li class:warmup={item.is_warmup}>
                <span class="set-index">{item.set_index + 1}</span>
                <span class="set-value">{setLabel(item)}</span>
                <span class="set-note"
                  >{#if item.is_warmup}热身{:else if item.estimated_1rm_kg}1RM≈{weightLabel(item.estimated_1rm_kg)} kg{/if}{#if item.rpe}<span
                      class="set-rpe">RPE {weightLabel(item.rpe)}</span
                    >{/if}</span
                >
              </li>
            {/each}
          </ol>
          <p class="exercise-total">{exerciseTotal(entry)}</p>
        </section>
      {/each}

      {#if workout.notes}
        <section class="section-hairline" aria-labelledby="workout-notes">
          <h2 id="workout-notes" class="notes-title">备注</h2>
          <p class="notes">{workout.notes}</p>
        </section>
      {/if}

      <details class="method">
        <summary>指标口径</summary>
        <p>
          训练量只计正式组（不含热身）：重量 × 次数，徒手动作计 0。估算 1RM 用 Epley 公式，仅对 1–12
          次的负重组计算。新纪录与这次之前的全部训练比较，首次训练的动作不标记。
        </p>
      </details>
    {:else if loadError}
      <FeedbackState kind="error" title="暂时读不到这次训练"
        ><p>{loadError}</p>
        <a class="text-primary underline" href={view.href('/activities/strength')}>返回训练记录</a></FeedbackState
      >
    {:else}
      <PageSkeleton title="正在读取训练…" />
    {/if}

    <dialog
      bind:this={templateDialog}
      aria-labelledby="workout-template-title"
      oncancel={(event) => {
        if (busy) event.preventDefault();
      }}
      onclose={() => {
        if (opener?.isConnected) opener.focus();
        opener = null;
      }}
    >
      <form onsubmit={saveTemplate} novalidate>
        <h2 class="text-xl font-semibold" id="workout-template-title">存为训练模板</h2>
        <p class="mt-2 text-muted-foreground">保存这次的动作和每组目标。</p>
        <datalist id={uid + '-template-names'}>
          {#each existingTemplateNames as existingName (existingName)}<option value={existingName}></option>{/each}
        </datalist>
        <label class="block-field mt-4"
          >模板名称 <input
            class="text-field"
            bind:value={templateName}
            list={uid + '-template-names'}
            maxlength="60"
            required
            oninput={() => {
              templateError = '';
              if (overwrite && overwrite.name.toLowerCase() !== templateName.trim().toLowerCase()) overwrite = null;
            }}
          /></label
        >
        {#if templateError}<p role="alert" class="danger mt-2 text-sm">{templateError}</p>{/if}
        <div class="mt-4 flex flex-wrap justify-end gap-2">
          <button class="button-secondary min-h-11" type="button" disabled={busy} onclick={() => templateDialog.close()}
            >取消</button
          >
          <button class="button-primary min-h-11" type="submit" disabled={busy}
            >{busy
              ? '正在保存…'
              : overwrite?.name.toLowerCase() === templateName.trim().toLowerCase()
                ? '覆盖模板'
                : '保存模板'}</button
          >
        </div>
      </form>
    </dialog>

    <dialog
      bind:this={dialog}
      aria-labelledby="workout-delete-title"
      oncancel={(event) => {
        if (busy) event.preventDefault();
      }}
      onclose={() => {
        if (opener?.isConnected) opener.focus();
        opener = null;
      }}
    >
      <h2 class="text-xl font-semibold" id="workout-delete-title">删除这次训练？</h2>
      <p class="mt-2 text-muted-foreground">删除后无法恢复，动作库中的动作会保留。</p>
      {#if deleteError}<p role="alert" class="danger mt-2 text-sm">{deleteError}</p>{/if}
      <div class="mt-4 flex flex-wrap justify-end gap-2">
        <button class="button-secondary min-h-11" type="button" disabled={busy} onclick={() => dialog.close()}
          >取消</button
        >
        <button class="button-primary min-h-11" type="button" disabled={busy} onclick={() => void remove()}
          >{busy ? '删除中…' : '确认删除'}</button
        >
      </div>
    </dialog>
  </div>
</StrengthSheet>

<style>
  .workout-detail {
    display: grid;
    gap: var(--space-6);
    min-width: 0;
  }
  /* The ticket cap already closes the header; the first exercise needs no rule of its own. */
  .workout-detail > .exercise:first-child {
    padding-top: 0;
    border-top: 0;
  }
  .records {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
    margin-top: var(--space-3);
  }
  .sets {
    display: grid;
    margin-top: var(--space-3);
  }
  .sets li {
    display: grid;
    grid-template-columns: 2rem minmax(0, auto) 1fr;
    align-items: baseline;
    gap: var(--space-3);
    padding-block: var(--space-2);
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
  }
  .sets li + li {
    border-top: 1px dotted var(--leader-line);
  }
  .set-index {
    color: var(--muted-foreground);
    text-align: end;
  }
  .set-value {
    font-weight: var(--weight-semibold);
  }
  .warmup .set-value {
    font-weight: var(--weight-regular);
    color: var(--muted-foreground);
  }
  .set-note {
    display: flex;
    flex-wrap: wrap;
    justify-content: end;
    gap: var(--space-3);
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .exercise-total {
    margin-top: var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .notes-title {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
  }
  .notes {
    margin-top: var(--space-2);
    white-space: pre-wrap;
    overflow-wrap: anywhere;
  }
  .method {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .method p {
    margin-top: var(--space-2);
  }
  .danger {
    color: var(--error);
  }
  .template-saved {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  dialog {
    margin: auto;
    width: min(28rem, calc(100vw - var(--space-8)));
    padding: var(--space-6);
    border: 1px solid var(--border);
    border-radius: var(--radius-card);
    background: var(--surface);
    color: var(--foreground);
  }
  dialog::backdrop {
    background: var(--surface-backdrop);
  }
</style>
