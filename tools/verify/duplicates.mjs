// Duplicate review: groups, explicit keep choice, library-only removal, Undo,
// and a removal that stays removed after a reload. Phone size.
// Usage: node tools/verify/duplicates.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';

const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 3, isMobile: true, hasTouch: true });
const out = { steps: [], errs: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

try {
  await page.goto(url + '?demo=1', { waitUntil: 'networkidle2', timeout: 40000 });
  await page.waitForSelector('.track', { timeout: 20000 });
  // Three copies of one song, plus two tracks that share a title but differ in
  // length: those must not be offered as duplicates.
  out.seeded = await page.evaluate(async () => {
    const { db } = await import('./js/db.js');
    const row = (id, title, artist, duration, size, relPath) => ({
      id, fp: `fp_${id}`, name: `${title}.mp3`, relPath, folder: relPath.split('/')[0],
      title, artist, album: 'Fixture', albumArtist: artist, duration, size, mtime: 0,
      src: 'input', sourceId: 'src_fixture', added: Date.now(), playedAt: 0, playCount: 0, fav: false,
      albumKey: `${artist}||fixture`.toLowerCase(), artistKey: artist.toLowerCase(),
      hay: `${title} ${artist} fixture`.toLowerCase(),
    });
    await db.bulkPut('tracks', [
      row('dup_a', 'Same Song', 'Mira', 200, 4000000, 'Music/Album/Same Song.mp3'),
      row('dup_b', 'Same Song', 'Mira', 200, 3900000, 'Music/Old/Same Song.mp3'),
      row('dup_c', 'Same Song', 'Mira', 200, 4100000, 'Download/Same Song.mp3'),
      row('keep_a', 'Same Song', 'Mira', 260, 5000000, 'Music/Live/Same Song.mp3'),
      row('keep_b', 'Same Song (Remix)', 'Mira', 200, 4200000, 'Music/Remix/Same Song.mp3'),
    ]);
    return true;
  });
  await page.reload({ waitUntil: 'networkidle2' });
  await wait(1600);

  await page.evaluate(() => { location.hash = '#/settings'; });
  await wait(800);
  out.rowCount = await page.evaluate(() => document.querySelector('[data-act="duplicates"] .set-row-end')?.textContent?.trim() || '');
  await page.evaluate(() => document.querySelector('[data-act="duplicates"]').click());
  await wait(900);
  out.groups = await page.evaluate(() => [...document.querySelectorAll('.dup-group')].map((g) => ({
    title: g.querySelector('.dup-head b')?.textContent,
    copies: [...g.querySelectorAll('.dup-copy')].map((c) => ({
      title: c.querySelector('b')?.textContent,
      detail: c.querySelector('.dup-copy-text span')?.textContent,
      checked: c.querySelector('input')?.checked,
    })),
  })));
  await page.screenshot({ path: '/downloads/venx-duplicates-review.png' });

  // Choose the second copy to keep, then remove the rest.
  await page.evaluate(() => {
    const group = document.querySelector('.dup-group');
    const radios = group.querySelectorAll('input[type="radio"]');
    radios[1].checked = true;
    radios[1].dispatchEvent(new Event('change', { bubbles: true }));
  });
  await wait(200);
  await page.evaluate(() => document.querySelector('[data-dup-apply="0"]').click());
  await wait(1200);
  out.afterRemove = await page.evaluate(async () => {
    const { db, getMeta } = await import('./js/db.js');
    const { lib } = await import('./js/library.js');
    const hidden = await getMeta('hiddenFps', []);
    return {
      sameSong: lib.tracks.filter((t) => t.title === 'Same Song').map((t) => t.id),
      hidden: hidden.length,
      toast: document.querySelector('#toast .toast-msg')?.textContent || '',
      undo: !!document.querySelector('#toast .toast-act'),
    };
  });
  await page.screenshot({ path: '/downloads/venx-duplicates-undo.png' });

  // Undo from the toast.
  await page.evaluate(() => document.querySelector('#toast .toast-act')?.click());
  await wait(1200);
  out.afterUndo = await page.evaluate(async () => {
    const { getMeta } = await import('./js/db.js');
    const { lib } = await import('./js/library.js');
    return { sameSong: lib.tracks.filter((t) => t.title === 'Same Song').map((t) => t.id), hidden: (await getMeta('hiddenFps', [])).length };
  });

  // Remove again, reload, and confirm it stays gone.
  await page.evaluate(() => { location.hash = '#/settings'; });
  await wait(700);
  await page.evaluate(() => document.querySelector('[data-act="duplicates"]').click());
  await wait(800);
  await page.evaluate(() => document.querySelector('[data-dup-apply="0"]').click());
  await wait(1200);
  await page.reload({ waitUntil: 'networkidle2' });
  await wait(1600);
  out.afterReload = await page.evaluate(async () => {
    const { lib } = await import('./js/library.js');
    const { getMeta } = await import('./js/db.js');
    return { sameSong: lib.tracks.filter((t) => t.title === 'Same Song').map((t) => t.id), hidden: (await getMeta('hiddenFps', [])).length };
  });
  out.checks = {
    groupsOnlyRealCopies: out.groups.length === 1 && out.groups[0].copies.length === 3,
    distinctTracksKept: !out.groups.some((g) => g.copies.some((c) => /Remix|Live/.test(c.title))),
    defaultKeepChosen: out.groups[0]?.copies.filter((c) => c.checked).length === 1,
    removedFromLibraryOnly: out.afterRemove.sameSong.length === 2 && out.afterRemove.sameSong.includes('dup_b') && !out.afterRemove.sameSong.includes('dup_a') && !out.afterRemove.sameSong.includes('dup_c'),
    hiddenRecorded: out.afterRemove.hidden === 2,
    undoOffered: out.afterRemove.undo,
    undoRestored: out.afterUndo.sameSong.length === 4 && out.afterUndo.hidden === 0,
    staysRemovedAfterReload: out.afterReload.sameSong.length === 2 && out.afterReload.hidden === 2,
  };
} catch (e) { out.errs.push('SCRIPT: ' + e.message); }
out.ok = out.errs.length === 0 && Object.values(out.checks || {}).every(Boolean);
console.log(JSON.stringify(out, null, 2));
await browser.close();
