<script lang="ts">
  import { page } from '$app/state';
  import { GUIDE_SECTIONS, type GuideSection } from '#lib/guide.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import { pageTitle } from '#lib/site.ts';

  /* Account management concerns only the person who has it. */
  const sections = $derived(GUIDE_SECTIONS.filter((section) => section.id !== 'accounts' || page.data.user?.is_admin));

  type Entry = [term: string, text: string];
  const CONTENT: Record<GuideSection, Entry[]> = {
    statistics: [
      ['日期归属', '活动按保存时的当地日期归属，之后更改时区不影响历史记录。自然周从周一开始。'],
      [
        '平均配速',
        '可靠活动的总耗时除以总距离，不是各次配速的平均。缺少耗时或时间有问题的活动不计入配速，仍计入距离与次数。',
      ],
      ['缺失值', '显示为“—”，表示没有数据或无法可靠计算，不按 0 处理。'],
      ['距离显示', '最多保留一位小数，统计使用完整精度。'],
      ['目标与同期', '当前周期截至今天，与上一周期的相同进度比较。进度条上的竖线是按日期此刻应完成的位置。'],
      ['连续记录', '按活动当地日期计算。今天或本周还没结束时，保留到昨天或上周为止的连续记录。'],
      ['日历颜色', '按当年最大值分四档，零距离活动为浅绿，没有记录为灰色。'],
      ['趋势图', '黄色是当年最高的周期，斜线是还没结束的周期。范围不足完整周期时标记“部分”。'],
      ['配速图', '越靠上越快，取每个时段的加权平均配速。没有可靠用时的时段留空。'],
    ],
    activity: [
      ['数据质量', '导入时会检查轨迹时间是否完整、有效。有问题的活动标出提示，并从配速统计中排除。'],
      ['每公里分段', '按回放轨迹的距离与移动时间采样得出，可能与整次活动的平均配速略有差异。'],
      ['轨迹段', '不同轨迹段各自独立，断点之间不连线，也不计入距离。起终点重合时两个标记分别显示。'],
    ],
    map: [
      ['操作', '拖动或用方向键移动，用按钮或 + / − 缩放。点击重叠的路线可以选择其中一条记录。'],
      ['热力图', '网格固定为 100 × 100 投影米（EPSG:3857），实际地面尺度随纬度变化，不随地图缩放改变。'],
      ['热度', '每格统计经过的不同运动记录数。同一次运动绕圈或多次经过只计一次。'],
      ['一起跑步地图', '最多显示所选时段最近 500 段经过简化的路线。动态列表不受时段和跑者筛选影响。'],
      [
        '底图',
        '由 OpenFreeMap 提供，使用 OpenMapTiles 与 OpenStreetMap 数据。只请求样式、字体、图标和当前视口的瓦片，轨迹在浏览器内绘制，不会发送出去。底图不可用时仍可查看路线。',
      ],
    ],
    exploration: [
      ['城市里程', '按轨迹落在城市边界内的长度比例分摊，跨城活动可计入多个城市。'],
      ['首次与新增', '首次跑步和新增格网以现存活动的最早日期为准，删除活动后会随之变化。'],
      ['城市轮廓', '只在浏览器内绘制，不向外部地图发送轨迹。'],
    ],
    strength: [
      ['训练量', '重量 × 次数，只计正式组，不含热身。徒手动作计 0。'],
      ['估算 1RM', '用 Epley 公式计算，只用于 1–12 次的负重组。'],
      ['新纪录', '与这次之前的全部训练比较，首次训练的动作不标记。'],
    ],
    recording: [
      ['实时数值', '跑步中显示的距离与用时仅供参考，上传后由服务端重新计算。'],
      ['总用时', '从第一个轨迹点到最后一个轨迹点，包含暂停。距离不跨越暂停的断点。'],
      ['上传', '断网或失败后自动重试，同一次记录不会重复生成活动。'],
      ['定位权限', '只在你主动记录时读取位置，不申请后台常驻定位。锁屏通知不显示里程和时长。'],
      ['可见性', '上传的活动默认仅自己可见。账号开启完整展示时，会随展示规则公开。'],
      ['退出登录', '退出或切换账号会停止上传，并清除本机还没上传的轨迹。'],
    ],
    visibility: [
      ['个人完整展示', '由站主开启。访客可以看到全部记录、完整路线与精确起终点，包括标记为私人的记录。'],
      ['公开个人主页', '只影响旧版摘要主页，仅展示你设为公开的记录、统计和日历，不含轨迹坐标。关闭后立即失效。'],
      ['一起跑步', '加入后，你的全部运动记录和精确路线都会公开汇入一起跑步。'],
      [
        '分享链接',
        '关闭主页不会撤销单独的分享链接和公开记录，需要到活动详情中撤销或设为私人。别人已保存的内容无法收回。',
      ],
      ['始终不公开', '私人备注、原始文件、跑鞋、跑步日记与身心健康。'],
    ],
    health: [
      ['读取范围', '只在 Android 应用中读取你授权的健康指标，不写入数据，不在后台读取，也不读取运动轨迹、血压或体温。'],
      ['补全活动', '只填补空白字段，且需要你预览确认，不覆盖已有数值。'],
      ['每日汇总上传', '默认关闭。开启后只保存每天的汇总数值，不含原始采样，也不会公开。'],
      ['AI 助手', '同意 AI 数据使用后，提问可能会用到已上传的每日汇总，并发送给站点配置的 AI 服务。'],
      ['撤销', '可在系统健康设置中撤销权限，也可随时关闭上传并删除云端汇总。'],
    ],
    wellbeing: [
      ['可见范围', '仅登录后的本人。不出现在公开主页、足迹墙、分享链接与跑步海报中。'],
      [
        'AI 助手',
        '同意 AI 数据使用后，提问可能会用到各项评分、睡眠、症状名称与严重度、每种药物的服用次数，并发送给站点配置的 AI 服务。备注、剂量与服用时间永不发送。',
      ],
      ['停止发送', '在 AI 助手中撤回同意，或在设置中关闭身心健康。'],
      ['草稿', '登录过期时在当前标签页暂存，同一账号可在 2 小时内恢复。'],
    ],
    offline: [
      ['缓存内容', '只读展示所需的汇总、活动记录与足迹元数据，按账号隔离，以服务端数据为准。'],
      ['不缓存', '登录凭据、原始 GPX/TCX 文件、底图瓦片与身心健康日记。'],
      ['清除', '退出登录、登录过期或切换账号时自动清空，也可以在设置中手动清除。'],
    ],
    accounts: [
      ['登录与展示', '分别控制，由站主管理。'],
      ['禁用账号', '立即退出全部设备并关闭展示。重新启用后，展示需要另行开启。'],
      ['站主账号', '受保护，不能禁用或关闭展示。'],
    ],
  };
</script>

<svelte:head><title>{pageTitle('数据说明', page.data.site)}</title></svelte:head>

{#snippet colophon()}
  <div class="guide-more">
    <a class="guide-link" href="/privacy">隐私政策</a>
    <a class="guide-link" href="/privacy#data-deletion">账号与数据删除</a>
  </div>
{/snippet}

<div class="editorial-page receipt-guide">
  <ReceiptSurface variant="sheet" serrated testId="guide-receipt" footer={colophon}>
    {#snippet header()}<PageHeader title="数据说明" />{/snippet}
    <div class="guide-body">
      <nav class="guide-index" aria-label="数据说明目录">
        {#each sections as section (section.id)}<a href={`#${section.id}`}>{section.label}</a>{/each}
      </nav>
      <div class="guide-sections">
        {#each sections as section (section.id)}
          <section id={section.id} aria-labelledby={`${section.id}-title`}>
            <h2 id={`${section.id}-title`}>{section.label}</h2>
            <dl>
              {#each CONTENT[section.id] as [term, text] (term)}<div>
                  <dt>{term}</dt>
                  <dd>{text}</dd>
                </div>{/each}
            </dl>
          </section>
        {/each}
      </div>
    </div>
  </ReceiptSurface>
</div>

<style>
  .guide-body {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-8);
    min-width: 0;
  }
  .guide-index {
    display: flex;
    flex-wrap: wrap;
    gap: 0 var(--space-6);
    min-width: 0;
    border-bottom: 1px solid var(--border);
  }
  .guide-index a {
    display: inline-flex;
    align-items: center;
    min-height: 2.75rem;
    color: var(--primary);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
  }
  @media (hover: hover) {
    .guide-index a:hover {
      text-decoration: underline;
      text-underline-offset: 0.2em;
    }
  }
  .guide-sections {
    display: grid;
    gap: var(--space-8);
    min-width: 0;
  }
  section {
    display: grid;
    gap: var(--space-3);
    min-width: 0;
  }
  /* Arriving from a page's link: show which section answers it. */
  section:target h2 {
    border-bottom-color: var(--primary);
  }
  h2 {
    margin: 0;
    padding-bottom: var(--space-2);
    border-bottom: 1px solid var(--border);
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  dl {
    display: grid;
    margin: 0;
  }
  dl > div {
    display: grid;
    gap: var(--space-1);
    padding-block: var(--space-3);
  }
  dl > div + div {
    border-top: 1px solid var(--border);
  }
  dt {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  dd {
    margin: 0;
    max-width: 44rem;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-body);
  }
  .guide-more {
    display: flex;
    flex-wrap: wrap;
    gap: 0 var(--space-6);
  }
  @media (min-width: 640px) {
    dl > div {
      grid-template-columns: 9rem minmax(0, 1fr);
      gap: var(--space-4);
    }
  }
  @media (min-width: 1024px) {
    .guide-body {
      grid-template-columns: 10rem minmax(0, 1fr);
    }
    .guide-index {
      position: sticky;
      top: calc(var(--top-navigation-offset) + var(--top-navigation-height) + var(--space-4));
      flex-direction: column;
      align-self: start;
      border-bottom: 0;
    }
  }
</style>
