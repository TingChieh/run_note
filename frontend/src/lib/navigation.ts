interface Viewer {
  is_admin?: boolean;
  wellbeing_allowed?: boolean;
  wellbeing_enabled?: boolean;
}

/** The live recorder hides the phone top bar so nothing competes with pause and stop. */
export function isRecordingRoute(pathname: string): boolean {
  return /^(?:\/workspace)?\/activities\/record\/?$/.test(pathname);
}

export function canSeeAssistant(user: Viewer | null | undefined, manage: boolean): boolean {
  return !!user && manage;
}

export function canSeeWellbeing(user: Viewer | null | undefined, manage: boolean): boolean {
  return !!user && manage && user.wellbeing_allowed === true && user.wellbeing_enabled === true;
}

/** 开跑 always belongs to the signed-in account, whatever view is open: the site owner records at the root, everyone else in their workspace. */
export function recordHref(user: Viewer): string {
  return `${user.is_admin ? '' : '/workspace'}/activities/record`;
}
