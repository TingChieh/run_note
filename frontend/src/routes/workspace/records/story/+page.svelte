<script lang="ts">
  import { goto } from '$app/navigation';
  import { page } from '$app/state';
  import { onMount, untrack } from 'svelte';
  import { ActivityError } from '#lib/api/activities.ts';
  import { readAnnualStory, type AnnualStory } from '#lib/api/annual-story.ts';
  import { currentYear } from '#lib/api/statistics.ts';
  import FeedbackState from '#lib/components/FeedbackState.svelte';
  import PageSkeleton from '#lib/components/PageSkeleton.svelte';
  import PerforatedDivider from '#lib/components/PerforatedDivider.svelte';
  import ReceiptSurface from '#lib/components/ReceiptSurface.svelte';
  import Stamp from '#lib/components/Stamp.svelte';
  import StoryShareDialog from '#lib/components/StoryShareDialog.svelte';
  import StoryStageCanvas from '#lib/components/StoryStageCanvas.svelte';
  import {
    formatGain,
    formatStoryDuration,
    formatStoryPaceCompact,
    milestoneLabel,
    storyCoverage,
    storyDurationHours,
    storyHref,
    storyKm,
    storyLeadSentence,
    storyLocalClock,
    storyRangeText,
    storyShortDate,
    storyTitle,
    storyYearSelection,
    type StoryChapterId,
  } from '#lib/story.ts';

  let mounted = $state(false);
  let disposed = false;
  let requestToken = 0;
  let controller: AbortController | undefined;

  let story = $state<AnnualStory | null>(null);
  let serverToday = $state<string | null>(null);
  let loading = $state(true);
  let error = $state('');

  let activeChapter = $state<StoryChapterId>('first');
  let selectedCityCode = $state<string | null>(null);

  // Annual footprint animation state
  let filmProgress = $state(1);
  let filmPlaying = $state(false);
  let filmSpeed = $state(1);
  let rafId = 0;
  let lastTick = 0;

  let shareComponent = $state<StoryShareDialog | null>(null);
  let headerShareBtn = $state<HTMLButtonElement | null>(null);
  let chapterSectionEl = $state<HTMLElement | null>(null);

  const timezone = $derived(page.data.user?.timezone ?? 'UTC');
  const localYear = $derived(currentYear(timezone));
  const selectedYear = $derived(storyYearSelection(page.url.searchParams, localYear));
  const maxYear = $derived(serverToday ? Number(serverToday.slice(0, 4)) : localYear);
  const years = $derived(
    Array.from({ length: Math.max(maxYear, selectedYear) - 1899 }, (_, i) => Math.max(maxYear, selectedYear) - i),
  );
  const isCurrentYear = $derived(selectedYear === maxYear);
  const shownYear = $derived(story?.year ?? selectedYear);

  const leadSentence = $derived(story ? storyLeadSentence(story) : '');
  const coverage = $derived(story ? storyCoverage(story) : '');

  const stageMeta = $derived.by(() => {
    if (!story) return { kicker: '', title: '', pill: '', caption: '' };
    if (activeChapter === 'first') {
      const f = story.first_run;
      return {
        kicker: 'STAGE · CHAPTER 01',
        title: f?.title ?? '年度第一跑',
        pill: f?.has_track ? '首跑轨迹' : '里程标尺',
        caption: f ? `${f.activity_date} · ${storyKm(f.distance_m)} km · 全年第一串脚印` : '',
      };
    }
    if (activeChapter === 'longest') {
      const l = story.longest_route;
      return {
        kicker: 'STAGE · CHAPTER 02',
        title: l?.title ?? '年度最长路线',
        pill: l?.has_track ? '最长路线' : '里程标尺',
        caption: l
          ? `${l.activity_date} · ${storyKm(l.distance_m)} km${l.duration_seconds !== null ? ` · ${formatStoryDuration(l.duration_seconds)}` : ''}`
          : '',
      };
    }
    if (activeChapter === 'best') {
      const b = story.best_performance;
      return {
        kicker: 'STAGE · CHAPTER 03',
        title: b ? `${b.category} · ${b.title}` : '年度最佳表现',
        pill: b?.is_all_time_pb ? 'PB 纪录' : '年度最佳',
        caption: b
          ? b.avg_pace_seconds_per_km !== null
            ? `${formatStoryPaceCompact(b.avg_pace_seconds_per_km)}/km · ${b.activity_date}`
            : `${storyKm(b.distance_m)} km · ${b.activity_date}`
          : '',
      };
    }
    if (activeChapter === 'cities') {
      const ec = story.explored_cities;
      const city = selectedCityCode ? ec.items.find((c) => c.code === selectedCityCode) : null;
      return {
        kicker: 'STAGE · CHAPTER 04',
        title: city
          ? `${city.name}${city.region_name ? ` · ${city.region_name}` : ''}`
          : ec.total_cities > 0
            ? `${ec.total_cities} 座探索城市${ec.status === 'pending' ? '（计算中）' : ''}`
            : ec.status === 'pending'
              ? '城市足迹计算中'
              : story.footprint_timeline.has_tracks
                ? '暂无匹配城市记录'
                : '无户外定位记录',
        pill: ec.status === 'pending' && ec.total_cities === 0 ? '待计算' : '城市拓扑',
        caption: city
          ? `${city.activity_count} 次 · ${storyKm(city.distance_m, 1)} km · 首跑 ${storyShortDate(city.first_date)}`
          : ec.total_cities > 0
            ? ec.status === 'pending'
              ? ec.pending_activity_count > 0
                ? `点击左侧任意城市聚焦已就绪足迹，另有 ${ec.pending_activity_count} 条轨迹仍在后台计算。`
                : '点击左侧任意城市聚焦已就绪足迹，往年城市记录仍在后台补全。'
              : '点击左侧任意城市聚焦该城足迹，金色标记为今年新点亮。'
            : ec.status === 'pending'
              ? `仍有 ${ec.pending_activity_count} 条轨迹正在解析城市归属，完成后将自动点亮对应城市。`
              : story.footprint_timeline.has_tracks
                ? '本年轨迹暂未匹配到图谱城市。'
                : '全年无 GPS 定位时自动以节律圆盘呈现。',
      };
    }
    const fr = story.frequent_route;
    return {
      kicker: 'STAGE · CHAPTER 05',
      title:
        fr.status === 'ready'
          ? (fr.name ?? '最常跑路线')
          : fr.status === 'building'
            ? '常跑路线归并中'
            : '每一次都是新出发',
      pill: fr.status === 'ready' ? '记忆叠影' : fr.status === 'building' ? '计算中' : '新路探索',
      caption:
        fr.status === 'ready'
          ? `叠加 ${fr.run_count} 次同路轨迹，亮线处为脚步重合最密的路线。`
          : fr.status === 'building'
            ? '后台正在比对并归并本年度重复轨迹，完成后将自动展示最常跑路线。'
            : '本年度没有重复跑过 2 次以上的户外路线。',
    };
  });

  const filmSnapshot = $derived.by(() => {
    if (!story || !story.footprint_timeline.items.length) {
      return { date: '—', km: '0.00 km', runs: '0 / 0 次', cities: '—', headline: '暂无足迹记录' };
    }
    const items = story.footprint_timeline.items;
    const total = items.length;
    const idx = Math.min(total - 1, Math.floor(filmProgress * total));
    const current = items[idx];
    const lit = new Set<string>();
    for (let i = 0; i <= idx; i++) {
      const code = items[i].city_code;
      if (code) lit.add(code);
    }
    const tag = milestoneLabel(current.milestone);
    const cityLabel = !story.footprint_timeline.has_tracks
      ? '无定位'
      : story.explored_cities.status === 'pending'
        ? lit.size > 0
          ? `${lit.size} 座（计算中）`
          : '计算中'
        : `${lit.size} 座`;
    return {
      date: current.activity_date,
      km: `${storyKm(current.cumulative_distance_m)} km`,
      runs: `${idx + 1} / ${total} 次`,
      cities: cityLabel,
      headline: tag
        ? `${current.activity_date} · ${tag} · ${current.title}`
        : `${current.activity_date} · ${current.city_name ?? '跑步记录'} · ${current.title}`,
    };
  });

  function stopFilm() {
    filmPlaying = false;
    if (rafId) {
      cancelAnimationFrame(rafId);
      rafId = 0;
    }
  }

  function startFilm() {
    if (!mounted || !story || !story.footprint_timeline.items.length) return;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      stopFilm();
      filmProgress = 1;
      return;
    }
    if (filmProgress >= 0.999) filmProgress = 0;
    filmPlaying = true;
    lastTick = performance.now();
    const tickFrame = (now: number) => {
      if (disposed || !filmPlaying) return;
      const dt = Math.min(0.08, (now - lastTick) / 1000);
      lastTick = now;
      const durationSec = 10 / filmSpeed;
      filmProgress = Math.min(1, filmProgress + dt / durationSec);
      if (filmProgress >= 1) {
        stopFilm();
        return;
      }
      rafId = requestAnimationFrame(tickFrame);
    };
    if (rafId) cancelAnimationFrame(rafId);
    rafId = requestAnimationFrame(tickFrame);
  }

  function toggleFilm() {
    if (filmPlaying) stopFilm();
    else startFilm();
  }

  function restartFilm() {
    stopFilm();
    filmProgress = 0;
    startFilm();
  }

  function selectYear(year: number) {
    const clamped = Math.min(2100, Math.max(1900, year));
    const href = storyHref(clamped);
    if (href !== page.url.pathname + page.url.search) void goto(href, { reset: false });
  }

  let manualFocusUntil = 0;

  function focusChapter(id: StoryChapterId) {
    manualFocusUntil = performance.now() + 600;
    activeChapter = id;
  }

  function toggleCity(code: string) {
    selectedCityCode = selectedCityCode === code ? null : code;
    focusChapter('cities');
  }

  async function load(year: number) {
    const mine = ++requestToken;
    controller?.abort();
    const { signal } = (controller = new AbortController());
    const fetcher: typeof fetch = (input, init) =>
      fetch(input, { ...init, signal: init?.signal ? AbortSignal.any([signal, init.signal]) : signal });
    const active = () => !disposed && mine === requestToken;

    loading = true;
    error = '';
    stopFilm();
    try {
      const result = await readAnnualStory(year, fetcher);
      if (!active()) return;
      if (result.year !== year) {
        throw new ActivityError('年度故事服务返回了无效年份，请重试', 502, 'INVALID_RESPONSE');
      }
      story = result;
      serverToday = result.today;
      selectedCityCode = null;
      activeChapter = 'first';
      filmProgress = 1;
    } catch (cause) {
      if (!active()) return;
      if (cause instanceof ActivityError && cause.status === 401) {
        story = null;
        disposed = true;
        window.location.replace(
          '/admin?reason=expired&next=' + encodeURIComponent(page.url.pathname + page.url.search),
        );
        return;
      }
      story = null;
      error = cause instanceof Error ? cause.message : '年度故事读取失败，请稍后重试';
    } finally {
      if (active()) loading = false;
    }
  }

  onMount(() => {
    mounted = true;
    return () => {
      disposed = true;
      stopFilm();
      controller?.abort();
    };
  });

  $effect(() => {
    if (mounted) {
      const year = selectedYear;
      untrack(() => void load(year));
    }
  });

  $effect(() => {
    if (!mounted || !chapterSectionEl || !story || typeof IntersectionObserver === 'undefined') return;
    const cards = Array.from(chapterSectionEl.querySelectorAll<HTMLElement>('[data-chapter]'));
    const observer = new IntersectionObserver(
      (entries) => {
        if (performance.now() < manualFocusUntil) return;
        for (const entry of entries) {
          if (entry.isIntersecting) {
            const id = (entry.target as HTMLElement).dataset.chapter as StoryChapterId | undefined;
            if (id) activeChapter = id;
          }
        }
      },
      { rootMargin: '-30% 0px -52% 0px', threshold: 0.1 },
    );
    for (const card of cards) observer.observe(card);
    return () => observer.disconnect();
  });
</script>

<svelte:head><title>{storyTitle(shownYear)} · RunNote</title></svelte:head>

{#snippet storyColophon()}
  {#if story}
    <div class="receipt-colophon" data-testid="story-colophon">
      <PerforatedDivider variant="plain" class="colophon-rule" />
      <div class="colophon-meta">
        <span>ANNUAL STORY LEDGER · {story.year}</span>
        <span>{story.summary.activity_count.toLocaleString('zh-CN')} RUNS · {storyKm(story.summary.distance_m)} KM</span>
      </div>
    </div>
  {/if}
{/snippet}

<div class="editorial-page story-page receipt-story" data-testid="annual-story-page">
  <ReceiptSurface
    variant="sheet"
    serrated
    punched
    testId="story-receipt"
    footer={story && story.summary.activity_count > 0 ? storyColophon : undefined}
  >
    {#snippet header()}
      <header class="receipt-header story-cap" data-testid="story-toolbar">
        <div class="story-cap-lead">
          <a class="back-crumb" href="/workspace/records">
            <svg
              width="16"
              height="16"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="2"
              stroke-linecap="round"
              stroke-linejoin="round"
              aria-hidden="true"><path d="m15 18-6-6 6-6" /></svg
            >个人记录
          </a>
          <span class="cap-sep" aria-hidden="true"></span>
          <div class="cap-title-group">
            <div class="title-row">
              <h1>{storyTitle(shownYear)}</h1>
              {#if story?.is_partial && story.cutoff_date}
                <Stamp
                  variant="badge"
                  tone="mark"
                  value={`进行中 · 截至 ${storyShortDate(story.cutoff_date)}`}
                  testId="story-partial-pill"
                />
              {/if}
            </div>
            {#if story}
              <p class="range-text tabular">{storyRangeText(story)}</p>
            {/if}
          </div>
        </div>

        <div class="year-controls">
          <div class="picker">
            <button
              type="button"
              class="button-secondary step-btn"
              aria-label="上一年"
              disabled={selectedYear <= 1900}
              onclick={() => selectYear(selectedYear - 1)}>‹</button
            >
            <select
              class="text-field year-select"
              aria-label="选择年份"
              value={selectedYear}
              onchange={(e) => selectYear(Number(e.currentTarget.value))}
            >
              {#each years as y (y)}<option value={y}>{y} 年</option>{/each}
            </select>
            <button
              type="button"
              class="button-secondary step-btn"
              aria-label="下一年"
              disabled={selectedYear >= maxYear}
              onclick={() => selectYear(selectedYear + 1)}>›</button
            >
          </div>
          {#if !isCurrentYear}
            <button type="button" class="button-secondary" onclick={() => selectYear(maxYear)}>回到今年</button>
          {/if}
          {#if story && story.summary.activity_count > 0}
            <button
              type="button"
              class="button-primary"
              bind:this={headerShareBtn}
              disabled={loading || !mounted}
              onclick={() => shareComponent?.open(headerShareBtn)}
            >
              生成海报
            </button>
          {/if}
        </div>
      </header>
    {/snippet}

    {#if loading && story}
      <p class="status-strip refresh-note" role="status">正在读取 {storyTitle(selectedYear)}…</p>
    {/if}

    {#if !story && loading}
      <PageSkeleton title={`正在读取 ${storyTitle(selectedYear)}…`} />
    {:else if error}
      <FeedbackState kind="error" title={error}>
        <button type="button" class="button-secondary" onclick={() => void load(selectedYear)}>重试</button>
      </FeedbackState>
    {:else if story}
      {#if story.summary.activity_count === 0}
        <FeedbackState
          kind="empty"
          title={story.date_from === story.date_to ? '这一年尚未开始' : `${story.year} 年还没有跑步记录`}
        />
      {:else}
        <!-- Editorial Receipt Prologue inside continuous receipt sheet -->
        <section class="story-prologue" aria-label="年度故事序章" data-testid="story-prologue">
          <p class="mono-kicker">
            ANNUAL STORY · {story.year}
            {story.is_partial && story.cutoff_date
              ? ` · 截至 ${storyShortDate(story.cutoff_date)}`
              : ' · 已封存'}
          </p>

          <div class="prologue-hero">
            <div class="hero-figure-wrap">
              <p class="hero-label">年度总里程</p>
              <p class="hero-distance tabular">
                <span>{storyKm(story.summary.distance_m)}</span><span class="figure-unit">km</span>
              </p>
            </div>
            <p class="lead-sentence">{leadSentence}</p>
          </div>

          <ReceiptSurface variant="well" class="prologue-well">
            <dl class="prologue-metrics tabular" aria-label="年度核心概览">
              <div class="prologue-metric">
                <dt>跑步次数 / 天数</dt>
                <dd>{story.summary.activity_count}<small>次 · {story.summary.activity_days} 天</small></dd>
              </div>
              <div class="prologue-metric">
                <dt>总用时 / 均配速</dt>
                <dd>
                  {formatStoryPaceCompact(story.summary.avg_pace_seconds_per_km)}
                  {#if story.summary.avg_pace_seconds_per_km === null}
                    <span class="sr-only">（数据缺失）</span>
                  {:else}
                    <small class="figure-unit">/km</small>
                  {/if}
                  <small>· {storyDurationHours(story.summary.duration_sum_seconds)}</small>
                </dd>
              </div>
              <div class="prologue-metric">
                <dt>探索城市 / 连续周</dt>
                <dd>
                  {story.explored_cities.total_cities > 0 ? story.explored_cities.total_cities : '—'}
                  <small>
                    {#if story.explored_cities.total_cities > 0}
                      座{story.explored_cities.status === 'pending' ? '（计算中）' : ''}
                    {:else if story.explored_cities.status === 'pending'}
                      待计算
                    {:else if story.footprint_timeline.has_tracks}
                      暂无匹配城市记录
                    {:else}
                      无定位
                    {/if}
                    · 最长 {story.longest_streak_weeks} 周
                  </small>
                </dd>
              </div>
            </dl>
          </ReceiptSurface>

          {#if coverage}
            <p class="status-strip coverage-banner" data-testid="story-coverage">{coverage}</p>
          {/if}

          <PerforatedDivider variant="plain" class="prologue-rule" />

          <nav class="underline-tabs chapter-tabs" aria-label="故事章节索引">
          <a
            href="#ch-first"
            aria-current={activeChapter === 'first' ? 'location' : undefined}
            onclick={() => focusChapter('first')}
          >
            01 第一跑
          </a>
          <a
            href="#ch-longest"
            aria-current={activeChapter === 'longest' ? 'location' : undefined}
            onclick={() => focusChapter('longest')}
          >
            02 最长路线
          </a>
          <a
            href="#ch-best"
            aria-current={activeChapter === 'best' ? 'location' : undefined}
            onclick={() => focusChapter('best')}
          >
            03 最佳表现
          </a>
          <a
            href="#ch-cities"
            aria-current={activeChapter === 'cities' ? 'location' : undefined}
            onclick={() => focusChapter('cities')}
          >
            04 探索城市
          </a>
          <a
            href="#ch-frequent"
            aria-current={activeChapter === 'frequent' ? 'location' : undefined}
            onclick={() => focusChapter('frequent')}
          >
            05 最常跑路线
          </a>
          <a href="#ch-film">06 足迹动画</a>
        </nav>
      </section>

      <PerforatedDivider variant="notched" />

      <!-- Dual-column Chronicle Scroll & Sticky Synchronized Stage -->
      <section class="scrolly-layout" aria-label="年度叙事长卷" bind:this={chapterSectionEl}>
        <div class="narrative-column">
          <!-- Chapter 01: First Run -->
          {#if story.first_run}
            {@const first = story.first_run}
            {@const firstClock = storyLocalClock(first.started_at, first.timezone || timezone)}
            <article
              id="ch-first"
              class="chapter-card"
              class:is-focused={activeChapter === 'first'}
              data-chapter="first"
              data-testid="story-chapter-first"
            >
              <header class="chapter-head">
                <span class="chapter-num">CHAPTER 01</span>
                <button
                  type="button"
                  class="chapter-focus-btn"
                  aria-pressed={activeChapter === 'first'}
                  onclick={() => focusChapter('first')}
                >
                  启程时刻
                </button>
              </header>
              <h2>年度第一跑</h2>
              <div class="beat-hero-row">
                <p class="beat-big-num tabular">{storyKm(first.distance_m)}<small>km</small></p>
                <span class="beat-date-pill tabular">
                  {first.activity_date}{firstClock ? ` · ${firstClock}` : ''}
                </span>
              </div>
              <p class="beat-run-title">{first.title}</p>
              <dl class="beat-facts tabular">
                <div>
                  <dt>用时</dt>
                  <dd>{formatStoryDuration(first.duration_seconds)}</dd>
                </div>
                <div>
                  <dt>配速</dt>
                  <dd>
                    {formatStoryPaceCompact(first.avg_pace_seconds_per_km)}{first.avg_pace_seconds_per_km !== null
                      ? ' /km'
                      : ''}
                  </dd>
                </div>
                <div>
                  <dt>地点</dt>
                  <dd>
                    {first.city_name ??
                      (!first.has_track
                        ? '无定位记录'
                        : story.explored_cities.status === 'pending' && story.explored_cities.pending_activity_count > 0
                          ? '暂未匹配（计算中）'
                          : '未匹配城市')}
                  </dd>
                </div>
                {#if first.shoe_name}
                  <div>
                    <dt>跑鞋</dt>
                    <dd>{first.shoe_name}</dd>
                  </div>
                {/if}
              </dl>
            </article>
          {/if}

          <!-- Chapter 02: Longest Route -->
          {#if story.longest_route}
            {@const longest = story.longest_route}
            {@const avgDistM = Number(story.summary.distance_m) / Math.max(1, story.summary.activity_count)}
            {@const ratio = avgDistM > 0 ? (Number(longest.distance_m) / avgDistM).toFixed(1) : null}
            <article
              id="ch-longest"
              class="chapter-card"
              class:is-focused={activeChapter === 'longest'}
              data-chapter="longest"
              data-testid="story-chapter-longest"
            >
              <header class="chapter-head">
                <span class="chapter-num">CHAPTER 02</span>
                <button
                  type="button"
                  class="chapter-focus-btn"
                  aria-pressed={activeChapter === 'longest'}
                  onclick={() => focusChapter('longest')}
                >
                  最远边界
                </button>
              </header>
              <h2>年度最长路线</h2>
              <div class="beat-hero-row">
                <p class="beat-big-num tabular">{storyKm(longest.distance_m)}<small>km</small></p>
                <span class="beat-date-pill tabular">
                  {longest.activity_date}{longest.tied_count > 1 ? ` · 并列 ${longest.tied_count} 次` : ''}
                </span>
              </div>
              <p class="beat-run-title">{longest.title}</p>
              <p class="beat-narrative">
                {#if longest.same_as_first}
                  本次同时是今年开年第一跑。
                {:else if ratio && Number(ratio) > 1.1}
                  单次里程达到全年均距（{storyKm(avgDistM, 1)} km）的 {ratio} 倍。
                {/if}
                {#if !longest.has_track}
                  该记录无户外 GPS 轨迹，舞台以里程标尺呈现。
                {/if}
              </p>
              <dl class="beat-facts tabular">
                <div>
                  <dt>用时</dt>
                  <dd>{formatStoryDuration(longest.duration_seconds)}</dd>
                </div>
                <div>
                  <dt>均配速</dt>
                  <dd>
                    {formatStoryPaceCompact(longest.avg_pace_seconds_per_km)}{longest.avg_pace_seconds_per_km !== null
                      ? ' /km'
                      : ''}
                  </dd>
                </div>
                {#if longest.city_name}
                  <div>
                    <dt>城市</dt>
                    <dd>{longest.city_name}</dd>
                  </div>
                {/if}
                {#if longest.shoe_name}
                  <div>
                    <dt>跑鞋</dt>
                    <dd>{longest.shoe_name}</dd>
                  </div>
                {/if}
              </dl>
            </article>
          {/if}

          <!-- Chapter 03: Best Performance -->
          {#if story.best_performance}
            {@const best = story.best_performance}
            {@const gain = formatGain(best.pace_gain_seconds_per_km)}
            <article
              id="ch-best"
              class="chapter-card"
              class:is-focused={activeChapter === 'best'}
              data-chapter="best"
              data-testid="story-chapter-best"
            >
              <header class="chapter-head">
                <span class="chapter-num">CHAPTER 03</span>
                <button
                  type="button"
                  class="chapter-focus-btn"
                  aria-pressed={activeChapter === 'best'}
                  onclick={() => focusChapter('best')}
                >
                  巅峰速度
                </button>
              </header>
              <h2>年度最佳表现</h2>
              <div class="beat-hero-row">
                <p class="beat-big-num tabular">
                  {#if best.avg_pace_seconds_per_km !== null}
                    {formatStoryPaceCompact(best.avg_pace_seconds_per_km)}<small>/km · {best.category}</small>
                  {:else}
                    {storyKm(best.distance_m)}<small>km · {best.category}</small>
                  {/if}
                </p>
                {#if best.is_all_time_pb}
                  <Stamp variant="badge" tone="error" value="刷新历史 PB" />
                {:else}
                  <span class="beat-date-pill tabular">{best.activity_date}</span>
                {/if}
              </div>
              <p class="beat-run-title">
                {best.title}{best.duration_seconds !== null ? ` · ${formatStoryDuration(best.duration_seconds)}` : ''}
              </p>
              <p class="beat-narrative">
                {#if best.basis === 'distance_fallback'}
                  全年记录缺少有效计时，以单次最长距离作为年度高光表现。
                {:else if gain}
                  较当年首次 {best.category} 提速 {gain}，完成于 {best.activity_date}。
                {:else}
                  完成于 {best.activity_date}{best.city_name ? ` · ${best.city_name}` : ''}。
                {/if}
              </p>
              {#if best.other_bests.length > 0}
                <div class="sub-bests tabular">
                  {#each best.other_bests as item (item.category)}
                    <span class="sub-best-chip">
                      {item.category} · {formatStoryPaceCompact(item.avg_pace_seconds_per_km)}/km（{formatStoryDuration(
                        item.duration_seconds,
                      )}）
                    </span>
                  {/each}
                </div>
              {/if}
            </article>
          {/if}

          <!-- Chapter 04: Explored Cities -->
          <article
            id="ch-cities"
            class="chapter-card"
            class:is-focused={activeChapter === 'cities'}
            data-chapter="cities"
            data-testid="story-chapter-cities"
          >
            <header class="chapter-head">
              <span class="chapter-num">CHAPTER 04</span>
              <button
                type="button"
                class="chapter-focus-btn"
                aria-pressed={activeChapter === 'cities'}
                onclick={() => focusChapter('cities')}
              >
                地理版图
              </button>
            </header>
            <h2>探索城市</h2>
            {#if story.explored_cities.status === 'pending' && story.explored_cities.total_cities > 0}
              <p class="coverage-banner" role="status">
                {#if story.explored_cities.pending_activity_count > 0}
                  仍有 {story.explored_cities.pending_activity_count} 条轨迹的城市归属正在后台计算，当前展示已就绪的
                  {story.explored_cities.total_cities} 座城市。
                {:else}
                  往年城市足迹仍在后台计算，当前展示本年度已就绪的 {story.explored_cities.total_cities} 座城市（新点亮标记待完成后更新）。
                {/if}
              </p>
            {/if}
            {#if story.explored_cities.total_cities === 0}
              {#if story.explored_cities.status === 'pending'}
                <ReceiptSurface variant="well" class="fallback-well">
                  <div class="fallback-box" role="status">
                    <strong>城市足迹正在后台计算</strong>
                    <p>
                      还有 {story.explored_cities.pending_activity_count} 条带轨迹记录等待解析城市归属{#if story.explored_cities.unlocated_activity_count > 0}（另有
                        {story.explored_cities.unlocated_activity_count} 次无定位记录）{/if}，完成后将自动点亮对应城市。
                    </p>
                  </div>
                </ReceiptSurface>
              {:else if story.footprint_timeline.has_tracks}
                <ReceiptSurface variant="well" class="fallback-well">
                  <div class="fallback-box">
                    <strong>暂无匹配城市记录</strong>
                    <p>
                      本年度已有户外轨迹记录，但暂未匹配到图谱城市（共 {story.explored_cities.unlocated_activity_count} 次未归入城市）。
                    </p>
                  </div>
                </ReceiptSurface>
              {:else}
                <ReceiptSurface variant="well" class="fallback-well">
                  <div class="fallback-box">
                    <strong>无定位记录年度</strong>
                    <p>
                      全年 {story.explored_cities.unlocated_activity_count} 次记录均无户外 GPS 定位。导入带轨迹的跑步后，这里会自动点亮跑过的城市。
                    </p>
                  </div>
                </ReceiptSurface>
              {/if}
            {:else}
              <p class="beat-narrative">
                {#if story.explored_cities.status === 'pending'}
                  当前已识别 <strong>{story.explored_cities.total_regions}</strong> 个区域、
                  <strong>{story.explored_cities.total_cities}</strong> 座城（部分轨迹仍在计算）。
                {:else if story.explored_cities.total_cities === 1}
                  这一年深耕 <strong>{story.explored_cities.items[0].name}</strong>，共完成
                  {story.explored_cities.items[0].activity_count} 次奔跑。
                {:else}
                  跨越 <strong>{story.explored_cities.total_regions}</strong> 个区域、
                  <strong>{story.explored_cities.total_cities}</strong>
                  座城{#if story.explored_cities.new_cities_count > 0}，其中
                    <strong>{story.explored_cities.new_cities_count}</strong> 座为 {story.year} 年首次点亮{/if}。
                {/if}
              </p>
              <div class="city-list">
                {#each story.explored_cities.items as city (city.code)}
                  <button
                    type="button"
                    class="city-row"
                    aria-pressed={selectedCityCode === city.code}
                    onclick={() => toggleCity(city.code)}
                  >
                    <span class="city-row-main">
                      <strong>{city.name}</strong>
                      {#if city.region_name}<span class="city-region">{city.region_name}</span>{/if}
                      {#if city.is_new}<Stamp variant="badge" tone="warning" value="新点亮" />{/if}
                    </span>
                    <span class="city-row-stats tabular">
                      {city.activity_count} 次 · {storyKm(city.distance_m, 1)} km
                    </span>
                  </button>
                {/each}
              </div>
            {/if}
          </article>

          <!-- Chapter 05: Most Frequent Route -->
          <article
            id="ch-frequent"
            class="chapter-card"
            class:is-focused={activeChapter === 'frequent'}
            data-chapter="frequent"
            data-testid="story-chapter-frequent"
          >
            <header class="chapter-head">
              <span class="chapter-num">CHAPTER 05</span>
              <button
                type="button"
                class="chapter-focus-btn"
                aria-pressed={activeChapter === 'frequent'}
                onclick={() => focusChapter('frequent')}
              >
                熟悉节律
              </button>
            </header>
            <h2>最常跑路线</h2>
            {#if story.frequent_route.status === 'building'}
              <ReceiptSurface variant="well" class="fallback-well">
                <div class="fallback-box">
                  <strong>常跑路线仍在归并中</strong>
                  <p>后台正在分析重复轨迹，稍后刷新即可查看这一年跑得最多的一条路。</p>
                </div>
              </ReceiptSurface>
            {:else if story.frequent_route.status === 'none'}
              <ReceiptSurface variant="well" class="fallback-well">
                <div class="fallback-box">
                  <strong>每一次都是新出发</strong>
                  <p>本年度没有重复跑过 2 次以上的户外轨迹，每一段路都各自独立。</p>
                </div>
              </ReceiptSurface>
            {:else}
              {@const fr = story.frequent_route}
              {@const maxHit = Math.max(1, ...fr.monthly_hits)}
              {@const imp = formatGain(fr.pace_improvement_seconds_per_km)}
              <div class="beat-hero-row">
                <p class="beat-big-num tabular">{fr.run_count}<small>次重逢 · 占全年 {fr.share_pct}%</small></p>
                {#if fr.median_distance_m !== null}
                  <span class="beat-date-pill tabular">中位 {storyKm(fr.median_distance_m)} km</span>
                {/if}
              </div>
              <p class="beat-run-title">
                {fr.name ?? '常跑路线'}{fr.city_name ? `（${fr.city_name}）` : ''}
              </p>
              <p class="beat-narrative">
                {#if fr.first_date && fr.last_date}
                  从 {storyShortDate(fr.first_date)} 到 {storyShortDate(fr.last_date)}
                {/if}
                {#if imp}
                  ，同路最快配速较年初提速 {imp}（{formatStoryPaceCompact(fr.first_pace_seconds_per_km)} →
                  {formatStoryPaceCompact(fr.best_pace_seconds_per_km)} /km）。
                {:else if fr.best_pace_seconds_per_km !== null}
                  ，最佳均配 {formatStoryPaceCompact(fr.best_pace_seconds_per_km)} /km。
                {/if}
              </p>
              <div class="freq-months" aria-label="最常跑路线各月打卡次数">
                {#each fr.monthly_hits as hits, idx (idx)}
                  <div class="freq-bar-col">
                    <div
                      class="freq-bar"
                      class:is-zero={hits === 0}
                      style:height={`${hits > 0 ? Math.max(8, Math.round((hits / maxHit) * 34)) : 4}px`}
                      title={`${idx + 1}月：${hits}次`}
                    ></div>
                    <span class="freq-bar-lbl tabular">{idx + 1}</span>
                  </div>
                {/each}
              </div>
            {/if}
          </article>
        </div>

        <!-- Sticky Synchronized Cartographic Stage -->
        <aside class="stage-column" aria-label="同步路线与地理舞台">
          <ReceiptSurface variant="well" class="sticky-stage-well" testId="story-sticky-stage">
            <div class="sticky-stage-inner">
              <div class="stage-header">
                <div class="stage-head-copy">
                  <span class="stage-kicker">{stageMeta.kicker}</span>
                  <strong class="stage-title">{stageMeta.title}</strong>
                </div>
                <span class="stage-mode-pill">{stageMeta.pill}</span>
              </div>
              <div class="stage-canvas-wrap">
                <StoryStageCanvas
                  {story}
                  mode={activeChapter}
                  {selectedCityCode}
                  label={`当前章节轨迹示意：${stageMeta.title}`}
                  testid="story-sticky-canvas"
                />
              </div>
              <div class="stage-footer">
                <span class="stage-caption">{stageMeta.caption}</span>
                <div class="underline-tabs stage-quick-dots" role="group" aria-label="切换同步舞台章节">
                  {#each [['first', '01'], ['longest', '02'], ['best', '03'], ['cities', '04'], ['frequent', '05']] as const as [id, code] (id)}
                    <button type="button" aria-pressed={activeChapter === id} onclick={() => focusChapter(id)}>
                      {code}
                    </button>
                  {/each}
                </div>
              </div>
            </div>
          </ReceiptSurface>
        </aside>
      </section>

      <PerforatedDivider variant="notched" />

      <!-- Chapter 06: Annual Footprint Animation Finale -->
      <section class="finale-card" id="ch-film" aria-labelledby="finale-title" data-testid="story-footprint-finale">
        <div class="finale-head">
          <div>
            <p class="mono-kicker">CHAPTER 06 · ANNUAL FOOTPRINT ANIMATION</p>
            <h2 id="finale-title">年度足迹动画</h2>
          </div>
          <ReceiptSurface variant="well" class="finale-stats-well">
            <div class="finale-live-stats tabular">
              <div class="live-chip">
                <span>当前日期</span>
                <strong data-testid="story-film-date">{filmSnapshot.date}</strong>
              </div>
              <div class="live-chip">
                <span>累计里程</span>
                <strong data-testid="story-film-km">{filmSnapshot.km}</strong>
              </div>
              <div class="live-chip">
                <span>累计出发</span>
                <strong data-testid="story-film-runs">{filmSnapshot.runs}</strong>
              </div>
              <div class="live-chip">
                <span>已点亮城市</span>
                <strong data-testid="story-film-cities">{filmSnapshot.cities}</strong>
              </div>
            </div>
          </ReceiptSurface>
        </div>

        <div class="finale-canvas-wrap">
          <StoryStageCanvas
            {story}
            mode="annual"
            progress={filmProgress}
            label={`${story.year} 年全年跑步足迹按时间生长动画`}
            testid="story-annual-canvas"
          />
          <div class="finale-overlay-tag" data-testid="story-film-headline">{filmSnapshot.headline}</div>
        </div>

        <div class="player-bar">
          <div class="player-actions">
            <button type="button" class="button-primary" data-testid="story-film-play" onclick={toggleFilm}>
              {filmPlaying ? '暂停播放' : filmProgress >= 0.999 ? '重新播放' : '播放足迹'}
            </button>
            <button type="button" class="button-secondary" onclick={restartFilm}>重头开始</button>
            <div class="underline-tabs speed-tabs" role="group" aria-label="播放倍速">
              {#each [1, 2, 4] as sp (sp)}
                <button type="button" aria-pressed={filmSpeed === sp} onclick={() => (filmSpeed = sp)}>
                  {sp}x
                </button>
              {/each}
            </div>
          </div>

          <div class="scrubber-wrap">
            <label for="story-film-scrubber" class="sr-only">年度足迹进度</label>
            <input
              id="story-film-scrubber"
              type="range"
              min="0"
              max="1000"
              value={Math.round(filmProgress * 1000)}
              oninput={(e) => {
                stopFilm();
                filmProgress = Number(e.currentTarget.value) / 1000;
              }}
            />
            <div class="month-ticks tabular" aria-hidden="true">
              <span>1月</span><span>3月</span><span>5月</span><span>7月</span><span>9月</span><span>11月</span><span
                >12月</span
              >
            </div>
          </div>
        </div>

        <details class="story-table-details">
          <summary>查看全年各月足迹数据表</summary>
          <div class="table-scroll" role="region" aria-label={`${story.year} 年各月跑步次数与里程数据表`}>
            <table class="tabular">
              <caption class="sr-only">{story.year} 年各月跑步次数与里程汇总</caption>
              <thead>
                <tr>
                  <th scope="col">月份</th>
                  <th scope="col">跑步次数</th>
                  <th scope="col">月里程 (km)</th>
                </tr>
              </thead>
              <tbody>
                {#each story.footprint_timeline.monthly_distance_m as dist, idx (idx)}
                  <tr>
                    <th scope="row">{idx + 1} 月</th>
                    <td>{story.footprint_timeline.monthly_activity_count[idx]} 次</td>
                    <td>{storyKm(dist)}</td>
                  </tr>
                {/each}
              </tbody>
            </table>
          </div>
        </details>
      </section>

      <PerforatedDivider variant="notched" />

      <!-- Keepsake Poster Dock & Native Dialog -->
      <StoryShareDialog bind:this={shareComponent} {story} disabled={loading} />
    {/if}
  {/if}
  </ReceiptSurface>
</div>

<style>
  .story-page {
    min-width: 0;
  }
  .story-cap {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3) var(--space-4);
    font-family: var(--font-body);
    font-weight: var(--weight-regular);
  }
  .story-cap-lead {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-3);
    min-width: 0;
    flex: 1 1 18rem;
  }
  .back-crumb {
    display: inline-flex;
    align-items: center;
    gap: 0.25rem;
    min-height: 2.75rem;
    padding-inline: 0.25rem;
    color: var(--receipt-cap-ink);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    white-space: nowrap;
  }
  .back-crumb:hover {
    text-decoration: underline;
    text-underline-offset: 0.2em;
  }
  .back-crumb:focus-visible {
    outline: 2px solid var(--ring);
    outline-offset: 2px;
    border-radius: var(--radius-sheet);
  }
  .cap-sep {
    width: 1px;
    height: 1.25rem;
    background: color-mix(in srgb, var(--receipt-cap-ink) 28%, transparent);
    flex: none;
  }
  .cap-title-group {
    min-width: 0;
  }
  .title-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2) var(--space-3);
  }
  h1 {
    font-size: var(--text-stat);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-title);
    letter-spacing: 0;
    color: var(--receipt-cap-ink);
  }
  .range-text {
    margin-top: 0.125rem;
    color: var(--receipt-cap-muted);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
  }
  .refresh-note {
    margin-bottom: var(--space-4);
    font-size: var(--text-small);
    font-variant-numeric: tabular-nums;
  }
  .year-controls,
  .picker {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
  }
  .picker {
    flex-wrap: nowrap;
  }
  .step-btn {
    width: 2.75rem;
    min-width: 2.75rem;
    padding: 0;
    font-size: var(--text-section);
    line-height: var(--line-height-solid);
  }
  .year-select,
  .story-page :global(select.year-select.rn-liquid-select) {
    width: auto;
    min-height: 2.75rem;
    border-color: color-mix(in srgb, var(--receipt-cap-ink) 38%, transparent);
    background-color: color-mix(in srgb, var(--paper) 26%, transparent);
    color: var(--receipt-cap-ink);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    font-variant-numeric: tabular-nums;
  }
  :global(:root[data-theme='dark']) .year-select,
  :global(:root[data-theme='dark']) .story-page :global(select.year-select.rn-liquid-select) {
    border-color: var(--control-border);
    background-color: color-mix(in srgb, var(--paper) 55%, transparent);
    color: var(--receipt-cap-ink);
  }
  .tabular {
    font-variant-numeric: tabular-nums;
  }

  /* Editorial Receipt Prologue inside continuous sheet */
  .story-prologue {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }
  .prologue-hero {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-4) var(--space-8);
  }
  .hero-figure-wrap {
    min-width: 0;
  }
  .hero-label {
    font-size: var(--text-small);
    color: var(--muted-foreground);
  }
  .hero-distance {
    margin-top: var(--space-1);
    display: flex;
    align-items: baseline;
    gap: var(--space-2);
    font-size: var(--text-period-hero);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-solid);
    letter-spacing: var(--tracking-tight);
    color: var(--foreground);
  }
  .hero-distance .figure-unit {
    font-size: var(--text-section);
  }
  .mono-kicker {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-bold);
    letter-spacing: var(--tracking-caps);
    color: var(--primary);
  }
  .lead-sentence {
    font-size: var(--text-body);
    font-weight: var(--weight-medium);
    line-height: var(--line-height-body);
    color: var(--foreground);
    max-width: 34rem;
  }
  .prologue-metrics {
    display: grid;
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
  .prologue-metric {
    min-width: 0;
    padding-inline: var(--space-4);
  }
  .prologue-metric:first-child {
    padding-left: 0;
  }
  .prologue-metric:last-child {
    padding-right: 0;
  }
  .prologue-metric + .prologue-metric {
    border-left: 1px dashed var(--perforation-line);
  }
  .prologue-metric dt {
    font-size: var(--text-caption);
    font-weight: var(--weight-medium);
    color: var(--muted-foreground);
  }
  .prologue-metric dd {
    margin-top: var(--space-1);
    font-size: var(--text-stat);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-tight);
    overflow-wrap: anywhere;
  }
  .prologue-metric dd small {
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    color: var(--muted-foreground);
    margin-left: var(--space-1);
  }
  .prologue-metric dd small.figure-unit {
    color: var(--primary);
  }
  .coverage-banner {
    font-size: var(--text-caption);
    line-height: var(--line-height-body);
  }
  .story-prologue :global(.prologue-rule) {
    margin-block: var(--space-1);
  }
  .chapter-tabs {
    border-bottom: 1px solid var(--border);
  }
  .chapter-tabs > a {
    margin-bottom: -1px;
    font-family: var(--font-mono);
  }

  /* Scrollytelling Two-Column Layout */
  .scrolly-layout {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(22rem, 1.05fr);
    gap: var(--space-8);
    align-items: start;
  }
  .narrative-column {
    display: grid;
    gap: var(--space-6);
    min-width: 0;
  }
  .chapter-card {
    border-top: 1px dashed var(--perforation-line);
    padding: var(--space-5) 0 0 var(--space-4);
    border-left: 3px solid transparent;
    display: grid;
    gap: var(--space-3);
    scroll-margin-top: 5.5rem;
    transition: border-color var(--transition-control);
  }
  .chapter-card:first-child {
    border-top: 0;
    padding-top: 0;
  }
  .chapter-card.is-focused {
    border-left-color: var(--primary);
  }
  .chapter-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-2);
  }
  .chapter-num {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    color: var(--primary);
    letter-spacing: var(--tracking-caps);
  }
  .chapter-focus-btn {
    border: 1px solid var(--control-border);
    background: transparent;
    color: var(--muted-foreground);
    min-height: 2.75rem;
    padding: 0 var(--space-3);
    border-radius: var(--radius-control);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
  }
  .chapter-focus-btn[aria-pressed='true'] {
    background: var(--recap-well);
    color: var(--foreground);
    border-color: var(--rule);
  }
  .chapter-card h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .beat-hero-row {
    display: flex;
    flex-wrap: wrap;
    align-items: baseline;
    justify-content: space-between;
    gap: var(--space-2) var(--space-4);
  }
  .beat-big-num {
    font-size: var(--text-title);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-tight);
    color: var(--foreground);
  }
  .beat-big-num small {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    color: var(--primary);
    margin-left: var(--space-1);
  }
  .beat-date-pill {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .beat-run-title {
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .beat-narrative {
    font-size: var(--text-small);
    line-height: var(--line-height-body);
    color: var(--muted-foreground);
  }
  .beat-facts {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2) var(--space-6);
    padding-top: var(--space-3);
    border-top: 1px solid var(--border);
  }
  .beat-facts > div {
    display: inline-flex;
    align-items: baseline;
    gap: var(--space-2);
  }
  .beat-facts dt {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .beat-facts dd {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .sub-bests {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-2);
  }
  .sub-best-chip {
    padding: var(--space-1) var(--space-3);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
    background: var(--receipt-well);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
  }
  .city-list {
    display: grid;
    border-top: 1px solid var(--border);
  }
  .city-row {
    width: 100%;
    text-align: left;
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: center;
    gap: var(--space-3);
    min-height: 2.75rem;
    padding: var(--space-2) var(--space-3);
    border: 0;
    border-bottom: 1px solid var(--border);
    border-left: 3px solid transparent;
    border-radius: 0;
    background: transparent;
  }
  .city-row[aria-pressed='true'] {
    border-left-color: var(--primary);
    background: var(--recap-well);
  }
  .city-row-main {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
    min-width: 0;
  }
  .city-region {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .city-row-stats {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
    white-space: nowrap;
  }
  .freq-months {
    display: grid;
    grid-template-columns: repeat(12, minmax(0, 1fr));
    gap: var(--space-1);
    align-items: end;
    padding-top: var(--space-2);
    padding-bottom: var(--space-1);
    border-bottom: 1px solid var(--border);
  }
  .freq-bar-col {
    display: grid;
    gap: var(--space-1);
    justify-items: center;
  }
  .freq-bar {
    width: 100%;
    border-radius: 0;
    background: var(--primary);
  }
  .freq-bar.is-zero {
    background: var(--border);
  }
  .freq-bar-lbl {
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .fallback-box {
    display: grid;
    gap: var(--space-1);
  }
  .fallback-box strong {
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
  }
  .fallback-box p {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }

  /* Sticky Stage inside Receipt Well */
  .stage-column {
    position: sticky;
    top: 5rem;
    min-width: 0;
  }
  .sticky-stage-inner {
    display: grid;
    gap: var(--space-3);
  }
  .stage-header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
  }
  .stage-head-copy {
    min-width: 0;
  }
  .stage-kicker {
    display: block;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    color: var(--primary);
    letter-spacing: var(--tracking-caps);
  }
  .stage-title {
    font-size: var(--text-card);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
  }
  .stage-mode-pill {
    font-family: var(--font-mono);
    color: var(--muted-foreground);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
    white-space: nowrap;
  }
  .stage-canvas-wrap {
    width: 100%;
    aspect-ratio: 4 / 3;
    border-radius: var(--radius-sheet);
    overflow: hidden;
    border: 1px solid var(--border);
  }
  .stage-footer {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-3);
  }
  .stage-caption {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
    flex: 1 1 12rem;
  }
  .stage-quick-dots {
    gap: 0 var(--space-2);
  }
  .stage-quick-dots button {
    min-width: 2.75rem;
    min-height: 2.75rem;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
  }

  /* Chapter 06: Annual Footprint Animation Finale */
  .finale-card {
    display: grid;
    gap: var(--space-4);
    scroll-margin-top: 5.5rem;
  }
  .finale-head {
    display: flex;
    flex-wrap: wrap;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--space-4);
  }
  .finale-head h2 {
    font-size: var(--text-section);
    font-weight: var(--weight-semibold);
    line-height: var(--line-height-heading);
    margin-top: var(--space-1);
  }
  .story-page :global(.finale-stats-well) {
    padding: var(--space-2) var(--space-4);
  }
  .finale-live-stats {
    display: flex;
    flex-wrap: wrap;
  }
  .live-chip {
    padding: var(--space-1) var(--space-4);
    display: grid;
    gap: var(--space-1);
    min-width: 6.2rem;
  }
  .live-chip:first-child {
    padding-left: 0;
  }
  .live-chip + .live-chip {
    border-left: 1px dashed var(--perforation-line);
  }
  .live-chip span {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .live-chip strong {
    font-family: var(--font-mono);
    font-size: var(--text-small);
    font-weight: var(--weight-bold);
  }
  .finale-canvas-wrap {
    position: relative;
    width: 100%;
    aspect-ratio: 16 / 9;
    border-radius: var(--radius-sheet);
    overflow: hidden;
    border: 1px solid var(--border);
  }
  .finale-overlay-tag {
    position: absolute;
    top: var(--space-3);
    left: var(--space-3);
    max-width: calc(100% - 1.5rem);
    padding: var(--space-1) var(--space-3);
    border-radius: var(--radius-sheet);
    background: var(--paper);
    border: 1px solid var(--border);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-weight: var(--weight-semibold);
  }
  .player-bar {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    align-items: center;
    gap: var(--space-4);
  }
  .player-actions {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-3);
  }
  .speed-tabs {
    width: auto;
    margin: 0;
  }
  .scrubber-wrap {
    display: grid;
    gap: var(--space-1);
    min-width: 0;
  }
  .scrubber-wrap input[type='range'] {
    width: 100%;
    min-height: 2rem;
    accent-color: var(--primary);
    border: 0;
    background: transparent;
  }
  .month-ticks {
    display: flex;
    justify-content: space-between;
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .story-table-details summary {
    display: list-item;
    box-sizing: border-box;
    min-height: 2.75rem;
    padding-block: var(--space-3);
    font-size: var(--text-small);
    font-weight: var(--weight-semibold);
    color: var(--primary);
    cursor: pointer;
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
  @media (forced-colors: active) {
    .freq-bar:not(.is-zero) {
      forced-color-adjust: none;
      background: Highlight;
    }
    .chapter-focus-btn[aria-pressed='true'],
    .city-row[aria-pressed='true'] {
      border-color: Highlight;
    }
    .year-select {
      border-color: ButtonText;
    }
  }
  .table-scroll {
    margin-top: var(--space-3);
    overflow-x: auto;
  }
  .table-scroll table {
    width: 100%;
    border-collapse: collapse;
    font-size: var(--text-small);
  }
  .table-scroll th,
  .table-scroll td {
    padding: var(--space-2) var(--space-3);
    border-bottom: 1px solid var(--border);
    text-align: left;
  }
  .table-scroll thead th {
    font-size: var(--text-caption);
    color: var(--muted-foreground);
  }
  .table-scroll tbody th {
    font-weight: var(--weight-medium);
  }

  @media (max-width: 1023px) {
    .scrolly-layout {
      grid-template-columns: 1fr;
    }
    .stage-column {
      position: static;
      order: -1;
    }
    .prologue-metrics {
      grid-template-columns: repeat(2, minmax(0, 1fr));
      row-gap: var(--space-4);
    }
    .prologue-metric:nth-child(odd) {
      padding-left: 0;
      border-left: 0;
    }
    .prologue-metric:nth-child(n + 3) {
      padding-top: var(--space-3);
      border-top: 1px dashed var(--perforation-line);
    }
  }
  @media (max-width: 639px) {
    .hero-distance {
      font-size: var(--text-recap-hero);
    }
    .player-bar {
      grid-template-columns: 1fr;
    }
    .finale-canvas-wrap {
      aspect-ratio: 4 / 3;
    }
    .prologue-metrics {
      grid-template-columns: 1fr;
    }
    .prologue-metric {
      padding: var(--space-2) 0;
      border-left: 0;
    }
    .prologue-metric + .prologue-metric {
      border-left: 0;
      border-top: 1px dashed var(--perforation-line);
    }
    .chapter-card {
      padding-left: var(--space-3);
    }
    .story-page :global(.finale-stats-well) {
      width: 100%;
    }
    .finale-live-stats {
      display: grid;
      grid-template-columns: repeat(2, minmax(0, 1fr));
      width: 100%;
    }
    .live-chip {
      padding: var(--space-2);
    }
    .live-chip:nth-child(odd) {
      padding-left: 0;
      border-left: 0;
    }
    .live-chip:nth-child(n + 3) {
      border-top: 1px dashed var(--perforation-line);
    }
  }
  @media (max-width: 479px) {
    .cap-sep {
      display: none;
    }
    .story-cap-lead {
      flex-direction: column;
      align-items: flex-start;
      gap: var(--space-1);
    }
  }
</style>
