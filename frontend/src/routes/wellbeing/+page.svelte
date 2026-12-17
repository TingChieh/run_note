<script lang="ts">
  import { onMount } from 'svelte';
  import { cubicIn, cubicOut } from 'svelte/easing';
  import { fly } from 'svelte/transition';
  import { beforeNavigate, goto } from '$app/navigation';
  import { page } from '$app/state';
  import { pageTitle } from '#lib/site.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import WellbeingDayEditor from '#lib/components/WellbeingDayEditor.svelte';
  import WellbeingMedications from '#lib/components/WellbeingMedications.svelte';
  import WellbeingHistory from '#lib/components/WellbeingHistory.svelte';
  import WellbeingReport from '#lib/components/WellbeingReport.svelte';
  import WellbeingTrends from '#lib/components/WellbeingTrends.svelte';
  import WellbeingDeviceData from '#lib/components/WellbeingDeviceData.svelte';
  import { todayIn } from '#lib/api/wellbeing.ts';
  import { loginRedirectPending, redirectToLogin } from '#lib/api/auth.ts';
  import { keepSessionDrafts } from '#lib/session-draft.ts';
  // Only session expiry keeps unsaved journal forms in this tab's sessionStorage.
  type Tab = 'today' | 'medications' | 'history' | 'trends' | 'report' | 'device';
  const TABS: { id: Tab; label: string }[] = [
    { id: 'today', label: '今日' },
    { id: 'medications', label: '药物' },
    { id: 'history', label: '历史' },
    { id: 'trends', label: '趋势' },
    { id: 'report', label: '总结' },
    { id: 'device', label: '设备' },
  ];
  const timezone = $derived(page.data.user?.timezone ?? 'Asia/Shanghai');
  let today = $state(todayIn(page.data.user?.timezone ?? 'Asia/Shanghai'));
  const initial = page.url.searchParams.get('tab');
  let tab = $state<Tab>(TABS.some((item) => item.id === initial) ? (initial as Tab) : 'today');
  let unsaved = $state(false);
  // Switching sections slides the page the way the tabs are laid out: a section further right comes in from the right, one further left from the left.
  let direction = $state(1);
  const motionMs = (ms: number) => (matchMedia('(prefers-reduced-motion: reduce)').matches ? 0 : ms);

  /** True when it is fine to leave the current work; otherwise asks first so a draft is never dropped silently. */
  function canLeave(): boolean {
    return !unsaved || window.confirm('有未保存的内容，离开后会丢失。确定离开吗？');
  }
  function choose(next: Tab) {
    if (next === tab || !canLeave()) return;
    direction = TABS.findIndex((item) => item.id === next) > TABS.findIndex((item) => item.id === tab) ? 1 : -1;
    unsaved = false;
    tab = next;
  }
  function authRequired() {
    // Several panes and their nested requests can notice the same expiry during a transition.
    if (loginRedirectPending()) return;
    keepSessionDrafts();
    redirectToLogin('expired');
  }
  beforeNavigate(({ cancel, willUnload }) => {
    // Leaving for the login page after the session ended: the day's answers are already kept as a session draft
    // and cannot be saved here any more, so do not ask the browser's "leave this site?" question.
    if (!unsaved || (willUnload && loginRedirectPending())) return;
    if (willUnload || !window.confirm('有未保存的内容，离开后会丢失。确定离开吗？')) cancel();
  });
  onMount(() => {
    const url = new URL(window.location.href);
    if (url.search) void goto(url.pathname, { state: page.state, shallow: true, replace: true }).catch(() => {});
    const refresh = () => {
      if (document.visibilityState === 'visible' && !unsaved) today = todayIn(timezone);
    };
    document.addEventListener('visibilitychange', refresh);
    return () => document.removeEventListener('visibilitychange', refresh);
  });
</script>

<svelte:head><title>{pageTitle('身心健康', page.data.site)}</title></svelte:head>

{#snippet tabs()}
  <div class="underline-tabs wellbeing-tabs" role="group" aria-label="身心健康分区">
    {#each TABS as item (item.id)}<button
        type="button"
        aria-pressed={tab === item.id}
        onclick={() => choose(item.id)}
        data-testid={`wellbeing-tab-${item.id}`}>{item.label}</button
      >{/each}
  </div>
{/snippet}

{#snippet colophon()}
  <div class="receipt-colophon" data-testid="wellbeing-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <details class="privacy">
      <summary>这些记录如何保存</summary>
      <ul class="privacy-ledger" aria-label="身心健康记录的保存与可见范围">
        <LedgerRow as="li" label="可见范围" value="仅登录后的本人" wrap />
        <LedgerRow as="li" label="公开主页、足迹墙、分享链接与跑步海报" value="不出现" wrap />
        <LedgerRow as="li" label="AI 助手与第三方" value="不发送" wrap />
        <LedgerRow
          as="li"
          label="草稿"
          sublabel="登录过期时仅在当前标签页暂存"
          value="同一账号可在 2 小时内恢复"
          wrap
        />
      </ul>
    </details>
    <div class="colophon-meta">
      <span aria-hidden="true">PRIVATE JOURNAL · 身心健康</span>
      <Stamp variant="badge" tone="muted" value="仅本人可见" />
    </div>
  </div>
{/snippet}

<!-- Receipt-first private journal: desk -> receipt sheet -> ticket cap (title, disclaimer, section tabs) -> section -> privacy colophon. -->
<div class="editorial-page receipt-wellbeing">
  <ReceiptSurface variant="sheet" serrated punched testId="wellbeing-receipt" footer={colophon}>
    {#snippet header()}
      <PageHeader title="身心健康" meta="仅作个人记录，不提供诊断或用药建议" footer={tabs} />
    {/snippet}
    <div class="wellbeing-page" data-testid="wellbeing-page">
      <!-- The old section slides out while the new one slides in over it (same grid cell), so the page never blinks empty. -->
      <div class="stage">
        {#key tab}
          <div
            class="pane"
            in:fly={{ x: direction * 64, duration: motionMs(340), easing: cubicOut }}
            out:fly={{ x: -direction * 64, duration: motionMs(200), easing: cubicIn }}
          >
            {#if tab === 'today'}<WellbeingDayEditor
                day={today}
                onauthrequired={authRequired}
                onunsaved={(value) => {
                  unsaved = value;
                }}
              />{/if}
            {#if tab === 'medications'}<WellbeingMedications {today} {timezone} onauthrequired={authRequired} />{/if}
            {#if tab === 'history'}<WellbeingHistory
                {today}
                {timezone}
                onunsaved={(value) => {
                  unsaved = value;
                }}
                onrequestswitch={canLeave}
                onauthrequired={authRequired}
              />{/if}
            {#if tab === 'trends'}<WellbeingTrends onauthrequired={authRequired} />{/if}
            {#if tab === 'report'}<WellbeingReport {today} {timezone} onauthrequired={authRequired} />{/if}
            {#if tab === 'device'}<WellbeingDeviceData {timezone} onauthrequired={authRequired} />{/if}
          </div>
        {/key}
      </div>
    </div>
  </ReceiptSurface>
</div>

<style>
  .receipt-wellbeing {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    min-width: 0;
  }
  .receipt-wellbeing :global(.receipt-body) {
    padding-top: clamp(1rem, 2vw, 1.75rem);
  }
  /* The tabs close the ticket cap: a hairline in the cap ink, the current one underlined in that ink. */
  .wellbeing-tabs {
    width: 100%;
    max-width: 100%;
    margin-top: var(--space-3);
    gap: 0 var(--space-6);
    border-bottom: 1px solid color-mix(in srgb, var(--receipt-cap-ink) 20%, transparent);
    scrollbar-width: none;
  }
  .wellbeing-tabs::-webkit-scrollbar {
    display: none;
  }
  .wellbeing-tabs > button {
    margin-bottom: -1px;
    white-space: nowrap;
    color: var(--receipt-cap-muted);
  }
  @media (hover: hover) {
    .wellbeing-tabs > button:hover {
      color: var(--receipt-cap-ink);
    }
  }
  .wellbeing-tabs > button[aria-pressed='true'] {
    border-bottom-color: var(--receipt-cap-ink);
    color: var(--receipt-cap-ink);
  }
  .wellbeing-tabs > button:focus-visible {
    outline-color: var(--receipt-cap-ink);
  }
  @media (max-width: 479px) {
    /* A slightly narrower margin on phones keeps each widget full width, wide enough to turn its dial with a thumb. */
    .receipt-wellbeing :global(.receipt-document) {
      --receipt-sheet-pad: 0.75rem;
    }
    .wellbeing-tabs {
      gap: 0;
    }
    .wellbeing-tabs > button {
      flex: 1 1 0;
      min-width: 0;
      padding-inline: var(--space-1);
    }
  }
  /* The sections print on the receipt paper: fills that were the white card surface take the paper colour. */
  .wellbeing-page {
    --surface: var(--paper);
    display: grid;
    gap: var(--space-6);
    min-width: 0;
  }
  .stage {
    display: grid;
    min-width: 0;
    overflow-x: clip;
  }
  .pane {
    grid-area: 1 / 1;
    min-width: 0;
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
  .privacy {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .privacy summary {
    display: flex;
    align-items: center;
    min-height: 2.75rem;
    width: fit-content;
    cursor: pointer;
    color: var(--primary);
    font-weight: var(--weight-medium);
  }
  .privacy summary:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  .privacy-ledger {
    display: grid;
    gap: var(--space-1);
    max-width: 48rem;
    margin: var(--space-1) 0 0;
    padding: 0;
    list-style: none;
    color: var(--foreground);
  }
  .colophon-meta {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
  }
  /* Forced colours turn the idle tabs' transparent underline into text colour; keep only the current one underlined,
     sitting above the cap hairline instead of over it so the hairline stays unbroken. */
  @media (forced-colors: active) {
    .wellbeing-tabs > button {
      margin-bottom: 0;
      border-bottom-color: Canvas;
    }
    .wellbeing-tabs > button[aria-pressed='true'] {
      border-bottom-color: Highlight;
    }
  }
</style>
