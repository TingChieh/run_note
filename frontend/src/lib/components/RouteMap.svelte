<script lang="ts">
  import { onMount, onDestroy, type Snippet } from 'svelte';
  import FeedbackState from './FeedbackState.svelte';
  import type { Map as MapLibreMap, Marker, LngLatBounds } from 'maplibre-gl';
  import type { Route, Coordinate } from '#lib/api/activities.ts';
  import { createRouteMapStyle, applyMapTheme, type BasemapPreference, type BasemapStyle } from '#lib/api/map-style.ts';
  import BasemapPicker from './BasemapPicker.svelte';
  import { createBasemapController } from '#lib/map/basemap-controller.ts';
  import { loadMapLibre, startAttributionCollapsed } from '#lib/map/maplibre.ts';
  import { watchSystemTheme } from './system-theme';
  import { whenNearViewport } from '#lib/near-viewport.ts';
  let {
    route,
    spacious = false,
    embedded = false,
    appearance = 'default',
    controls,
    color,
    lazy = false,
  }: {
    color?: string;
    route: Route;
    spacious?: boolean;
    embedded?: boolean;
    appearance?: 'default' | 'sheet';
    controls?: Snippet;
    /** Load and start the map only when it scrolls near the viewport (a map below the first screen). */
    lazy?: boolean;
  } = $props();
  let container: HTMLDivElement;
  let map: MapLibreMap | undefined,
    markers: Marker[] = [],
    disposed = false;
  let loaded = $state(false),
    error = $state(''),
    routeReady = $state(false),
    hasRendered = $state(false);
  let updateRoute: ((value: Route) => void) | undefined;
  let renderedRoute: Route | undefined;
  $effect(() => {
    const value = route;
    if (routeReady) updateRoute?.(value);
  });
  $effect(() => {
    const value = color;
    if (map && routeReady && value) {
      map.setPaintProperty('route-lines', 'line-color', value);
      map.setPaintProperty('route-points', 'circle-color', value);
      if (markers[0]) markers[0].getElement().style.background = value;
    }
  });
  let basemapStatus = $state<'loading' | 'ready' | 'failed'>('loading');
  let basemapPreference = $state<BasemapPreference>('auto'),
    basemapStyle = $state<BasemapStyle>('positron');
  let basemapController: ReturnType<typeof createBasemapController> | undefined,
    routeInitialized = false;
  let observer: ResizeObserver | undefined,
    resizeFrame = 0,
    bounds: LngLatBounds | undefined;
  let fittedWidth = 0,
    fittedHeight = 0;
  let dark = false,
    stopTheme: (() => void) | undefined,
    stopWaiting: (() => void) | undefined,
    stopAttribution: (() => void) | undefined;
  function loadBasemap() {
    basemapController?.retry();
  }
  const fitPadding = () => Math.min(55, container.clientWidth / 4, container.clientHeight / 4);
  // Fly back to the whole route after the user has panned, zoomed or rotated away.
  function recenter() {
    if (!map || !bounds || disposed) return;
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches;
    map.fitBounds(bounds, {
      padding: fitPadding(),
      maxZoom: map.getMaxZoom(),
      bearing: 0,
      pitch: 0,
      duration: reduce ? 0 : 700,
      easing: (value) => 1 - Math.pow(1 - value, 3),
    });
  }
  function scheduleFit(duration = 0) {
    if (resizeFrame || disposed) return;
    resizeFrame = requestAnimationFrame(() => {
      resizeFrame = 0;
      if (!map || !bounds || disposed) return;
      const width = container.clientWidth,
        height = container.clientHeight;
      if (!width || !height || (width === fittedWidth && height === fittedHeight)) return;
      fittedWidth = width;
      fittedHeight = height;
      loaded = false;
      map.resize();
      map.fitBounds(bounds, {
        padding: Math.min(55, width / 4, height / 4),
        maxZoom: map.getMaxZoom(),
        duration,
        easing: (value) => 1 - Math.pow(1 - value, 3),
      });
    });
  }
  onMount(() => {
    stopTheme = watchSystemTheme((value) => {
      dark = value;
      if (map && !disposed && !basemapController) applyMapTheme(map, dark, color);
    });
    const start = () =>
      void (async () => {
        try {
          // The map stylesheet travels with the library, not with the page: it is ~70 KB that would otherwise block first paint.
          const lib = await loadMapLibre();
          if (disposed) return;
          map = new lib.Map({
            container,
            style: createRouteMapStyle(dark),
            center: route.start,
            zoom: 13,
            attributionControl: false,
            renderWorldCopies: true,
            maxZoom: 19,
          });
          observer = new ResizeObserver(() => scheduleFit());
          observer.observe(container);
          map.addControl(new lib.AttributionControl({ compact: true }), 'bottom-right');
          stopAttribution = startAttributionCollapsed(container);
          map.addControl(new lib.NavigationControl({ showCompass: false }), 'top-right');
          // Wait for the local GeoJSON source to render, independently of external basemap resources.
          map.on('render', () => {
            if (map?.getLayer('route-lines'))
              container.dataset.routeLineColor = String(map.getPaintProperty('route-lines', 'line-color'));
            if (
              !disposed &&
              !error &&
              map &&
              routeInitialized &&
              fittedWidth > 0 &&
              fittedHeight > 0 &&
              container.clientWidth === fittedWidth &&
              container.clientHeight === fittedHeight &&
              !map.isMoving() &&
              map.isSourceLoaded('route')
            ) {
              loaded = true;
              hasRendered = true;
            }
          });
          map.on('webglcontextlost', () => {
            basemapController?.destroy();
            error = '地图绘图上下文已丢失，请刷新重试。活动指标不受影响。';
          });
          map.on('error', (event) => {
            if (disposed) return;
            if (!('sourceId' in event) || event.sourceId !== 'route') return;
            error = '地图绘制失败。可刷新重试，活动指标不受影响。';
          });
          map.on('load', () => {
            if (!map || disposed) return;
            map.addSource('route', { type: 'geojson', data: { type: 'FeatureCollection', features: route.features } });
            map.addLayer({
              id: 'route-lines',
              type: 'line',
              source: 'route',
              filter: ['==', '$type', 'LineString'],
              paint: { 'line-color': color ?? '#14785b', 'line-width': 4 },
              layout: { 'line-join': 'round', 'line-cap': 'round' },
            });
            map.addLayer({
              id: 'route-points',
              type: 'circle',
              source: 'route',
              filter: ['==', '$type', 'Point'],
              paint: { 'circle-radius': 5, 'circle-color': color ?? '#14785b' },
            });
            applyMapTheme(map, dark, color);
            for (const [coordinate, label, markerColor] of [
              [route.start, '起', color ?? '#14785b'],
              [route.end, '终', '#bd4d29'],
            ] as const) {
              const element = document.createElement('span');
              element.textContent = label;
              element.setAttribute('aria-label', label === '起' ? '路线起点' : '路线终点');
              Object.assign(element.style, {
                background: markerColor,
                color: 'white',
                borderRadius: '50%',
                width: '28px',
                height: '28px',
                lineHeight: '28px',
                textAlign: 'center',
                border: '2px solid white',
                boxShadow: '0 1px 4px #0003',
              });
              markers.push(
                new lib.Marker({ element, anchor: label === '起' ? 'bottom-right' : 'top-left' })
                  .setLngLat(coordinate)
                  .addTo(map),
              );
            }
            updateRoute = (value: Route) => {
              if (!map || disposed) return;
              // Swapping routes on a live map glides to the new framing instead of jumping.
              const animate =
                renderedRoute !== undefined &&
                renderedRoute !== value &&
                !window.matchMedia('(prefers-reduced-motion: reduce)').matches;
              renderedRoute = value;
              map.stop();
              (map.getSource('route') as import('maplibre-gl').GeoJSONSource).setData({
                type: 'FeatureCollection',
                features: value.features,
              });
              markers[0].setLngLat(value.start);
              markers[1].setLngLat(value.end);
              const points: Coordinate[] = value.features.flatMap((f) =>
                f.geometry.type === 'Point' ? [f.geometry.coordinates] : f.geometry.coordinates,
              );
              bounds = new lib.LngLatBounds(points[0], points[0]);
              for (const point of points) bounds.extend(point);
              loaded = false;
              fittedWidth = 0;
              fittedHeight = 0;
              scheduleFit(animate ? 280 : 0);
            };
            routeInitialized = true;
            updateRoute(route);
            routeReady = true;
            // Fit locally before scheduling external viewport tile requests.
            requestAnimationFrame(() => {
              if (!disposed && map)
                basemapController = createBasemapController(
                  map,
                  'route-lines',
                  (state) => {
                    basemapStatus = state.status;
                    basemapPreference = state.preference;
                    basemapStyle = state.style;
                  },
                  () => color,
                );
            });
          });
        } catch {
          if (!disposed) error = '此浏览器无法初始化地图，请使用支持 WebGL 的浏览器。';
        }
      })();
    if (lazy) stopWaiting = whenNearViewport(container, start);
    else start();
  });
  onDestroy(() => {
    disposed = true;
    stopWaiting?.();
    stopTheme?.();
    stopAttribution?.();
    basemapController?.destroy();
    observer?.disconnect();
    if (resizeFrame) cancelAnimationFrame(resizeFrame);
    for (const marker of markers) marker.remove();
    map?.remove();
    map = undefined;
  });
</script>

<div
  class="relative mt-4 overflow-hidden rounded-xl border border-border"
  data-glass-stable
  data-glass-overlay
  class:spacious
  class:embedded
  class:sheet={appearance === 'sheet'}
>
  <div
    bind:this={container}
    class="route-map w-full"
    role="region"
    aria-label={!color || color === '#14785b'
      ? '活动路线地图，绿色为路线，起与终标记起终点'
      : '活动路线地图，起与终标记起终点'}
    data-testid={loaded ? 'route-map-ready' : 'route-map-loading'}
  ></div>
  <div class="map-top-controls">
    <BasemapPicker preference={basemapPreference} style={basemapStyle} status={basemapStatus} />
    {@render controls?.()}
  </div>
  <div class="map-locate">
    <button
      type="button"
      onclick={recenter}
      disabled={!routeReady || !!error}
      aria-label="回到路线"
      title="回到路线"
      class="button-secondary locate-button"
      ><svg
        viewBox="0 0 24 24"
        width="20"
        height="20"
        fill="none"
        stroke="currentColor"
        stroke-width="2"
        stroke-linecap="round"
        aria-hidden="true"
        ><circle cx="12" cy="12" r="3.5" /><circle cx="12" cy="12" r="8" /><path
          d="M12 1.5v3 M12 19.5v3 M1.5 12h3 M19.5 12h3"
        /></svg
      ></button
    >
  </div>
  {#if embedded}
    {#if error}<div class="map-status"><FeedbackState kind="error" title={error} /></div>
    {:else if !loaded && !hasRendered}<div class="map-status">
        <FeedbackState kind="loading" title="正在绘制路线…" />
      </div>{/if}
    {#if basemapStatus === 'failed'}<div class="map-status map-basemap" role="status">
        <span class="map-basemap-copy">底图暂不可用，轨迹仍可查看。</span><button
          type="button"
          onclick={loadBasemap}
          class="basemap-retry font-medium text-primary underline">重试底图</button
        >
      </div>
    {:else if basemapStatus === 'loading'}<p role="status" class="map-status map-basemap">正在加载底图…</p>{/if}
  {/if}
</div>
{#if !embedded}
  {#if error}<div class="mt-3"><FeedbackState kind="error" title={error} /></div>{:else if !loaded && !hasRendered}<div
      class="mt-3"
    >
      <FeedbackState kind="loading" title="正在绘制路线…" />
    </div>{/if}
  {#if basemapStatus === 'failed'}<div class="basemap-feedback" role="status">
      <span>底图暂不可用，轨迹仍可查看。</span><button
        type="button"
        onclick={loadBasemap}
        class="basemap-retry font-medium text-primary underline">重试底图</button
      >
    </div>
  {:else if basemapStatus === 'loading'}<p role="status" class="mt-3 text-sm">正在加载底图…</p>{/if}
{/if}
<details class="route-privacy-details mt-3 text-sm text-muted-foreground">
  <summary class="w-fit font-medium">地图与隐私说明</summary>
  <p class="mt-2">
    底图由 OpenFreeMap 提供，使用 OpenMapTiles 与 OpenStreetMap 数据；会请求样式、字体、图标和当前视口瓦片；完整 GPX
    与轨迹点不会发送给底图服务，路径在本地绘制。不同轨迹段不会连线，起终点重合时两个标记分别显示。公共底图为尽力服务，可能暂不可用。
  </p>
</details>

<style>
  .map-top-controls {
    position: absolute;
    left: var(--space-3);
    top: var(--space-3);
    z-index: 2;
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--space-2);
    max-width: calc(100% - 4.5rem);
  }
  .sheet {
    margin-top: 0;
    border-radius: var(--radius-sheet);
    background: var(--recap-well);
  }
  .sheet .route-map {
    height: var(--route-map-height, 35rem);
  }
  .embedded {
    margin-top: 1rem;
  }
  .map-locate {
    position: absolute;
    left: var(--space-3);
    bottom: var(--space-3);
    z-index: 2;
  }
  .locate-button {
    width: 2.75rem;
    padding: 0;
  }
  .map-status {
    position: absolute;
    inset: 3.5rem 1rem auto;
    z-index: 2;
    background: var(--surface);
    border-radius: 0.5rem;
  }
  .map-basemap {
    inset: auto 2.75rem var(--space-3) 4rem;
    display: flex;
    flex-wrap: nowrap;
    align-items: center;
    gap: var(--space-2);
    width: fit-content;
    max-width: calc(100% - 6.75rem);
    padding: 0.375rem 0.5rem;
    font-size: var(--text-caption);
    line-height: var(--line-height-title);
  }
  .map-basemap:has(.basemap-retry) {
    padding-block: 0;
  }
  .map-basemap .basemap-retry {
    padding-inline: 0.375rem;
  }
  .map-basemap-copy {
    flex: 1 1 auto;
    min-width: 0;
    padding-block: var(--space-1);
  }
  .route-map {
    height: var(--route-map-height, clamp(18rem, 50svh, 32rem));
  }
  .basemap-feedback {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 0 var(--space-3);
    margin-top: var(--space-2);
    color: var(--muted-foreground);
    font-size: var(--text-small);
  }
  .basemap-retry {
    display: inline-flex;
    flex-shrink: 0;
    align-items: center;
    justify-content: center;
    min-width: 2.75rem;
    min-height: 2.75rem;
    padding: 0;
    border-radius: var(--radius-control);
    cursor: pointer;
    white-space: nowrap;
    text-underline-offset: 0.2em;
  }
  .route-privacy-details > summary {
    display: list-item;
    box-sizing: border-box;
    min-width: 2.75rem;
    min-height: 2.75rem;
    padding-block: var(--space-3);
    cursor: pointer;
  }
  .spacious .route-map {
    height: 32.5rem;
  }
  @media (max-width: 1199px) {
    .spacious .route-map {
      height: clamp(22.5rem, 55svh, 32.5rem);
    }
  }
  @media (max-width: 639px) {
    .route-map {
      height: var(--route-map-height, clamp(17rem, 40svh, 22rem));
    }
  }
</style>
