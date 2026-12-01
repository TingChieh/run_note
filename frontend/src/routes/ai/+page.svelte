<script lang="ts">
  import { page } from '$app/state';
  import { pageTitle } from '#lib/site.ts';
  import { useViewContext } from '#lib/view-context.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import AssistantWorkbench from '#lib/components/ai/AssistantWorkbench.svelte';

  const view = useViewContext();
</script>

<svelte:head>
  <title>{pageTitle('AI 助手', page.data.site)}</title>
</svelte:head>

{#snippet colophon()}
  <div class="receipt-colophon" data-testid="ai-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <p class="ai-disclaimer" role="note">
      AI 回答基于你的运动数据汇总，仅供参考，不构成医疗或专业训练处方。疼痛或明显不适时请停止训练并寻求专业意见。
    </p>
  </div>
{/snippet}

<!-- Receipt-first assistant: desk -> continuous receipt sheet -> flush ticket cap -> conversation ledger + chat -> disclaimer colophon. -->
<div class="editorial-page ai-page receipt-ai">
  <ReceiptSurface variant="sheet" serrated punched testId="ai-receipt" footer={colophon}>
    {#snippet header()}
      <PageHeader title="AI 助手" />
    {/snippet}

    {#if view.manage}
      <AssistantWorkbench />
    {:else}
      <section class="readonly-wrap" aria-label="AI 助手访问说明">
        <p class="section-eyebrow" aria-hidden="true">ASSISTANT · AI 助手</p>
        <p class="status-strip readonly-notice" role="note" data-testid="ai-anonymous-notice">
          AI 助手仅面向已登录用户开放，发起对话需要登录本人账号。
        </p>
        <div class="readonly-links">
          <a class="button-secondary" href={view.href('/dashboard')}>数据汇总</a>
          <a class="button-secondary" href={view.href('/activities')}>跑步记录</a>
          <a class="button-secondary" href={view.href('/footprints')}>个人足迹</a>
        </div>
      </section>
    {/if}
  </ReceiptSurface>
</div>

<style>
  .ai-page {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
    min-width: 0;
  }
  .ai-page :global(.receipt-body) {
    padding-top: clamp(1rem, 2vw, 1.75rem);
  }
  .readonly-wrap {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
  }
  .section-eyebrow {
    margin: 0;
    color: var(--primary);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
  }
  .readonly-notice {
    margin: 0;
  }
  .readonly-links {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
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
  .ai-disclaimer {
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    line-height: var(--line-height-body);
  }
</style>
