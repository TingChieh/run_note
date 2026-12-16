const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'];

const pad = (value: number) => String(value).padStart(2, '0');

/** A calendar date as the list shows it: "12.14 周一". Parsed as a plain date, never shifted by time zones. */
export function dayLabel(value: string): string {
  const [year, month, day] = value.split('-').map(Number);
  const weekday = new Date(Date.UTC(year, month - 1, day)).getUTCDay();
  return `${pad(month)}.${pad(day)} ${WEEKDAYS[weekday]}`;
}

export function fullDayLabel(value: string): string {
  return `${value.slice(0, 4)}.${dayLabel(value)}`;
}

/** The viewer's local calendar date as YYYY-MM-DD. */
export function localDate(now: Date): string {
  return `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`;
}

export function monthBounds(now: Date): { start: string; end: string } {
  const year = now.getFullYear();
  const month = now.getMonth() + 1;
  const last = new Date(year, month, 0).getDate();
  return { start: `${year}-${pad(month)}-01`, end: `${year}-${pad(month)}-${pad(last)}` };
}
