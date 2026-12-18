// Every word on a screen comes from the language tables. This loads the real
// table file with no browser and fails if an Arabic entry holds English
// wording, an English entry holds Arabic, or an entry renders empty.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
let src = readFileSync(join(here, '../../js/i18n.js'), 'utf8');
src = src.replace(/^import .*$/m, 'const getSettings = async () => ({ lang: "en" }); const setSettings = async () => {};');
src = src.replace(/export (const|function|async function|let)/g, '$1');
const { STR } = new Function(src + '\n;return { STR };')();

const arabic = /[\u0600-\u06FF]/;
const latin = /[A-Za-z]/;
const neutral = new Set(['linkPlaceholder', 'diagHelp2']);   // a URL example, and a reserved blank line
const render = (v) => (typeof v === 'function' ? v(1, 2, 3) : String(v));
let bad = 0;
for (const [key, value] of Object.entries(STR.ar)) {
  const text = render(value);
  if (neutral.has(key)) continue;
  if (!text) { bad++; console.log('empty ar.' + key); }
  else if (latin.test(text) && !arabic.test(text)) { bad++; console.log('english in ar.' + key + ': ' + text.slice(0, 60)); }
}
for (const [key, value] of Object.entries(STR.en)) {
  const text = render(value);
  if (arabic.test(text)) { bad++; console.log('arabic in en.' + key + ': ' + text.slice(0, 60)); }
}
console.log(Object.keys(STR.ar).length + ' Arabic entries, ' + Object.keys(STR.en).length + ' English entries, ' + bad + ' wrong');
process.exit(bad ? 1 : 0);
