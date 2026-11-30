import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner } from '../fixtures/activities';

async function capture(page: Page, name: string, fullPage = false) {
  const outDir = process.env.RUNNOTE_RECORD_SCREENSHOTS;
  if (!outDir) return;
  mkdirSync(outDir, { recursive: true });
  await page.evaluate(async () => {
    (document.activeElement as HTMLElement | null)?.blur?.();
    await new Promise<void>((resolve) => requestAnimationFrame(() => requestAnimationFrame(() => resolve())));
  });
  await page.screenshot({ path: join(outDir, `${name}.png`), fullPage, animations: 'disabled' });
}

async function installMockWebGeo(page: Page) {
  await page.addInitScript(() => {
    type GeoWin = typeof window & {
      __geoMock?: {
        emitFix: (fix: {
          lat: number;
          lon: number;
          accuracy?: number;
          altitude?: number | null;
          timestamp?: number;
        }) => void;
        emitError: (code: number) => void;
        watchCount: () => number;
      };
    };

    let nextId = 1;
    const watches = new Map<
      number,
      {
        success: PositionCallback;
        error?: PositionErrorCallback | null;
      }
    >();

    const geoMock = {
      watchPosition(
        success: PositionCallback,
        error?: PositionErrorCallback | null,
        _options?: PositionOptions,
      ): number {
        const id = nextId++;
        watches.set(id, { success, error });
        return id;
      },
      clearWatch(id: number) {
        watches.delete(id);
      },
      getCurrentPosition(success: PositionCallback, _error?: PositionErrorCallback | null) {
        success({
          coords: {
            latitude: 31.23,
            longitude: 121.47,
            accuracy: 6,
            altitude: 18,
            altitudeAccuracy: 4,
            heading: null,
            speed: null,
            toJSON() {
              return this;
            },
          },
          timestamp: Date.now(),
          toJSON() {
            return this;
          },
        } as GeolocationPosition);
      },
    };

    Object.defineProperty(navigator, 'geolocation', {
      configurable: true,
      value: geoMock,
    });

    (window as GeoWin).__geoMock = {
      watchCount() {
        return watches.size;
      },
      emitFix({ lat, lon, accuracy = 6, altitude = 18, timestamp = Date.now() }) {
        const position = {
          coords: {
            latitude: lat,
            longitude: lon,
            accuracy,
            altitude,
            altitudeAccuracy: altitude === null ? null : 4,
            heading: null,
            speed: null,
            toJSON() {
              return this;
            },
          },
          timestamp,
          toJSON() {
            return this;
          },
        } as GeolocationPosition;
        for (const watch of watches.values()) {
          watch.success(position);
        }
      },
      emitError(code: number) {
        const err = {
          code,
          message: 'mock geolocation error',
          PERMISSION_DENIED: 1,
          POSITION_UNAVAILABLE: 2,
          TIMEOUT: 3,
        } as GeolocationPositionError;
        for (const watch of watches.values()) {
          watch.error?.(err);
        }
      },
    };
  });
}

async function waitForGeoWatch(page: Page) {
  await expect
    .poll(() =>
      page.evaluate(
        () => (window as unknown as { __geoMock?: { watchCount: () => number } }).__geoMock?.watchCount() ?? 0,
      ),
    )
    .toBeGreaterThan(0);
}

async function emitSampleRunTrack(page: Page, opts?: { longRun?: boolean }) {
  await waitForGeoWatch(page);
  await page.evaluate((longRun) => {
    const geo = (
      window as unknown as {
        __geoMock: {
          emitFix: (fix: {
            lat: number;
            lon: number;
            accuracy?: number;
            altitude?: number | null;
            timestamp?: number;
          }) => void;
        };
      }
    ).__geoMock;
    const baseTs = Date.now() - (longRun ? 40_000_000 : 660_000);
    const stepLat = longRun ? 0.092 : 0.0045;
    const stepMs = longRun ? 3_600_000 : 120_000;
    const count = longRun ? 12 : 5;
    for (let i = 0; i < count; i += 1) {
      geo.emitFix({
        lat: 31.23 + i * stepLat,
        lon: 121.47,
        accuracy: 6,
        altitude: longRun ? 2845 : 18 + i * 2,
        timestamp: baseTs + i * stepMs,
      });
    }
  }, Boolean(opts?.longRun));
}

async function setTheme(page: Page, theme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce', forcedColors: 'none' });
  await page.evaluate((value) => {
    localStorage.setItem('runnote-theme', value);
    document.documentElement.dataset.theme = value;
    window.dispatchEvent(new Event('runnote-theme-change'));
  }, theme);
  await expect(page.locator('html')).toHaveAttribute('data-theme', theme);
}

test('Receipt-first multi-viewport and light/dark sweep for /activities/record across prerun, live, paused, and done', async ({
  page,
}) => {
  test.setTimeout(120_000);
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  await installActivities(page);
  await installMockWebGeo(page);
  await loginRunner(page);

  for (const [width, height] of [
    [1440, 900],
    [768, 1024],
    [390, 844],
    [320, 568],
  ] as const) {
    for (const theme of ['light', 'dark'] as const) {
      await page.setViewportSize({ width, height });
      await setTheme(page, theme);

      await page.goto('/activities/record');
      await expect(page.getByTestId('record-receipt')).toBeVisible();
      await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
      await expect(page.getByTestId('record-colophon')).toBeVisible();
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `prerun overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-record-prerun-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-record-prerun-${width}-${theme}-full`, true);

      // Start live recording
      await page.getByLabel('跑步标题（可选）').fill('浦东滨江晨跑');
      await page.getByTestId('recording-start-btn').click();
      await expect(page.getByTestId('recording-status-badge')).toHaveText('记录中');
      await emitSampleRunTrack(page);
      await expect(page.getByTestId('recording-gps-badge')).toContainText('GPS');
      await expect(page.getByTestId('recording-distance')).toContainText('2.00 km');
      if (width >= 800) {
        await expect(page.getByTestId('record-receipt')).toBeVisible();
        await expect(page.getByTestId('recording-elevation')).toContainText('26');
      } else {
        await expect(page.getByTestId('recording-points-count')).toContainText('海拔 26 m');
      }
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `live overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-record-live-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-record-live-${width}-${theme}-full`, true);

      // Pause
      await page.getByTestId('recording-pause-btn').click();
      await expect(page.getByTestId('recording-status-badge')).toHaveText('已暂停');
      await expect(page.getByTestId('recording-resume-btn')).toBeVisible();
      await expect(page.getByTestId('recording-stop-btn')).toBeVisible();
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `paused overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-record-paused-${width}-${theme}`);

      // Finish & save to done receipt
      await page.getByTestId('recording-stop-btn').click();
      if (width < 800) {
        await expect(page.getByTestId('recording-finish-dialog')).toBeVisible();
        await page.getByTestId('recording-finish-confirm-btn').click();
      }
      await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
      await expect(page.getByTestId('recording-done-sync-status')).toContainText('已同步至服务端');
      await expect(page.getByTestId('recording-done-splits').locator('li')).toHaveCount(2);
      await expect(page.getByTestId('record-colophon')).toBeVisible();
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        `done overflow at ${width}x${height} ${theme}`,
      ).toBe(true);
      await capture(page, `after-record-done-${width}-${theme}`);
      if (width === 1440) await capture(page, `after-record-done-${width}-${theme}-full`, true);
    }
  }

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});

test('Receipt-first structure, desk/paper surfaces, no glass on sheets/dialogs, keyboard focus, and >=44px targets', async ({
  page,
}) => {
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  await installActivities(page);
  await installMockWebGeo(page);
  await loginRunner(page);

  await page.setViewportSize({ width: 1440, height: 900 });
  for (const theme of ['light', 'dark'] as const) {
    await setTheme(page, theme);
    await page.goto('/activities/record');
    await expect(page.getByTestId('record-receipt')).toBeVisible();
    await expect(page.getByTestId('record-receipt').locator('.binder-holes')).toBeVisible();
    await expect(page.getByTestId('record-receipt').locator('.serrated-edge')).toBeVisible();

    const surfaceMetrics = await page.evaluate(() => {
      const shell = document.querySelector('.sport-theme.app-shell');
      const paper = document.querySelector('[data-testid="record-receipt"] .receipt-paper');
      const header = document.querySelector('.receipt-record .page-header');
      return {
        deskBg: shell ? getComputedStyle(shell).backgroundColor : '',
        paperBg: paper ? getComputedStyle(paper).backgroundColor : '',
        headerBlur: header ? getComputedStyle(header).backdropFilter : '',
        paperBlur: paper ? getComputedStyle(paper).backdropFilter : '',
        glassCount: document.querySelectorAll('.receipt-record :is(.rn-glass-control, .liquid-glass)').length,
      };
    });
    expect(surfaceMetrics.deskBg).not.toBe(surfaceMetrics.paperBg);
    expect(surfaceMetrics.headerBlur).toBe('none');
    expect(surfaceMetrics.paperBlur).toBe('none');
    expect(surfaceMetrics.glassCount).toBe(0);

    // Native <details> keeps list-item disclosure marker, >=44px hit height, and Enter/Space toggle
    const details = page.locator('details.block-details').first();
    const summary = details.locator('> summary');
    const summaryBox = await summary.evaluate((el) => ({
      display: getComputedStyle(el).display,
      height: el.getBoundingClientRect().height,
    }));
    expect(summaryBox.display).toBe('list-item');
    expect(summaryBox.height).toBeGreaterThanOrEqual(44);
    await summary.focus();
    await page.keyboard.press('Enter');
    await expect(details).toHaveAttribute('open', '');
    await page.keyboard.press('Space');
    await expect(details).not.toHaveAttribute('open', '');
  }

  // Keyboard focus + >=44px targets + receipt-like dialogs (without glass) + Escape focus restoration
  await setTheme(page, 'light');
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/activities/record');
  const startBtn = page.getByTestId('recording-start-btn');
  await expect(startBtn).toBeEnabled();
  await startBtn.focus();
  await expect(startBtn).toBeFocused();
  expect((await startBtn.boundingBox())!.height).toBeGreaterThanOrEqual(44);
  await startBtn.click();
  await emitSampleRunTrack(page);

  // Leave guard dialog is receipt-like (no data-glass-overlay) and restores focus on cancel
  const activitiesBackLink = page.locator('.page-header').getByRole('link', { name: '跑步记录', exact: true });
  await activitiesBackLink.click();
  const leaveDialog = page.getByTestId('recording-leave-dialog');
  await expect(leaveDialog).toBeVisible();
  expect(await leaveDialog.getAttribute('data-glass-overlay')).toBeNull();
  await page.getByRole('button', { name: '留在记录页' }).click();
  await expect(leaveDialog).toBeHidden();
  await expect(activitiesBackLink).toBeFocused();

  // Pause -> Discard dialog has receipt cap, destructive button, no glass, and restores focus on Escape
  await page.getByTestId('recording-pause-btn').click();
  const discardBtn = page.getByTestId('recording-discard-btn');
  await discardBtn.click();
  const discardDialog = page.getByTestId('recording-discard-dialog');
  await expect(discardDialog).toBeVisible();
  expect(await discardDialog.getAttribute('data-glass-overlay')).toBeNull();
  await expect(discardDialog.locator('.rn-glass-control, .liquid-glass')).toHaveCount(0);
  await expect(discardDialog.locator('.receipt-dialog-cap')).toBeVisible();
  await capture(page, 'state-record-discard-dialog-1440-light');
  await page.keyboard.press('Escape');
  await expect(discardDialog).toBeHidden();
  await expect(discardBtn).toBeFocused();
  // Clean up session
  await discardBtn.click();
  await page.getByTestId('recording-discard-confirm-btn').click();
  await expect(page.getByTestId('recording-status-badge')).toHaveText('就绪');

  // Mobile finish dialog screenshot + no-glass + Escape focus restoration
  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByTestId('recording-start-btn').click();
  await emitSampleRunTrack(page);
  await page.getByTestId('recording-pause-btn').click();
  const mobileStopBtn = page.getByTestId('recording-stop-btn');
  await mobileStopBtn.click();
  const finishDialog = page.getByTestId('recording-finish-dialog');
  await expect(finishDialog).toBeVisible();
  expect(await finishDialog.getAttribute('data-glass-overlay')).toBeNull();
  await expect(finishDialog.locator('.rn-glass-control, .liquid-glass')).toHaveCount(0);
  await expect(finishDialog.locator('.receipt-dialog-cap')).toBeVisible();
  await capture(page, 'state-record-finish-dialog-390-light');
  await page.keyboard.press('Escape');
  await expect(finishDialog).toBeHidden();
  await expect(mobileStopBtn).toBeFocused();
  await page.getByTestId('recording-discard-btn').click();
  await page.getByTestId('recording-discard-confirm-btn').click();
  await expect(page.getByTestId('recording-status-badge')).toHaveText('就绪');

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});

test('workspace delegation, permission denied, error/retry, forced-colors, and 320px extreme values', async ({
  page,
}) => {
  const errors: string[] = [];
  const consoleErrors: string[] = [];
  page.on('pageerror', (error) => errors.push(error.message));
  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text());
  });

  const activitiesState = await installActivities(page);
  await installMockWebGeo(page);
  await loginRunner(page);

  // 1. Workspace route delegation (/workspace/activities/record)
  await page.setViewportSize({ width: 1440, height: 900 });
  await setTheme(page, 'light');
  await page.goto('/workspace/activities/record');
  await expect(page.getByTestId('record-receipt')).toBeVisible();
  await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
  await expect(page.locator('.page-header').getByRole('link', { name: '跑步记录', exact: true })).toHaveAttribute(
    'href',
    '/workspace/activities',
  );
  await capture(page, 'state-record-workspace-1440-light');

  // 2. Permission denied state
  await page.goto('/activities/record');
  await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
  await page.getByTestId('recording-start-btn').click();
  await waitForGeoWatch(page);
  await page.evaluate(() => {
    (window as unknown as { __geoMock: { emitError: (code: number) => void } }).__geoMock.emitError(1);
  });
  await expect(page.getByTestId('recording-permission-denied')).toBeVisible();
  await expect(page.getByTestId('recording-recovery-panel')).toBeVisible();
  await capture(page, 'state-record-permission-denied-1440-light');
  await page.getByTestId('recovery-discard-btn').click();
  await page.getByTestId('recording-discard-confirm-btn').click();
  await expect(page.getByTestId('recording-recovery-panel')).toHaveCount(0);
  await expect(page.getByTestId('recording-status-badge')).toHaveText('就绪');

  // 3. Upload error -> manual retry succeeds
  activitiesState.uploadMode = 'error';
  await page.goto('/activities/record');
  await page.getByLabel('跑步标题（可选）').fill('重试上传样本');
  await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
  await page.getByTestId('recording-start-btn').click();
  await emitSampleRunTrack(page);
  await page.getByTestId('recording-stop-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  await expect(page.getByTestId('recording-done-sync-status')).toContainText('上传暂时失败');
  await expect(page.getByTestId('upload-queue-item').first()).toHaveAttribute('data-status', 'failed');
  await capture(page, 'state-record-error-retry-1440-light');
  consoleErrors.length = 0;

  activitiesState.uploadMode = 'success';
  await page.getByRole('button', { name: '立即上传' }).first().click();
  await expect(page.getByTestId('recording-done-sync-status')).toContainText('已同步至服务端');
  await expect(page.getByTestId('upload-queue-item').first()).toHaveAttribute('data-status', 'uploaded');

  // 4. Forced-colors at 1440 prerun & 390 live
  await page.emulateMedia({ colorScheme: 'light', forcedColors: 'active' });
  await page.setViewportSize({ width: 1440, height: 900 });
  await page.goto('/activities/record');
  await expect(page.getByTestId('record-receipt')).toBeVisible();
  await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-record-forced-colors-1440');

  await page.setViewportSize({ width: 390, height: 844 });
  await page.getByTestId('recording-start-btn').click();
  await emitSampleRunTrack(page);
  await expect(page.getByTestId('recording-distance')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-record-forced-colors-390-live');
  await page.getByTestId('recording-pause-btn').click();
  await page.getByTestId('recording-discard-btn').click();
  await page.getByTestId('recording-discard-confirm-btn').click();
  await expect(page.getByTestId('recording-status-badge')).toHaveText('就绪');

  // 5. Extreme values at 320x568 with zero horizontal overflow
  await setTheme(page, 'light');
  await page.setViewportSize({ width: 320, height: 568 });
  await page.goto('/activities/record');
  const extremeTitle = '超长标题极限压力测试跑步记录'.repeat(8);
  await page.getByLabel('跑步标题（可选）').fill(extremeTitle);
  await expect(page.getByTestId('recording-start-btn')).toBeEnabled();
  await page.getByTestId('recording-start-btn').click();
  await emitSampleRunTrack(page, { longRun: true });
  await expect(page.getByTestId('recording-distance')).toContainText('112.');
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await page.getByTestId('recording-pause-btn').click();
  await page.getByTestId('recording-stop-btn').click();
  await page.getByTestId('recording-finish-confirm-btn').click();
  await expect(page.getByTestId('recording-done-receipt')).toBeVisible();
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  await capture(page, 'state-record-extreme-320-light');

  expect(errors).toEqual([]);
  expect(consoleErrors).toEqual([]);
});
