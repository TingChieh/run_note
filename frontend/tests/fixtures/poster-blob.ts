import { expect, type Locator, type Page } from '@playwright/test';
import { createHash } from 'node:crypto';
import { readFile } from 'node:fs/promises';

export interface BlobControlWindow extends Window {
  __posterBlobControl: {
    setMode(next: 'immediate' | 'hold' | 'fail-next'): void;
    /** toBlob calls held and not yet released. */
    pendingCount(): number;
    /** toBlob callbacks already delivered to the page (held or not), so a test can wait for a flushed render to land. */
    settledCount(): number;
    flushOne(): void;
    flushAll(): void;
  };
  __lastShared?: { name: string; type: string; size: number; bytes: number[] } | null;
}

/**
 * Puts `HTMLCanvasElement.prototype.toBlob` under test control (hold, release one by one, fail the next call)
 * and replaces Web Share with a recorder, so a share-image dialog can be caught mid-redraw.
 */
export async function installBlobHarness(page: Page) {
  await page.addInitScript(() => {
    const win = window as unknown as BlobControlWindow;
    const original = HTMLCanvasElement.prototype.toBlob;
    const queue: Array<() => void> = [];
    let mode: 'immediate' | 'hold' | 'fail-next' = 'immediate';
    let settled = 0;

    win.__posterBlobControl = {
      setMode(next) {
        mode = next;
      },
      pendingCount() {
        return queue.length;
      },
      settledCount() {
        return settled;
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
      const counted: BlobCallback = (blob) => {
        settled++;
        callback(blob);
      };
      if (mode === 'fail-next') {
        mode = 'immediate';
        queueMicrotask(() => counted(null));
        return;
      }
      if (mode === 'hold') {
        const canvas = this;
        queue.push(() => original.call(canvas, counted, type, quality));
        return;
      }
      return original.call(this, counted, type, quality);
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

export function blobControl(page: Page) {
  return {
    setMode: (next: 'immediate' | 'hold' | 'fail-next') =>
      page.evaluate((mode) => (window as unknown as BlobControlWindow).__posterBlobControl.setMode(mode), next),
    pendingCount: () =>
      page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.pendingCount()),
    settledCount: () =>
      page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.settledCount()),
    flushOne: () => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushOne()),
    flushAll: () => page.evaluate(() => (window as unknown as BlobControlWindow).__posterBlobControl.flushAll()),
  };
}

/** Clicks the save button and checks the download is a 1080×1920 PNG; returns its SHA-256 and bytes. */
export async function downloadPngHash(page: Page, saveButton: Locator, outputPath: string) {
  const download = page.waitForEvent('download');
  await saveButton.click();
  await (await download).saveAs(outputPath);
  const bytes = await readFile(outputPath);
  expect([...bytes.subarray(0, 8)]).toEqual([137, 80, 78, 71, 13, 10, 26, 10]);
  expect(bytes.readUInt32BE(16)).toBe(1080);
  expect(bytes.readUInt32BE(20)).toBe(1920);
  return { hash: createHash('sha256').update(bytes).digest('hex'), bytes };
}

/** Clicks the share button and returns the SHA-256 and size of the file handed to Web Share. */
export async function sharedPngHash(page: Page, shareButton: Locator) {
  await page.evaluate(() => {
    (window as unknown as BlobControlWindow).__lastShared = null;
  });
  await shareButton.click();
  await expect.poll(() => page.evaluate(() => (window as unknown as BlobControlWindow).__lastShared)).toBeTruthy();
  const shared = await page.evaluate(() => (window as unknown as BlobControlWindow).__lastShared);
  return { hash: createHash('sha256').update(Buffer.from(shared!.bytes)).digest('hex'), size: shared!.size };
}
