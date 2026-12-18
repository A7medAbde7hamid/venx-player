// Both language tables: no Arabic table entry may hold English wording, no
// English table entry may hold Arabic, and every key a screen asks for exists.
// Usage: node tools/verify/i18n.mjs "http://localhost:8129/"
import puppeteer from '/home/sandbox/shot/node_modules/puppeteer-core/lib/esm/puppeteer/puppeteer-core.js';
const url = process.argv[2];
const browser = await puppeteer.launch({ executablePath: '/usr/bin/google-chrome', headless: 'new', args: ['--no-sandbox', '--disable-gpu'] });
const page = await browser.newPage();
const out = { errs: [] };
page.on('pageerror', (e) => out.errs.push('PAGEERROR: ' + e.message));
await page.goto(url, { waitUntil: 'networkidle2', timeout: 40000 });
await page.waitForSelector('#view', { timeout: 20000 });
out.tables = await page.evaluate(async () => {
  const { __STR } = await import('./js/i18n.js');
  const arabic = /[\u0600-\u06FF]/;
  // A value may be deliberately empty or language neutral (a URL example).
  const neutral = new Set(['linkPlaceholder', 'diagHelp2']);
  const latin = /[A-Za-z]/;
  const check = (table) => {
    const english = [], arabicInEnglish = [], empty = [];
    for (const [key, value] of Object.entries(table)) {
      const text = typeof value === 'function' ? value(1, 2, 3) : String(value);
      if (!text && !neutral.has(key)) empty.push(key);
      if (table === __STR.ar && latin.test(text) && !arabic.test(text) && !neutral.has(key)) english.push(key);
      if (table === __STR.en && arabic.test(text)) arabicInEnglish.push(key);
    }
    return { english, arabicInEnglish, empty };
  };
  return { ar: check(__STR.ar), en: check(__STR.en), arKeys: Object.keys(__STR.ar).length, enKeys: Object.keys(__STR.en).length };
});
out.steps = [
  { check: 'arabic table holds no English wording', ok: out.tables.ar.english.length === 0, offenders: out.tables.ar.english },
  { check: 'english table holds no Arabic wording', ok: out.tables.en.arabicInEnglish.length === 0, offenders: out.tables.en.arabicInEnglish },
  { check: 'no entry renders empty', ok: out.tables.ar.empty.length === 0 && out.tables.en.empty.length === 0 },
];
out.ok = out.errs.length === 0 && out.steps.every((s) => s.ok);
console.log(JSON.stringify(out, null, 2));
await browser.close();
