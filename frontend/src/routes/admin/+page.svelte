<script lang="ts">
  import { pageTitle } from '#lib/site.ts';
  import { page } from '$app/state';
  import AuthForm from '#lib/components/AuthForm.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';

  const currentUser = $derived(page.data.user);
  const isAdmin = $derived(!!currentUser?.is_admin);
  const hubTitle = $derived(isAdmin ? '站点管理' : '我的工作区');
  const hubMeta = $derived(
    currentUser
      ? [`@${currentUser.username}`, isAdmin ? '站主管理' : '个人工作区', currentUser.timezone]
          .filter(Boolean)
          .join(' · ')
      : undefined,
  );
</script>

<svelte:head><title>{pageTitle(currentUser ? '站点管理' : '管理员登录', page.data.site)}</title></svelte:head>
{#if currentUser}
  {#snippet hubColophon()}
    <div class="receipt-colophon" data-testid="admin-hub-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>管理档案</span>
        <span>{hubTitle} · @{currentUser.username}</span>
      </div>
    </div>
  {/snippet}
  <div class="editorial-page receipt-admin admin-hub-page">
    <ReceiptSurface variant="sheet" serrated punched testId="admin-hub-receipt" footer={hubColophon}>
      {#snippet header()}
        <PageHeader title={hubTitle} meta={hubMeta} />
      {/snippet}
      <section class="section-rule admin-hub-section" aria-labelledby="admin-title">
        <div class="admin-hub-head">
          <h2 id="admin-title">{hubTitle}</h2>
          <Stamp variant="badge" tone={isAdmin ? 'primary' : 'muted'} value={isAdmin ? '站主' : '个人账号'} />
        </div>
        <nav aria-label="管理入口" class="admin-hub-nav">
          <a class="button-secondary admin-hub-link" href="/workspace/activities">导入与管理记录</a>
          <a class="button-secondary admin-hub-link" href="/workspace/dashboard">目标与数据汇总</a>
          <a class="button-secondary admin-hub-link" href="/workspace/settings">账户设置</a>
          {#if isAdmin}<a class="button-secondary admin-hub-link" href="/admin/users">用户管理</a>{/if}
        </nav>
        <PerforatedDivider variant="plain" class="admin-hub-divider" />
        <ReceiptSurface variant="well" class="admin-status-well">
          <dl class="admin-status-ledger">
            <LedgerRow as="dl" label="账号" value={`@${currentUser.username}`} wrap />
            <LedgerRow as="dl" label="权限范围" value={isAdmin ? '站主（全站管理）' : '普通成员（本人工作区）'} wrap />
            <LedgerRow as="dl" label="个人展示" value={currentUser.showcase_enabled ? '已开启' : '未开启'} />
            <LedgerRow as="dl" label="时区" value={currentUser.timezone} wrap />
          </dl>
        </ReceiptSurface>
        <p class="admin-hub-status">
          {isAdmin ? '已以站主身份登录。' : '已登录个人账号。'}{currentUser.showcase_enabled
            ? '个人展示已开启，全部运动记录和完整轨迹均会公开展示；私人备注和源文件不公开。'
            : '个人展示尚未开启，本人仍可在工作区管理数据。'}
        </p>
      </section>
    </ReceiptSurface>
  </div>
{:else}<AuthForm />{/if}

<style>
  .admin-hub-page {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    min-width: 0;
  }
  .admin-hub-section {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .admin-hub-head {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-3);
    min-width: 0;
  }
  .admin-hub-section h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  .admin-hub-status {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .admin-status-ledger {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-1) var(--space-8);
    margin: 0;
    min-width: 0;
  }
  @media (min-width: 768px) {
    .admin-status-ledger {
      grid-template-columns: repeat(2, minmax(0, 1fr));
    }
  }
  .admin-hub-page :global(.admin-hub-divider) {
    margin-block: var(--space-2);
  }
  .admin-hub-nav {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-2);
    min-width: 0;
  }
  .admin-hub-link {
    justify-content: flex-start;
    min-width: 0;
  }
  @media (min-width: 640px) {
    .admin-hub-nav {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      gap: var(--space-3);
    }
  }
  @media (min-width: 1024px) {
    .admin-hub-nav {
      grid-template-columns: repeat(3, minmax(0, 1fr));
    }
  }
</style>
