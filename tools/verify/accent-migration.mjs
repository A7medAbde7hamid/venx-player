// The accent must come from the cover on an existing install, and a colour he
// picks afterwards must stay picked. Run against a served copy of the app:
//   node tools/verify/accent-migration.mjs http://127.0.0.1:8000/index.html
import puppeteer from 'puppeteer-core';

const url = process.argv[2] || 'http://127.0.0.1:8000/index.html';
const browser = await puppeteer.launch({
  executablePath: '/usr/bin/google-chrome', headless: 'new',
  args: ['--no-sandbox', '--disable-gpu'],
});
const page = await browser.newPage();
await page.setViewport({ width: 390, height: 844, deviceScaleFactor: 2, isMobile: true, hasTouch: true });
const errs = [];
page.on('pageerror', (e) => errs.push('PAGEERROR: ' + e.message));
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const read = () => page.evaluate(async () => {
  const db = await import('./js/db.js');
  const s = await db.getSettings();
  return { accent: s.accent, model: s.accentModel, fromArt: s.accentFromArt, html: document.documentElement.getAttribute('data-accent') };
});

await page.goto(url, { waitUntil: 'networkidle2', timeout: 40000 });
await wait(2000);

// an install that saved a fixed blue under the model before 0.2.121
await page.evaluate(async () => {
  const db = await import('./js/db.js');
  await db.setSettings({ accent: 'blue', accentFromArt: false, accentModel: undefined });
});
await page.reload({ waitUntil: 'networkidle2' });
await wait(2200);
const afterUpgrade = await read();

// after migrating, he picks blue himself; that must survive a reload
await page.evaluate(async () => {
  const db = await import('./js/db.js');
  await db.setSettings({ accent: 'blue' });
});
await page.reload({ waitUntil: 'networkidle2' });
await wait(2200);
const afterChoice = await read();

await browser.close();

const checks = [
  ['stored fixed accent migrates to the cover', afterUpgrade.accent === 'art' && afterUpgrade.model === 2 && afterUpgrade.html === 'art'],
  ['a colour he picks afterwards is kept', afterChoice.accent === 'blue' && afterChoice.html === 'blue'],
  ['no page errors', errs.length === 0],
];
let failed = 0;
for (const [name, ok] of checks) { if (!ok) failed += 1; console.log((ok ? 'ok   ' : 'FAIL ') + name); }
console.log(JSON.stringify({ afterUpgrade, afterChoice, errs }));
process.exit(failed ? 1 : 0);
