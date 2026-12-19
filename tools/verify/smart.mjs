// A smart playlist must hold what its rules say, never the whole library by
// accident, and one Save must create exactly one playlist.
// Usage: node tools/verify/smart.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
const out = { errs: [], steps: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const step = (name, detail) => out.steps.push({ name, ...detail });
await page.goto(url + '?demo=1', { waitUntil: 'domcontentloaded', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });

await page.evaluate(async () => {
  const lib = await import('./js/library.js');
  const { db } = await import('./js/db.js');
  const set = [[0, 'Afro', 2020, 12], [1, 'Afro', 2004, 3], [2, 'Rock', 1995, 9], [3, 'Rock', 2024, 1]];
  for (const [i, genre, year, plays] of set) {
    const t = lib.lib.tracks[i];
    if (!t) continue;
    t.genre = genre; t.year = year; t.playCount = plays; t.added = Date.now() - 2 * 86400000;
    await db.put('tracks', t);
  }
  const last = lib.lib.tracks[4];
  if (last) { last.genre = 'Shaabi'; last.year = 1975; last.playCount = 40; await db.put('tracks', last); }
});
const ev = (rules) => page.evaluate(async (r) => {
  const { evaluate, describe, hasRules } = await import('./js/smart.js');
  const lib = await import('./js/library.js');
  const rows = evaluate(lib.lib.tracks, r);
  return {
    n: rows.length,
    titles: rows.slice(0, 4).map((x) => x.title),
    desc: describe(r),
    hasRules: hasRules(r),
    years: rows.map((x) => Number(x.year)),
    genres: rows.map((x) => String(x.genre || '')),
    plays: rows.map((x) => x.playCount || 0),
    total: lib.lib.tracks.length,
  };
}, rules);

try {
  const afro = await ev({ genre: 'Afro' });
  step('genre subset', { ...afro, pass: afro.n === 2 });
  const years = await ev({ yearMin: 2000, yearMax: 2026 });
  step('year bounds', { ...years, pass: years.n > 0 && years.n < years.total && years.years.every((y) => y >= 2000 && y <= 2026) });
  const plays = await ev({ minPlays: 10 });
  step('play bound', { ...plays, pass: plays.n > 0 && plays.plays.every((p) => p >= 10) });
  const none = await ev({ genre: 'Reggae' });
  step('no match', { ...none, pass: none.n === 0 });
  const empty = await ev({});
  step('empty rules', { ...empty, pass: empty.n === 0 && empty.hasRules === false });
  const combo = await ev({ genre: 'Rock', yearMin: 2000, minPlays: 0 });
  step('combined', { ...combo, pass: combo.n > 0 && combo.genres.every((g) => /rock/i.test(g)) && combo.years.every((y) => y >= 2000) });

  const before = await page.evaluate(async () => (await (await import('./js/db.js')).db.getAll('playlists')).length);
  await page.evaluate(async () => {
    const V = await import('./js/views.js');
    V.openSmartSheet();
    await new Promise((r) => setTimeout(r, 300));
    const g = document.querySelector('#smGenre');
    if (g) g.value = 'Afro';
    document.querySelector('#smYearMin').value = '2000';
    document.querySelector('[data-smart-save]').click();
    await new Promise((r) => setTimeout(r, 500));
    const nameInput = document.querySelector('#nameInput');
    if (nameInput) nameInput.value = 'V1';
    document.querySelector('[data-name-ok]')?.click();
    await new Promise((r) => setTimeout(r, 700));
  });
  await wait(600);
  const made = await page.evaluate(async () => {
    const dbm = await import('./js/db.js');
    const lib = await import('./js/library.js');
    const rows = await dbm.db.getAll('playlists');
    const list = await lib.listPlaylists();
    return rows.map((p) => ({ name: p.name, rules: p.smart, n: (list.find((x) => x.id === p.id)?.trackIds || []).length }));
  });
  step('one save', { before, made, pass: made.length === before + 1 && made.some((p) => p.name === 'V1' && p.n === 2 && p.rules?.genre === 'Afro') });

  await page.reload({ waitUntil: 'domcontentloaded' });
  await page.waitForSelector('.track', { timeout: 20000 });
  const after = await page.evaluate(async () => {
    const lib = await import('./js/library.js');
    const list = await lib.listPlaylists();
    const p = list.find((x) => x.name === 'V1');
    return p ? { rules: p.smart, n: p.trackIds.length } : null;
  });
  step('reload', { ...after, pass: !!after && after.n === 2 && after.rules?.genre === 'Afro' && after.rules?.yearMin === 2000 });
  await page.evaluate(() => { location.hash = '#/library'; });
  await wait(800);
  await page.screenshot({ path: '/downloads/venx-smart-playlist.png' });
} catch (e) { out.errs.push('SCRIPT: ' + e.message); }
out.ok = out.errs.length === 0 && out.steps.length > 0 && out.steps.every((s) => s.pass);
console.log(JSON.stringify(out, null, 2));
await browser.close();
