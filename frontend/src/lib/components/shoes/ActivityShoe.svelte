<script lang="ts">
  import { onMount, untrack } from 'svelte';
  import { listShoes, readBinding, saveBinding, ShoeError, type ShoeRef } from '#lib/api/shoes.ts';
  import { useViewContext } from '#lib/view-context.ts';

  let { id, onauthrequired }: { id: string; onauthrequired: (cause: ShoeError) => void } = $props();
  const view = useViewContext();
  let current = $state<ShoeRef | null>(null);
  let options = $state<ShoeRef[]>([]);
  let choice = $state('');
  let ready = $state(false);
  let busy = $state(false);
  let fault = $state('');
  let message = $state('');
  let disposed = false;
  let request = 0;
  let loadedFor = '';
  const selectId = $props.id();

  function showError(error: unknown, fallback: string) {
    if (error instanceof ShoeError && error.status === 401) {
      current = null;
      options = [];
      choice = '';
      ready = false;
      onauthrequired(error);
      return;
    }
    if (loadedFor !== id) {
      current = null;
      choice = '';
      ready = false;
    }
    fault = error instanceof Error ? error.message : fallback;
  }

  async function load(targetId = id) {
    const token = ++request;
    busy = true;
    fault = '';
    if (loadedFor !== targetId) message = '';
    try {
      const [binding, first] = await Promise.all([readBinding(targetId), listShoes('active', 0, 'name', 100)]);
      const available = first.items;
      for (let offset = first.limit; offset < first.total; offset += first.limit) {
        if (disposed || token !== request) return;
        available.push(...(await listShoes('active', offset, 'name', first.limit)).items);
      }
      if (disposed || token !== request) return;
      loadedFor = targetId;
      current = binding.shoe;
      options = [...new Map(available.map((shoe) => [shoe.id, shoe])).values()];
      choice = current?.id ?? '';
      ready = true;
    } catch (error) {
      if (!disposed && token === request) showError(error, '无法读取跑鞋');
    } finally {
      if (!disposed && token === request) busy = false;
    }
  }

  async function save(event: SubmitEvent) {
    event.preventDefault();
    if (busy || choice === (current?.id ?? '')) return;
    const token = ++request;
    busy = true;
    fault = '';
    message = '';
    try {
      const result = await saveBinding(id, choice || null);
      if (disposed || token !== request) return;
      current = result.shoe;
      choice = current?.id ?? '';
      message = current ? '已保存跑鞋' : '已解绑跑鞋';
      window.dispatchEvent(new CustomEvent('runnote-shoes-changed'));
    } catch (error) {
      if (!disposed && token === request) showError(error, '无法保存跑鞋');
    } finally {
      if (!disposed && token === request) busy = false;
    }
  }

  onMount(() => {
    return () => {
      disposed = true;
      request++;
    };
  });
  $effect(() => {
    const targetId = id;
    untrack(() => {
      void load(targetId);
    });
  });
</script>

<section class="shoe-binding" aria-label="活动的跑鞋">
  {#if ready}
    <div class="shoe-head">
      <div class="min-w-0">
        <p class="shoe-eyebrow" aria-hidden="true">SHOE BINDING</p>
        <div class="shoe-title-row">
          <span class="shoe-title">跑鞋</span>
          <span class="shoe-current">
            {current?.name ?? '未绑定'}{current?.retired_on ? '（已退役）' : ''}
          </span>
        </div>
      </div>
      <a
        class="button-text"
        href={view.href(
          current
            ? `/settings/shoes?${new URLSearchParams({ ...(current.retired_on ? { status: 'retired' } : {}), id: current.id })}`
            : '/settings/shoes',
        )}>管理跑鞋 →</a
      >
    </div>
    <form class="flex flex-wrap items-end gap-3" onsubmit={save} aria-busy={busy}>
      <div class="min-w-0 flex-1 basis-48">
        <label class="sr-only" for={selectId}>选择活动穿着的跑鞋</label>
        <select
          id={selectId}
          class="shoe-select"
          bind:value={choice}
          disabled={busy}
        >
          <option value="">不绑定</option>
          {#if current && !options.some((shoe) => shoe.id === current?.id)}
            <option value={current.id}>{current.name}{current.retired_on ? '（已退役）' : ''}</option>
          {/if}
          {#each options as shoe (shoe.id)}
            <option value={shoe.id}>{shoe.name}</option>
          {/each}
        </select>
      </div>
      <button class="button-secondary min-h-11" type="submit" disabled={busy || choice === (current?.id ?? '')}>
        {busy ? '保存中…' : '保存跑鞋'}
      </button>
    </form>
    {#if !options.length}
      <a class="button-secondary mt-3 min-h-11" href={view.href('/settings/shoes?add=1')}>添加跑鞋</a>
    {/if}
    {#if message}<p class="mt-2 text-sm text-muted-foreground" role="status">{message}</p>{/if}
  {:else if busy}
    <p role="status" class="text-sm text-muted-foreground">正在读取跑鞋…</p>
  {/if}
  {#if fault}
    <p role="alert" class="mt-2 text-sm" style:color="var(--error)">{fault}</p>
    {#if !ready}
      <button class="button-secondary mt-2 min-h-11" type="button" onclick={() => void load(id)}>重试读取跑鞋</button>
    {/if}
  {/if}
</section>

<style>
  .shoe-binding {
    min-width: 0;
  }
  .shoe-head {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    margin-bottom: var(--space-3);
  }
  .shoe-eyebrow {
    margin: 0 0 var(--space-1);
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    line-height: var(--line-height-solid);
  }
  .shoe-title-row {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    gap: var(--space-2) var(--space-3);
  }
  .shoe-title {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-title);
  }
  .shoe-current {
    font-size: var(--text-small);
    color: var(--muted-foreground);
    overflow-wrap: anywhere;
  }
  .shoe-select {
    width: 100%;
    min-height: 2.75rem;
    padding: 0 var(--space-3);
    border: 1px solid var(--control-border, var(--border));
    border-radius: var(--radius-control);
    background: var(--surface);
    color: var(--foreground);
  }
</style>
