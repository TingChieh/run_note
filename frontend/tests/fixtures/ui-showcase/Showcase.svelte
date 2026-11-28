<script lang="ts">
  import PageHeader from '../../../src/lib/components/PageHeader.svelte';
  import FeedbackState from '../../../src/lib/components/FeedbackState.svelte';
  import PageSkeleton from '../../../src/lib/components/PageSkeleton.svelte';
  import MetricSummary from '../../../src/lib/components/MetricSummary.svelte';
  import DatePicker from '../../../src/lib/components/DatePicker.svelte';
  import TimePicker from '../../../src/lib/components/TimePicker.svelte';
  import ImageUpload from '../../../src/lib/components/ImageUpload.svelte';
  import BasemapPicker from '../../../src/lib/components/BasemapPicker.svelte';
  import type { BasemapPreference } from '../../../src/lib/api/map-style.ts';
  import ThemeToggle from '../../../src/lib/components/ThemeToggle.svelte';
  import SaveBar from '../../../src/lib/components/SaveBar.svelte';
  import AnchoredPanel from '../../../src/lib/components/AnchoredPanel.svelte';
  import GoalRing from '../../../src/lib/components/GoalRing.svelte';
  import RecordsBanner from '../../../src/lib/components/RecordsBanner.svelte';
  import ReceiptSurface from '../../../src/lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '../../../src/lib/components/PerforatedDivider.svelte';
  import ReceiptSection from '../../../src/lib/components/ReceiptSection.svelte';
  import Stamp from '../../../src/lib/components/Stamp.svelte';
  import LedgerRow from '../../../src/lib/components/LedgerRow.svelte';
  import PunchChart from '../../../src/lib/components/PunchChart.svelte';
  import type { Trends } from '../../../src/lib/api/statistics.ts';
  import type { CategoryBest, Totals } from '../../../src/lib/api/records.ts';
  import { liquidGlass } from '../../../src/lib/styles/liquid-glass.ts';

  let basemap = $state<BasemapPreference>('auto');
  let name = $state('轻松跑示例');
  let date = $state('2026-10-16');
  let time = $state('09:30');
  let recovered = $state(false);
  let saved = $state(false);
  let publicProfile = $state(false), saved0 = $state(false), segment = $state('all'), draftTitle = $state('RunNote');
  const barDirty = $derived(publicProfile !== saved0 || draftTitle !== 'RunNote');
  // Synthetic personal records: invented IDs, dates and paces; no real runs.
  const run = (n: number, date: string, distance: string, duration: string, pace: string) => ({ activity_id: `${String(n).repeat(8)}-0000-4000-8000-000000000000`, activity_date: date, distance_m: distance, duration_seconds: duration, avg_pace_seconds_per_km: pace });
  const none = (category: '5km' | '10km'): CategoryBest => ({ category, best: null, first: null, pace_gain_seconds_per_km: null });
  const five: CategoryBest = { category: '5km', best: { ...run(1, '2026-03-05', '5000.000', '1650.000', '330.000'), qualifying_count: 4 }, first: run(2, '2025-01-12', '5000.000', '1860.000', '372.000'), pace_gain_seconds_per_km: '42.000' };
  const ten: CategoryBest = { category: '10km', best: { ...run(3, '2025-09-20', '10050.000', '3467.000', '345.000'), qualifying_count: 6 }, first: run(4, '2025-04-06', '10000.000', '3960.000', '396.000'), pace_gain_seconds_per_km: '51.000' };
  const once: CategoryBest = { category: '10km', best: { ...run(5, '2026-08-16', '10200.000', '3672.000', '360.000'), qualifying_count: 1 }, first: run(5, '2026-08-16', '10200.000', '3672.000', '360.000'), pace_gain_seconds_per_km: null };
  const totals: Totals = { activity_count: 44, distance_m: '451000.000', activity_days: 42, avg_pace_seconds_per_km: '347.000', first_activity_date: '2025-01-12' };
  const noTotals: Totals = { activity_count: 0, distance_m: '0', activity_days: 0, avg_pace_seconds_per_km: null, first_activity_date: null };
  const metrics = [
    { label: '距离', value: '12.34 km', icon: 'distance' as const },
    { label: '计时用时', value: '01:08:30', icon: 'duration' as const },
    { label: '平均配速', value: '—', icon: 'pace' as const }
  ];
  const sampleTrends: Trends = {
    period: 'month',
    date_from: '2026-01-01',
    date_to: '2027-01-01',
    week_start: 'monday',
    date_assignment: 'activity_local_date',
    buckets: [28, 31, 42, 36, 45, 33, 0, 30, 38, 57.4, 42.6, 0].map((kmVal, i) => ({
      bucket_start: `2026-${String(i + 1).padStart(2, '0')}-01`,
      bucket_end: i === 11 ? '2027-01-01' : `2026-${String(i + 2).padStart(2, '0')}-01`,
      is_partial: i === 10,
      activity_count: kmVal > 0 ? Math.max(1, Math.round(kmVal / 6)) : 0,
      distance_m: String(Math.round(kmVal * 1000)),
      duration_sum_seconds: kmVal > 0 ? Math.round(kmVal * 340) : null,
      known_duration_count: kmVal > 0 ? Math.max(1, Math.round(kmVal / 6)) : 0,
      missing_duration_count: 0,
      activity_days: kmVal > 0 ? Math.max(1, Math.round(kmVal / 6)) : 0,
      pace_eligible_count: kmVal > 0 ? Math.max(1, Math.round(kmVal / 6)) : 0,
      pace_eligible_distance_m: String(Math.round(kmVal * 1000)),
      avg_pace_seconds_per_km: kmVal > 0 ? String(350 - (i % 5) * 6) : null,
      quality_warning_count: 0,
      date_assignment: 'activity_local_date',
    })),
  };
</script>

<div class="sport-theme" use:liquidGlass>
  <a class="skip-link" href="#showcase-main">跳到展示内容</a>
  <main id="showcase-main" class="page-content showcase" aria-label="组件展示">
    <div class="showcase-top"><p>RunNote · Design System</p><ThemeToggle /></div>
    <div data-testid="visual-reference" class="reference">
      <PageHeader title="RunNote 组件展示" description="延续顶部玻璃导航、浅色奶油页头（深色为中性）与圆角表面。这里使用合成数据，展示公共组件及原生控件的现有组合。">
        {#snippet actions()}<a href="#controls" class="button-secondary">查看控件</a>{/snippet}
      </PageHeader>
      <MetricSummary items={metrics} />
      <div class="reference-states">
        <FeedbackState kind="empty" title="还没有训练记录">导入后将在这里显示。</FeedbackState>
        <FeedbackState kind="success" title="示例已准备就绪">缺失值使用 —，有效零值保留 0。</FeedbackState>
      </div>
    </div>

    <section id="controls" class="aux-panel" aria-labelledby="controls-title">
      <h2 id="controls-title">原生控件与交互状态</h2>
      <p class="description">沿用现有样式与玻璃增强；表单仅在本页保存展示状态。</p>
      <div class="control-row">
        <button type="button" class="bg-primary text-primary-foreground px-4 py-2" onclick={() => { saved = true; }}>主要操作</button>
        <button type="button" class="button-secondary">次要操作</button>
        <button type="button" class="button-secondary text-destructive">危险操作示例</button>
        <button type="button" class="button-secondary" aria-label="刷新示例"><svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5M19 12a7 7 0 0 0-12-5M5 12a7 7 0 0 0 12 5" /></svg></button>
        <button type="button" class="button-secondary" disabled>不可用操作</button>
        <button type="button" class="button-secondary" disabled aria-busy="true">正在保存…</button>
      </div>
      <form onsubmit={event => { event.preventDefault(); saved = true; }}>
        <div class="field-grid">
          <div class="field"><label for="training-name">训练名称</label><input id="training-name" class="border px-3 py-2" bind:value={name} required aria-describedby="name-help" /><span id="name-help" class="description">失败和外观切换时保留草稿。</span></div>
          <div class="field"><label for="training-type">训练类型</label><select id="training-type" class="border px-3 py-2"><option>轻松跑</option><option>恢复跑</option><option>间歇跑</option></select></div>
          <label>训练备注<textarea class="border px-3 py-2" rows="3" placeholder="仅用于本页演示"></textarea></label>
          <label>禁用输入<input class="border px-3 py-2" value="不可编辑" disabled /></label>
          <DatePicker label="训练日期" bind:value={date} min="2026-10-10" max="2026-10-20" required />
          <DatePicker label="禁用日期" value="2026-10-16" disabled />
          <TimePicker label="服药时间" bind:value={time} max="18:30" now="18:30" required />
          <TimePicker label="禁用时间" value="09:30" disabled />
        </div>
        <div class="control-row">
          <label class="choice"><input type="checkbox" /> 包含恢复训练</label>
          <fieldset><legend>展示范围</legend><label class="choice"><input type="radio" name="scope" value="week" checked /> 本周</label><label class="choice"><input type="radio" name="scope" value="month" /> 本月</label></fieldset>
          <button type="submit" class="button-secondary">保存展示草稿</button>
        </div>
      </form>
      {#if saved}<FeedbackState kind="success" title="展示草稿已保存">仅保留在当前页面，没有发送请求。</FeedbackState>{/if}
    </section>

    <section class="aux-panel" aria-labelledby="basemap-title">
      <h2 id="basemap-title">底图选择</h2><p class="description">菜单从图层按钮展开，选择、Esc 或点击外部时收回；日期与下拉选项复用相同动效。此处仅展示控件，不加载地图资源。</p>
      <div style="position:relative;height:5rem"><BasemapPicker preference={basemap} style={basemap === 'auto' ? 'positron' : basemap} status="ready" onselect={value => { basemap = value; }} /></div>
    </section>
    <section id="anchored" class="aux-panel" aria-labelledby="anchored-title">
      <h2 id="anchored-title">锚定弹层与进度环</h2>
      <p class="description">AnchoredPanel 是顶部导航里目标弹层与账户菜单共用的触发按钮加玻璃弹层（原生 Popover，Escape 关闭并回到触发按钮）；inline 时退化为普通块，手机菜单里的目标卡就是这种形态。GoalRing 只画传入的百分比：null 为虚线空环加“+”，0 为空环，62 与 100 为实弧。此处全部是合成文字与数值。</p>
      <div class="control-row">
        <AnchoredPanel label="示例目标" panelLabel="示例目标面板">
          {#snippet trigger()}<GoalRing progress={62} />{/snippet}
          <div class="anchored-sample"><p>本周已完成 62%</p><p class="description">合成示例文字，不读取任何目标数据。</p></div>
        </AnchoredPanel>
        <span class="description">点击进度环打开弹层</span>
      </div>
      <div class="inline-sample" data-testid="anchored-inline">
        <AnchoredPanel label="内联示例" panelLabel="内联示例面板" inline>
          {#snippet trigger()}<GoalRing progress={62} />{/snippet}
          <div class="anchored-sample"><p>inline 示例</p><p class="description">没有触发按钮与弹层，内容按文档流显示。</p></div>
        </AnchoredPanel>
      </div>
      <div class="control-row" data-testid="goal-ring-states">
        {#each [[null, '未设置'], [0, '0%'], [62, '62%'], [100, '100%']] as [value, label]}
          <figure class="ring-sample"><span class="ring-face"><GoalRing progress={value as number | null} /></span><figcaption class="description">{label}</figcaption></figure>
        {/each}
      </div>
    </section>
    <section id="switches" class="aux-panel" aria-labelledby="switches-title">
      <h2 id="switches-title">开关、分段与紧凑文本框</h2>
      <p class="description">开关是立即生效的布尔值（`.rn-switch`，折射滑块头由 enhanceSwitch 增强）；分段控件用 `.compact-switch` 与 aria-pressed，玻璃块跟随指针；文本框用 `.text-field`。保存条只在有草稿时出现。</p>
      <div class="control-row">
        <button type="button" role="switch" class="rn-switch" aria-checked={publicProfile} aria-label="公开个人主页" onclick={() => publicProfile = !publicProfile}><span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span></button>
        <button type="button" role="switch" class="rn-switch" aria-checked="true" aria-label="受保护项（不可调节）" disabled><span class="rn-switch-track" aria-hidden="true"><span class="rn-switch-static"></span></span></button>
        <div class="mode-switch compact-switch" role="group" aria-label="示例筛选">
          {#each [['all', '全部'], ['on', '已启用'], ['off', '已禁用']] as [value, label]}<button type="button" aria-pressed={segment === value} onclick={() => segment = value}>{label}</button>{/each}
        </div>
      </div>
      <form id="draft-form" onsubmit={event => { event.preventDefault(); saved0 = publicProfile; draftTitle = 'RunNote'; }}>
        <label for="draft-title">站点标题<input id="draft-title" class="text-field" bind:value={draftTitle} /></label>
      </form>
      <SaveBar form="draft-form" dirty={barDirty} busy={false} label="保存示例" ondiscard={() => { publicProfile = saved0; draftTitle = 'RunNote'; }} />
    </section>

    <section class="aux-panel" aria-labelledby="states-title">
      <h2 id="states-title">反馈与加载</h2>
      <div class="example-stack">
        <FeedbackState kind="loading" title="正在加载示例…" />
        <FeedbackState kind="success" title="示例保存成功" />
        <FeedbackState kind={recovered ? 'success' : 'error'} title={recovered ? '示例已恢复' : '示例加载失败'}>
          {#if !recovered}<button type="button" class="button-secondary" onclick={() => { recovered = true; }}>重新加载示例</button>{/if}
        </FeedbackState>
        <FeedbackState kind="empty" title="暂无可展示的数据" />
        <PageSkeleton title="正在加载展示布局…" />
      </div>
    </section>

    <section id="records-banner" aria-labelledby="records-banner-title" class="example-stack">
      <h2 id="records-banner-title">个人记录横幅</h2>
      <p class="description">RecordsBanner：5K、10K 与跑步总览三栏，数据汇总用 compact，/records 用 hero。先讲人话再给数字；进步线只是示意，长度随提升幅度变化。</p>
      <h3>两项都有（链接到全部记录）</h3><RecordsBanner bests={[five, ten]} {totals} href="#records-banner" year={2026} />
      <h3>仅 5K；10K 只跑过一次</h3><RecordsBanner bests={[five, once]} {totals} year={2026} />
      <h3>还没有任何跑步</h3><RecordsBanner bests={[none('5km'), none('10km')]} totals={noTotals} year={2026} />
      <h3>hero</h3><RecordsBanner bests={[five, none('10km')]} {totals} variant="hero" year={2026} />
      <h3>手机宽度（390px 容器）</h3><div class="phone-frame"><RecordsBanner bests={[five, ten]} {totals} href="#records-banner" year={2026} /></div>
    </section>

    <section aria-labelledby="metrics-title" class="example-stack">
      <h2 id="metrics-title">指标变体</h2>
      <h3>default：中性表面</h3><MetricSummary items={metrics} appearance="default" />
      <h3>receipt：Editorial Receipt 账页（无图标、发丝线、等宽单位）</h3><MetricSummary items={metrics} appearance="receipt" />
      <h3>compact：卡片内摘要</h3><div class="aux-panel"><MetricSummary items={metrics} compact /></div>
      <h3>stacked：窄列、零值与长数字</h3><MetricSummary stacked items={[{ label: '次数', value: '0', icon: 'count' }, { label: '累计距离', value: '123,456.78 km', icon: 'distance' }, { label: '缺失心率', value: '—', icon: 'heart' }]} />
    </section>

    <section class="example-stack" aria-labelledby="patterns-title">
      <h2 id="patterns-title">布局组合</h2>
      <PageHeader title="较长标题的布局组合：训练概览与日期筛选示例" meta="2026 · 截至 10.16 · 12 次" />
      <div class="pattern-grid">
        <section class="aux-panel" aria-labelledby="summary-title"><h3 id="summary-title">摘要与局部空状态</h3><MetricSummary items={metrics} compact /><FeedbackState kind="empty" title="当前范围无训练记录" /></section>
        <section class="aux-panel" aria-labelledby="settings-title"><h3 id="settings-title">设置分组</h3><p>字段、帮助文字、操作与结果保持在同一上下文。</p><label class="choice"><input type="checkbox" disabled /> 只读范围示例</label></section>
        <section class="aux-panel" aria-labelledby="upload-title"><h3 id="upload-title">图片上传</h3><div class="aux-stack"><ImageUpload label="头像" shape="circle" src={null} fallback="晨" hint="支持 PNG、JPEG、WebP，不超过 5 MiB。" onselect={() => {}} onremove={() => {}} /><ImageUpload label="站内标志" src={null} fallback="R" error="图片格式不受支持，请选择 PNG、JPEG 或 WebP。" onselect={() => {}} onremove={() => {}} /></div></section>
      </div>
      <div data-testid="surface-mapping" class="bg-surface border border-border rounded-xl p-6">语义表面：bg-surface 与 bg-card 使用同一来源。</div>
    </section>

    <section id="receipt-primitives" class="example-stack receipt-desk-preview" aria-labelledby="receipt-primitives-title">
      <h2 id="receipt-primitives-title">Receipt Primitives（数据汇总票据原语）</h2>
      <p class="description">ReceiptSurface、PerforatedDivider、ReceiptSection、Stamp、LedgerRow 与 PunchChart 构成票据纸面、打孔撕裂线、章节眉题、印章、点线账目与打孔节律图。</p>
      <ReceiptSurface variant="sheet" serrated>
        <ReceiptSection chapter="01" code="VERIFIED LEDGER" title="年度摘要与印章" meta="2026 · 截至 11.27">
          {#snippet actions()}
            <div class="control-row" style="margin-top:0">
              <Stamp variant="badge" tone="primary" value="VERIFIED" />
              <Stamp variant="badge" tone="mark" value="PEAK" />
              <Stamp variant="seal" tone="primary" top="IN PROGRESS" value="10/11" bottom="ACTIVE MOS" ariaLabel="进行中，11 个月中活跃 10 个月" />
            </div>
          {/snippet}
          <LedgerRow label="运动次数" value="68" unit="次" emphasis />
          <LedgerRow label="可靠平均配速" value="5:40" unit="/km" emphasis />
          <LedgerRow label="缺失指标示例" value="—" />
        </ReceiptSection>
        <PerforatedDivider />
        <ReceiptSection chapter="02" code="PUNCH-CARD RHYTHM" title="月度打孔节律">
          <PunchChart trends={sampleTrends} metric="distance" today="2026-11-27" year={2026} />
        </ReceiptSection>
      </ReceiptSurface>
    </section>
    <footer class="description">内部独立展示 · 无业务路由、API、数据库或供应商调用。材质参数请使用现有 LiquidGlassTuner。</footer>
  </main>
</div>

<style>
  .showcase { display: grid; gap: var(--space-8); }
  .showcase-top, .control-row { display: flex; flex-wrap: wrap; align-items: center; gap: var(--space-4); }
  .showcase-top { justify-content: space-between; }
  .reference, .example-stack { display: grid; gap: var(--space-4); }
  .reference-states, .pattern-grid, .field-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: var(--space-4); }
  h2 { font-size: var(--text-section); font-weight: var(--weight-semibold); }
  h3 { font-weight: var(--weight-semibold); }
  .description { color: var(--muted-foreground); font-size: var(--text-small); }
  .aux-panel > :not(:first-child), form { margin-top: var(--space-4); }
  .field, label:not(.choice) { display: grid; gap: var(--space-2); min-width: 0; }
  .field-grid > *, input, textarea, select { min-width: 0; max-width: 100%; }
  .control-row { margin-top: var(--space-4); }
  .choice { display: inline-flex; align-items: center; gap: var(--space-2); }
  .phone-frame { max-width: 390px; }
  .anchored-sample { display: grid; gap: var(--space-1); padding: var(--space-2) var(--space-3); }
  .inline-sample { margin-top: var(--space-4); border: 1px dashed var(--border); border-radius: var(--radius-control); }
  .ring-sample { display: grid; justify-items: center; gap: var(--space-1); margin: 0; }
  .ring-face, .control-row :global(.anchored-trigger) { color: var(--primary); }
  .receipt-desk-preview { padding: var(--space-4); border-radius: var(--radius-control); background: var(--desk); }
  fieldset { display: flex; flex-wrap: wrap; gap: var(--space-4); }
  @media (max-width: 639px) { .reference-states, .pattern-grid, .field-grid { grid-template-columns: 1fr; } }
</style>
