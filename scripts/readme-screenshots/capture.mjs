// Browser half of scripts/readme-screenshots.py: pages, share images and the hero composite.
// Run by that script with one JSON argument: {frontend, origin, out, detail, owner:{email,password}}.
import { copyFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const config = JSON.parse(process.argv[2]);
const { chromium } = createRequire(join(config.frontend, 'package.json'))('@playwright/test');
const here = dirname(fileURLToPath(import.meta.url));
const { origin, out } = config;

const pages = [
  { name: 'dashboard', path: '/dashboard', settle: 2500 },
  { name: 'activities', path: '/activities', settle: 2500 },
  { name: 'activity', path: `/activities/${config.detail}`, ready: '[data-testid="route-map-ready"]', settle: 4000 },
  { name: 'footprints', path: '/footprints', settle: 6000 },
];
const variants = [
  { tag: 'light', theme: 'light', viewport: { width: 1440, height: 1000 } },
  { tag: 'dark', theme: 'dark', viewport: { width: 1440, height: 1000 } },
  { tag: 'phone-light', theme: 'light', viewport: { width: 390, height: 844 } },
];

const browser = await chromium.launch({ channel: 'chrome' });
const errors = [];

async function session(viewport, theme) {
  const context = await browser.newContext({
    viewport,
    deviceScaleFactor: 2,
    locale: 'zh-CN',
    timezoneId: 'Asia/Shanghai',
    colorScheme: theme,
    acceptDownloads: true,
  });
  await context.addInitScript((value) => localStorage.setItem('runnote-theme', value), theme);
  const page = await context.newPage();
  page.on('pageerror', (error) => errors.push(error.message));
  const csrf = await (await page.request.get(`${origin}/api/v1/auth/csrf`)).json();
  const login = await page.request.post(`${origin}/api/v1/auth/login`, {
    headers: { Origin: origin, 'X-CSRF-Token': csrf.data.csrf_token },
    data: config.owner,
  });
  if (!login.ok()) throw new Error(`synthetic owner login failed: ${login.status()}`);
  return { context, page };
}

for (const variant of variants) {
  const { context, page } = await session(variant.viewport, variant.theme);
  for (const target of pages) {
    await page.goto(origin + target.path, { waitUntil: 'networkidle' });
    if (target.ready) await page.locator(target.ready).first().waitFor({ state: 'attached', timeout: 30_000 });
    await page.waitForTimeout(target.settle);
    await page.screenshot({ path: join(out, `${target.name}-${variant.tag}.png`) });
    console.log(`page ${target.name}-${variant.tag}`);
  }
  await context.close();
}

// Share images are the real "保存 PNG" exports (1080×1920), not dialog screenshots.
{
  const { context, page } = await session({ width: 1440, height: 1000 }, 'light');
  const dialog = page.getByRole('dialog', { name: '生成分享图' });
  const save = async (file) => {
    await page.waitForTimeout(1500);
    const download = page.waitForEvent('download');
    await dialog.getByRole('button', { name: '保存 PNG', exact: true }).click();
    await (await download).saveAs(join(out, `${file}.png`));
    console.log(`share ${file}`);
  };
  await page.goto(`${origin}/activities/${config.detail}`, { waitUntil: 'networkidle' });
  await page.getByRole('button', { name: '分享', exact: true }).click();
  await page.getByRole('button', { name: '生成分享图', exact: true }).click();
  for (const [style, file] of [['运动海报', 'poster-sport'], ['跑步票根', 'poster-ticket']]) {
    await dialog.getByRole('radio', { name: style }).check();
    await dialog.getByRole('img', { name: '单次跑步分享图预览' }).waitFor();
    await save(file);
  }
  await page.goto(`${origin}/activities`, { waitUntil: 'networkidle' });
  await page.getByRole('button', { name: '生成分享图', exact: true }).click();
  const own = dialog.getByRole('button', { name: '读取我的数据', exact: true });
  if (await own.count()) await own.click();
  await dialog.getByRole('img', { name: '跑步足迹分享图预览' }).waitFor({ timeout: 30_000 });
  for (const [layout, file] of [['经典足迹', 'wall-classic'], ['极简画廊', 'wall-gallery']]) {
    await dialog.getByRole('radio', { name: layout, exact: true }).check();
    await page.waitForTimeout(1000);
    await save(file);
  }
  await context.close();
}

// The hero composes the fresh captures; the template references them by file name.
{
  copyFileSync(join(here, 'hero.html'), join(out, 'hero.html'));
  const page = await browser.newPage({ viewport: { width: 1200, height: 650 }, deviceScaleFactor: 2 });
  await page.goto(`file://${join(out, 'hero.html')}`, { waitUntil: 'load' });
  await page.screenshot({ path: join(out, 'hero.png') });
  console.log('hero');
}

await browser.close();
if (errors.length) {
  console.error(`uncaught page errors:\n${errors.join('\n')}`);
  process.exit(1);
}
