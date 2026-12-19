// The lookup sheet must name the tracks and say it does not download music.
// Usage: node tools/verify/lookup.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { errs: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
await page.goto(process.argv[2] + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });
await page.evaluate(async () => {
  const { db } = await import('./js/db.js');
  const base = { album: '', year: '', fav: false, playCount: 0, src: 'input', sourceId: 'src_fixture', added: Date.now(), albumKey: 'x', artistKey: '', hay: '', folder: 'Music', duration: 180, size: 3000000, mtime: 0 };
  await db.bulkPut('tracks', [
    { ...base, id: 'weak_1', fp: 'fp_weak_1', name: 'Track 07.mp3', relPath: 'Music/Track 07.mp3', title: '7', artist: '' },
    { ...base, id: 'weak_2', fp: 'fp_weak_2', name: 'mystery.mp3', relPath: 'Music/mystery.mp3', title: 'mystery', artist: 'Unknown artist' },
  ]);
});
await page.reload({ waitUntil: 'networkidle2' });
await wait(1500);
await page.evaluate(() => { location.hash = '#/settings'; });
await wait(800);
await page.evaluate(() => document.querySelector('[data-act="lookup-info"]').click());
await wait(900);
out.text = await page.evaluate(() => document.querySelector('#sheetBody')?.innerText || document.body.innerText);
out.rows = await page.evaluate(() => document.querySelectorAll('#sheetBody .dup-row').length);
await page.screenshot({ path: '/downloads/venx-lookup-sheet.png' });
out.checks = {
  namesTheTracks: out.rows >= 2,
  saysExisting: /already in your library/i.test(out.text),
  saysNoDownload: /Nothing is downloaded/i.test(out.text),
  showsMissingFields: /Missing:/i.test(out.text),
  noSearchField: await page.evaluate(() => !document.querySelector('#sheetBody input[type="search"], #sheetBody input[type="text"]')),
};
out.ok = out.errs.length === 0 && Object.values(out.checks).every(Boolean);
console.log(JSON.stringify(out, null, 2));
await browser.close();
