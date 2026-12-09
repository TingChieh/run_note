import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, type Page } from '@playwright/test';

// Helpers for tests/ui/wellbeing-receipt.spec.ts (Receipt-first wellbeing, item 194 slice 10). Synthetic API only.

/** The pinned "now" shared by the browser clock and the synthetic journal (same as wellbeing.spec.ts). */
export const NOW = Date.parse('2026-11-28T12:00:00+08:00');
export const clockUrl = `http://127.0.0.1:${process.env.UI_API_PORT ?? 8191}/__ui/wellbeing-clock`;

export const TABS = ['today', 'medications', 'history', 'trends', 'report', 'device'] as const;
export type Tab = (typeof TABS)[number];

export async function setTheme(page: Page, theme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
  await page.evaluate((t) => {
    localStorage.setItem('runnote-theme', t);
    document.documentElement.dataset.theme = t;
  }, theme);
}

/** Waits for entrance animations and two frames, with nothing focused, so captures and measurements are at rest. */
export async function settle(page: Page) {
  await page.evaluate(() => (document.activeElement as HTMLElement | null)?.blur());
  await page.evaluate(() =>
    Promise.all(document.getAnimations().map((animation) => animation.finished.catch(() => undefined))),
  );
  await page.evaluate(() => new Promise<void>((r) => requestAnimationFrame(() => requestAnimationFrame(() => r()))));
}

export async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_WELLBEING_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  const prefixed = name.replace(/^after-/, `${process.env.RUNNOTE_WELLBEING_SHOT_PREFIX ?? 'after'}-`);
  await page.screenshot({ path: join(outDir, `${prefixed}.png`), fullPage, animations: 'disabled' });
}

export function watchErrors(page: Page) {
  const errors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (m) => {
    if (m.type() === 'error') errors.push(m.text());
  });
  return errors;
}

export const noOverflow = (page: Page) =>
  page.evaluate(() => document.documentElement.scrollWidth <= document.documentElement.clientWidth);

/** Opens a section the way a visitor does (the tab), and waits until its data has arrived. */
export async function openTab(page: Page, tab: Tab) {
  await page.getByTestId(`wellbeing-tab-${tab}`).click();
  await expect(page.getByTestId(`wellbeing-tab-${tab}`)).toHaveAttribute('aria-pressed', 'true');
  await ready(page, tab);
}

export async function ready(page: Page, tab: Tab) {
  if (tab === 'today') await expect(page.getByTestId('wellbeing-status')).toBeAttached();
  if (tab === 'medications') await expect(page.getByTestId('wellbeing-medication').first()).toBeVisible();
  if (tab === 'history') await expect(page.getByTestId('wellbeing-month')).toBeVisible();
  if (tab === 'trends') {
    await expect(page.getByTestId('wellbeing-trend-summary')).toBeVisible();
    await expect(page.locator('[data-testid^="wellbeing-chart-"] .chart[data-ready="true"]').first()).toBeAttached();
  }
  if (tab === 'report') await expect(page.getByTestId('wellbeing-report-summary')).toBeVisible();
  if (tab === 'device') await expect(page.getByTestId('wellbeing-device-state')).toBeVisible();
}

/**
 * Fills the synthetic account through its own API (as the page would): `days` back from today with state answers on
 * most days (today is answered; 2, 7, 12… days back stay blank, so longer ranges are partial), two medicines and side effects.
 */
export async function seed(page: Page, days: number) {
  await page.evaluate(async (count) => {
    const csrf = (await (await fetch('/api/v1/auth/csrf')).json()).data.csrf_token;
    const call = async (method: string, path: string, body: unknown) =>
      (
        await (
          await fetch(`/api/v1/me/wellbeing${path}`, {
            method,
            headers: { 'Content-Type': 'application/json', 'X-CSRF-Token': csrf },
            body: JSON.stringify(body),
          })
        ).json()
      ).data;
    const shift = (n: number) =>
      new Date(Date.now() - n * 86400000).toLocaleDateString('en-CA', { timeZone: 'Asia/Shanghai' });
    const a = await call('POST', '/medications', {
      name: '甲药',
      pills_per_box: 28,
      strength_amount: 50,
      strength_unit: 'mg',
      default_pills: 1,
      side_effects: ['头晕', '恶心'],
    });
    const b = await call('POST', '/medications', {
      name: '乙药',
      pills_per_box: 20,
      default_pills: 1,
      regimen: 'as_needed',
    });
    await call('POST', `/medications/${a.id}/stock`, { boxes: 2, pills: 4 });
    await call('POST', `/medications/${b.id}/stock`, { boxes: 0, pills: 3 });
    for (let i = count - 1; i >= 0; i--) {
      const date = shift(i);
      const k = count - 1 - i;
      if (i % 5 !== 2)
        await call('PUT', `/days/${date}/entry`, {
          mood: 4 + (k % 5),
          anxiety: 7 - (k % 4),
          energy: 3 + (k % 6),
          focus: 5 + (k % 3),
          functioning: 6 - (k % 3),
          sleep_hours: 6 + (k % 3) * 0.5,
          sleep_quality: 5 + (k % 2),
          sleep_wakeups: k % 3,
          note: k % 4 === 0 ? `第 ${k} 天：午后散步半小时，晚上读书，整体平稳。` : null,
        });
      const first = await call('POST', '/doses', {
        medication_name: '甲药',
        pills: k < count / 2 ? 1 : 2,
        taken_at: `${date}T00:05:00+08:00`,
        regimen: 'scheduled',
      });
      if (k % 3 === 0)
        await call('POST', '/doses', {
          medication_name: '乙药',
          pills: 1,
          taken_at: `${date}T00:06:00+08:00`,
          regimen: 'as_needed',
        });
      if (k % 4 === 1)
        await call('POST', '/symptoms', {
          entry_date: date,
          dose_id: first.id,
          symptom: k % 8 === 1 ? '头晕' : '恶心',
          onset_at: null,
          duration_minutes: null,
          affects_daily_life: null,
        });
    }
  }, days);
}
