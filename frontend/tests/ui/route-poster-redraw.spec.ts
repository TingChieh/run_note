import { expect, test, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { loginRunner, sampleActivity } from '../fixtures/activities';

interface BlobControlWindow extends Window {
  __posterBlobControl: {
    setMode(next: 'immediate' | 'hold' | 'fail-next'): void;
    pendingCount(): number;
    flushOne(): void;
    flushAll(): void;
  };
  __lastShared?: { name: string; type: string; size: number; bytes: number[] } | null;
}

const ROUTED_STYLES = ['经典足迹', '极简画廊'] as const;
const ROUTE_FREE_STYLES = ['大字里程', '跑步票根', '半马勋章'] as const;

async function installBlobHarness(page: Page) {
  await page.addInitScript(() => {
    const win = window as unknown as BlobControlWindow;
    const original = HTMLCanvasElement.prototype.toBlob;
    const queue: Array<() => void> = [];
    let mode: 'immediate' | 'hold' | 'fail-next' = 'immediate';

    win.__posterBlobControl = {
      setMode(next) {
        mode = next;
      },
      pendingCount() {
        return queue.length;
      },
      flushOne() {
        const next = queue.shift();
        if (next) next();
      },
      flushAll() {
        while (queue.length) queue.shift()!();
      },
    };

    HTMLCanvasElement.prototype.toBlob = function (callback, type, quality) {
      if (mode === 'fail-next') {
        mode = 'immediate';
        queueMicrotask(() => callback(null));
        return;
      }
      if (mode === 'hold') {
        const canvas = this;
        queue.push(() => original.call(canvas, callback, type, quality));
        return;
      }
      return original.call(this, callback, type, quality);
    };

    Object.defineProperty(navigator, 'canShare', { configurable: true, value: () => true });
    Object.defineProperty(navigator, 'share', {
      configurable: true,
      value: async (data: ShareData) => {
        const file = data.files?.[0];
        if (file) {
          const buf = new Uint8Array(await file.arrayBuffer());
          win.__lastShared = { name: file.name, type: file.type, size: file.size, bytes: Array.from(buf) };
        }
      },
    });
  });
}

async function installPosterRoutes(page: Page, count = 6) {
  await page.clock.setFixedTime(new Date('2026-10-16T01:00:00Z'));
  await page.route(
    /\/api\/v1\/(?:showcase\/(?:users\/[a-z0-9_]+\/)?)?(activities|statistics\/summary)(?:\?|\/|$)/,
    async (route) => {
      const url = new URL(route.request().url());
      const send = (data: unknown) => route.fulfill({ status: 200, json: { data, error: null } });
      if (url.pathname.endsWith('/summary')) {
        return send({
          activity_count: count,
          distance_m: 583200,
          duration_sum_seconds: null,
          known_duration_count: 0,
          missing_duration_count: count,
          activity_days: count,
          pace_eligible_count: 0,
          pace_eligible_distance_m: 0,
          avg_pace_seconds_per_km: null,
          quality_warning_count: 0,
          date_assignment: 'activity_local_date',
        });
      }
      if (url.pathname.endsWith('/route')) {
        const id = Number(url.pathname.split('/').at(-2)!.slice(-12));
        const shapes = [
          [
            [0, 0],
            [1, 0],
            [1, 1],
            [0, 1],
            [0, 0],
          ],
          [
            [0, 0],
            [0.2, 0.8],
            [0.6, 1],
            [1, 0.8],
            [0.8, 0.1],
            [0, 0],
          ],
          [
            [0, 0],
            [0.8, 0.3],
            [1, 0.8],
            [0.4, 1],
          ],
        ];
        const coordinates = shapes[id % shapes.length].map(([x, y]) => [10 + x * 0.01, 20 + y * 0.01]);
        return send({
          type: 'FeatureCollection',
          start: coordinates[0],
          end: coordinates.at(-1),
          features: [
            {
              type: 'Feature',
              geometry: { type: 'LineString', coordinates },
              properties: { segment_index: 0, point_count: coordinates.length },
            },
          ],
        });
      }
      if (url.pathname.endsWith('/activities')) {
        const offset = Number(url.searchParams.get('offset') ?? 0);
        const limit = Number(url.searchParams.get('limit') ?? 20);
        return send({
          items: Array.from({ length: Math.max(0, Math.min(limit, count - offset)) }, (_, index) => ({
            ...sampleActivity,
            id: `11111111-1111-4111-8111-${String(offset + index).padStart(12, '0')}`,
            activity_date: '2026-10-01',
            has_route: true,
          })),
          total: count,
          offset,
          limit,
        });
      }
      return route.fallback();
    },
  );
}

const dialog = (page: Page) => page.getByRole('dialog', { name: '生成分享图' });
const preview = (page: Page) => dialog(page).getByRole('img', { name: '跑步足迹分享图预览' });
const saveBtn = (page: Page) => dialog(page).getByRole('button', { name: '保存 PNG', exact: true });
const shareBtn = (page: Page) => dialog(page).getByRole('button', { name: '分享图片', exact: true });

async function openDialog(page: Page) {
  await loginRunner(page);
  await page.goto('/activities');
  await expect(page.getByRole('heading', { name: '跑步记录', exact: true })).toBeVisible();
  await page.getByRole('button', { name: '生成分享图', exact: true }).click();
  await expect(dialog(page)).toBeVisible();
  await expect(preview(page)).toBeVisible({ timeout: 15000 });
  await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', { timeout: 15000 });
  await expect(saveBtn(page)).toBeEnabled();
}

async function downloadPngHash(page: Page, outputPath: string) {
  const download = page.waitForEvent('download');
  await saveBtn(page).click();
  await (await download).saveAs(outputPath);
  const bytes = await readFile(outputPath);
  expect([...bytes.subarray(0, 8)]).toEqual([137, 80, 78, 71, 13, 10, 26, 10]);
  expect(bytes.readUInt32BE(16)).toBe(1080);
  expect(bytes.readUInt32BE(20)).toBe(1920);
  return { hash: createHash('sha256').update(bytes).digest('hex'), bytes };
}

async function countGreenRoutePixels(page: Page) {
  return preview(page).evaluate((image: HTMLImageElement) => {
    const canvas = document.createElement('canvas');
    canvas.width = 1080;
    canvas.height = 1920;
    const context = canvas.getContext('2d')!;
    context.drawImage(image, 0, 0);
    const pixels = context.getImageData(80, 560, 920, 940).data;
    let green = 0;
    for (let index = 0; index < pixels.length; index += 4) {
      if (
        pixels[index + 1] > 100 &&
        pixels[index + 1] > pixels[index] * 1.5 &&
        pixels[index + 1] > pixels[index + 2] * 1.1
      ) {
        green++;
      }
    }
    return green;
  });
}

test('blocks save and share while redrawing from every routed style to every route-free style (RN195-03)', async ({
  page,
}, info) => {
  await installBlobHarness(page);
  await installPosterRoutes(page);
  await openDialog(page);

  // Capture reference hashes for every route-free style rendered cleanly.
  const routeFreeBaseline = new Map<string, string>();
  for (const plain of ROUTE_FREE_STYLES) {
    await dialog(page).getByRole('radio', { name: plain, exact: true }).check();
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    await expect(saveBtn(page)).toBeEnabled();
    const { hash } = await downloadPngHash(page, info.outputPath(`baseline-${plain}.png`));
    routeFreeBaseline.set(plain, hash);
  }
  expect(routeFreeBaseline.size).toBe(ROUTE_FREE_STYLES.length);

  let shotCaptured = false;
  for (const routedStyle of ROUTED_STYLES) {
    for (const plainStyle of ROUTE_FREE_STYLES) {
      // Switch to routed style and wait for full render.
      await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.setMode('immediate'));
      await dialog(page).getByRole('radio', { name: routedStyle, exact: true }).check();
      await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
        timeout: 15000,
      });
      await expect(saveBtn(page)).toBeEnabled();
      await expect(shareBtn(page)).toBeEnabled();
      await expect(dialog(page)).toContainText('图片包含路线形状，请确认后分享。');
      const { hash: routedHash } = await downloadPngHash(
        page,
        info.outputPath(`routed-${routedStyle}-${plainStyle}.png`),
      );
      expect(await countGreenRoutePixels(page)).toBeGreaterThan(2000);

      // Hold toBlob before switching to route-free style.
      await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.setMode('hold'));
      await dialog(page).getByRole('radio', { name: plainStyle, exact: true }).check();

      // Privacy text updates immediately, and both Save & Share must stay disabled until redraw completes.
      await expect(dialog(page)).toContainText('图片只包含统计数字，不含路线形状。');
      await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'true');
      await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('aria-busy', 'true');
      await expect(saveBtn(page)).toBeDisabled();
      await expect(shareBtn(page)).toBeDisabled();
      await expect
        .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
        .toBeGreaterThanOrEqual(1);

      if (!shotCaptured) {
        shotCaptured = true;
        await dialog(page).screenshot({ path: info.outputPath('rn195-03-rendering-disabled.png') });
      }

      // Release toBlob and verify exported PNG matches the route-free baseline (hash changed, no routes).
      await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushAll());
      await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
        timeout: 15000,
      });
      await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('aria-busy', 'false');
      await expect(saveBtn(page)).toBeEnabled();
      await expect(shareBtn(page)).toBeEnabled();

      const { hash: plainHash, bytes: plainBytes } = await downloadPngHash(
        page,
        info.outputPath(`plain-${routedStyle}-${plainStyle}.png`),
      );
      expect(plainHash).not.toBe(routedHash);
      expect(plainHash).toBe(routeFreeBaseline.get(plainStyle));

      // Verify system share also sends the new route-free PNG, never the stale routed PNG.
      if (routedStyle === '经典足迹' && plainStyle === '大字里程') {
        await page.evaluate(() => {
          (window as unknown as BlobControlWindow).__lastShared = null;
        });
        await shareBtn(page).click();
        await expect
          .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__lastShared))
          .toBeTruthy();
        const shared = await page.evaluate(() => (window as unknown as BlobControlWindow).__lastShared);
        const sharedHash = createHash('sha256').update(Buffer.from(shared!.bytes)).digest('hex');
        expect(sharedHash).toBe(plainHash);
        expect(shared!.size).toBe(plainBytes.length);
      }
    }
  }
});

for (const scheme of ['light', 'dark'] as const) {
  test(`handles rapid switches, reverse switch, render failure retry, and close/reopen in ${scheme}`, async ({
    page,
  }, info) => {
    await page.emulateMedia({ colorScheme: scheme });
    await installBlobHarness(page);
    await installPosterRoutes(page);
    await openDialog(page);

    // Record reference hashes for medal (route-free) and gallery (routed) in this theme.
    await dialog(page).getByRole('radio', { name: '半马勋章', exact: true }).check();
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    const { hash: medalHash } = await downloadPngHash(page, info.outputPath(`ref-medal-${scheme}.png`));

    await dialog(page).getByRole('radio', { name: '极简画廊', exact: true }).check();
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    const { hash: galleryHash } = await downloadPngHash(page, info.outputPath(`ref-gallery-${scheme}.png`));

    await dialog(page).getByRole('radio', { name: '经典足迹', exact: true }).check();
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    const { hash: classicHash } = await downloadPngHash(page, info.outputPath(`ref-classic-${scheme}.png`));
    expect(new Set([medalHash, galleryHash, classicHash]).size).toBe(3);

    // 1. Rapid consecutive switches while toBlob is held: stale completions must never re-enable export.
    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.setMode('hold'));
    await dialog(page).getByRole('radio', { name: '大字里程', exact: true }).check();
    await expect
      .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
      .toBe(1);
    await dialog(page).getByRole('radio', { name: '跑步票根', exact: true }).check();
    await expect
      .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
      .toBe(2);
    await dialog(page).getByRole('radio', { name: '半马勋章', exact: true }).check();
    await expect
      .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
      .toBe(3);

    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushOne());
    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushOne());
    await expect(saveBtn(page)).toBeDisabled();
    await expect(shareBtn(page)).toBeDisabled();

    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushOne());
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    await expect(saveBtn(page)).toBeEnabled();
    const { hash: rapidFinalHash } = await downloadPngHash(page, info.outputPath(`rapid-${scheme}.png`));
    expect(rapidFinalHash).toBe(medalHash);

    // 2. Reverse switch (route-free -> routed) while held.
    await dialog(page).getByRole('radio', { name: '极简画廊', exact: true }).check();
    await expect(saveBtn(page)).toBeDisabled();
    await expect(dialog(page)).toContainText('图片包含路线形状，请确认后分享。');
    await expect
      .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
      .toBe(1);
    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushAll());
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    await expect(saveBtn(page)).toBeEnabled();
    const { hash: reverseHash } = await downloadPngHash(page, info.outputPath(`reverse-${scheme}.png`));
    expect(reverseHash).toBe(galleryHash);

    // 3. Render failure must discard the old routed blob (no fallback) and offer retry.
    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.setMode('fail-next'));
    await dialog(page).getByRole('radio', { name: '半马勋章', exact: true }).check();
    await expect(dialog(page).getByRole('alert')).toContainText('图片绘制失败，请重试');
    await expect(preview(page)).toHaveCount(0);
    await expect(saveBtn(page)).toBeDisabled();
    await expect(shareBtn(page)).toHaveCount(0);
    const retryBtn = dialog(page).getByRole('button', { name: '重新绘制', exact: true });
    await expect(retryBtn).toBeVisible();
    if (scheme === 'light') {
      await dialog(page).screenshot({ path: info.outputPath('rn195-03-render-failure.png') });
    }
    await retryBtn.click();
    await expect(dialog(page).getByRole('alert')).toHaveCount(0);
    await expect(preview(page)).toBeVisible({ timeout: 15000 });
    await expect(saveBtn(page)).toBeEnabled({ timeout: 15000 });
    const { hash: retriedHash } = await downloadPngHash(page, info.outputPath(`retried-${scheme}.png`));
    expect(retriedHash).toBe(medalHash);

    // 4. Close during an in-flight redraw, flush stale callback, then reopen and verify final export matches selection.
    await page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.setMode('hold'));
    await dialog(page).getByRole('radio', { name: '经典足迹', exact: true }).check();
    await expect(saveBtn(page)).toBeDisabled();
    await expect
      .poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()))
      .toBe(1);
    await page.keyboard.press('Escape');
    await expect(dialog(page)).not.toBeVisible();
    await page.evaluate(() => {
      const ctrl = (window as unknown as BlobControlWindow).__posterBlobControl;
      ctrl.flushAll();
      ctrl.setMode('immediate');
    });

    await page.getByRole('button', { name: '生成分享图', exact: true }).click();
    await expect(dialog(page)).toBeVisible();
    await expect(dialog(page).getByRole('radio', { name: '经典足迹', exact: true })).toBeChecked();
    await expect(dialog(page).locator('.poster-preview')).toHaveAttribute('data-rendering', 'false', {
      timeout: 15000,
    });
    await expect(saveBtn(page)).toBeEnabled();
    const { hash: reopenedHash } = await downloadPngHash(page, info.outputPath(`reopened-${scheme}.png`));
    expect(reopenedHash).toBe(classicHash);
  });
}
