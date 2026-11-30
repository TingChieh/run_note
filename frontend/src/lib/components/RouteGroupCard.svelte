<script lang="ts">
  import { formatDistance, formatDuration, formatPace } from '#lib/api/activities.ts';
  import { splitFigure } from '#lib/api/activity-splits.ts';
  import { routeDrawing } from '#lib/api/route-drawing.ts';
  import { shapeRoute, type RouteGroupItem } from '#lib/api/route-groups.ts';
  import LedgerRow from './LedgerRow.svelte';
  import Stamp from './Stamp.svelte';

  let { group, href }: { group: RouteGroupItem; href: string } = $props();

  const drawing = $derived(routeDrawing(shapeRoute(group.shape)));
  const name = $derived(`约 ${formatDistance(group.median_distance_m)} 路线`);
  const bestPace = $derived(splitFigure(formatPace(group.best_pace_seconds_per_km)));
  const bestDuration = $derived(formatDuration(group.best_duration_seconds));
  const avgDuration = $derived(formatDuration(group.avg_duration_seconds));
</script>

<article class="route-card" data-testid="route-card">
  <div class="route-preview">
    <svg viewBox="0 0 360 220" role="img" aria-label={`${name}的路线轮廓`}>
      {#each drawing.paths as path, i (i)}<path d={path} />{/each}
    </svg>
  </div>
  <div class="body">
    <div class="card-top">
      <span class="date-span">{group.first_date} – {group.last_date}</span>
      <Stamp variant="badge" tone="primary" value={`${group.run_count} 次`} tilted={false} />
    </div>
    <h2><a {href}>{name}</a></h2>
    <ul class="card-ledger">
      <LedgerRow as="li" label="最佳用时" value={bestDuration} missing={group.best_duration_seconds === null} />
      <LedgerRow as="li" label="平均用时" value={avgDuration} missing={group.avg_duration_seconds === null} />
      <LedgerRow
        as="li"
        label="最佳配速"
        value={bestPace.number}
        unit={bestPace.unit}
        missing={group.best_pace_seconds_per_km === null}
      />
    </ul>
  </div>
</article>

<style>
  .route-card {
    position: relative;
    display: grid;
    grid-template-rows: auto 1fr;
    background: var(--paper);
    border: 1px solid var(--border);
    border-radius: var(--radius-sheet);
    overflow: hidden;
    min-width: 0;
    transition: border-color var(--transition-control);
  }
  .route-preview {
    background: var(--receipt-well);
    border-bottom: 1px solid var(--border);
  }
  svg {
    display: block;
    width: 100%;
    aspect-ratio: 360 / 220;
    padding: 0.75rem;
  }
  svg path {
    fill: none;
    stroke: var(--primary);
    stroke-width: 3;
    stroke-linecap: round;
    stroke-linejoin: round;
    vector-effect: non-scaling-stroke;
  }
  .body {
    display: grid;
    align-content: start;
    gap: var(--space-2);
    padding: var(--space-4);
    min-width: 0;
  }
  .card-top {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-1) var(--space-2);
    min-width: 0;
  }
  .date-span {
    color: var(--muted-foreground);
    font-family: var(--font-mono);
    font-size: var(--text-caption);
    font-variant-numeric: tabular-nums;
    overflow-wrap: anywhere;
  }
  h2 {
    margin: 0;
    font-size: var(--text-section);
    font-weight: var(--weight-bold);
    line-height: var(--line-height-title);
    letter-spacing: var(--tracking-title);
    overflow-wrap: anywhere;
  }
  h2 a {
    color: var(--foreground);
  }
  h2 a::after {
    content: '';
    position: absolute;
    inset: 0;
  }
  @media (hover: hover) {
    .route-card:hover {
      border-color: var(--rule);
    }
  }
  .route-card:has(a:focus-visible) {
    outline: 2px solid var(--ring);
    outline-offset: 3px;
  }
  /* The card draws the ring through :has(); keep the link's own outline where it is unsupported. */
  @supports selector(:has(*)) {
    h2 a:focus-visible {
      outline: none;
    }
  }
  .card-ledger {
    list-style: none;
    margin: var(--space-1) 0 0;
    padding: var(--space-2) 0 0;
    border-top: 1px dashed var(--perforation-line);
    min-width: 0;
  }
  @media (forced-colors: active) {
    .route-card {
      border-color: CanvasText;
    }
    .route-preview {
      border-bottom-color: CanvasText;
    }
    svg path {
      stroke: Highlight;
    }
    .card-ledger {
      border-top-color: CanvasText;
    }
  }
</style>
