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
    listWorkouts,
    strengthSummary,
    StrengthError,
    volumeLabel,
    type StrengthSummary,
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

  onMount(() => {
    void load(0);
    return () => {
      disposed = true;
      request++;
    };
  });
</script>

<svelte:head><title>{pageTitle('力量训练', page.data.site)}</title></svelte:head>

<StrengthSheet testId="strength-receipt" meta={total ? `${total.toLocaleString('zh-CN')} 次` : undefined}>
  {#snippet header()}
    <PageHeader title="力量训练" {meta}>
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
</StrengthSheet>

<style>
  /* Like 我的活动 on 跑步记录: the heading sits right under the ticket cap with a hairline below it. */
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
</style>
