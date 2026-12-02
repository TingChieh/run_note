<script lang="ts">
  import { onMount } from 'svelte';
  import FeedbackState from './FeedbackState.svelte';
  import ReceiptSection from './ReceiptSection.svelte';
  import { readShares, sharingWrite, type Share } from '#lib/api/sharing.ts';
  import { ActivityError, type Activity } from '#lib/api/activities.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  let { activity }: { activity: Activity } = $props();
  let links = $state<Share[]>([]), busy = $state(false), loadingShares = $state(true), message = $state(''), error = $state('');
  let sharesError = $state('');
  let activeId = '', shareToken = 0, disposed = false;
  async function reloadShares() { if (busy || loadingShares) return; loadingShares=true; sharesError=''; error=''; try { await refresh(); } catch(cause) { sharesError=cause instanceof Error?cause.message:'分享链接读取失败'; fail(cause); } finally { loadingShares=false; } }
  const base = $derived(`/api/v1/activities/${activity.id}`);
  function fail(cause: unknown) { error = cause instanceof Error ? cause.message : '操作失败，请重试'; if (cause instanceof ActivityError && cause.status === 401) redirectToLogin('expired'); }
  async function refresh(id = activity.id) { links = (await readShares(id)).items; sharesError=''; }
  async function run(action: () => Promise<void>) { if (busy) return; busy=true;error='';message='';try { await action(); } catch(cause) { fail(cause); } finally { busy=false; } }
  function revoke(id: string) { void run(async () => { await sharingWrite(`${base}/shares/${id}`,'DELETE'); await refresh(); message='分享已撤销，旧链接立即失效。'; }); }
  onMount(() => () => { disposed = true; shareToken++; });
  $effect(() => {
    const id = activity.id;
    if (id === activeId) return;
    const initial = activeId === '';
    activeId = id;
    const token = ++shareToken;
    if (initial) loadingShares = true;
    sharesError = ''; error = ''; message = '';
    void readShares(id)
      .then((result) => {
        if (disposed || token !== shareToken) return;
        links = result.items; sharesError = '';
      })
      .catch((cause) => {
        if (disposed || token !== shareToken) return;
        sharesError = cause instanceof Error ? cause.message : '分享链接读取失败';
        fail(cause);
      })
      .finally(() => {
        if (!disposed && token === shareToken) loadingShares = false;
      });
  });
</script>
{#if loadingShares || sharesError || links.length}
<ReceiptSection code="LEGACY SHARES" title="旧版分享链接" headingId="share-title" {busy} class="share-section section-hairline">
  <p class="text-sm text-muted-foreground">旧版摘要分享已停用，不能再创建新链接；此前创建的链接仍可在这里撤销。已被他人保存的摘要无法收回。</p>
  {#if loadingShares}<div class="mt-4"><FeedbackState kind="loading" title="正在读取分享链接…" /></div>{:else if sharesError}<button type="button" onclick={() => void reloadShares()} class="button-secondary mt-4">重试读取分享链接</button>{:else}<ul class="share-links hairline-rows mt-4">{#each links as link}<li class="flex flex-wrap items-center justify-between gap-3 py-2 text-sm"><span>{new Date(link.created_at).toLocaleString()} · {link.status==='active'?'有效':link.status==='revoked'?'已撤销':'已到期'} · {link.expires_at?`到期：${new Date(link.expires_at).toLocaleDateString()}`:'永久'}</span>{#if link.status==='active'}<button type="button" onclick={() => revoke(link.link_id)} disabled={busy} class="button-text revoke-link">撤销链接</button>{/if}</li>{/each}</ul>{/if}
  {#if busy}<div class="mt-4"><FeedbackState kind="loading" title="正在处理分享操作，请勿重复提交。" /></div>{/if}
  {#if message}<div class="mt-4"><FeedbackState kind="success" title={message} /></div>{/if}{#if error}<div class="mt-4"><FeedbackState kind="error" title={error} /></div>{/if}
</ReceiptSection>
{/if}

<style>
  :global(.share-section) { margin-top: var(--space-6); padding-top: var(--space-6); }
  .revoke-link { color: var(--error); text-decoration: underline; text-underline-offset: 0.2em; }
</style>
