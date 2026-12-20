// The dictionary test cannot see a sentence typed straight into markup, and the
// route test only ever visited four screens. This one opens every screen, sheet,
// menu and dialog the app has, in Arabic, and dumps the visible words of each.
// It fails on any Latin text that is not a track, artist, album, folder or file
// name, or a unit that is meant to stay Latin.
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { join, extname, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '../..');
const TYPES = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.json': 'application/json',
  '.svg': 'image/svg+xml', '.png': 'image/png', '.jpg': 'image/jpeg', '.webmanifest': 'application/manifest+json' };

let puppeteer = null;
for (const p of ['/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js', 'puppeteer-core']) {
  try { puppeteer = (await import(p)).default; break; } catch { /* next */ }
}
if (!puppeteer) { console.error('i18n screens: FAILED - no browser driver, screens were NOT checked'); process.exit(1); }

const server = createServer(async (req, res) => {
  const url = decodeURIComponent((req.url || '/').split('?')[0]);
  const file = join(root, url === '/' ? 'index.html' : url);
  try {
    const body = await readFile(file);
    res.writeHead(200, { 'content-type': TYPES[extname(file)] || 'application/octet-stream' });
    res.end(body);
  } catch { res.writeHead(404).end('not found'); }
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;

const ALLOWED = [/^Venx$/, /^Venx [\d.]+$/, /^English$/, /^Demo library$/, /^MP3$/, /^FLAC$/, /^WAV$/,
  /^[\d\s.:×%+\-–—/,]+$/, /^[A-Z]{2,6}$/, /^\d+(\.\d+)?\s?(x|×)$/];

const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new',
  args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 393, height: 852 });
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

const ownData = await page.evaluate(async () => {
  const { lib } = await import('./js/library.js');
  const set = new Set();
  for (const t of lib.tracks) { for (const k of ['genre', 'album', 'artist', 'title']) if (t[k]) set.add(String(t[k]).trim()); }
  return [...set];
});
const latinIn = () => page.evaluate((own) => {
  const out = [];
  const w = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  let n;
  while ((n = w.nextNode())) {
    const s = (n.textContent || '').trim();
    if (!s || !/[A-Za-z]{3,}/.test(s)) continue;
    if (/[\u0600-\u06FF]/.test(s)) continue;   // Arabic with a brand name in it is Arabic
    const el = n.parentElement;
    if (!el || el.closest('script,style')) continue;
    // the user's own data is not our words
    if (el.closest('.track,.row,.trow,.album-card,.cat-card,[data-track-id],[data-id],.hero h2,#sheetTitle,.sync-text,.lyr-line,.lyr-prev,.lyr-next')) continue;
    out.push('text: ' + s.slice(0, 80));
  }
  for (const el of document.querySelectorAll('[placeholder],[aria-label],[title]')) {
    if (el.closest('script,style')) continue;
    for (const attr of ['placeholder', 'aria-label', 'title']) {
      const v = el.getAttribute(attr);
      if (!v || !/[A-Za-z]{3,}/.test(v)) continue;
      if (/[\u0600-\u06FF]/.test(v)) continue;
      if (/^(https?:|\/|#)/.test(v)) continue;
      out.push(attr + ': ' + v.slice(0, 80));
    }
  }
  return out.filter((x) => !own.includes(x.replace(/^\w+: /, '')));
}, ownData);

const found = new Map();
const record = async (label) => {
  const items = await latinIn();
  for (const s of items) {
    if (ALLOWED.some((re) => re.test(s.replace(/^\w+: /, '')))) continue;
    if (!found.has(s)) found.set(s, new Set());
    found.get(s).add(label);
  }
};

const close = () => page.evaluate(async () => {
  const ui = await import('./js/ui.js');
  ui.closeSheet();
  document.querySelectorAll('.sync-screen').forEach((n) => n.remove());
});
const wait = (ms = 320) => new Promise((r) => setTimeout(r, ms));

// ---------- every route ----------
const routes = ['library', 'recent', 'favourites', 'search', 'settings', 'catalog'];
for (const r of routes) {
  await page.evaluate((route) => { location.hash = '#/' + route; }, r);
  await wait(900);
  await record('route:' + r);
}

// ---------- every sheet, menu and dialog ----------
const openers = {
  trackMenu: `V.openTrackMenu(lib.tracks[0])`,
  npMore: `V.openNpMoreSheet()`,
  addToPlaylist: `V.openAddToPlaylist([lib.tracks[0].id])`,
  askName: `V.askName((await import('./js/i18n.js')).t('playlistName'), '')`,
  confirm: `V.confirmSheet((await import('./js/i18n.js')).t('playlistDeleteAsk'), 'x')`,
  speed: `V.openSpeedSheet()`,
  crossfade: `V.openCrossfadeSheet()`,
  sleep: `V.openSleepSheet()`,
  sort: `V.openSortSheet()`,
  queue: `V.openQueue()`,
  eq: `V.openEqualizerSheet()`,
  backups: `V.openBackupsSheet()`,
  dupes: `V.openDuplicatesSheet()`,
  autoplay: `V.openAutoPlaySheet()`,
  wifi: `V.openWifiSheet()`,
  cleanup: `V.openCleanupSheet()`,
  fillTags: `V.openFillTagsSheet()`,
  lookup: `V.openLookupSheet([lib.tracks[0].id])`,
  smart: `V.openSmartSheet()`,
  bulkEdit: `V.openBulkEditSheet([lib.tracks[0].id])`,
  editInfo: `V.openEditInfo(lib.tracks[0])`,
  playlistMenu: `V.openPlaylistMenu((await lib2.listPlaylists())[0] || await lib2.createPlaylist('t'))`,
  albumMenu: `V.openAlbumMenu({ album: lib.tracks[0].album, artist: lib.tracks[0].artist, tracks: lib.tracks.slice(0,3) })`,
  reorder: `V.openReorderSheet((await lib2.listPlaylists())[0] || await lib2.createPlaylist('t'))`,
  lyricsSheet: `L.openLyricsSheet(lib.tracks[0])`,
  paste: `L.openPasteSheet(lib.tracks[0])`,
  byLine: `L.openByLineSheet(lib.tracks[0])`,
  sync: `L.openSyncScreen(lib.tracks[0])`,
};
const reached = [];
const unreached = [];
for (const [name, expr] of Object.entries(openers)) {
  await close();
  const ok = await page.evaluate(async (src) => {
    try {
      const V = await import('./js/views.js');
      const L = await import('./js/lyrics-ui.js');
      const lib = (await import('./js/library.js')).lib;
      const lib2 = await import('./js/library.js');
      const t = (k) => k;
      // eslint-disable-next-line no-new-func
      await new Function('V', 'L', 'lib', 'lib2', 't', `return (async () => { ${src} })()`)(V, L, lib, lib2, t);
      return true;
    } catch (e) { return String(e && e.message || e).slice(0, 120); }
  }, expr);
  await wait(420);
  if (ok === true) { reached.push(name); await record('sheet:' + name); }
  else unreached.push(name + ' -> ' + ok);
}
await close();

// ---------- sheets that live in main.js, reached by their real buttons ----------
await page.evaluate(() => { location.hash = '#/settings'; });
await wait(1000);
const clicks = {
  addMusic: { route: '#/library', sel: '[data-act="import-menu"]' },
  crashLog: { route: '#/settings', sel: '[data-act="crash-log"]' },
};
for (const [name, { route, sel }] of Object.entries(clicks)) {
  await page.evaluate((r) => { location.hash = r; }, route);
  await wait(900);
  const hit = await page.evaluate((s) => {
    const el = document.querySelector(s);
    if (!el) return false;
    el.click();
    return true;
  }, sel);
  await wait(600);
  if (hit) { reached.push(name); await record('click:' + name); } else unreached.push(name + ' -> no ' + sel);
  await close();
}

// ---------- the album / artist / genre / folder / playlist / stats screens ----------
const renders = {
  album: `V.renderAlbum(lib.tracks[0].albumKey || lib.tracks[0].album)`,
  artist: `V.renderArtist(lib.tracks[0].artistKey || lib.tracks[0].artist)`,
  genre: `V.renderGenre((lib.tracks[0].genre || ''))`,
  stats: `V.renderStats()`,
  recap: `V.renderRecap()`,
};
for (const [name, expr] of Object.entries(renders)) {
  const ok = await page.evaluate(async (src) => {
    try {
      const V = await import('./js/views.js');
      const lib = (await import('./js/library.js')).lib;
      await new Function('V', 'lib', `return (async () => { ${src} })()`)(V, lib);
      return true;
    } catch (e) { return String(e && e.message || e).slice(0, 120); }
  }, expr);
  await wait(700);
  if (ok === true) { reached.push(name); await record('view:' + name); } else unreached.push(name + ' -> ' + ok);
}

await browser.close();
server.close();

console.log('screens opened: ' + reached.length + ' (' + reached.join(', ') + ')');
if (unreached.length) console.log('NOT opened (so NOT checked):\n  ' + unreached.join('\n  '));
if (found.size) {
  console.log('\nlatin text still on screen in the arabic app:');
  for (const [text, where] of found) console.log('  ' + text + '   [' + [...where].join(', ') + ']');
  process.exit(1);
}
console.log('i18n screens: no latin text in ' + reached.length + ' screens, sheets and dialogs');
