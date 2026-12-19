// Each library-maintenance row must do something visible: a sheet, a toast, or
// a clear message. Records what each tap produced and any page error.
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const errs = [];
page.on('pageerror', (e) => errs.push(e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
await page.goto(url + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });
await page.evaluate(async () => {
  const { db } = await import('./js/db.js');
  const base = { album: '', year: '', fav: false, playCount: 0, src: 'input', sourceId: 'src_fixture', added: Date.now(), albumKey: 'x', artistKey: '', hay: '', folder: 'Music', duration: 180, size: 3000000, mtime: 0 };
  await db.bulkPut('tracks', [{ ...base, id: 'weak_9', fp: 'fp_weak_9', name: 'Track 9.mp3', relPath: 'Music/Track 9.mp3', title: '9', artist: '' }]);
});
await page.reload({ waitUntil: 'networkidle2' });
await wait(1500);
await page.evaluate(() => { location.hash = '#/settings'; });
await wait(900);

const rows = ['lookup-info', 'fill-tags', 'refresh-library', 'fetch-covers', 'clear-covers'];
const results = [];
for (const act of rows) {
  await page.evaluate(() => { document.querySelector('#toast')?.classList.remove('is-on'); });
  const found = await page.evaluate((act) => {
    const el = document.querySelector(`[data-act="${act}"]`);
    if (!el) return false;
    el.click();
    return true;
  }, act);
  await wait(1200);
  const seen = await page.evaluate(() => ({
    sheet: document.querySelector('#sheet')?.getAttribute('aria-hidden') === 'false',
    sheetTitle: document.querySelector('#sheetTitle')?.textContent || '',
    sheetText: (document.querySelector('#sheetBody')?.innerText || '').slice(0, 160),
    toast: document.querySelector('#toast')?.classList.contains('is-on') ? (document.querySelector('#toast')?.innerText || '') : '',
  }));
  results.push({ act, found, ...seen });
  await page.evaluate(async () => { const { closeSheet } = await import('./js/ui.js'); closeSheet(); });
  await wait(400);
}
console.log(JSON.stringify({ results, errs }, null, 2));
await browser.close();
