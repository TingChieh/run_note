<script lang="ts">
  import { onMount, tick, untrack } from 'svelte';
  import { goto } from '$app/navigation';
  import { page } from '$app/state';
  import BackLink from '#lib/components/BackLink.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import { useSettingsHeader } from '#lib/settings-header.svelte.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import {
    deleteShoe,
    editShoe,
    getShoe,
    kmLabel,
    listShoes,
    remainingLabel,
    reminderLabel,
    ShoeError,
    shoeActivities,
    type ShoeActivities,
    type ShoeList,
    type ShoeStatus,
    type ShoeView,
  } from '#lib/api/shoes.ts';
  import ShoeEditor from './ShoeEditor.svelte';
  import ShoeProgress from './ShoeProgress.svelte';

  const view = useViewContext();
  const header = useSettingsHeader();
  const listUrl = $derived(view.href('/settings/shoes'));
  const status = $derived<ShoeStatus>(page.url.searchParams.get('status') === 'retired' ? 'retired' : 'active');
  const id = $derived(page.url.searchParams.get('id'));
  let shoes = $state.raw<ShoeList | null>(null);
  let lastStatus = $state<ShoeStatus | null>(null);
  let shoe = $state.raw<ShoeView | null>(null);
  let runs = $state.raw<ShoeActivities | null>(null);
  let listBusy = $state(true);
  let detailBusy = $state(false);
  let runsBusy = $state(false);
  let busy = $state(false);
  let listError = $state('');
  let detailError = $state('');
  let runsError = $state('');
  let actionError = $state('');
  let message = $state('');
  let editing = $state<ShoeView | null | undefined>(undefined);
  let mounted = $state(false);
  let disposed = false;
  let listRequest = 0;
  let detailRequest = 0;
  let runsRequest = 0;
  let actionRequest = 0;
  let deleteDialog = $state<HTMLDialogElement>(null!);
  let retireDialog = $state<HTMLDialogElement>(null!);
  let detailHeading = $state<HTMLHeadingElement>();
  let restoreFocus: HTMLElement | null = null;
  let dialogReturnFocus: HTMLElement | null = null;
  let focusNextDetail = false;
  let focusAddShoe = $state(false);
  let listPosition: { element: HTMLAnchorElement; top: number } | null = null;
  const matchedShoes = $derived(lastStatus === status && !listError ? shoes : null);
  const selected = $derived(id ?? matchedShoes?.items[0]?.id ?? null);
  const freshShoe = $derived(shoe?.id === selected ? shoe : null);
  const details = (record: ShoeView) => [record.brand, record.model].filter(Boolean).join(' · ');
  const kmNumber = (value: string) => kmLabel(value).replace(/ km$/, '');

  $effect(() => {
    header.action = view.manage
      ? {
          id: 'add-shoe',
          label: '＋ 添加跑鞋',
          variant: 'primary',
          disabled: busy,
          onclick: () => openEditor(null, document.getElementById('add-shoe')),
        }
      : null;
    header.meta =
      matchedShoes && !listBusy ? `${matchedShoes.total} 双${status === 'active' ? '使用中' : '已退役'}` : null;
    return () => {
      header.action = null;
      header.meta = null;
    };
  });

  $effect(() => {
    if (!focusAddShoe || busy || !header.action || header.action.id !== 'add-shoe' || header.action.disabled) return;
    focusAddShoe = false;
    void tick().then(() => {
      if (disposed) return;
      const button = document.getElementById('add-shoe');
      if (button instanceof HTMLButtonElement && !button.disabled) button.focus();
    });
  });

  function href(group: ShoeStatus, identifier?: string) {
    const query = new URLSearchParams();
    if (group === 'retired') query.set('status', group);
    if (identifier) query.set('id', identifier);
    return listUrl + (query.size ? '?' + query : '');
  }

  function expire() {
    listRequest++;
    detailRequest++;
    runsRequest++;
    actionRequest++;
    shoes = shoe = runs = null;
    editing = undefined;
    if (deleteDialog?.open) deleteDialog.close();
    if (retireDialog?.open) retireDialog.close();
    redirectToLogin('expired');
  }

  function errorMessage(cause: unknown, fallback: string): string {
    if (cause instanceof ShoeError && cause.status === 401) {
      expire();
      return '';
    }
    return cause instanceof Error ? cause.message : fallback;
  }

  async function loadList(group: ShoeStatus, offset = 0) {
    if (disposed || group !== status) return;
    const token = ++listRequest;
    const isCurrent = () => !disposed && token === listRequest && group === status;
    listBusy = true;
    listError = '';
    try {
      const result = await listShoes(group, offset);
      if (isCurrent()) {
        lastStatus = group;
        shoes = result;
        if (group === 'active' && offset === 0) {
          header.shoeReminderCount = result.items.filter((item) => item.reminder !== null).length;
        }
      }
    } catch (cause) {
      if (isCurrent()) listError = errorMessage(cause, '无法读取跑鞋列表');
    } finally {
      if (isCurrent()) listBusy = false;
    }
  }

  async function loadRuns(identifier: string, offset = 0) {
    const token = ++runsRequest;
    runsBusy = true;
    runsError = '';
    try {
      const result = await shoeActivities(identifier, offset);
      if (!disposed && token === runsRequest && identifier === selected) runs = result;
    } catch (cause) {
      if (!disposed && token === runsRequest) runsError = errorMessage(cause, '无法读取关联活动');
    } finally {
      if (!disposed && token === runsRequest) runsBusy = false;
    }
  }

  async function loadDetail(identifier: string | null) {
    const token = ++detailRequest;
    runsRequest++;
    runs = null;
    runsBusy = false;
    runsError = detailError = actionError = '';
    detailBusy = identifier !== null;
    if (!identifier) {
      shoe = null;
      return;
    }
    try {
      const result = await getShoe(identifier);
      if (disposed || token !== detailRequest) return;
      shoe = result;
      if (focusNextDetail) {
        focusNextDetail = false;
        void tick().then(() => detailHeading?.focus({ preventScroll: true }));
      }
      void loadRuns(identifier);
    } catch (cause) {
      if (!disposed && token === detailRequest) detailError = errorMessage(cause, '无法读取跑鞋详情');
    } finally {
      if (!disposed && token === detailRequest) detailBusy = false;
    }
  }

  function filter(group: ShoeStatus) {
    if (group !== status) listRequest++;
    if (group !== status || id) void goto(href(group), { reset: false });
  }

  async function openDetail(event: MouseEvent, record: ShoeView) {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    if (event.currentTarget instanceof HTMLAnchorElement) {
      listPosition = { element: event.currentTarget, top: window.scrollY };
    }
    focusNextDetail = true;
    await goto(href(record.retired_on ? 'retired' : 'active', record.id), { reset: false });
    if (!disposed && shoe?.id === record.id) {
      await tick();
      focusNextDetail = false;
      detailHeading?.focus();
    }
  }

  async function backToList(event: MouseEvent) {
    if (!listPosition || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    const position = listPosition;
    listPosition = null;
    await goto(href(status), { reset: false });
    if (disposed) return;
    await tick();
    window.scrollTo({ top: position.top, behavior: 'instant' });
    position.element.focus({ preventScroll: true });
  }

  function openEditor(value: ShoeView | null, opener: HTMLElement | null) {
    restoreFocus = opener;
    editing = value;
  }

  function closeEditor() {
    editing = undefined;
    void tick().then(() => restoreFocus?.focus());
  }

  function openConfirmDialog(dialog: HTMLDialogElement, opener: HTMLElement | null) {
    dialogReturnFocus = opener;
    actionError = '';
    dialog.showModal();
  }

  function closeConfirmDialog() {
    actionError = '';
    if (dialogReturnFocus?.isConnected) dialogReturnFocus.focus();
    dialogReturnFocus = null;
  }

  async function saved(value: ShoeView) {
    const group = value.retired_on ? 'retired' : 'active';
    const creating = editing === null;
    closeEditor();
    message = creating ? '已添加跑鞋' : '已保存跑鞋';
    window.dispatchEvent(new CustomEvent('runnote-shoes-changed'));
    const target = href(group, value.id);
    const unchanged = target === page.url.pathname + page.url.search;
    focusNextDetail = creating;
    await goto(target, { reset: creating, replace: page.url.searchParams.has('add') });
    if (disposed) return;
    await loadList(group, group === lastStatus && !listError && !creating ? shoes?.offset : 0);
    if (unchanged) void loadDetail(value.id);
  }

  async function change(record: ShoeView, operation: 'status' | 'delete') {
    if (busy) return;
    busy = true;
    const token = ++actionRequest;
    actionError = '';
    message = '';
    try {
      if (operation === 'delete') {
        await deleteShoe(record.id);
        if (disposed || token !== actionRequest) return;
        dialogReturnFocus = null;
        deleteDialog.close();
        message = '已删除跑鞋';
        window.dispatchEvent(new CustomEvent('runnote-shoes-changed'));
        await goto(href(status), { replace: true, reset: false });
        if (!disposed && token === actionRequest) focusAddShoe = true;
      } else {
        const result = await editShoe(record.id, { retired: !record.retired_on });
        if (disposed || token !== actionRequest) return;
        if (retireDialog?.open) {
          dialogReturnFocus = null;
          retireDialog.close();
        }
        message = result.retired_on ? '跑鞋已退役' : '跑鞋已恢复使用';
        window.dispatchEvent(new CustomEvent('runnote-shoes-changed'));
        focusNextDetail = true;
        await goto(href(result.retired_on ? 'retired' : 'active', record.id), { reset: false });
        if (!disposed) void loadDetail(record.id);
      }
      if (!disposed) void loadList(status);
    } catch (cause) {
      if (!disposed && token === actionRequest) actionError = errorMessage(cause, '无法更新跑鞋');
    } finally {
      if (!disposed && token === actionRequest) busy = false;
    }
  }

  onMount(() => {
    mounted = true;
    if (page.url.searchParams.get('add') === '1') openEditor(null, document.getElementById('add-shoe'));
    return () => {
      disposed = true;
      listRequest++;
      detailRequest++;
      runsRequest++;
      actionRequest++;
    };
  });

  $effect(() => {
    const group = status;
    if (mounted) untrack(() => void loadList(group));
  });
  $effect(() => {
    const identifier = selected;
    if (mounted) untrack(() => void loadDetail(identifier));
  });
</script>

<svelte:head><title>{pageTitle('跑鞋', page.data.site)}</title></svelte:head>
<div class="shoes-page">
  {#if message}<p role="status" class="mb-4 text-sm text-muted-foreground">{message}</p>{/if}

  {#if !shoes && listBusy && !id}
    <PageSkeleton title="正在读取跑鞋…" />
  {:else}
    <div class="shoe-layout" class:show-detail={id !== null} class:single-column={!selected}>
      <section class="inventory min-w-0" aria-label="跑鞋列表" aria-busy={listBusy}>
        <div class="filter-row">
          <div class="underline-tabs" role="group" aria-label="跑鞋状态">
            <button type="button" aria-pressed={status === 'active'} onclick={() => filter('active')}>使用中</button>
            <button type="button" aria-pressed={status === 'retired'} onclick={() => filter('retired')}>已退役</button>
          </div>
          {#if matchedShoes && !listBusy}<span class="inventory-count">{matchedShoes.total} 双</span>{/if}
        </div>
        {#if listError}
          <FeedbackState kind="error" title={listError}>
            <button
              class="button-secondary min-h-11"
              onclick={() => loadList(status, lastStatus === status ? shoes?.offset : 0)}>重试</button
            >
          </FeedbackState>
        {/if}
        {#if matchedShoes?.items.length}
          <ul class="shoe-list">
            {#each matchedShoes.items as record (record.id)}
              <li>
                <a
                  class="shoe-card"
                  href={href(record.retired_on ? 'retired' : 'active', record.id)}
                  aria-current={selected === record.id ? 'true' : undefined}
                  data-shoe-id={record.id}
                  onclick={(event) => void openDetail(event, record)}
                >
                  <div class="flex items-start justify-between gap-2">
                    <div class="min-w-0">
                      <strong class="block">{record.name}</strong>
                      {#if details(record)}<p class="text-sm text-muted-foreground">{details(record)}</p>{/if}
                    </div>
                    <span aria-hidden="true" class="text-muted-foreground">›</span>
                  </div>
                  <div class="flex flex-wrap items-center justify-between gap-x-2 gap-y-1">
                    <strong class="shoe-km"
                      >{kmNumber(record.total_distance_m)}{' '}<span class="figure-unit">km</span></strong
                    >
                    {#if record.reminder}
                      <Stamp variant="badge" tone="warning" value={reminderLabel(record.reminder)} />
                    {:else if record.retired_on}
                      <Stamp variant="badge" tone="muted" value="已退役" />
                    {:else if record.replacement_distance_m}
                      <span class="shoe-threshold">阈值 {kmLabel(record.replacement_distance_m)}</span>
                    {/if}
                  </div>
                  <ShoeProgress shoe={record} />
                </a>
              </li>
            {/each}
          </ul>
          {#if matchedShoes.total > matchedShoes.limit}
            <div class="pagination" aria-label="跑鞋列表分页">
              <button
                class="button-secondary min-h-11"
                disabled={listBusy || matchedShoes.offset === 0}
                onclick={() => loadList(status, matchedShoes.offset - matchedShoes.limit)}>上一页</button
              >
              <span class="text-sm text-muted-foreground"
                >第 {Math.floor(matchedShoes.offset / matchedShoes.limit) + 1} 页</span
              >
              <button
                class="button-secondary min-h-11"
                disabled={listBusy || matchedShoes.offset + matchedShoes.limit >= matchedShoes.total}
                onclick={() => loadList(status, matchedShoes.offset + matchedShoes.limit)}>下一页</button
              >
            </div>
          {/if}
        {:else if !listBusy && !listError}
          <div class="mt-4">
            <FeedbackState title={status === 'active' ? '没有使用中的跑鞋' : '没有已退役的跑鞋'}>
              {#if status === 'active'}
                <button
                  type="button"
                  class="button-primary mt-3 min-h-11"
                  onclick={(event) => openEditor(null, event.currentTarget)}>＋ 添加跑鞋</button
                >
              {/if}
            </FeedbackState>
          </div>
        {/if}
      </section>

      {#if selected}
        <section class="detail min-w-0" aria-label="跑鞋详情" aria-busy={detailBusy}>
          {#if id}
            <div class="detail-back"><BackLink href={href(status)} label="跑鞋列表" onclick={backToList} /></div>
          {/if}
          {#if detailError}
            <FeedbackState kind="error" title={detailError}>
              <button class="button-secondary min-h-11" onclick={() => loadDetail(selected)}>重试</button>
            </FeedbackState>
          {/if}
          {#if freshShoe}
            {@const record = freshShoe}
            <div class="detail-card section-rule">
              <header class="flex items-start justify-between gap-3">
                <div class="min-w-0">
                  <div class="detail-title-row">
                    <h2 bind:this={detailHeading} tabindex="-1" class="detail-title">{record.name}</h2>
                    {#if record.retired_on}
                      <Stamp variant="badge" tone="muted" value="已退役" />
                    {:else if record.reminder}
                      <Stamp variant="badge" tone="warning" value={reminderLabel(record.reminder)} />
                    {/if}
                  </div>
                  {#if details(record)}<p class="text-sm text-muted-foreground">{details(record)}</p>{/if}
                </div>
                <button
                  class="button-secondary min-h-11"
                  disabled={busy}
                  type="button"
                  onclick={(event) => openEditor(record, event.currentTarget)}>编辑</button
                >
              </header>
              <ReceiptSurface variant="well" class="shoe-totals-well">
                <section class="totals" aria-label="里程">
                  <p class="text-sm text-muted-foreground">累计里程</p>
                  <p class="metric">
                    {kmNumber(record.total_distance_m)}{' '}<span class="figure-unit metric-unit">km</span>
                  </p>
                  {#if record.replacement_distance_m && !record.retired_on}
                    <div class="flex flex-wrap items-center justify-between gap-2 text-sm">
                      <span class:text-warning={record.reminder}
                        >{record.reminder ? reminderLabel(record.reminder) : '替换里程'}</span
                      >
                      <span class="shoe-threshold">阈值 {kmLabel(record.replacement_distance_m)}</span>
                    </div>
                    <ShoeProgress shoe={record} />
                    {#if record.remaining_distance_m}
                      <p class="text-sm text-muted-foreground">{remainingLabel(record.remaining_distance_m)}</p>
                    {/if}
                  {/if}
                  <div class="breakdown">
                    <LedgerRow label="初始里程" value={kmNumber(record.initial_distance_m)} unit="km" />
                    <LedgerRow label="已绑活动里程" value={kmNumber(record.activity_distance_m)} unit="km" />
                  </div>
                </section>
              </ReceiptSurface>

              <PerforatedDivider variant="plain" class="detail-perforation" />

              <section aria-labelledby="shoe-activity-title" aria-busy={runsBusy}>
                <header class="mb-2 flex flex-wrap items-center justify-between gap-2">
                  <h3 id="shoe-activity-title" class="section-subhead">关联活动</h3>
                  <span class="inventory-count">{record.activity_count} 次</span>
                </header>
                {#if runsError}
                  <FeedbackState kind="error" title={runsError}>
                    <button class="button-secondary min-h-11" onclick={() => loadRuns(record.id, runs?.offset)}
                      >重试</button
                    >
                  </FeedbackState>
                {/if}
                {#if runs?.items.length}
                  <ul>
                    {#each runs.items as activity (activity.id)}
                      <li>
                        <a class="activity-link" href={view.href('/activities/' + activity.id)}>
                          <time datetime={activity.activity_date}>{activity.activity_date}</time>
                          <span>{activity.title}</span>
                          <strong>{kmNumber(activity.distance_m)}{' '}<span class="figure-unit">km</span></strong>
                        </a>
                      </li>
                    {/each}
                  </ul>
                  {#if runs.total > runs.limit}
                    <div class="pagination" aria-label="关联活动分页">
                      <button
                        class="button-secondary min-h-11"
                        disabled={runsBusy || runs.offset === 0}
                        onclick={() => loadRuns(record.id, runs!.offset - runs!.limit)}>上一页</button
                      >
                      <span class="text-sm text-muted-foreground">第 {Math.floor(runs.offset / runs.limit) + 1} 页</span
                      >
                      <button
                        class="button-secondary min-h-11"
                        disabled={runsBusy || runs.offset + runs.limit >= runs.total}
                        onclick={() => loadRuns(record.id, runs!.offset + runs!.limit)}>下一页</button
                      >
                    </div>
                  {/if}
                {:else if runsBusy}
                  <p role="status" class="text-sm text-muted-foreground">正在读取关联活动…</p>
                {:else if !runsError}
                  <FeedbackState title="暂无关联活动">
                    <a class="button-secondary min-h-11" href={view.href('/activities')}>查看跑步记录</a>
                  </FeedbackState>
                {/if}
              </section>
              <details class="border-t border-border">
                <summary>跑鞋资料</summary>
                <div class="shoe-meta-ledger">
                  <LedgerRow label="购入日期" value={record.purchased_on ?? '—'} />
                  {#if record.retired_on}
                    <LedgerRow label="退役日期" value={record.retired_on} />
                  {/if}
                  {#if record.notes}
                    <div class="shoe-notes">
                      <span class="text-muted-foreground">备注</span>
                      <p class="whitespace-pre-wrap">{record.notes}</p>
                    </div>
                  {/if}
                </div>
              </details>
              <div class="detail-actions">
                <button
                  class="button-secondary min-h-11"
                  type="button"
                  disabled={busy}
                  onclick={(event) => {
                    if (record.retired_on) void change(record, 'status');
                    else openConfirmDialog(retireDialog, event.currentTarget);
                  }}>{record.retired_on ? '恢复使用' : '退役跑鞋'}</button
                >
                <button
                  class="button-secondary min-h-11 shoe-danger"
                  type="button"
                  disabled={busy}
                  onclick={(event) => openConfirmDialog(deleteDialog, event.currentTarget)}>删除跑鞋</button
                >
              </div>
              {#if actionError && !deleteDialog?.open && !retireDialog?.open}
                <p role="alert" class="shoe-danger text-sm">{actionError}</p>
              {/if}
            </div>
          {:else if detailBusy}
            <PageSkeleton title="正在读取跑鞋详情…" />
          {/if}
        </section>
      {/if}
    </div>
  {/if}

  <dialog
    bind:this={retireDialog}
    aria-labelledby="shoe-retire-title"
    oncancel={(event) => {
      if (busy) event.preventDefault();
    }}
    onclose={closeConfirmDialog}
  >
    <h2 class="text-xl font-semibold" id="shoe-retire-title">退役跑鞋？</h2>
    <p class="mt-2 text-muted-foreground">
      退役后将记录为今日退役，不再出现在新活动的可选绑定列表中，并停止替换里程提醒。历史关联活动与累计里程完整保留，随时可恢复使用。
    </p>
    {#if actionError}<p role="alert" class="shoe-danger mt-2 text-sm">{actionError}</p>{/if}
    <div class="mt-4 flex flex-wrap justify-end gap-2">
      <button class="button-secondary min-h-11" type="button" disabled={busy} onclick={() => retireDialog.close()}
        >取消</button
      >
      <button
        class="button-primary min-h-11"
        type="button"
        disabled={busy || !freshShoe}
        onclick={() => {
          if (freshShoe) void change(freshShoe, 'status');
        }}>{busy ? '处理中…' : '确认退役'}</button
      >
    </div>
  </dialog>

  <dialog
    bind:this={deleteDialog}
    aria-labelledby="shoe-delete-title"
    oncancel={(event) => {
      if (busy) event.preventDefault();
    }}
    onclose={closeConfirmDialog}
  >
    <h2 class="text-xl font-semibold" id="shoe-delete-title">删除跑鞋？</h2>
    <p class="mt-2 text-muted-foreground">删除后无法恢复。仍有关联活动的跑鞋可保留或退役。</p>
    {#if actionError}<p role="alert" class="shoe-danger mt-2 text-sm">{actionError}</p>{/if}
    <div class="mt-4 flex flex-wrap justify-end gap-2">
      <button class="button-secondary min-h-11" type="button" disabled={busy} onclick={() => deleteDialog.close()}
        >取消</button
      >
      <button
        class="button-primary min-h-11"
        type="button"
        disabled={busy || !freshShoe}
        onclick={() => {
          if (freshShoe) void change(freshShoe, 'delete');
        }}>{busy ? '删除中…' : '确认删除'}</button
      >
    </div>
  </dialog>

  {#if editing !== undefined}
    <ShoeEditor shoe={editing} onclose={closeEditor} onsave={(value) => void saved(value)} onexpired={expire} />
  {/if}
</div>

<style>
  .shoes-page {
    min-width: 0;
  }
  .shoe-layout {
    display: grid;
    align-items: start;
    gap: var(--space-8);
  }
  .filter-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    border-top: 2px solid var(--rule);
    border-bottom: 1px solid var(--border);
  }
  .filter-row .underline-tabs {
    flex-wrap: nowrap;
    margin-bottom: -1px;
  }
  .inventory-count {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
    color: var(--muted-foreground);
  }
  .shoe-list {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
  }
  .shoe-card {
    display: grid;
    gap: var(--space-2);
    padding: var(--space-4) var(--space-3);
    border-bottom: 1px solid var(--border);
    overflow-wrap: anywhere;
    transition: background-color var(--transition-control);
  }
  @media (hover: hover) {
    .shoe-card:hover {
      background: color-mix(in srgb, var(--foreground) 3%, transparent);
    }
  }
  .shoe-card[aria-current='true'] {
    background: var(--recap-well);
    box-shadow: inset 3px 0 0 var(--rule);
  }
  .shoe-km {
    font-size: var(--text-card);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
  }
  .shoe-threshold {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    color: var(--muted-foreground);
  }
  .detail-card {
    display: grid;
    gap: var(--space-4);
    overflow-wrap: anywhere;
  }
  .detail-title-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
  }
  .detail-title {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
  }
  .section-subhead {
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
  }
  .metric {
    font-size: var(--text-title);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-tight);
    letter-spacing: var(--tracking-tight);
    font-variant-numeric: tabular-nums;
  }
  .metric-unit {
    font-size: var(--text-card);
  }
  .detail-back {
    margin-bottom: var(--space-4);
  }
  .totals {
    display: grid;
    gap: var(--space-2);
  }
  .breakdown {
    display: grid;
    gap: 0;
    border-top: 1px dashed var(--perforation-line);
    margin-top: var(--space-2);
    padding-top: var(--space-2);
  }
  .shoes-page :global(.detail-perforation) {
    margin-block: var(--space-2);
  }
  .shoe-meta-ledger {
    display: grid;
    gap: var(--space-1);
    padding-bottom: var(--space-2);
  }
  .shoe-notes {
    display: grid;
    gap: var(--space-1);
    padding-top: var(--space-2);
    border-top: 1px solid var(--border);
    font-size: var(--text-small);
  }
  .activity-link {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-3);
    min-height: 2.75rem;
    border-top: 1px solid var(--border);
    padding-block: var(--space-2);
    font-size: var(--text-small);
  }
  .activity-link:hover {
    text-decoration: underline;
  }
  .activity-link time {
    font-family: var(--font-mono);
    color: var(--muted-foreground);
  }
  .activity-link strong {
    font-variant-numeric: tabular-nums;
    text-align: right;
  }
  .pagination {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    margin-top: var(--space-3);
  }
  .detail-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
    padding-top: var(--space-3);
    border-top: 1px solid var(--border);
  }
  .shoe-danger {
    color: var(--error);
    border-color: var(--error-border);
  }
  dialog {
    margin: auto;
    width: min(28rem, calc(100vw - var(--space-8)));
    padding: var(--space-6);
    border: 1px solid var(--border);
    border-radius: var(--radius-card);
    background: var(--surface);
    color: var(--foreground);
    overflow-wrap: anywhere;
  }
  dialog::backdrop {
    background: var(--surface-backdrop);
  }
  @media (min-width: 1024px) {
    .shoe-layout:not(.single-column) {
      grid-template-columns: minmax(0, 3fr) minmax(0, 7fr);
    }
    .detail-back {
      display: none;
    }
  }
  @media (max-width: 1023px) {
    .shoe-layout:not(.show-detail) .detail,
    .shoe-layout.show-detail .inventory {
      display: none;
    }
  }
  @media (max-width: 390px) {
    .activity-link {
      grid-template-columns: minmax(0, 1fr) minmax(0, auto);
    }
    .activity-link time {
      grid-column: 1 / -1;
    }
  }
</style>
