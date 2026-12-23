<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import StrengthSheet from './StrengthSheet.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    deleteTemplate,
    listTemplates,
    listWorkouts,
    strengthSummary,
    StrengthError,
    volumeLabel,
    type StrengthSummary,
    type TemplateView,
    type WorkoutSummary,
  } from '#lib/api/strength.ts';
  import { dayLabel, monthBounds } from './format.ts';

  const view = useViewContext();
  const PAGE = 20;
  let items = $state.raw<WorkoutSummary[]>([]);
  let total = $state<number | null>(null);
  let month = $state.raw<StrengthSummary | null>(null);
  let loading = $state(true);
  let more = $state(false);
  let error = $state('');
  let disposed = false;
  let request = 0;
  let templates = $state.raw<TemplateView[] | null>(null);
  let removing = $state<TemplateView | null>(null);
  let removeBusy = $state(false);
  let removeError = $state('');
  let removeDialog = $state<HTMLDialogElement>(null!);
  let opener: HTMLElement | null = null;
  let deletedIndex: number | null = null;

  const meta = $derived(
    month
      ? `本月 · ${month.workout_count} 次 · ${month.working_set_count} 组 · 训练量 ${volumeLabel(month.volume_kg)} kg`
      : undefined,
  );

  function fail(cause: unknown) {
    if (cause instanceof StrengthError && cause.status === 401) {
      items = [];
      total = null;
      month = null;
      templates = null;
      removing = null;
      if (removeDialog?.open) removeDialog.close();
      redirectToLogin('expired');
      return;
    }
    error = cause instanceof Error ? cause.message : '暂时读不到训练记录';
  }

  async function load(offset: number) {
    const token = ++request;
    error = '';
    if (offset) more = true;
    else loading = true;
    try {
      const { start, end } = monthBounds(new Date());
      const [list, summary] = await Promise.all([
        listWorkouts(offset, PAGE),
        offset ? Promise.resolve(month) : strengthSummary(start, end),
      ]);
      if (disposed || token !== request) return;
      if (offset) {
        const seen = new Set(items.map((item) => item.id));
        items = [...items, ...list.items.filter((item) => !seen.has(item.id))];
      } else {
        items = list.items;
      }
      total = list.total;
      month = summary;
    } catch (cause) {
      if (!disposed && token === request) fail(cause);
    } finally {
      if (!disposed && token === request) loading = more = false;
    }
  }

  async function loadTemplates() {
    try {
      const value = await listTemplates();
      if (!disposed) templates = value;
    } catch (cause) {
      // The workout list carries the page; templates only show once they can be read.
      if (!disposed && cause instanceof StrengthError && cause.status === 401) fail(cause);
    }
  }

  async function confirmRemove() {
    if (!removing || removeBusy) return;
    removeBusy = true;
    removeError = '';
    const targetId = removing.id;
    const before = templates ?? [];
    const index = before.findIndex((item) => item.id === targetId);
    try {
      await deleteTemplate(targetId);
      if (disposed) return;
      templates = before.filter((item) => item.id !== targetId);
      deletedIndex = index;
      removeDialog.close();
    } catch (cause) {
      if (disposed) return;
      if (cause instanceof StrengthError && cause.status === 401) fail(cause);
      else removeError = cause instanceof Error ? cause.message : '暂时无法删除模板';
    } finally {
      if (!disposed) removeBusy = false;
    }
  }

  onMount(() => {
    void load(0);
    void loadTemplates();
    return () => {
      disposed = true;
      request++;
    };
  });
</script>

<svelte:head><title>{pageTitle('力量训练', page.data.site)}</title></svelte:head>

<StrengthSheet testId="strength-receipt" meta={total ? `${total.toLocaleString('zh-CN')} 次` : undefined}>
  {#snippet header()}
    <PageHeader title="力量训练" back={{ href: view.href('/activities'), label: '跑步记录' }} {meta}>
      {#snippet actions()}
        <a class="button-primary" href={view.href('/activities/strength/new')} data-testid="strength-new-link"
          >记录训练</a
        >
      {/snippet}
    </PageHeader>
  {/snippet}

  <section class="strength-list" aria-labelledby="strength-list-title">
    <div class="section-head">
      <h2 id="strength-list-title">训练记录{total === null ? '' : `（${total}）`}</h2>
    </div>
    {#if loading && total === null}
      <PageSkeleton title="正在读取训练记录…" />
    {:else if error && total === null}
      <FeedbackState kind="error" title="暂时读不到训练记录"
        ><p>{error}</p>
        <button type="button" class="button-secondary mt-2" onclick={() => void load(0)}>重试</button></FeedbackState
      >
    {:else if total === 0}
      <FeedbackState title="还没有力量训练记录"
        ><a class="text-primary underline" href={view.href('/activities/strength/new')}>记录第一次训练</a
        ></FeedbackState
      >
    {:else}
      <ol class="hairline-rows workout-rows" data-testid="strength-list">
        {#each items as item (item.id)}
          <li>
            <a class="workout-row" href={view.href(`/activities/strength/${item.id}`)}>
              <span class="workout-date">{dayLabel(item.workout_date)}</span>
              <span class="workout-main">
                <span class="workout-title">{item.title}</span>
                <span class="workout-names">{item.exercise_names.join(' · ')}</span>
              </span>
              <span class="workout-figures">
                <span>{item.working_set_count} <span class="figure-unit">组</span></span>
                <span class="workout-volume">{volumeLabel(item.volume_kg)} <span class="figure-unit">kg</span></span>
              </span>
            </a>
          </li>
        {/each}
      </ol>
      {#if error}<FeedbackState kind="error" title="加载更多失败"><p>{error}</p></FeedbackState>{/if}
      {#if total !== null && items.length < total}
        <button type="button" class="button-secondary load-more" disabled={more} onclick={() => void load(items.length)}
          >{more ? '正在加载…' : '加载更多'}</button
        >
      {/if}
    {/if}
  </section>

  {#if templates?.length}
    <section class="strength-templates" aria-labelledby="strength-templates-title">
      <div class="section-head">
        <h2 id="strength-templates-title">训练模板（{templates.length}）</h2>
      </div>
      <ul class="hairline-rows" data-testid="strength-templates">
        {#each templates as template (template.id)}
          <li class="template-row">
            <a class="template-main" href={view.href(`/activities/strength/new?template=${template.id}`)}>
              <span class="workout-title">{template.name}</span>
              <span class="workout-names">{template.exercises.map((entry) => entry.exercise.name).join(' · ')}</span>
            </a>
            <button
              type="button"
              class="button-secondary button-compact"
              aria-label={`删除模板“${template.name}”`}
              onclick={(event) => {
                opener = event.currentTarget;
                removing = template;
                removeError = '';
                deletedIndex = null;
                removeDialog.showModal();
              }}>删除</button
            >
          </li>
        {/each}
      </ul>
    </section>
  {/if}

  <dialog
    bind:this={removeDialog}
    aria-labelledby="template-delete-title"
    oncancel={(event) => {
      if (removeBusy) event.preventDefault();
    }}
    onclose={() => {
      if (opener?.isConnected) {
        opener.focus();
      } else if (deletedIndex !== null) {
        const buttons = document.querySelectorAll<HTMLButtonElement>('[data-testid="strength-templates"] button');
        const next = buttons[Math.min(deletedIndex, buttons.length - 1)];
        if (next) next.focus();
        else document.querySelector<HTMLElement>('[data-testid="strength-new-link"]')?.focus();
      }
      opener = null;
      removing = null;
      deletedIndex = null;
    }}
  >
    <h2 class="text-xl font-semibold" id="template-delete-title">删除模板“{removing?.name}”？</h2>
    <p class="mt-2 text-muted-foreground">已记录的训练不受影响。</p>
    {#if removeError}<p role="alert" class="danger mt-2 text-sm">{removeError}</p>{/if}
    <div class="mt-4 flex flex-wrap justify-end gap-2">
      <button class="button-secondary min-h-11" type="button" disabled={removeBusy} onclick={() => removeDialog.close()}
        >取消</button
      >
      <button class="button-primary min-h-11" type="button" disabled={removeBusy} onclick={() => void confirmRemove()}
        >{removeBusy ? '删除中…' : '确认删除'}</button
      >
    </div>
  </dialog>
</StrengthSheet>

<style>
  /* Like 我的活动 on 跑步记录: the heading sits right under the ticket cap with a hairline below it. */
  .strength-templates {
    margin-top: var(--space-8);
  }
  .strength-templates > .section-head,
  .strength-list > .section-head {
    padding-bottom: var(--space-3);
    border-bottom: 1px solid var(--border);
  }
  .workout-rows {
    margin-top: var(--space-1);
  }
  .workout-row {
    display: grid;
    grid-template-columns: 6.5rem minmax(0, 1fr) auto;
    align-items: baseline;
    gap: var(--space-4);
    min-height: 3.5rem;
    padding-block: var(--space-3);
    color: inherit;
    text-decoration: none;
  }
  .workout-date,
  .workout-figures {
    font-family: var(--font-mono);
    font-variant-numeric: tabular-nums;
  }
  .workout-date {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .workout-main {
    display: grid;
    min-width: 0;
    gap: var(--space-1);
  }
  .workout-title {
    font-weight: var(--weight-semibold);
  }
  .workout-names {
    overflow: hidden;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    text-overflow: ellipsis;
    white-space: nowrap;
  }
  .workout-figures {
    display: grid;
    justify-items: end;
    gap: var(--space-1);
    white-space: nowrap;
  }
  .workout-volume {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  @media (hover: hover) {
    .workout-row:hover .workout-title {
      color: var(--primary);
    }
  }
  .load-more {
    margin-top: var(--space-4);
  }
  @media (max-width: 639px) {
    .workout-row {
      grid-template-columns: minmax(0, 1fr) auto;
    }
    .workout-date {
      grid-column: 1 / -1;
    }
  }
  .template-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-4);
    padding-block: var(--space-3);
  }
  .template-main {
    display: grid;
    flex: 1;
    min-width: 0;
    gap: var(--space-1);
    color: inherit;
    text-decoration: none;
  }
  @media (hover: hover) {
    .template-main:hover .workout-title {
      color: var(--primary);
    }
  }
  .template-main:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
    border-radius: var(--radius-field);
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
