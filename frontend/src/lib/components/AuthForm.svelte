<script lang="ts">
  import { pageTitle } from '#lib/site.ts';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import { onMount, tick } from 'svelte';
  import { page } from '$app/state';
  import { authWrite, safeNext } from '#lib/api/auth.ts';
  import { claimRecordingAccountAtomic } from '#lib/recording-store.ts';
  import { purgeForeignSessionDrafts } from '#lib/session-draft.ts';
  let email = $state(''),
    password = $state('');
  let errorElement = $state<HTMLDivElement>();
  let showPassword = $state(false);
  let busy = $state(false),
    ready = $state(false),
    message = $state('');
  onMount(() => {
    ready = true;
  });
  const label = '登录';
  async function submit(event: SubmitEvent) {
    event.preventDefault();
    if (busy) return;
    busy = true;
    message = '';
    try {
      const result = await authWrite('login', { email, password });
      password = '';
      if (result.user?.id) {
        purgeForeignSessionDrafts(result.user.id);
        await claimRecordingAccountAtomic(result.user.id).catch(() => {});
      }
      window.location.assign(
        safeNext(page.url.searchParams.get('next') ?? (result.user?.is_admin ? '/' : '/workspace/dashboard')),
      );
    } catch (cause) {
      password = '';
      message = cause instanceof Error ? cause.message : '认证失败，请重试';
      busy = false;
      await tick();
      errorElement?.focus();
    }
  }
</script>

<svelte:head><title>{pageTitle(label, page.data.site)}</title></svelte:head>
{#snippet authColophon()}
  <div class="receipt-colophon" data-testid="admin-auth-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <div class="auth-colophon-row">
      <p class="auth-back"><a href="/">← 返回展示页面</a></p>
      <Stamp variant="badge" tone="muted" value="受管账号" />
    </div>
  </div>
{/snippet}
<div class="editorial-page receipt-admin auth-receipt-shell">
  <ReceiptSurface variant="sheet" serrated testId="admin-auth-receipt" footer={authColophon}>
    {#snippet header()}
      <PageHeader title={label} meta="身份验证 · 管理员与已启用成员" description="使用已启用账号的邮箱和密码登录。" />
    {/snippet}
    <div class="auth-sheet-body">
      {#if page.url.searchParams.has('next') || page.url.searchParams.get('reason') === 'changed' || page.url.searchParams.get('reason') === 'expired'}
        <div class="auth-notice">
          <FeedbackState kind="empty" title="请登录后继续。会话可能已过期或身份已发生变化。" />
        </div>
      {:else if page.url.searchParams.get('reason') === 'logout'}
        <div class="auth-notice"><FeedbackState kind="success" title="已退出登录。" /></div>
      {/if}
      <noscript><p role="alert" class="auth-notice">请启用 JavaScript 后使用认证页面。</p></noscript>
      <form
        aria-describedby={message ? 'auth-error' : undefined}
        method="POST"
        onsubmit={submit}
        class="auth-form"
        aria-busy={busy}
      >
        <label class="auth-field">
          <span>邮箱</span>
          <input
            disabled={busy}
            name="email"
            type="email"
            bind:value={email}
            required
            maxlength="254"
            autocomplete="email"
            class="text-field"
          />
        </label>
        <label class="auth-field">
          <span>密码</span>
          <input
            disabled={busy}
            name="password"
            type={showPassword ? 'text' : 'password'}
            bind:value={password}
            required
            minlength="12"
            maxlength="128"
            autocomplete="current-password"
            aria-describedby="password-help"
            class="text-field"
          />
        </label>
        <div class="auth-password-meta">
          <p id="password-help" class="auth-help">12–128 个字符。密码不会保存在浏览器本地存储中。</p>
          <button
            type="button"
            class="button-secondary button-compact auth-password-toggle"
            aria-pressed={showPassword}
            disabled={busy}
            onclick={() => {
              showPassword = !showPassword;
            }}>{showPassword ? '隐藏密码' : '显示密码'}</button
          >
        </div>
        {#if busy}<FeedbackState kind="loading" title="正在验证账户，请勿重复提交。" />{/if}
        {#if message}<div id="auth-error" tabindex="-1" bind:this={errorElement}>
            <FeedbackState kind="error" title={message} />
          </div>{/if}
        <button type="submit" disabled={busy || !ready} class="button-primary auth-submit"
          >{busy ? '处理中…' : label}</button
        >
      </form>
    </div>
  </ReceiptSurface>
</div>

<style>
  .auth-receipt-shell {
    width: 100%;
    min-width: 0;
  }
  .auth-sheet-body {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .auth-notice {
    min-width: 0;
  }
  .auth-form {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .auth-field {
    display: grid;
    gap: var(--space-2);
    min-width: 0;
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
    color: var(--foreground);
  }
  .auth-field input {
    width: 100%;
    min-width: 0;
    min-height: 2.75rem;
    border-color: var(--control-border);
    border-radius: var(--radius-control);
  }
  .auth-password-meta {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
    min-width: 0;
  }
  .auth-password-toggle {
    min-height: 2.75rem;
    min-width: 2.75rem;
    padding: 0.5rem 0.75rem;
    flex-shrink: 0;
  }
  .auth-help {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    line-height: var(--line-height-body);
  }
  .auth-submit {
    width: 100%;
    justify-content: center;
  }
  .auth-colophon-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-3);
    min-width: 0;
  }
  .auth-back {
    margin: 0;
    font-size: var(--text-small);
  }
  .auth-back a {
    display: inline-flex;
    align-items: center;
    min-height: 2.75rem;
    color: var(--primary);
    font-weight: var(--weight-medium);
    text-decoration: underline;
    text-underline-offset: 0.2em;
  }
</style>
