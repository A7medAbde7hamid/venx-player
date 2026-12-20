// The dictionary tests check that every key exists and that Arabic values are
// Arabic. They cannot see a string written straight into the markup with no key at
// all - the library kicker and the Search empty state were exactly that, and they
// sat in the Arabic app looking like real words.
//
// So this test renders the app, switches it to Arabic through its own settings, and
// fails on any Latin-only text node that is not on the allowed list. It needs a
// browser; when one is not available it says so and skips rather than passing
// silently.
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { join, extname, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '../..');
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.jpg': 'image/jpeg', '.webmanifest': 'application/manifest+json' };

let puppeteer = null;
for (const p of ['/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js',
  'puppeteer-core']) {
  try { puppeteer = (await import(p)).default; break; } catch { /* try the next one */ }
}
if (!puppeteer) {
  // A skip that exits 0 is indistinguishable from a pass in any CI log. This one
  // fails loudly so nobody reads a green run as evidence the screen was checked.
  console.error('i18n DOM: FAILED - no browser driver, so the screen was NOT checked');
  process.exit(1);
}

const server = createServer(async (req, res) => {
  const url = decodeURIComponent((req.url || '/').split('?')[0]);
  const file = join(root, url === '/' ? 'index.html' : url);
  try {
    const body = await readFile(file);
    res.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream' });
    res.end(body);
  } catch {
    res.writeHead(404).end('not found');
  }
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;

// things that are not sentences and are allowed to be Latin
const ALLOWED = [/^Venx$/, /^Venx [\d.]+$/, /^English$/, /^Demo library$/, /^MP3$/, /^FLAC$/, /^WAV$/, /^[\d\s.:×%+\-–]+$/];

const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new',
  args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844 });
await page.goto(base + '?demo=1', { waitUntil: 'networkidle2', timeout: 60000 });
await page.waitForSelector('.track', { timeout: 30000 });
await page.evaluate(async () => {
  const { setSettings, getSettings } = await import('./js/db.js');
  const s = await getSettings();
  await setSettings({ ...s, lang: 'ar' });
});
await page.evaluate(async () => {
  try { const rs = await navigator.serviceWorker.getRegistrations(); await Promise.all(rs.map((r) => r.unregister())); } catch {}
  try { const ks = await caches.keys(); await Promise.all(ks.map((k) => caches.delete(k))); } catch {}
});
await page.reload({ waitUntil: 'networkidle2' });
await new Promise((r) => setTimeout(r, 2500));

const routes = ['library', 'settings', 'search', 'favourites'];
const found = [];
for (const route of routes) {
  await page.evaluate((r) => { location.hash = '#/' + r; }, route);
  await new Promise((r) => setTimeout(r, 1200));
  const latin = await page.evaluate(() => {
    const out = [];
    const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    let n;
    while ((n = w.nextNode())) {
      const s = (n.textContent || '').trim();
      if (!s || !/^[\x20-\x7E]+$/.test(s) || !/[A-Za-z]{3,}/.test(s)) continue;
      const el = n.parentElement;
      if (!el || el.closest('script,style')) continue;
      // track, artist and album names are the user's own data, not our strings
      if (el.closest('.track,.row,.trow,.album-card,.cat-card,[data-track-id],[data-id]')) continue;
      out.push(s);
    }
    return out;
  });
  for (const text of latin) {
    if (ALLOWED.some((re) => re.test(text))) continue;
    found.push(`${route}: ${text.slice(0, 70)}`);
  }
}

await browser.close();
server.close();
if (found.length) {
  console.log('latin text in the arabic app:\n  ' + [...new Set(found)].join('\n  '));
  process.exit(1);
}
console.log('i18n DOM: no latin text in the arabic app across ' + routes.join(', '));
