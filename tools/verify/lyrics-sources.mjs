// Lyrics must not stop at the first miss: several providers are tried in order,
// the record says which one answered, and nothing is invented when all fail.
// Usage: node tools/verify/lyrics-sources.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
const out = { errs: [], steps: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const step = (name, detail) => out.steps.push({ name, ...detail });
await page.goto(url + '?demo=1', { waitUntil: 'domcontentloaded', timeout: 40000 });
await page.waitForSelector('.track', { timeout: 20000 });

const find = (title, artist) => page.evaluate(async ([ti, ar]) => {
  const { ensureLyrics } = await import('./js/lyrics.js');
  const lib = await import('./js/library.js');
  const track = { ...lib.lib.tracks[0], id: `test_${ti}_${ar}`.replace(/\s+/g, '_'), title: ti, artist: ar, duration: 200 };
  const rec = await ensureLyrics(track, { force: true });
  return {
    state: rec?.state, source: rec?.source,
    lines: rec?.lines?.length || 0,
    chars: (rec?.plain || '').length,
    head: (rec?.plain || '').split('\n').slice(0, 2).join(' / ').slice(0, 90),
  };
}, [title, artist]);

try {
  const latin = await find('Yellow', 'Coldplay');
  step('latin song', { ...latin, pass: ['synced', 'plain'].includes(latin.state) && (latin.lines > 0 || latin.chars > 40) });

  const junkArtist = await find('Yellow', '');
  step('missing artist', { ...junkArtist, pass: junkArtist.state === 'notfound', note: 'a title alone must not be presented as this song' });

  const arabic = await find('تملي معاك', 'عمرو دياب');
  step('arabic song', { ...arabic, pass: ['synced', 'plain', 'notfound'].includes(arabic.state), note: 'notfound is honest when no provider has it' });

  const nonsense = await find('zzqx nonexistent song', 'nobody at all');
  step('nothing anywhere', { ...nonsense, pass: nonsense.state === 'notfound' || nonsense.chars === 0 });

  // the cached record answers the second time without a request
  const cached = await page.evaluate(async () => {
    const { ensureLyrics } = await import('./js/lyrics.js');
    const lib = await import('./js/library.js');
    const track = { ...lib.lib.tracks[0], id: 'test_Yellow_Coldplay', title: 'Yellow', artist: 'Coldplay', duration: 200 };
    const t0 = performance.now();
    const rec = await ensureLyrics(track);
    return { ms: Math.round(performance.now() - t0), state: rec?.state, source: rec?.source };
  });
  step('cache', { ...cached, pass: ['synced', 'plain'].includes(cached.state) && cached.ms < 1500 });
} catch (e) { out.errs.push('SCRIPT: ' + e.message); }
out.ok = out.errs.length === 0 && out.steps.length > 0 && out.steps.every((s) => s.pass);
console.log(JSON.stringify(out, null, 2));
await browser.close();
