<script lang="ts">
  import '#lib/styles/activity-timeline.css';
  import { onMount } from 'svelte';
  import { warmMapLibrary } from '#lib/library-warmup.ts';
  import { page } from '$app/state';
  import { goto } from '$app/navigation';
  import { pageTitle } from '#lib/site.ts';
  import PageHeader from '#lib/components/PageHeader.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import ActivityTimeline from '#lib/components/ActivityTimeline.svelte';
  import {
    formatDate,
    formatDistance,
    formatDuration,
    activityDuration,
    formatPace,
    type Activity,
    type Route,
  } from '#lib/api/activities.ts';
  import { redirectToLogin } from '#lib/api/auth.ts';
  import FootprintMap from '#lib/components/FootprintMap.svelte';
  import TogetherRecordSheet from '#lib/components/TogetherRecordSheet.svelte';
  import { participantColors } from '#lib/map/together-colors.ts';
  import {
    readTogether,
    readFeed,
    appendRecent,
    TogetherError,
    parsePeriod,
    togetherPath,
    periodCopy,
    type Period,
    type Together,
  } from '#lib/api/together.ts';
  // Raw: every route coordinate of the feed and the map would otherwise be read through a reactive proxy.
  // The page only ever replaces it wholesale.
  let data = $state.raw<Together | null>(null),
    error = $state(''),
    loading = $state(true),
    period = $state<Period>('week'),
    selected = $state('');
  // Requested by the HTML itself instead of after hydration; the first load() below reuses the response.
  const firstRead = togetherPath(parsePeriod(page.url.searchParams.get('period')));
  let disposed = false,
    token = 0,
    citiesStarted = false,
    controller: AbortController,
    feedController: AbortController | undefined,
    cityWorker: Worker | undefined;
  let feedLoading = $state(false),
    feedError = $state('');
  let cityNames = $state<Record<string, string>>({});
  const colors = $derived(participantColors(data?.participants ?? []));
  const ranking = $derived(
    [...(data?.participants ?? [])].sort(
      (a, b) => b[`${period}_m`] - a[`${period}_m`] || a.username.localeCompare(b.username),
    ),
  );
  const footprints = $derived(data?.footprints ?? null);
  let currentId = $state<string | null>(null);
  // Phone widths stack the layout: a record opens in a bottom sheet instead of scrolling back up to the map.
  let narrow = $state(false),
    sheetId = $state<string | null>(null);
  const activities = $derived(
    (data?.recent ?? []).map((item): Activity => ({
      id: item.id,
      title: item.title,
      category: item.category,
      tags: item.tags,
      activity_date: item.activity_date,
      timezone: 'Asia/Shanghai',
      started_at: null,
      ended_at: null,
      distance_m: item.distance_m,
      elapsed_seconds: item.elapsed_seconds,
      timer_seconds: item.timer_seconds,
      avg_heart_rate_bpm: item.avg_heart_rate_bpm,
      avg_pace_seconds_per_km: item.avg_pace_seconds_per_km,
      temporal_quality: item.temporal_quality,
      visibility: 'public',
      allow_shared_route: false,
      quality_summary: {},
      metrics_version: '',
      has_route: item.geometry.length > 0,
      created_at: '',
    })),
  );
  const extras = $derived.by(() =>
    Object.fromEntries(
      (data?.recent ?? []).map((item) => {
        const features: Route['features'] = item.geometry.map((geometry, index) => ({
          type: 'Feature',
          geometry,
          properties: { segment_index: index, point_count: geometry.coordinates.length },
        }));
        const points = item.geometry.flatMap((g) => g.coordinates);
        const route: Route | null = points.length
          ? { type: 'FeatureCollection', features, start: points[0], end: points[points.length - 1] }
          : null;
        const person = data?.participants.find((p) => p.username === item.username);
        return [
          item.id,
          {
            route,
            runner: {
              name: item.display_name,
              city: cityNames[item.id],
              color: colors[item.username] ?? '#14785b',
              avatar: person?.avatar_version
                ? `/api/v1/showcase/users/${encodeURIComponent(item.username)}/avatar?v=${person.avatar_version}`
                : null,
            },
            href: `/p/${encodeURIComponent(item.username)}/activities/${item.id}`,
          },
        ];
      }),
    ),
  );
  const currentActivity = $derived(activities.find((item) => item.id === currentId) ?? null);
  const sheetActivity = $derived(narrow ? (activities.find((item) => item.id === sheetId) ?? null) : null);
  const selectedRecord = $derived(data?.recent.find((item) => item.id === currentId));
  const mapFootprints = $derived.by(() => {
    if (!footprints) return null;
    if (!selectedRecord || footprints.features.some((f) => f.properties?.activity_id === selectedRecord.id))
      return footprints;
    return {
      ...footprints,
      features: [
        ...footprints.features,
        ...selectedRecord.geometry.map((geometry, segment_index) => ({
          type: 'Feature' as const,
          geometry,
          properties: {
            activity_id: selectedRecord.id,
            username: selectedRecord.username,
            title: selectedRecord.title,
            activity_date: selectedRecord.activity_date,
            segment_index,
          },
        })),
      ],
    };
  });
  function openRecord(activity: Activity, event: MouseEvent) {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    if (narrow) {
      sheetId = activity.id;
      return;
    }
    currentId = currentId === activity.id ? null : activity.id;
    selected = '';
  }
  const km = (meters: number) => (meters / 1000).toFixed(2);
  const amount = (runner: Together['participants'][number]) => runner[`${period}_m`];
  async function load() {
    const current = ++token;
    feedController?.abort();
    feedLoading = false;
    feedError = '';
    controller?.abort();
    controller = new AbortController();
    loading = true;
    error = '';
    try {
      const result = await readTogether(controller.signal, period);
      if (!disposed && current === token) {
        data = result;
        currentId = result.recent.find((item) => item.id === currentId)?.id ?? null;
        sheetId = result.recent.find((item) => item.id === sheetId)?.id ?? null;
        if (!citiesStarted) {
          citiesStarted = true;
          try {
            cityWorker = new Worker(new URL('../../lib/map/together-cities.worker.ts', import.meta.url), {
              type: 'module',
            });
            cityWorker.onmessage = (event: MessageEvent<Record<string, string>>) => {
              if (!disposed) cityNames = event.data;
            };
            cityWorker.postMessage(result.footprints.features);
          } catch {
            cityWorker = undefined;
          }
        }
      }
    } catch (cause) {
      if (disposed || current !== token) return;
      data = null;
      if (cause instanceof TogetherError && cause.status === 401) {
        redirectToLogin('expired');
        return;
      }
      error = cause instanceof Error ? cause.message : '读取失败';
    } finally {
      if (!disposed && current === token) loading = false;
    }
  }
  async function loadMore() {
    if (!data?.next_cursor || feedLoading || loading) return;
    const current = token,
      cursor = data.next_cursor;
    feedController?.abort();
    feedController = new AbortController();
    feedLoading = true;
    feedError = '';
    try {
      const result = await readFeed(feedController.signal, cursor);
      if (!disposed && current === token && data)
        data = { ...data, recent: appendRecent(data.recent, result.items), next_cursor: result.next_cursor };
    } catch (cause) {
      if (disposed || current !== token) return;
      if (cause instanceof TogetherError && cause.status === 401) {
        data = null;
        redirectToLogin('expired');
        return;
      }
      feedError = cause instanceof Error ? cause.message : '动态加载失败，请重试';
    } finally {
      if (!disposed && current === token) feedLoading = false;
    }
  }
  function selectPeriod(value: Period) {
    if (period === value) return;
    period = value;
    void load();
  }
  onMount(() => {
    const query = window.matchMedia('(max-width: 959px)');
    const sync = () => {
      narrow = query.matches;
      if (narrow) currentId = null;
      else sheetId = null;
    };
    sync();
    query.addEventListener('change', sync);
    const url = new URL(window.location.href);
    period = parsePeriod(url.searchParams.get('period'));
    if (url.search) {
      void goto(url.pathname, { state: page.state, shallow: true, replace: true }).catch(() => {});
    }
    void load();
    warmMapLibrary();
    return () => {
      query.removeEventListener('change', sync);
      disposed = true;
      token++;
      controller?.abort();
      feedController?.abort();
      cityWorker?.terminate();
    };
  });
</script>

<svelte:head>
  <title>{pageTitle('一起跑步', page.data.site)}</title>
  <link rel="preload" as="fetch" href={firstRead} crossorigin="anonymous" />
</svelte:head>
{#snippet avatar(runner: Together['participants'][number])}
  <span class="runner-avatar" aria-hidden="true"
    >{#if runner.avatar_version}<img
        src={`/api/v1/showcase/users/${encodeURIComponent(runner.username)}/avatar?v=${runner.avatar_version}`}
        alt=""
      />{:else}{Array.from(runner.display_name)[0]}{/if}</span
  >
{/snippet}
{#snippet colophon()}
  {#if data}
    <div class="receipt-colophon" data-testid="together-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>一起跑步档案</span>
        <span>{periodCopy(period)} · {data.participants.length} 位跑者 · {km(data.distance_m)} km</span>
      </div>
    </div>
  {/if}
{/snippet}
<!-- Receipt-first shared ledger: desk -> continuous receipt sheet -> flush ticket cap -> milestone -> leaderboard -> feed ledger + map well -> colophon & serrated edge. -->
<div class="editorial-page together-stack receipt-together">
  <ReceiptSurface
    variant="sheet"
    serrated
    punched
    testId="together-receipt"
    footer={data?.participants.length ? colophon : undefined}
  >
    {#snippet header()}
      <PageHeader title="一起跑步" />
    {/snippet}

    <div class="together-body">
      {#if loading && !data}<div class="page-loading">
          <PageSkeleton title="正在读取一起跑步…" />
        </div>{:else if error}<div data-testid="together-error">
          <FeedbackState kind="error" title={error}
            ><button type="button" class="button-secondary" onclick={load}>重试</button></FeedbackState
          >
        </div>{:else if data}
        {#if !data.participants.length}<div data-testid="together-empty">
            {#if page.data.user}<FeedbackState title="还没有人加入一起跑步">
                <p>在设置里打开『一起跑步』就能加入</p>
                <a
                  class="button-secondary mt-3"
                  href={page.data.user.is_admin ? '/settings/preferences' : '/workspace/settings/preferences'}
                  >去设置里加入</a
                >
              </FeedbackState>{:else}<FeedbackState title="还没有人加入" />{/if}
          </div>{:else}
          <section class="section together-milestone content-reveal" aria-labelledby="together-milestone-heading">
            <p class="section-eyebrow" aria-hidden="true">TOGETHER LEDGER · 一起跑步</p>
            <h2 class="milestone-heading" id="together-milestone-heading">
              <span class="milestone-label">{periodCopy(period)}我们一起跑了</span>{' '}
              <span class="milestone-figure"
                >{#key data.distance_m}<strong class="overview-distance content-reveal">{km(data.distance_m)}</strong
                  >{/key}{' '}<span class="figure-unit">公里</span></span
              >
            </h2>
            <p class="overview-detail">{data.participants.length} 人 · {data.count} 次</p>
          </section>
          <PerforatedDivider class="together-divider" />
          <section class="section" aria-labelledby="together-ranking-heading">
            <p class="section-eyebrow" aria-hidden="true">LEADERBOARD · 里程排行</p>
            <div class="section-head ranking-head">
              <h2 id="together-ranking-heading">里程排行榜</h2>
              <div class="underline-tabs period-tabs" role="group" aria-label="排行榜时间">
                <button type="button" aria-pressed={period === 'week'} onclick={() => selectPeriod('week')}>本周</button
                ><button type="button" aria-pressed={period === 'month'} onclick={() => selectPeriod('month')}
                  >本月</button
                ><button type="button" aria-pressed={period === 'year'} onclick={() => selectPeriod('year')}
                  >今年</button
                >
              </div>
            </div>
            {#if ranking.length}<ol class="rank-list" data-testid="together-ranking">
                {#each ranking as runner, i (runner.user_id)}<li class="rank-row">
                    <span class="rank-num">{String(i + 1).padStart(2, '0')}</span>
                    {@render avatar(runner)}
                    <div class="rank-content">
                      <div class="row">
                        <span class="rank-name"
                          ><a href={`/p/${encodeURIComponent(runner.username)}/dashboard`}>{runner.display_name}</a
                          >{#if i === 0 && ranking.length > 1 && amount(runner) > 0}<Stamp
                              variant="badge"
                              tone="primary"
                              value="领跑"
                              tilted={false}
                              testId="together-leader-stamp"
                            />{/if}</span
                        ><span class="rank-leader" aria-hidden="true"></span><strong class="rank-km"
                          >{km(amount(runner))} km</strong
                        >
                      </div>
                      <progress
                        style:--runner-color={colors[runner.username]}
                        max="100"
                        value={i === 0 ? 100 : amount(ranking[0]) ? (amount(runner) / amount(ranking[0])) * 100 : 0}
                        aria-label={`${runner.display_name}排行进度`}
                      ></progress>
                    </div>
                  </li>{/each}
              </ol>{:else}<p class="hint">暂无排行。</p>{/if}
          </section>
          <PerforatedDivider class="together-divider" />
          <section id="together-feed" class="section" aria-labelledby="together-feed-heading">
            <p class="section-eyebrow" aria-hidden="true">SHARED ROUTES · 足迹与动态</p>
            <div class="section-head">
              <h2 id="together-feed-heading">一起跑过的地方 · 最近动态</h2>
            </div>
            <p class="hint">地图展示所选时段最近最多 500 段经过简化的路线；动态不受时段或跑者筛选影响。</p>
            {#if data.tracks_truncated}<p class="status-strip">仅显示最近 500 条轨迹</p>{/if}
            <div class="feed-layout">
              <div class="feed-list">
                {#if data.recent.length}<ActivityTimeline
                    items={activities}
                    offset={0}
                    total={activities.length}
                    {extras}
                    appearance="ledger"
                    currentId={narrow ? sheetId : currentId}
                    loadedSummary
                    onopen={openRecord}
                  />
                  {#if data.next_cursor}<div class="feed-actions">
                      {#if feedError}<p class="status-strip" data-tone="error" role="alert">{feedError}</p>{/if}<button
                        type="button"
                        class="button-secondary"
                        disabled={feedLoading || loading}
                        onclick={loadMore}>{feedLoading ? '加载中…' : feedError ? '重试' : '加载更多'}</button
                      >
                    </div>{/if}
                {:else}<p class="hint">暂无动态。</p>{/if}
              </div>
              <div class="feed-map" id="together-map">
                {#if mapFootprints}
                  <FootprintMap
                    data={mapFootprints}
                    appearance="receipt"
                    animateDataChanges
                    compact
                    mapLabel="一起跑步足迹地图"
                    participantColors={colors}
                    selectedRunner={selected}
                    selectedActivity={currentId ?? ''}
                    onclearRunner={() => {
                      selected = '';
                      currentId = null;
                    }}
                    detailHref={currentActivity && selectedRecord ? extras[currentActivity.id].href : undefined}
                    quietCityFailure
                    onretry={load}
                  >
                    {#if currentActivity && selectedRecord}<article class="map-info" data-testid="together-map-info">
                        <div class="map-info-head">
                          <strong class="map-info-title">{currentActivity.title || '未命名活动'}</strong>
                          <span class="map-info-meta"
                            ><span class="dot" style:background={colors[selectedRecord.username]} aria-hidden="true"
                            ></span>{selectedRecord.display_name}<span aria-hidden="true">·</span><span
                              >{formatDate(currentActivity.activity_date)}</span
                            ></span
                          >
                        </div>
                        <dl class="map-info-figures">
                          <div>
                            <dt>距离</dt>
                            <dd>{formatDistance(currentActivity.distance_m)}</dd>
                          </div>
                          <div>
                            <dt>用时</dt>
                            <dd>{formatDuration(activityDuration(currentActivity))}</dd>
                          </div>
                          <div>
                            <dt>配速</dt>
                            <dd>{formatPace(currentActivity.avg_pace_seconds_per_km)}</dd>
                          </div>
                          {#if currentActivity.avg_heart_rate_bpm != null}<div>
                              <dt>心率</dt>
                              <dd>{currentActivity.avg_heart_rate_bpm} bpm</dd>
                            </div>{/if}
                        </dl>
                        {#if !mapFootprints.features.some((f) => f.properties?.activity_id === currentId)}<span
                            class="map-info-link"
                            role="status">暂无路线</span
                          >{/if}
                      </article>{/if}
                  </FootprintMap>
                  <div class="legend" role="region" aria-label="选择参与者">
                    <button
                      type="button"
                      class="button-secondary"
                      aria-pressed={!selected}
                      onclick={() => {
                        selected = '';
                        currentId = null;
                      }}>全部</button
                    >{#each data.participants as runner}<button
                        type="button"
                        class="button-secondary"
                        aria-pressed={selected === runner.username}
                        title={runner.display_name}
                        onclick={() => {
                          selected = runner.username;
                          currentId = null;
                        }}
                        ><span class="dot" style:background={colors[runner.username]}></span>{@render avatar(
                          runner,
                        )}<span class="chip-name">{runner.display_name}</span></button
                      >{/each}
                  </div>
                  {#if selected && !footprints?.features.some((f) => f.properties?.username === selected)}<p
                      class="status-strip"
                      role="status"
                    >
                      该跑者在此时段暂无路线，地图仍显示全部足迹。
                    </p>{/if}
                {/if}
              </div>
            </div>
            {#if sheetActivity}{@const item = extras[sheetActivity.id]}<TogetherRecordSheet
                activity={sheetActivity}
                route={item.route}
                runner={{ name: item.runner.name, color: item.runner.color }}
                href={item.href}
                onclose={() => {
                  sheetId = null;
                }}
              />{/if}
          </section>
        {/if}
      {/if}
    </div>
  </ReceiptSurface>
</div>

<style>
  .together-stack {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: 0;
    min-width: 0;
  }
  .together-stack :global(.receipt-body) {
    padding-top: clamp(1rem, 2vw, 1.75rem);
  }
  .together-body {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--space-6);
    min-width: 0;
  }
  .together-body :global(.together-divider) {
    margin-block: 0;
  }
  .section {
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
    line-height: var(--line-height-solid);
  }
  .section-eyebrow + .section-head,
  .section-eyebrow + .milestone-heading {
    margin-top: calc(-1 * var(--space-2));
  }
  h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
  }
  .milestone-heading {
    display: grid;
    gap: var(--space-2);
    font-weight: var(--weight-regular);
  }
  .milestone-label {
    color: var(--muted-foreground);
    font-size: var(--text-small);
    font-weight: var(--weight-medium);
  }
  .milestone-figure {
    display: inline-flex;
    align-items: baseline;
    flex-wrap: wrap;
    gap: var(--space-2);
  }
  .overview-distance {
    color: var(--foreground);
    font-family: var(--font-mono);
    font-size: var(--text-figure);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-solid);
    letter-spacing: var(--tracking-tight);
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  .milestone-figure .figure-unit {
    font-size: var(--text-section);
  }
  .overview-detail {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .ranking-head {
    flex-wrap: wrap;
    row-gap: var(--space-2);
  }
  .period-tabs {
    width: max-content;
    max-width: 100%;
  }
  .rank-list {
    margin: 0;
    padding: 0;
    list-style: none;
    border-top: 2px solid var(--rule);
  }
  .rank-row {
    display: flex;
    align-items: center;
    gap: var(--space-3);
    min-width: 0;
    padding: var(--space-3) 0;
    border-bottom: 1px solid var(--border);
  }
  .rank-num {
    flex: none;
    min-width: 1.75rem;
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
  }
  .rank-content {
    flex: 1;
    display: grid;
    gap: var(--space-2);
    min-width: 0;
  }
  .row {
    display: grid;
    grid-template-columns: minmax(0, auto) minmax(1rem, 1fr) auto;
    align-items: baseline;
    gap: var(--space-2);
    min-width: 0;
  }
  .rank-name {
    display: inline-flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-1) var(--space-2);
    min-width: 0;
  }
  .rank-leader {
    min-width: 0.75rem;
    border-bottom: 2px dotted var(--leader-line);
    transform: translateY(-0.22rem);
  }
  .rank-km {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
  .row a {
    display: inline-flex;
    align-items: center;
    min-height: 2.75rem;
    color: var(--foreground);
    font-weight: var(--weight-semibold);
    overflow-wrap: anywhere;
  }
  .row a:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
  }
  @media (hover: hover) {
    .row a:hover {
      color: var(--primary);
      text-decoration: underline;
      text-underline-offset: 0.2em;
    }
  }
  .rank-content progress {
    appearance: none;
    width: 100%;
    height: 0.25rem;
    border: 0;
    border-radius: 0;
    overflow: hidden;
    background: var(--recap-well);
    color: var(--runner-color, var(--primary));
  }
  .rank-content progress::-webkit-progress-bar {
    border-radius: 0;
    background: var(--recap-well);
  }
  .rank-content progress::-webkit-progress-value {
    border-radius: 0;
    background: var(--runner-color, var(--primary));
    transition: width var(--motion-reveal);
  }
  .rank-content progress::-moz-progress-bar {
    border-radius: 0;
    background: var(--runner-color, var(--primary));
    transition: width var(--motion-reveal);
  }
  @media (prefers-reduced-motion: reduce) {
    .rank-content progress::-webkit-progress-value {
      transition: none;
    }
    .rank-content progress::-moz-progress-bar {
      transition: none;
    }
  }
  .runner-avatar img {
    width: 100%;
    height: 100%;
    border-radius: 50%;
    object-fit: cover;
  }
  .feed-layout {
    display: grid;
    grid-template-columns: minmax(20rem, 1fr) minmax(0, 1.55fr);
    gap: var(--space-6);
    align-items: start;
  }
  .feed-list {
    min-width: 0;
  }
  /* The narrow feed column always shows the stacked ledger row, so the wide-table column labels would only shift the
     first row away from the map's top edge. */
  .feed-list :global(.timeline-columns) {
    display: none;
  }
  .feed-map {
    min-width: 0;
    position: sticky;
    top: calc(var(--top-navigation-height) + var(--top-navigation-offset) + var(--space-4));
    /* Lines the map's top edge up with the first ledger row, below the 3rem month rule. */
    margin-top: 3rem;
    display: grid;
    gap: var(--space-3);
  }
  @media (max-width: 1023px) {
    .feed-map {
      margin-top: 2.75rem;
    }
  }
  @media (max-width: 959px) {
    .feed-layout {
      display: flex;
      flex-direction: column;
    }
    .feed-map {
      position: static;
      margin-top: 0;
      order: -1;
      width: 100%;
    }
    .feed-list {
      width: 100%;
    }
  }
  /* Selected record printed as a small paper slip on the map; it is content, not a floating control, so no glass. */
  .map-info {
    position: absolute;
    z-index: 3;
    left: var(--space-3);
    bottom: max(var(--space-8), calc(var(--map-attribution-clearance, 0px) + var(--space-2)));
    display: grid;
    gap: var(--space-2);
    width: max-content;
    min-width: min(15rem, calc(100% - 2rem));
    max-width: min(20rem, calc(100% - 2rem));
    max-height: calc(100% - 6rem);
    overflow: auto;
    overflow-wrap: anywhere;
    padding: var(--space-3);
    border: 1px solid var(--receipt-edge);
    border-radius: var(--radius-sheet);
    background: var(--paper);
    box-shadow: var(--shadow-sheet);
    color: var(--foreground);
    font-size: var(--text-small);
  }
  .map-info-head {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
    padding-bottom: var(--space-2);
    border-bottom: 1px dashed var(--perforation-line);
  }
  .map-info-title {
    font-size: var(--text-body);
    font-weight: var(--weight-semibold);
  }
  .map-info-meta {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-1) var(--space-2);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
  }
  .map-info-figures {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2) var(--space-4);
    margin: 0;
  }
  .map-info-figures dt {
    color: var(--muted-foreground);
    font-size: var(--text-caption);
  }
  .map-info-figures dd {
    margin: 0;
    font-family: var(--font-mono);
    font-weight: var(--weight-bold);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
  }
  .map-info-link {
    color: var(--muted-foreground);
  }
  .feed-actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: center;
    gap: var(--space-3);
    margin-top: var(--space-4);
    min-width: 0;
  }
  .hint {
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .legend {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
    min-width: 0;
    padding: var(--space-1);
  }
  .legend button {
    max-width: 100%;
    min-height: 2.75rem;
    overflow-wrap: anywhere;
  }
  .legend button[aria-pressed='true'] {
    border-color: var(--rule);
    background: var(--recap-well);
    color: var(--foreground);
    box-shadow: inset 0 -2px 0 var(--rule);
  }
  .legend .runner-avatar {
    width: 1.75rem;
    height: 1.75rem;
    font-size: var(--text-small);
    margin-right: var(--space-1);
  }
  .dot {
    display: inline-block;
    width: 0.625rem;
    height: 0.625rem;
    border-radius: 50%;
    flex: none;
  }
  @media (max-width: 640px) {
    .legend {
      gap: var(--space-1);
      flex-wrap: nowrap;
      overflow-x: auto;
      scrollbar-width: thin;
    }
    .legend button {
      flex: none;
      white-space: nowrap;
      padding: 0 var(--space-2);
      gap: var(--space-1);
    }
    /* Chips scroll sideways in one line; a very long name is clipped visually (the button keeps its full name) so it
       cannot spill over the neighbouring chip. */
    .legend .chip-name {
      max-width: 10rem;
      overflow: hidden;
      text-overflow: ellipsis;
    }
    .legend .runner-avatar {
      display: none;
    }
    .legend .dot {
      width: 0.5rem;
      height: 0.5rem;
      margin: 0;
      flex: none;
    }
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
  .colophon-meta {
    display: flex;
    flex-wrap: wrap;
    justify-content: space-between;
    gap: var(--space-1) var(--space-4);
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    font-variant-numeric: tabular-nums;
  }
  @media (max-width: 479px) {
    .rank-row {
      gap: var(--space-2);
    }
    .rank-row :global(.runner-avatar) {
      width: 2.25rem;
      height: 2.25rem;
      font-size: var(--text-body);
    }
    /* Phone widths print the name on its own line and the leader dots plus distance below it, so long names keep
       the full row instead of a sliver beside the figure. */
    .row {
      grid-template-columns: minmax(0.75rem, 1fr) auto;
      row-gap: 0;
    }
    .rank-name {
      grid-column: 1 / -1;
    }
  }
  @media (forced-colors: active) {
    .dot {
      forced-color-adjust: none;
      outline: 1px solid CanvasText;
    }
    .rank-content progress {
      border: 1px solid CanvasText;
    }
    .rank-content progress::-webkit-progress-value {
      background: Highlight;
    }
    .rank-content progress::-moz-progress-bar {
      background: Highlight;
    }
    .rank-leader {
      border-bottom-color: CanvasText;
    }
    .map-info {
      border-color: CanvasText;
      box-shadow: none;
    }
    /* liquid-glass.css forces every button (and its :hover) to ButtonFace with !important; the chosen runner must still
       read as selected, so this outranks both of those selectors. */
    .together-stack .legend button.button-secondary[aria-pressed='true']:not(:disabled):not([aria-disabled='true']),
    .together-stack
      .legend
      button.button-secondary[aria-pressed='true']:not(:disabled):not([aria-disabled='true']):hover {
      forced-color-adjust: none;
      border-color: Highlight;
      background-color: Highlight !important;
      color: HighlightText !important;
    }
  }
</style>
