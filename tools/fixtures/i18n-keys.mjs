// Every key the app can ask for, in Arabic, must come back Arabic.
//
// The screen dump (i18n-screens.mjs) catches English that is VISIBLE. It cannot catch
// a key that is only ever built at runtime - 'preset_' + id, 'eqPreset_' + k,
// 'ariaAct' + Action - because those strings never appear literally in the source.
// That is how two topbar aria labels sat in English until he heard them read aloud.
// This walks the literal keys plus the three runtime families and fails on any Latin.
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
import { createServer } from 'node:http';
import { readFile, readdir } from 'node:fs/promises';
import { join, extname } from 'node:path';

const root = new URL('../..', import.meta.url).pathname.replace(/\/$/, '');
const TYPES = { '.html':'text/html','.js':'text/javascript','.css':'text/css','.json':'application/json','.svg':'image/svg+xml','.png':'image/png','.webmanifest':'application/manifest+json' };

const keys = new Set();
const call = /\b(?:t|tf|tr)\(\s*'([a-zA-Z][\w.]*)'\s*[,)]/g;
for (const f of await readdir(join(root, 'js'))) {
  if (!f.endsWith('.js') || f === 'i18n.js') continue;
  const src = await readFile(join(root, 'js', f), 'utf8');
  for (const m of src.matchAll(call)) if (!m[1].endsWith('_')) keys.add(m[1]);
}
const html = await readFile(join(root, 'index.html'), 'utf8');
for (const m of html.matchAll(/data-i18n(?:-aria|-label|-placeholder)?="([^"]+)"/g)) keys.add(m[1]);
// the runtime families, with their real ids from the code that builds them
const smart = await readFile(join(root, 'js', 'smart.js'), 'utf8');
for (const m of smart.matchAll(/\{\s*id:\s*'([a-z]+)'/g)) keys.add(`preset_${m[1]}`);
const views = await readFile(join(root, 'js', 'views.js'), 'utf8');
const eqBlock = views.slice(views.indexOf('const EQ_PRESETS'), views.indexOf('const EQ_PRESETS') + 400);
for (const m of eqBlock.matchAll(/^\s{2}([a-z]+):\s*\[/gm)) keys.add(`eqPreset_${m[1]}`);
const main = await readFile(join(root, 'js', 'main.js'), 'utf8');
const actBlock = main.slice(main.indexOf('const ACTION ='), main.indexOf('const ACTION =') + 200);
for (const m of actBlock.matchAll(/([a-zA-Z]+):\s*'/g)) keys.add(`ariaAct${m[1].charAt(0).toUpperCase()}${m[1].slice(1)}`);

const server = createServer(async (req, res) => {
  const u = decodeURIComponent((req.url || '/').split('?')[0]);
  const f = join(root, u === '/' ? 'index.html' : u);
  try { const b = await readFile(f); res.writeHead(200, { 'content-type': TYPES[extname(f)] || 'application/octet-stream' }); res.end(b); }
  catch { res.writeHead(404).end('nf'); }
});
await new Promise((r) => server.listen(0, '127.0.0.1', r));
const base = `http://127.0.0.1:${server.address().port}/`;
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox'] });
const page = await browser.newPage();
await page.goto(base, { waitUntil: 'networkidle2', timeout: 60000 });
await new Promise((r) => setTimeout(r, 2000));
const bad = await page.evaluate(async (list) => {
  const M = await import('./js/i18n.js');
  // names, formats and product names stay as they are; everything else must be Arabic
  const PROPER = /Venx|Google|iTunes|YouTube|Spotify|WhatsApp|Telegram|Android|Music|Music\/Venx|WAV|MP3|FLAC|AAC|OGG|M4A|lrc|ID3|QR|Wi-Fi|SD|USB|Undo|mediaRows|withCover/g;
  const out = [];
  for (const k of list) {
    let v = '';
    try { v = M.t(k); } catch { continue; }
    if (typeof v !== 'string' || !v) continue;
    const bare = v.replace(/<[^>]*>/g, '').replace(/\{[^}]*\}/g, '').replace(PROPER, '').replace(/^https?:\/\/.*$/, '');
    if (/[A-Za-z]{2,}/.test(bare)) out.push([k, v]);
  }
  return out;
}, [...keys]);
// the other direction: in English mode nothing may come back Arabic. Same class of
// bug as the first, just reversed - a string typed straight into the code in the wrong
// language, which is how the lyrics empty state sat in Arabic on an English screen.
await page.evaluate(async () => { const { getSettings, setSettings } = await import('./js/db.js'); const st = await getSettings(); await setSettings({ ...st, lang: 'en', langChosen: true }); }).catch(() => {});
await page.reload({ waitUntil: 'networkidle2', timeout: 60000 });
await new Promise((r) => setTimeout(r, 1800));
const arabic = await page.evaluate(async (list) => {
  const M = await import('./js/i18n.js');
  const out = [];
  for (const k of list) {
    let v = '';
    try { v = M.t(k); } catch { continue; }
    if (typeof v === 'string' && /[\u0600-\u06FF]/.test(v)) out.push([k, v]);
  }
  return out;
}, [...keys]);
if (arabic.length) {
  console.log(`i18n keys: ${arabic.length} of ${keys.size} come back Arabic in English`);
  for (const [k, v] of arabic) console.log(`  ${k}: ${v}`);
  process.exit(1);
}
await browser.close();
server.close();
if (bad.length) {
  console.log(`i18n keys: ${bad.length} of ${keys.size} come back English in Arabic`);
  for (const [k, v] of bad) console.log(`  ${k}: ${v}`);
  process.exit(1);
}
console.log(`i18n keys: all ${keys.size} keys, including the runtime families, come back in the language that is set - Arabic in Arabic, English in English`);
