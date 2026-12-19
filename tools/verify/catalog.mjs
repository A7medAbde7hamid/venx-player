// Catalog search across several sources: every result says where it came from
// and whether it is a 30-second preview or a whole file, the full-only filter
// really filters, one failing provider does not empty the screen, and a
// commercial track is never presented as a free full download.
// Usage: node tools/verify/catalog.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { errs: [], queries: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

const read = () => page.evaluate(() => [...document.querySelectorAll('#catResults .cat-row')].map((row) => ({
  title: row.querySelector('b')?.textContent || '',
  meta: row.querySelector('.cat-text span')?.textContent || '',
  kind: row.querySelector('.cat-badge')?.textContent || '',
  source: row.querySelector('.cat-src')?.textContent || '',
  button: row.querySelector('button')?.textContent || '',
  hasDownload: !!row.querySelector('[data-dl]'),
})));

const search = async (query, file) => {
  await page.evaluate((q) => {
    document.querySelector('#catInput').value = q;
    document.querySelector('#catGo').click();
  }, query);
  await wait(9000);
  const rows = await read();
  const chips = await page.evaluate(() => [...document.querySelectorAll('[data-cat-filter]')].map((c) => c.textContent));
  const fails = await page.evaluate(() => document.querySelector('#catFails')?.textContent || '');
  if (file) await page.screenshot({ path: file });
  const bySource = {};
  rows.forEach((r) => { const k = (r.source.match(/from (.*?)( ·|$)/) || [])[1] || '?'; bySource[k] = (bySource[k] || 0) + 1; });
  const entry = { query, count: rows.length, bySource, chips, fails, rows: rows.slice(0, 6) };
  out.queries.push(entry);
  return entry;
};

await page.goto(url + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });
await page.evaluate(() => { location.hash = '#/catalog'; });
await page.waitForSelector('#catInput', { timeout: 15000 });
await wait(500);

try {
  const chopin = await search('chopin', '/downloads/venx-catalog-multi.png');
  const fullChip = await page.evaluate(() => {
    document.querySelector('[data-cat-filter="full"]').click();
    return document.querySelectorAll('#catResults .cat-row').length;
  });
  const fullRows = await read();
  await page.screenshot({ path: '/downloads/venx-catalog-full-only.png' });
  await page.evaluate(() => document.querySelector('[data-cat-filter="all"]').click());

  const commercial = await search('blinding lights', '/downloads/venx-catalog-commercial.png');

  // one provider down: the others must still fill the screen
  await page.setRequestInterception(true);
  page.on('request', (req) => {
    if (req.url().includes('commons.wikimedia.org')) req.abort(); else req.continue();
  });
  const degraded = await search('chopin', null);

  const srcOf = (rows) => [...new Set(rows.map((r) => (r.source.match(/from (.*?)( ·|$)/) || [])[1]).filter(Boolean))];
  out.checks = {
    multiSource: srcOf(chopin.rows).length >= 2,
    sourceLabelled: chopin.rows.every((r) => /^from /.test(r.source)),
    kindLabelled: chopin.rows.every((r) => /Full file|Preview only/.test(r.kind)),
    downloadOnlyOnFull: chopin.rows.every((r) => (r.kind.includes('Full file') ? r.hasDownload : !r.hasDownload)),
    fullChipCounts: /\(\d+\)/.test(chopin.chips.join(' ') || ''),
    filterWorks: fullRows.length > 0 && fullRows.every((r) => r.kind.includes('Full file')) && fullRows.length < chopin.count,
    commercialNotFaked: commercial.rows.filter((r) => /weeknd/i.test(r.meta + r.title) && r.kind.includes('Full file')).length === 0,
    survivesOneProviderDown: degraded.count > 0 && /Commons/.test(degraded.fails),
    noPageErrors: out.errs.length === 0,
  };
} catch (e) { out.errs.push('SCRIPT: ' + e.message); }
out.fullFilter = { rows: (out.checks && true) ? undefined : undefined };
out.ok = out.errs.length === 0 && Object.values(out.checks || {}).every(Boolean);
console.log(JSON.stringify(out, null, 2));
await browser.close();
