// Built once: creating an Intl formatter costs far more than formatting, and a year's calendar asks 365 times.
// Always one decimal ("8.0 km", not "8 km") so distances line up; the Android app prints the same.
const KILOMETRES = new Intl.NumberFormat('zh-CN', { minimumFractionDigits: 1, maximumFractionDigits: 1 });

/** Presentation only: API values and chart calculations retain their original precision. */
export function dashboardDistance(metres: number | string | null): string {
  return metres === null ? '—' : `${KILOMETRES.format(Number(metres) / 1000)} km`;
}
