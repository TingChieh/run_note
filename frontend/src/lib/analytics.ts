/** Self-hosted Umami tracker settings; null when the site has not turned visitor statistics on. */
export type Analytics = { scriptUrl: string; websiteId: string };
export type PageView = { url: string; referrer: string; title: string };
type Tracker = { track: (build: (defaults: Record<string, unknown>) => Record<string, unknown>) => unknown };

export function analyticsScriptUrl(value: string | undefined): string | null {
  if (!value) return null;
  const url = new URL(value);
  if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash)
    throw new Error('ANALYTICS_SCRIPT_URL must be a plain HTTPS address');
  return url.href;
}

export function analyticsWebsiteId(value: string | undefined): string | null {
  if (!value) return null;
  if (!/^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(value))
    throw new Error('ANALYTICS_WEBSITE_ID must be a UUID');
  return value;
}

/**
 * Reports the route template (`/shared/[token]`), never the address: addresses hold share tokens,
 * usernames and activity IDs, and titles hold activity names. An external referrer keeps its origin only.
 */
export function pageView(routeId: string | null, referrer: string, origin: string): PageView | null {
  if (!routeId) return null;
  let source = '';
  try {
    const from = new URL(referrer).origin;
    if (from !== origin && from !== 'null') source = from;
  } catch {
    /* No referrer. */
  }
  return { url: routeId, referrer: source, title: '' };
}

let tracker: Promise<Tracker | null> | null = null;

function loadTracker({ scriptUrl, websiteId }: Analytics): Promise<Tracker | null> {
  return (tracker ??= new Promise((resolve) => {
    const script = document.createElement('script');
    script.src = scriptUrl;
    script.async = true;
    script.dataset.websiteId = websiteId;
    script.dataset.autoTrack = 'false';
    script.dataset.doNotTrack = 'true';
    script.onload = () => resolve((window as unknown as { umami?: Tracker }).umami ?? null);
    script.onerror = () => resolve(null);
    document.head.append(script);
  }));
}

/** Statistics are optional: a blocked or failed tracker never affects the page. */
export async function reportPageView(analytics: Analytics, view: PageView): Promise<void> {
  try {
    await (await loadTracker(analytics))?.track((defaults) => ({ ...defaults, ...view }));
  } catch {
    /* Nothing to recover. */
  }
}
