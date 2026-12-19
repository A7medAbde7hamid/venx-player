// Now playing layout: does the Settings tile actually save, change the player,
// and survive a reload? Prints measurements and writes screenshots.
// Usage: node tools/verify/layout.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { steps: [], errs: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

const readState = () => page.evaluate(async () => {
  const { getSettings } = await import('./js/db.js');
  const settings = await getSettings();
  const np = document.querySelector('#np');
  const art = document.querySelector('#npArt');
  const ring = document.querySelector('.seek-ring');
  return {
    layout: settings.layout,
    npLayout: np?.dataset.layout || '',
    artWidth: art ? Math.round(art.getBoundingClientRect().width) : null,
    ringShown: ring ? getComputedStyle(ring).display !== 'none' : null,
    titleSize: document.querySelector('.np-title') ? getComputedStyle(document.querySelector('.np-title')).fontSize : null,
  };
});

const openPlayer = async () => {
  await page.evaluate(() => document.querySelector('#pbMain').click());
  await wait(700);
};

const pickLayout = async (name) => {
  await page.evaluate(() => { location.hash = '#/settings'; });
  await wait(600);
  await page.evaluate((name) => document.querySelector(`[data-layout-set="${name}"]`).click(), name);
  await wait(500);
};

try {
  await page.goto(url + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
  await page.waitForSelector('.track', { timeout: 20000 });
  await page.evaluate(() => document.querySelector('.track').click());
  await wait(1400);

  out.before = await readState();

  // What the person does: tap the tile in Settings, then open the player.
  await pickLayout('console');
  out.afterTap = await readState();
  await openPlayer();
  await page.screenshot({ path: '/downloads/venx-layout-after-tap.png' });
  out.afterTapPlayer = await readState();

  // Reload and look again.
  await page.reload({ waitUntil: 'networkidle2' });
  await wait(1400);
  await page.evaluate(() => { location.hash = '#/settings'; });
  await wait(700);
  out.tileOn = await page.evaluate(() => [...document.querySelectorAll('.layout-tile')].map((b) => ({ name: b.dataset.layoutSet, on: b.classList.contains('is-on') })));
  out.afterReload = await readState();
  await page.evaluate(() => { location.hash = '#/library'; });
  await wait(800);
  await page.evaluate(() => document.querySelector('.track').click());
  await wait(1400);
  await openPlayer();
  await page.screenshot({ path: '/downloads/venx-layout-console.png' });
  out.consolePlayer = await readState();
  await page.evaluate(() => document.querySelector('#npClose')?.click());
  await wait(400);

  // And the other one.
  await pickLayout('cover');
  out.afterCoverTap = await readState();
  await page.evaluate(() => { location.hash = '#/library'; });
  await wait(800);
  await page.evaluate(() => document.querySelector('.track').click());
  await wait(1200);
  await openPlayer();
  await page.screenshot({ path: '/downloads/venx-layout-cover.png' });
  out.coverPlayer = await readState();
  await page.reload({ waitUntil: 'networkidle2' });
  await wait(1400);
  out.coverAfterReload = await readState();
} catch (e) {
  out.errs.push('SCRIPT: ' + e.message);
}
out.ok = out.errs.length === 0;
console.log(JSON.stringify(out, null, 2));
await browser.close();
