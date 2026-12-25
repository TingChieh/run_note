<script lang="ts">
  import { page } from '$app/state';
  import LedgerRow from '#lib/components/LedgerRow.svelte';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import { pageTitle } from '#lib/site.ts';

  const CONTACT_EMAIL = 'tingchieh77@outlook.com';
  const DELETION_SUBJECT = 'RunNote 账号删除请求';
  const DELETION_MAILTO = `mailto:${CONTACT_EMAIL}?subject=${encodeURIComponent(DELETION_SUBJECT)}`;
  const EFFECTIVE_DATE = '2026-12-25';
</script>

<svelte:head>
  <title>{pageTitle('隐私政策', page.data.site)}</title>
</svelte:head>

{#snippet privacyColophon()}
  <div class="receipt-colophon" data-testid="privacy-colophon">
    <PerforatedDivider variant="plain" class="colophon-rule" />
    <div class="privacy-colophon-row">
      <div class="colophon-meta">
        <span>隐私政策</span>
        <span>生效日期：{EFFECTIVE_DATE}</span>
      </div>
    </div>
  </div>
{/snippet}

<div class="editorial-page receipt-privacy privacy-page">
  <ReceiptSurface variant="sheet" serrated punched testId="privacy-receipt" footer={privacyColophon}>
    {#snippet header()}
      <PageHeader title="隐私政策" back={{ href: '/', label: '展示页面' }} meta={`生效日期：${EFFECTIVE_DATE}`}>
        {#snippet actions()}
          <a class="button-secondary" href="#data-deletion">账号与数据删除 →</a>
        {/snippet}
      </PageHeader>
    {/snippet}

    <div class="privacy-stack">
      <section class="privacy-section" aria-labelledby="privacy-overview-title">
        <div class="privacy-section-head">
          <h2 id="privacy-overview-title">基本信息与联系方式</h2>
          <Stamp variant="badge" tone="muted" value={`生效日期：${EFFECTIVE_DATE}`} />
        </div>
        <p>
          本隐私政策说明个人项目 <strong>RunNote</strong>（包括 Web
          端与配套移动客户端）在提供跑步记录管理、统计分析与相关功能时，如何收集、使用、保存、保护你的数据，以及如何联系我们申请删除账号与数据。
        </p>
        <ReceiptSurface variant="well" class="privacy-meta-well">
          <dl class="privacy-ledger">
            <LedgerRow as="dl" label="运营方" value="RunNote（个人项目）" wrap />
            <div class="privacy-ledger-row">
              <dt class="privacy-ledger-label">隐私与删除联系邮箱</dt>
              <dd class="privacy-ledger-value">
                <a class="privacy-link privacy-ledger-link" href={`mailto:${CONTACT_EMAIL}`}>{CONTACT_EMAIL}</a>
              </dd>
            </div>
            <LedgerRow as="dl" label="最近更新与生效日期" value={EFFECTIVE_DATE} />
          </dl>
        </ReceiptSurface>
        <p class="privacy-note">
          本页如实陈述 RunNote
          当前的数据处理方式与联系途径，不构成任何地区特定合规认证声明。如对数据处理有任何疑问，请通过上述邮箱联系。
        </p>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-data-collected-title">
        <h2 id="privacy-data-collected-title">我们收集与处理的数据</h2>

        <div class="privacy-subsection">
          <h3>1. 账号与身份信息</h3>
          <ul class="privacy-list">
            <li>注册与登录所需的电子邮箱、用户名、昵称/显示名、个人简介、系统生成的用户 ID（UUID）及时区设置。</li>
            <li>你主动上传的头像图片（服务端会解码、裁剪为正方形、移除 EXIF/位置元数据并重编码为 PNG）。</li>
            <li>
              使用 Argon2 算法单向哈希后的密码凭证（不存储明文密码），以及用于维持登录状态与防护跨站请求的会话记录。
            </li>
            <li>个人偏好与可见性设置（如公开主页、一起跑步、身心健康模块开关）。</li>
          </ul>
        </div>

        <div class="privacy-subsection">
          <h3>2. 跑步、运动与训练记录</h3>
          <ul class="privacy-list">
            <li>
              你主动导入（GPX、TCX、小米运动健康）、手动创建或在记录页使用 GPS 录制的运动记录，包括 GPS
              轨迹点与路线段、距离、用时、配速、心率、步频、步数、热量、最大摄氧量、训练负荷/效果、活动日期/时间与时区、标题、备注、分类及标签。
            </li>
            <li>跑鞋装备信息（鞋名、累计里程、替换阈值与活动关联）以及周/月/年跑量目标。</li>
            <li>跑步日记与配图（心情、体感强度 RPE、天气、文字笔记及重编码为 PNG 的日记照片）。</li>
            <li>
              <strong>可选私人身心健康日记</strong
              >：仅在管理员允许且你主动开启时使用，记录情绪、睡眠、症状、用药与备注。该模块数据不会进入公开展示、分享、海报、本地离线缓存或系统日志。只有在你同意
              AI 数据使用且身心健康开启时，你向 AI
              助手提问才可能用到各项评分、睡眠、症状名称与严重度、药物名称、服药方式与服用次数；备注、剂量与服用时间不会发送。
            </li>
            <li>
              <strong>实时 GPS 录制</strong
              >：仅在你主动点击开始跑步并授予精确位置权限后于前台服务期间采集位置点（不申请后台始终定位权限）；录制草稿与待传队列暂存于本机并在上传成功后释放，退出登录或切换账号时自动清理。
            </li>
          </ul>
        </div>

        <div class="privacy-subsection" id="health-connect">
          <h3>3. Health Connect 只读健康数据与可选每日汇总上传</h3>
          <p>
            在 Android 客户端中，当你主动连接并授权 <strong>Health Connect</strong> 时，RunNote 仅以<strong
              >严格只读</strong
            >方式申请以下 12 项运动与恢复指标权限，用于本机展示近期摘要参考（默认近 7 天，最长 30
            天）与在你预览确认后补全跑步记录的缺失指标：
          </p>
          <ul class="privacy-list">
            <li>步数（Steps）</li>
            <li>距离（Distance）</li>
            <li>活动热量（Active Calories Burned）</li>
            <li>心率（Heart Rate）</li>
            <li>静息心率（Resting Heart Rate）</li>
            <li>睡眠时长与分期（Sleep：清醒、卧床清醒、浅睡、深睡、REM、入睡/醒来时间与睡眠效率）</li>
            <li>运动记录（Exercise Sessions，仅用于本地匹配单次跑步记录的缺失指标，不读取 GPS 路线）</li>
            <li>心率变异性（Heart Rate Variability / HRV）</li>
            <li>血氧饱和度（Oxygen Saturation / SpO2）</li>
            <li>最大摄氧量（VO2 Max）</li>
            <li>体重（Weight）</li>
            <li>体脂率（Body Fat）</li>
          </ul>
          <p class="privacy-note privacy-boundary-note">
            <strong>严格只读与最小化边界</strong>：RunNote <strong>不会</strong>向 Health Connect 写入或修改任何数据，<strong
              >不申请</strong
            >后台健康数据读取权限、运动 GPS 轨迹权限（<code class="privacy-code">READ_EXERCISE_ROUTES</code
            >）、血压或体温权限。在活动记录编辑与完成流程中，仅在你查看匹配预览并手动确认后才会补全缺失字段，永不覆盖已有数值（尤其是
            GPS 距离），且永不根据 Health Connect 重复创建跑步记录。
          </p>
          <p class="privacy-note privacy-boundary-note">
            <strong>默认仅本机读取；云端健康保存默认关闭</strong>：在默认状态下，Health Connect
            数据仅在你的设备本地读取和展示，<strong>不上传也不保存至服务器</strong>。仅当你主动在「设置 →
            目标与隐私」中开启<strong>「每日健康汇总上传（可选）」</strong
            >开关后，才允许以下两类云端保存（两者共用同一开关，关闭后服务端均拒绝写入；绝不公开展示、分享或写入日志）。在你同意
            AI 数据使用后，向 AI 助手提问时可能将已上传的每日汇总发送给站点配置的 AI 服务，不发送给其他第三方：
          </p>
          <ul class="privacy-list">
            <li>
              <strong>每日健康汇总</strong
              >：仅在你于前台手动点击上传时，将允许范围内的每日聚合数值（每日步数、距离、活动热量、平均/最低/最高心率、静息心率、睡眠时长与分期时长、HRV、血氧、最大摄氧量、体重、体脂率）存入你的账号私有表，绝不上传原始采样点、GPS
              路线或运动会话明细。每日汇总不写入浏览器 IndexedDB
              离线缓存（本机仅保存不含健康数值的权限状态标记并在退出登录时清除）。你可随时关闭开关停止上传，并按单日或一键删除全部云端每日汇总记录。
            </li>
            <li>
              <strong>活动缺失指标填充</strong
              >：仅在开关已开启且你于活动编辑或记录完成页逐项预览并手动确认后，才将补全的缺失字段（无路线活动距离、热量、步数、平均/最高心率）存入仅本人可见的私有活动填充表，永不覆盖已有数值（尤其是
              GPS 距离），绝不进入公开展示、分享链接、一起跑或 AI
              上下文。本人增量同步活动列表时，补全后的展示值会随活动元数据缓存于按账号隔离的本机 IndexedDB
              中，退出登录、会话失效或切换账号时自动清除。活动填充不随「删除云端健康汇总」一并删除，而是随对应跑步记录删除或注销账号时级联永久删除。
            </li>
          </ul>
        </div>

        <div class="privacy-subsection">
          <h3>4. 本机缓存与偏好</h3>
          <ul class="privacy-list">
            <li>外观主题（浅色/深色/跟随系统）与地图底图偏好仅保存在本机浏览器存储中。</li>
            <li>
              为支持离线浏览与增量同步，客户端会在本机 IndexedDB
              中按账号隔离缓存只读数据汇总、活动记录与足迹元数据（不缓存令牌、Cookie、原始 GPX/TCX
              文件、离线地图瓦片或身心健康日记）。退出登录、会话失效或切换账号时自动清除。
            </li>
          </ul>
        </div>

        <div class="privacy-subsection">
          <h3>5. 访客访问统计</h3>
          <ul class="privacy-list">
            <li>
              站点启用访问统计时，仅对<strong>未登录访客</strong
              >记录访问的页面类型、来源网站、浏览器、操作系统、设备类型、屏幕尺寸、语言，以及由 IP
              推算的国家/地区与城市。统计程序由运营方自行部署，不使用 Cookie，不保存 IP
              地址，也不记录完整网址、分享链接令牌、用户名、活动 ID
              或页面标题。登录后不统计；浏览器开启“请勿跟踪”时也不统计。
            </li>
          </ul>
        </div>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-purposes-title">
        <h2 id="privacy-purposes-title">我们如何使用这些数据</h2>
        <ul class="privacy-list">
          <li>
            提供核心应用功能：导入、录制、展示和统计你的跑步记录、路线足迹、个人最佳成绩、跑鞋里程、跑量目标与跑步日记。
          </li>
          <li>
            跨设备数据同步与离线查看：通过服务端数据库保存你的个人记录，并在本机缓存已同步数据以支持弱网或离线浏览。
          </li>
          <li>账号管理与安全防护：验证身份、维护登录会话、防范跨站请求伪造（CSRF）与暴力尝试、保障服务稳定运行。</li>
          <li>
            可选 AI
            跑步助手（仅在已登录、你主动发起对话且服务端已启用配置时）：结合你的提问与经白名单过滤的运动统计、活动元数据、足迹地区汇总、力量训练及健康数据生成参考回复。
          </li>
        </ul>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-sharing-title">
        <h2 id="privacy-sharing-title">数据共享与第三方服务</h2>
        <p>
          <strong>我们不出售你的个人数据，不投放第三方广告，也不向数据经纪商或广告网络共享你的数据。</strong>
          仅在提供和维持服务所必需的最小范围内，涉及以下服务提供方或公开机制：
        </p>
        <ul class="privacy-list">
          <li>
            <strong>服务器与数据库托管基础设施</strong>：RunNote 的应用服务与 PostgreSQL/PostGIS
            数据库部署在运营方所选的服务器托管基础设施上；如已启用异地容灾，还会将经客户端加密的数据库备份存储于受限对象存储（例如
            S3 兼容存储）。上述设施仅用于运行服务与灾备恢复。
          </li>
          <li>
            <strong>可选 AI 模型服务提供方</strong>：仅当你登录、同意 AI 数据使用并主动向 AI
            跑步助手发送消息（且站点已配置 AI 供应商，例如 OpenAI 兼容接口 / DeepSeek）时，服务端才会通过 HTTPS 将<strong
              >你输入的对话文本以及当前会话中实际纳入的近期历史（可能按上下文限制裁剪）原样发送</strong
            >给该 AI 提供方，并按需附带经白名单过滤的只读工具查询结果，包括：运动汇总与趋势指标、单次活动标识（活动
            ID）、活动日期、时区、运动类别、设备指标、对应省份/城市名称、足迹覆盖的国家/地区/城市名称、常跑路线分组汇总、力量训练的动作名称与每组数据、已上传的每日健康汇总，以及身心健康日记中的各项评分、睡眠、症状名称与严重度、药物名称、服药方式与服用次数（并非上传全部账户数据）。你在「记忆」中保存的内容会随每次提问全文发送。系统<strong
              >绝不会自动附带</strong
            >邮箱、用户名、密码、原始 GPX/TCX 文件、精确 GPS
            坐标与路线几何、活动标题/标签/备注、跑步日记与照片、身心健康备注、药物剂量与服用时间；但你在输入框中主动键入的内容会按原文传输，请勿在对话中输入密码或敏感个人信息。
          </li>
          <li>
            <strong>公开地图底图（OpenFreeMap）</strong>：开启外部底图时，浏览器仅向 OpenFreeMap
            请求公开的地图样式、字体、图标与当前视口瓦片（不附带登录凭据）。你的跑步轨迹 GeoJSON
            始终在浏览器本地绘制，不会发送给底图服务方，你也可随时关闭外部底图。
          </li>
          <li>
            <strong>公开展示与分享范围</strong>：
            站主根展示默认面向访客开放，且当站主为你开启「个人完整展示（/p/用户名）」或你主动开启「加入一起跑步」时，访客可查看<strong
              >全部运动记录（含标记为私人或不公开的记录）、完整轨迹与精确起终点</strong
            >；而旧版「公开个人主页」与单条摘要分享链接仅展示主动设为公开的记录，且不包含轨迹坐标。无论何种展示或分享模式，私人备注、原始
            GPX/TCX 文件、跑鞋、跑步日记与照片及身心健康日记均不公开。
          </li>
        </ul>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-retention-title">
        <h2 id="privacy-retention-title">存储、保存期限与备份</h2>
        <ul class="privacy-list">
          <li>
            <strong>主要业务数据</strong>：账号资料、运动记录、轨迹、日记照片、跑鞋、目标与（若启用）身心健康记录保存在
            RunNote 服务端数据库中，在账号有效期间持续保留，直至你自行删除相应记录或提出账号删除请求。
          </li>
          <li>
            <strong>登录会话</strong>：已登录会话 Cookie（HttpOnly）有效期为 7 天，匿名防跨站会话为 10
            分钟；退出登录、修改密码或停用账号后会立即失效。
          </li>
          <li>
            <strong>本机缓存与草稿</strong
            >：本机离线缓存与未上传录制草稿在退出登录、会话失效或切换账号时自动清理；你也可以随时在「设置 →
            目标与隐私」中手动清除本地缓存。
          </li>
          <li>
            <strong>数据库备份与保留</strong
            >：为防范故障与意外丢失，服务端会按计划或在发布、迁移前生成逻辑数据库备份，并可配置客户端加密的异地备份快照。不同类别备份的保留策略不同：日常
            <code class="privacy-code">nightly</code> 备份会按轮转策略清理（默认运维脚本中本地保留近 14
            份、加密异地备份按 7 日 / 4 周 / 6 月轮转），而发布前与迁移前快照（如
            <code class="privacy-code">ship-*</code>、<code class="privacy-code">pre-*</code>、<code
              class="privacy-code">pre-offsite</code
            >
            等）在默认脚本中按数量保留或不自动按时间轮转，在没有后续发布或人工清理时可能长期留存（具体部署实例的实际保留配置也可能不同）。因此，从生产数据库删除数据后，我们<strong
              >不能保证所有历史备份中的旧副本均按固定周期自动过期清除</strong
            >；此类受限/加密备份仅用于灾备恢复，不会在日常业务中重新启用。
          </li>
        </ul>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-security-title">
        <h2 id="privacy-security-title">安全保护措施</h2>
        <ul class="privacy-list">
          <li>传输安全：生产环境强制使用 HTTPS 加密传输，移动客户端校验服务端 TLS 证书，拒绝不安全连接。</li>
          <li>
            身份与访问控制：密码采用 Argon2 哈希存储，会话 Cookie 启用 HttpOnly、SameSite 及生产环境 Secure
            标志，写操作受 CSRF 令牌与请求来源双重校验及频率限制保护，服务端按用户身份严格隔离资源访问。
          </li>
          <li>
            最小权限与隐私保护：Health Connect 严格限定 12
            项只读权限且零写入/零后台读取/零运动轨迹读取，每日健康汇总上传默认关闭且绝不上传原始采样点；GPS
            录制仅限前台服务且锁屏通知脱敏；上传头像与图片经重编码剥离 EXIF 位置元数据；AI
            对外请求实行字段白名单与敏感键拦截。
          </li>
        </ul>
        <p class="privacy-note">
          尽管我们采取上述合理技术措施保护你的数据，但互联网传输与电子存储均无法保证绝对安全。如发现潜在安全风险，请尽快通过
          <a class="privacy-link" href={`mailto:${CONTACT_EMAIL}`}>{CONTACT_EMAIL}</a> 通知我们。
        </p>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-rights-title">
        <h2 id="privacy-rights-title">你的权利与选择</h2>
        <ul class="privacy-list">
          <li>
            <strong>访问与查看</strong
            >：登录后可随时在应用内查看个人资料、运动记录、统计分析与（如已启用）身心健康数据及 CSV 导出报告。
          </li>
          <li>
            <strong>更正与自助删除</strong
            >：可在应用内修改昵称、简介、时区、用户名与头像，删除单条运动记录、跑鞋、日记与照片，以及关闭公开主页或撤销独立分享链接。
          </li>
          <li>
            <strong>申请删除账号与数据</strong
            >：你可随时按下方「账号与数据删除申请」指引申请删除整个账号及关联数据，或申请删除特定类别的数据。
          </li>
          <li>
            <strong>撤销 Health Connect 权限与删除云端汇总</strong>：可随时在 Android 系统 Health Connect
            设置中撤销全部或单项只读权限；如曾开启「每日健康汇总上传」，可随时在「设置 →
            目标与隐私」关闭上传并一键删除全部已上传的云端每日健康汇总记录。拒绝或撤销权限不影响 RunNote 其余核心功能。
          </li>
          <li>
            <strong>停用或不使用 AI 助手</strong>：AI 助手仅在你主动提交消息时调用外部模型；你可以随时在 AI
            助手中撤回同意，撤回后不再发送；也可以选择不使用该功能、删除历史对话，或通过邮件联系停用。
          </li>
          <li>
            <strong>清除本机数据</strong>：退出登录或在「设置 → 目标与隐私」点击“清除本地缓存”即可清除本机离线缓存。
          </li>
        </ul>
      </section>

      <PerforatedDivider variant="notched" class="privacy-tear-divider" />

      <section
        id="data-deletion"
        class="privacy-section deletion-section"
        aria-labelledby="data-deletion-title"
        data-testid="data-deletion-section"
      >
        <div class="privacy-section-head">
          <h2 id="data-deletion-title">账号与数据删除申请</h2>
          <Stamp variant="badge" tone="primary" value="邮件核验处理" />
        </div>
        <p>
          RunNote 当前采用<strong>经身份核验的邮件申请流程</strong
          >处理账号及关联数据删除（暂不提供一键自助硬删），以防止账号被误删或遭他人恶意删除。
        </p>

        <ReceiptSurface variant="well" class="deletion-callout">
          <dl class="privacy-ledger">
            <div class="privacy-ledger-row">
              <dt class="privacy-ledger-label">收件邮箱</dt>
              <dd class="privacy-ledger-value">
                <a class="privacy-link privacy-ledger-link" href={DELETION_MAILTO} data-testid="deletion-email-link"
                  >{CONTACT_EMAIL}</a
                >
              </dd>
            </div>
            <LedgerRow as="dl" label="发件邮箱要求" value="请使用你注册 RunNote 账号时所用的邮箱发送" wrap />
            <div class="privacy-ledger-row">
              <dt class="privacy-ledger-label">建议邮件主题</dt>
              <dd class="privacy-ledger-value">
                <code class="privacy-code">{DELETION_SUBJECT}</code>
              </dd>
            </div>
          </dl>
          <div class="deletion-actions">
            <a class="button-primary" href={DELETION_MAILTO} data-testid="deletion-mailto-cta">发送账号删除请求邮件</a>
          </div>
        </ReceiptSurface>

        <div class="privacy-subsection">
          <h3>申请时请说明与注意</h3>
          <ul class="privacy-list">
            <li>
              请在邮件正文中注明你的用户名（如有）以及申请范围：删除整个账号及全部关联数据，或保留账号但申请删除特定类别数据。
            </li>
            <li><strong>请勿在邮件中附带密码或其他敏感凭据。</strong></li>
            <li>
              <strong
                >请勿在公开的 GitHub Issue、讨论区或任何公开表单中提交账号删除请求或张贴个人邮箱、轨迹等私人信息。</strong
              >
            </li>
          </ul>
        </div>

        <div class="privacy-subsection">
          <h3>收到请求后的处理流程与说明</h3>
          <ol class="privacy-list privacy-steps">
            <li>
              <strong>身份核验</strong>：我们会核对发件邮箱是否与 RunNote
              账号记录一致，并在必要时通过该注册邮箱回复二次确认，以确保请求来自账号本人。
            </li>
            <li>
              <strong>账号与关联数据删除（普通账号）</strong
              >：核验通过后，我们会立即撤销该账号的全部登录会话，并从生产数据库中删除账号记录及全部关联服务端数据，包括个人资料与头像、运动记录与
              GPS 轨迹、跑步日记与照片、跑鞋与跑量目标、足迹与路线缓存、分享链接、AI
              助手对话记录以及（如有）身心健康记录。普通账号的删除请求通常在完成身份核验后的 7
              个工作日内处理完毕并邮件回复确认（如遇特殊情况无法按期完成，也会通过邮件告知进度）。站主账号受系统保护，不适用上述普通删除流程，需通过同一邮箱联系运营方单独处理；上述
              7 个工作日时限亦不适用于站主账号或特殊类别请求（如仅删部分数据等需单独评估的请求）。
            </li>
            <li>
              <strong>本机数据与系统权限</strong
              >：服务端删除不会远程清除你设备上已缓存的离线文件或系统权限。建议你在设备上退出登录或卸载应用以清除本机缓存与草稿，并按需在
              Android 系统的 Health Connect 设置中撤销只读权限。
            </li>
            <li>
              <strong>历史备份留存说明</strong
              >：生产数据库删除后，已删除数据仍可能存在于既有受限/加密的服务器备份与异地备份快照中。不同类别备份的保留规则不同：日常
              <code class="privacy-code">nightly</code> 备份会随轮转逐步覆盖，但发布前与迁移前等其他标签快照（如
              <code class="privacy-code">ship-*</code>、<code class="privacy-code">pre-*</code
              >）按数量保留或不会自动按时间轮转，在无后续发布或未手动清理时可能长期留存，因此<strong
                >不能保证所有历史备份中的旧数据均按固定周期自动过期</strong
              >。此类备份仅限灾备用途，不会在日常业务中重新启用。
            </li>
            <li>
              <strong>安全与法律保留例外</strong
              >：如存在防范滥用、安全事件排查，或适用法律法规要求必须保留的极少记录（例如经哈希/脱敏的安全日志或用于证明已履行删除请求的必要邮件处理记录），我们仅在必要范围与期限内最小化保留，并在目的达成或法定期限届满后予以清除。
            </li>
          </ol>
        </div>
      </section>

      <section class="section-hairline privacy-section" aria-labelledby="privacy-misc-title">
        <h2 id="privacy-misc-title">未成年人保护与政策变更</h2>
        <div class="privacy-subsection">
          <h3>未成年人</h3>
          <p>
            RunNote 不面向儿童（13
            周岁以下或所在地区适用法律规定的最低数字同意年龄以下人士）设计或提供服务，也不会在明知情况下收集儿童个人信息。如果你认为有儿童在未经适当同意的情况下向本服务提供了个人信息，请发送邮件至
            <a class="privacy-link" href={`mailto:${CONTACT_EMAIL}`}>{CONTACT_EMAIL}</a>，我们核实后将尽快删除。
          </p>
        </div>
        <div class="privacy-subsection">
          <h3>政策变更</h3>
          <p>
            随着功能迭代或数据处理实践变化，我们可能会适时更新本隐私政策。更新后的版本将发布在本页面，并同步更新顶部的生效日期。
          </p>
        </div>
      </section>
    </div>
  </ReceiptSurface>
</div>

<style>
  .privacy-page {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    min-width: 0;
  }
  .privacy-stack {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-8);
    width: 100%;
    min-width: 0;
  }
  .privacy-section {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    min-width: 0;
    scroll-margin-top: calc(var(--top-navigation-height) + var(--top-navigation-offset) + var(--space-4));
  }
  .privacy-section-head {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-3);
    min-width: 0;
  }
  .privacy-section h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
  }
  .privacy-page p,
  .privacy-list li {
    max-width: 60rem;
    margin: 0;
    font-size: var(--text-small);
    line-height: var(--line-height-body);
    overflow-wrap: anywhere;
  }
  .privacy-note {
    color: var(--muted-foreground);
  }
  .privacy-boundary-note {
    padding-inline-start: var(--space-3);
    border-inline-start: 2px solid var(--control-border);
  }
  .privacy-subsection {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-2);
    padding-top: var(--space-3);
    border-top: 1px solid var(--border);
    min-width: 0;
    scroll-margin-top: calc(var(--top-navigation-height) + var(--top-navigation-offset) + var(--space-4));
  }
  .privacy-subsection h3 {
    margin: 0;
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    letter-spacing: 0;
    color: var(--foreground);
  }
  .privacy-list {
    margin: 0;
    padding-inline-start: 1.25rem;
    display: grid;
    gap: var(--space-2);
    list-style: disc;
  }
  .privacy-steps {
    list-style: decimal;
  }
  .privacy-ledger {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-1);
    margin: 0;
    min-width: 0;
  }
  .privacy-ledger-row {
    display: grid;
    grid-template-columns: max-content minmax(0.75rem, 1fr) minmax(0, auto);
    align-items: baseline;
    gap: var(--space-2);
    min-width: 0;
    padding-block: 0.375rem;
  }
  .privacy-ledger-label {
    grid-column: 1;
    margin: 0;
    color: var(--muted-foreground);
    font-size: var(--text-small);
    line-height: var(--line-height-heading);
  }
  .privacy-ledger-row::after {
    content: '';
    grid-column: 2;
    min-width: 0.75rem;
    border-bottom: 2px dotted var(--leader-line);
    transform: translateY(-0.22rem);
  }
  .privacy-ledger-value {
    grid-column: 3;
    min-width: 0;
    margin: 0;
    color: var(--foreground);
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    font-variant-numeric: tabular-nums;
    text-align: right;
    overflow-wrap: anywhere;
  }
  .privacy-link {
    color: var(--primary);
    text-decoration: underline;
    text-underline-offset: 0.2em;
  }
  .privacy-link:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 3px;
    border-radius: var(--radius-tag);
  }
  .privacy-ledger-link {
    display: inline-block;
    min-width: 2.75rem;
    padding-block: 0.6875rem;
    margin-block: -0.6875rem;
  }
  .privacy-code {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .privacy-page :global(.privacy-tear-divider) {
    margin-block: 0;
  }
  .privacy-page :global(.deletion-callout) {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-4);
    border-inline-start: 3px solid var(--primary);
  }
  .deletion-actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-3);
  }
  .privacy-colophon-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
    min-width: 0;
  }
  @media (max-width: 639px) {
    .privacy-stack {
      gap: var(--space-6);
    }
    .privacy-ledger :global(.ledger-row),
    .privacy-ledger-row {
      grid-template-columns: minmax(0, 1fr);
      gap: var(--space-1);
      padding-block: var(--space-2);
      border-bottom: 1px solid var(--border);
    }
    .privacy-ledger :global(.ledger-row:first-child),
    .privacy-ledger-row:first-child {
      padding-top: 0;
    }
    .privacy-ledger :global(.ledger-row:last-child),
    .privacy-ledger-row:last-child {
      border-bottom: 0;
      padding-bottom: 0;
    }
    .privacy-ledger :global(.ledger-row.is-dl-row::after),
    .privacy-ledger-row::after {
      display: none;
    }
    .privacy-ledger :global(.ledger-value),
    .privacy-ledger-value {
      grid-column: 1;
      text-align: left;
      white-space: normal;
      overflow-wrap: anywhere;
    }
    .privacy-ledger-link {
      padding-block: 0.6875rem;
      margin-block: -0.375rem;
    }
    .deletion-actions .button-primary {
      width: 100%;
    }
  }
  @media (forced-colors: active) {
    .privacy-boundary-note {
      border-inline-start-color: CanvasText;
    }
    .privacy-subsection {
      border-top-color: CanvasText;
    }
    .privacy-ledger-row::after {
      border-bottom-color: CanvasText;
    }
    .privacy-page :global(.deletion-callout) {
      border-inline-start-color: Highlight;
    }
  }
</style>
