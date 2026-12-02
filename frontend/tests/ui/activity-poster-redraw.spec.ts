import { expect, test, type Page } from '@playwright/test';
import { installActivities, loginRunner, sampleActivity } from '../fixtures/activities';
import { blobControl, downloadPngHash, installBlobHarness, sharedPngHash } from '../fixtures/poster-blob';

// Single-record share image: export must never hand out the previous PNG while a redraw is pending
// (above all a routed image after switching to the route-free style).
const ROUTED_STYLES = ['路线大图', '运动海报', '跑步票根'] as const;
const ROUTE_FREE = '大字里程';
const ROUTED_NOTICE = '图片包含路线形状和起终点，请确认后分享。';
const ROUTE_FREE_NOTICE = '图片只包含统计数字，不含路线形状。';

const dialog = (page: Page) => page.getByRole('dialog', { name: '生成分享图' });
const preview = (page: Page) => dialog(page).getByRole('img', { name: '单次跑步分享图预览' });
const previewBox = (page: Page) => dialog(page).locator('.poster-preview');
const saveBtn = (page: Page) => dialog(page).getByRole('button', { name: '保存 PNG', exact: true });
const shareBtn = (page: Page) => dialog(page).getByRole('button', { name: '分享图片', exact: true });
const styleRadio = (page: Page, name: string) => dialog(page).getByRole('radio', { name, exact: true });

async function openDialog(page: Page) {
  await page.getByRole('button', { name: '分享', exact: true }).click();
  await page.getByRole('button', { name: '生成分享图', exact: true }).click();
  await expect(dialog(page)).toBeVisible();
}

async function settled(page: Page) {
  await expect(previewBox(page)).toHaveAttribute('data-rendering', 'false', { timeout: 15000 });
  await expect(previewBox(page)).toHaveAttribute('aria-busy', 'false');
  await expect(preview(page)).toBeVisible();
  await expect(saveBtn(page)).toBeEnabled();
  await expect(shareBtn(page)).toBeEnabled();
}

async function expectRedrawing(page: Page) {
  await expect(previewBox(page)).toHaveAttribute('data-rendering', 'true');
  await expect(previewBox(page)).toHaveAttribute('aria-busy', 'true');
  await expect(saveBtn(page)).toBeDisabled();
  await expect(shareBtn(page)).toBeDisabled();
}

async function visit(page: Page, scheme: 'light' | 'dark') {
  await page.emulateMedia({ colorScheme: scheme });
  await installBlobHarness(page);
  await installActivities(page);
  await loginRunner(page);
  await page.goto(`/activities/${sampleActivity.id}`);
  await expect(page.getByRole('heading', { name: sampleActivity.title, level: 1 })).toBeVisible();
  await openDialog(page);
  await settled(page);
}

for (const scheme of ['light', 'dark'] as const) {
  test(`blocks save and share while redrawing from every routed style to the route-free style (${scheme})`, async ({
    page,
  }, info) => {
    await visit(page, scheme);
    const control = blobControl(page);
    const save = (name: string) => downloadPngHash(page, saveBtn(page), info.outputPath(`${name}-${scheme}.png`));

    await styleRadio(page, ROUTE_FREE).check();
    await settled(page);
    const { hash: plainBaseline } = await save('baseline-numeral');

    let shotCaptured = false;
    for (const routed of ROUTED_STYLES) {
      await control.setMode('immediate');
      await styleRadio(page, routed).check();
      await settled(page);
      await expect(dialog(page)).toContainText(ROUTED_NOTICE);
      const { hash: routedHash } = await save(`routed-${routed}`);
      expect(routedHash).not.toBe(plainBaseline);

      // Hold the PNG encode: the privacy notice already says "no route", so the routed PNG must not be exportable.
      await control.setMode('hold');
      await styleRadio(page, ROUTE_FREE).check();
      await expect(dialog(page)).toContainText(ROUTE_FREE_NOTICE);
      await expectRedrawing(page);
      await expect.poll(() => control.pendingCount()).toBe(1);
      await expect(dialog(page).getByRole('status')).toContainText('正在绘制图片…');
      if (!shotCaptured) {
        shotCaptured = true;
        await dialog(page).screenshot({ path: info.outputPath(`activity-poster-redrawing-${scheme}.png`) });
      }

      await control.flushAll();
      await settled(page);
      const { hash: plainHash } = await save(`plain-after-${routed}`);
      expect(plainHash).not.toBe(routedHash);
      expect(plainHash).toBe(plainBaseline);

      if (routed === '路线大图') {
        const shared = await sharedPngHash(page, shareBtn(page));
        expect(shared.hash).toBe(plainBaseline);
      }
    }
  });

  test(`handles reverse and rapid switches, render failure retry and close/reopen (${scheme})`, async ({
    page,
  }, info) => {
    await visit(page, scheme);
    const control = blobControl(page);
    const save = (name: string) => downloadPngHash(page, saveBtn(page), info.outputPath(`${name}-${scheme}.png`));

    const reference = new Map<string, string>();
    for (const name of [...ROUTED_STYLES, ROUTE_FREE]) {
      await styleRadio(page, name).check();
      await settled(page);
      reference.set(name, (await save(`ref-${name}`)).hash);
    }
    expect(new Set(reference.values()).size).toBe(4);

    // 1. Reverse: route-free -> routed while held. The route-free PNG must not be exported under the routed choice.
    await control.setMode('hold');
    await styleRadio(page, '路线大图').check();
    await expect(dialog(page)).toContainText(ROUTED_NOTICE);
    await expectRedrawing(page);
    await expect.poll(() => control.pendingCount()).toBe(1);
    await control.flushAll();
    await settled(page);
    expect((await save('reverse')).hash).toBe(reference.get('路线大图'));

    // 2. Rapid consecutive switches: superseded renders that finish first must not re-enable export.
    await styleRadio(page, '运动海报').check();
    await expect.poll(() => control.pendingCount()).toBe(1);
    await styleRadio(page, '跑步票根').check();
    await expect.poll(() => control.pendingCount()).toBe(2);
    await styleRadio(page, ROUTE_FREE).check();
    await expect.poll(() => control.pendingCount()).toBe(3);
    const settledBefore = await control.settledCount();
    await control.flushOne();
    await control.flushOne();
    await expect.poll(() => control.settledCount()).toBe(settledBefore + 2);
    expect(await control.pendingCount()).toBe(1);
    await expectRedrawing(page);
    await control.flushOne();
    await settled(page);
    expect((await save('rapid')).hash).toBe(reference.get(ROUTE_FREE));

    // 3. A failed redraw drops the previous (routed) PNG instead of falling back to it, and offers a retry.
    await control.setMode('immediate');
    await styleRadio(page, '运动海报').check();
    await settled(page);
    await control.setMode('fail-next');
    await styleRadio(page, ROUTE_FREE).check();
    await expect(dialog(page).getByRole('alert')).toContainText('图片绘制失败，请重试');
    await expect(preview(page)).toHaveCount(0);
    await expect(saveBtn(page)).toBeDisabled();
    await expect(shareBtn(page)).toHaveCount(0);
    await expect(previewBox(page)).toHaveAttribute('data-rendering', 'false');
    const retry = dialog(page).getByRole('button', { name: '重新绘制', exact: true });
    await expect(retry).toBeVisible();
    await dialog(page).screenshot({ path: info.outputPath(`activity-poster-render-failure-${scheme}.png`) });
    await retry.click();
    await settled(page);
    await expect(dialog(page).getByRole('alert')).toHaveCount(0);
    expect((await save('retried')).hash).toBe(reference.get(ROUTE_FREE));

    // 4. Close while a redraw is held, let the stale encode finish, then reopen: export waits for the fresh render.
    await control.setMode('hold');
    await styleRadio(page, '路线大图').check();
    await expectRedrawing(page);
    await expect.poll(() => control.pendingCount()).toBe(1);
    await page.keyboard.press('Escape');
    await expect(dialog(page)).not.toBeVisible();
    const settledAtClose = await control.settledCount();
    await control.flushAll();
    await expect.poll(() => control.settledCount()).toBe(settledAtClose + 1);

    await openDialog(page);
    await expect(styleRadio(page, '路线大图')).toBeChecked();
    await expect.poll(() => control.pendingCount()).toBe(1);
    await expect(saveBtn(page)).toBeDisabled();
    await control.setMode('immediate');
    await control.flushAll();
    await settled(page);
    await expect(dialog(page)).toContainText(ROUTED_NOTICE);
    expect((await save('reopened')).hash).toBe(reference.get('路线大图'));
  });
}
