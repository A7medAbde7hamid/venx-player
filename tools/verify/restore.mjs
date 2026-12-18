// Restore flow at phone size: a valid backup must apply after the person
// confirms, an unrelated file must be refused, and neither may half-write.
// Usage: node tools/verify/restore.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
import { writeFileSync } from 'node:fs';

const url = process.argv[2];
const out = { url, steps: [], errs: [] };
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

try {
  await page.goto(url + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
  await page.waitForSelector('.track', { timeout: 20000 });
  await wait(600);

  const backup = await page.evaluate(async () => {
    const { exportLibrary, lib } = await import('./js/library.js');
    const data = await exportLibrary();
    data.tracks[0].title = 'Restored title';
    data.playlists = [{ name: 'Restore fixture list', trackKeys: [data.tracks[0].key] }];
    return { data, key: data.tracks[0].key };
  });
  writeFileSync('/tmp/venx-restore-valid.json', JSON.stringify(backup.data));
  writeFileSync('/tmp/venx-restore-foreign.json', JSON.stringify({ app: 'something-else', version: 1, tracks: [{ key: 'x', title: 'x' }] }));

  const runRestore = async (file, label) => {
    const chooser = page.waitForFileChooser({ timeout: 8000 });
    await page.evaluate(() => { location.hash = '#/settings'; });
    await wait(500);
    await page.evaluate(() => document.querySelector('[data-act="restore"]').click());
    const fc = await chooser;
    await fc.accept([file]);
    let confirmed = false;
    try {
      await page.waitForSelector('#restoreYes', { timeout: 6000 });
      await page.click('#restoreYes');
      confirmed = true;
    } catch { /* refused before the confirmation, as intended */ }
    await wait(1200);
    const state = await page.evaluate(async (key) => {
      const { lib } = await import('./js/library.js');
      const { db } = await import('./js/db.js');
      const row = lib.tracks.find((t) => (t.relPath || t.name) === key);
      return { title: row?.title ?? null, playlists: (await db.getAll('playlists')).map((p) => p.name) };
    }, backup.key);
    out.steps.push({ label, confirmed, ...state });
    return { confirmed, ...state };
  };

  const after = await runRestore('/tmp/venx-restore-valid.json', 'valid backup');
  out.steps.push({ check: 'confirmation sheet was shown', ok: after.confirmed === true });
  out.steps.push({ check: 'confirmed restore applied the title', ok: after.title === 'Restored title' });
  out.steps.push({ check: 'confirmed restore added the playlist', ok: after.playlists.includes('Restore fixture list') });

  const foreign = await runRestore('/tmp/venx-restore-foreign.json', 'foreign file');
  out.steps.push({ check: 'foreign file was refused', ok: foreign.confirmed === false });
  out.steps.push({ check: 'foreign file changed nothing', ok: foreign.title === 'Restored title' && foreign.playlists.length === after.playlists.length });
  out.steps.push({ check: 'reload keeps restored playlist', ok: await (async () => {
    await page.reload({ waitUntil: 'networkidle2' });
    await wait(1200);
    return page.evaluate(async () => (await (await import('./js/db.js')).db.getAll('playlists')).some((p) => p.name === 'Restore fixture list'));
  })() });
} catch (e) {
  out.errs.push('SCRIPT: ' + e.message);
}
out.ok = out.errs.length === 0 && out.steps.every((s) => s.ok !== false);
console.log(JSON.stringify(out, null, 2));
await browser.close();
