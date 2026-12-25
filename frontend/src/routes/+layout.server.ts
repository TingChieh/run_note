import { ANALYTICS_SCRIPT_URL, ANALYTICS_WEBSITE_ID } from '$app/env/private';
import type { LayoutServerLoad } from './$types';
export const load: LayoutServerLoad = ({ locals, depends, url }) => {
  depends('auth:session');
  // Track client navigation so hooks can resolve the new display subject and timezone.
  void url.pathname;
  // Only visitors are counted; a signed-in person's pages are never reported.
  const analytics =
    ANALYTICS_SCRIPT_URL && ANALYTICS_WEBSITE_ID && !locals.user && !locals.authError
      ? { scriptUrl: ANALYTICS_SCRIPT_URL, websiteId: ANALYTICS_WEBSITE_ID }
      : null;
  return { analytics, user: locals.user, authError: locals.authError, showcase: locals.showcase, showcaseError: locals.showcaseError, site: locals.site };
};
