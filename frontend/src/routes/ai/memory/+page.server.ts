import { redirect } from '@sveltejs/kit';
import type { PageServerLoad } from './$types';

// soul.md / memory.md are private: the site owner edits them here, everyone else in their workspace.
export const load: PageServerLoad = ({ locals, url }) => {
  if (!locals.user) redirect(303, '/admin?next=' + encodeURIComponent(url.pathname + url.search));
  if (!locals.user.is_admin) redirect(303, '/workspace' + url.pathname + url.search);
};
