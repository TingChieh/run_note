<script lang="ts">
  import { onMount } from 'svelte';
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import RouteGroupCard from '#lib/components/RouteGroupCard.svelte';
  import {
    readRouteGroups as scoped_readRouteGroups,
    RouteGroupError,
    type RouteGroupList,
    type RouteSort,
  } from '#lib/api/route-groups.ts';

  const view = useViewContext();
  const readRouteGroups = view.bind(scoped_readRouteGroups, 4);
  const SORTS: { value: RouteSort; label: string }[] = [
    { value: 'count', label: '跑得最多' },
    { value: 'recent', label: '最近跑过' },
    { value: 'distance', label: '距离最长' },
  ];

  let sort = $state<RouteSort>('count');
  let data = $state<RouteGroupList | null>(null),
    // Starts loading: the server already renders the screen-tall placeholder, so nothing moves on mount.
    loading = $state(true),
    message = $state('');
  let requestId = 0,
    disposed = false,
    controller: AbortController | undefined,
    timer: ReturnType<typeof setTimeout> | undefined;

  function schedule() {
    timer = setTimeout(() => {
      void load(true);
    }, 5000);
  }

  async function load(silent = false) {
    clearTimeout(timer);
    timer = undefined;
    const id = ++requestId;
    controller?.abort();
    controller = new AbortController();
    if (!silent) {
      loading = true;
      message = '';
    }
    try {
      const result = await readRouteGroups(sort, 20, 0, controller.signal);
      if (disposed || id !== requestId) return;
      data = result;
      message = '';
      if (result.building) schedule();
    } catch (cause) {
      if (disposed || id !== requestId || controller.signal.aborted) return;
      if (cause instanceof RouteGroupError && cause.status === 401) {
        data = null;
        window.location.replace('/admin?reason=changed');
        return;
      }
      if (silent && data) {
        if (data.building) schedule();
        return;
      }
      message = cause instanceof Error ? cause.message : '无法读取常跑路线，请重试';
    } finally {
      if (!disposed && id === requestId) loading = false;
    }
  }

  function choose(next: RouteSort) {
    if (next === sort) return;
    sort = next;
    data = null;
    void load();
  }

  onMount(() => {
    disposed = false;
    const url = new URL(window.location.href);
    const requested = url.searchParams.get('sort');
    if (url.search) {
      void goto(url.pathname, { state: page.state, shallow: true, replace: true }).catch(() => {});
    }
    sort = SORTS.some((item) => item.value === requested) ? (requested as RouteSort) : 'count';
    void load();
    return () => {
      disposed = true;
      ++requestId;
      clearTimeout(timer);
      controller?.abort();
    };
  });
</script>

<svelte:head><title>{pageTitle('常跑路线', page.data.site)}</title></svelte:head>
{#snippet routesColophon()}
  {#if data && data.items.length > 0}
    <div class="receipt-colophon" data-testid="routes-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>常跑路线档案</span>
        <span>{SORTS.find((item) => item.value === sort)?.label ?? ''} · 共 {data.total} 条</span>
      </div>
    </div>
  {/if}
{/snippet}

<!-- Receipt-first Frequent Routes archive: desk -> continuous receipt sheet -> flush ticket cap -> route specimen cards -> colophon & serrated edge. -->
<div class="editorial-page routes-shell receipt-routes">
  <ReceiptSurface
    variant="sheet"
    serrated
    punched
    testId="routes-receipt"
    footer={data && data.items.length > 0 ? routesColophon : undefined}
  >
    {#snippet header()}
      <PageHeader title="常跑路线" meta={data && data.total > 0 ? `共 ${data.total} 条常跑路线` : undefined} metaLive />
    {/snippet}

    <div class="routes-body">
      <div class="routes-tabs-bar">
        <div class="underline-tabs" role="group" aria-label="排序方式">
          {#each SORTS as item (item.value)}
            <button type="button" aria-pressed={sort === item.value} onclick={() => choose(item.value)}>
              {item.label}
            </button>
          {/each}
        </div>
      </div>

      <div class="routes-page">
        {#if loading}<div class="page-loading"><PageSkeleton title="正在读取常跑路线…" /></div>{/if}
        {#if message}
          <div data-testid="routes-error">
            <FeedbackState kind="error" title={message}>
              <button type="button" class="button-secondary" onclick={() => load()}>重新读取</button>
            </FeedbackState>
          </div>
        {/if}
        {#if data}
          {#if data.building}
            <div data-testid="route-building">
              <FeedbackState kind="loading" title="正在整理路线…">
                <p>新导入的记录会在后台自动归类，页面会自动更新。</p>
              </FeedbackState>
            </div>
          {/if}
          {#if data.items.length === 0 && !data.building}
            <div data-testid="routes-empty">
              <FeedbackState title="还没有跑过两次以上的路线">
                <p>同一条路线跑过两次以上后会出现在这里。</p>
                <a class="button-secondary mt-3" href={view.href('/activities')}>查看跑步记录</a>
              </FeedbackState>
            </div>
          {:else if data.items.length > 0}
            <div class="routes-ledger-head">
              <p class="section-eyebrow" aria-hidden="true">FREQUENT ROUTES · 常跑路线</p>
            </div>
            <div class="grid" data-testid="route-list">
              {#each data.items as group (group.id)}
                <RouteGroupCard {group} href={view.href(`/routes/${group.id}`)} />
              {/each}
            </div>
          {/if}
        {/if}
      </div>
    </div>
  </ReceiptSurface>
</div>

<style>
  .routes-shell {
    min-width: 0;
  }
  .routes-shell :global(.receipt-body) {
    padding-top: clamp(1rem, 2vw, 1.75rem);
  }
  .routes-body {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }
  .routes-tabs-bar {
    border-bottom: 1px solid var(--border);
  }
  .routes-tabs-bar :global(.underline-tabs > button) {
    margin-bottom: -1px;
  }
  .routes-page {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }
  .routes-ledger-head {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2);
    min-width: 0;
  }
  .section-eyebrow {
    margin: 0;
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  .grid {
    display: grid;
    gap: var(--space-4);
    grid-template-columns: repeat(auto-fill, minmax(min(100%, 18rem), 1fr));
  }
  .receipt-colophon {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-3);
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
</style>
