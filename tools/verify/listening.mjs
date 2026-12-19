// Listening figures must come from measured playback: a skip is not a play, a
// seek is not listening, a pause is not listening, one start is one play even
// when several screens ask for it, and the total is never the library's length.
// Usage: node tools/verify/listening.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { errs: [], steps: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const step = (name, detail) => out.steps.push({ name, ...detail });

await page.goto(url + '?demo=1', { waitUntil: 'domcontentloaded', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });

// A controllable player: the clock and the position are ours, so a 40-second
// listen takes a moment and every scenario is exact.
await page.evaluate(() => {
  const a = document.querySelector('#audio');
  window.__pos = 0;
  window.__now = 1700000000000;
  Object.defineProperty(a, 'currentTime', { configurable: true, get: () => window.__pos, set: () => {} });
  Object.defineProperty(a, 'duration', { configurable: true, get: () => 180 });
  Date.now = () => window.__now;
});
const start = (i) => page.evaluate(async (n) => {
  const lib = await import('./js/library.js');
  const pl = await import('./js/player.js');
  const { bus } = await import('./js/ui.js');
  const a = document.querySelector('#audio');
  const track = lib.lib.tracks[n];
  pl.player.queue = [track]; pl.player.index = n; pl.player.current = track;
  bus.emit('track', track);
  a.dispatchEvent(new Event('play'));
  return track.id;
}, i);
const tick = (seconds) => page.evaluate((s) => {
  const a = document.querySelector('#audio');
  for (let i = 0; i < s; i += 1) { window.__now += 1000; window.__pos += 1; a.dispatchEvent(new Event('timeupdate')); }
}, seconds);
const jump = (to) => page.evaluate((p) => {
  const a = document.querySelector('#audio');
  window.__now += 1000; window.__pos = p; a.dispatchEvent(new Event('timeupdate'));
}, to);
const press = (kind) => page.evaluate((k) => document.querySelector('#audio').dispatchEvent(new Event(k)), kind);
const read = (id) => page.evaluate(async (i) => {
  const lib = await import('./js/library.js');
  const t = lib.lib.tracks.find((x) => x.id === i) || {};
  return { listenMs: t.listenMs || 0, playCount: t.playCount || 0 };
}, id);

try {
  // 1. A skipped track: three seconds, then the next song.
  const a = await start(0);
  await tick(3);
  const b = await start(1);
  await wait(400);
  const skipped = await read(a);
  step('skip', { ...skipped, pass: skipped.playCount === 0 && skipped.listenMs >= 2000 && skipped.listenMs < 4000 });

  // 2. A full listen, with the same start announced three more times.
  await tick(35);
  await page.evaluate(async (id) => {
    const lib = await import('./js/library.js');
    const { bus } = await import('./js/ui.js');
    const track = lib.lib.tracks.find((x) => x.id === id);
    bus.emit('track', track); bus.emit('track', track); bus.emit('track', track);
  }, b);
  await tick(5);
  await wait(400);
  const full = await read(b);
  step('full play', { ...full, pass: full.playCount === 1 && full.listenMs >= 30000 && full.listenMs < 45000 });

  // 3. A seek forward is not listening.
  await jump(175);
  await tick(2);
  const afterSeek = await read(b);
  step('seek', { ...afterSeek, added: afterSeek.listenMs - full.listenMs, pass: afterSeek.listenMs - full.listenMs < 3000 });

  // 4. A pause is not listening either. The pause flushes what was really
  // played, so the baseline is taken after it.
  await press('pause');
  await wait(300);
  const atPause = await read(b);
  await tick(12);
  const paused = await read(b);
  step('pause', { ...paused, added: paused.listenMs - atPause.listenMs, pass: paused.listenMs - atPause.listenMs === 0 });

  // 5. Resume counts again.
  await press('play');
  await tick(9);
  await press('pause');
  await wait(400);
  const resumed = await read(b);
  step('resume', { ...resumed, added: resumed.listenMs - paused.listenMs, pass: resumed.listenMs - paused.listenMs > 7000 });

  // 6. What survived a reload, and what the screen reports.
  await page.reload({ waitUntil: 'domcontentloaded' });
  await page.waitForSelector('.track', { timeout: 20000 });
  const after = await page.evaluate(async () => {
    const lib = await import('./js/library.js');
    const st = lib.listeningStats();
    const row = lib.lib.tracks.find((t) => (t.listenMs || 0) > 0);
    return {
      measuredMs: row?.listenMs || 0,
      hours: Number(st.hours.toFixed(4)),
      libraryHours: Number((st.librarySeconds / 3600).toFixed(2)),
      totalPlays: st.totalPlays,
      measured: st.measured,
    };
  });
  step('reload', { ...after, pass: after.measuredMs > 38000 });
  step('stats', { ...after, pass: after.measured && after.hours < after.libraryHours / 2 });

  // 7. The screen says "hours listened" and never claims the library's length.
  await page.evaluate(async () => { const V = await import('./js/views.js'); V.renderStats(); });
  await wait(700);
  const shown = await page.evaluate(() => [...document.querySelectorAll('.stat-tile')].map((t) => t.textContent.replace(/\s+/g, ' ').trim()));
  const notes = await page.evaluate(() => [...document.querySelectorAll('.stat-note')].map((t) => t.textContent.trim()));
  step('screen', { tiles: shown, notes, pass: shown.length === 3 && /listening time/.test(shown[2]) });
  await page.screenshot({ path: '/downloads/venx-stats-measured.png' });

  // 8. Clearing history zeroes every counter and keeps saved reports.
  await page.evaluate(async () => {
    const lib = await import('./js/library.js');
    const { setMeta } = await import('./js/db.js');
    await setMeta('listenReports', [{ month: '2026-11', plays: 40, tracks: 9, listenMs: 7200000, topTracks: [], topArtists: [] }]);
    await lib.clearListeningHistory();
  });
  const cleared = await page.evaluate(async () => {
    const lib = await import('./js/library.js');
    const st = lib.listeningStats();
    const reports = await lib.listenReports();
    return { plays: st.totalPlays, hours: st.hours, reports: reports.length };
  });
  step('clear', { ...cleared, pass: cleared.plays === 0 && cleared.hours === 0 && cleared.reports === 1 });
} catch (e) { out.errs.push('SCRIPT: ' + e.message); }

out.ok = out.errs.length === 0 && out.steps.length > 0 && out.steps.every((s) => s.pass);
console.log(JSON.stringify(out, null, 2));
await browser.close();
