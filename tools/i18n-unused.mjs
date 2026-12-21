// Which translation keys nothing reads.
//
// A key can be read without its name appearing anywhere: `t('repeat' + mode)` builds it
// at runtime. So a key is only reported as unused when it is neither used by name nor
// covered by a prefix that some call builds dynamically. That is why this is a report to
// read, not a list to delete.
import { readFileSync, readdirSync } from 'node:fs';

const i18n = readFileSync('js/i18n.js', 'utf8');
const keys = new Set();
for (const m of i18n.matchAll(/^\s{2,}([A-Za-z_][\w]*)\s*:/gm)) keys.add(m[1]);

const files = readdirSync('js').filter((f) => f.endsWith('.js')).map((f) => `js/${f}`).concat(['index.html']);
const used = new Set();
const prefixes = new Set();
const dynamic = [];

for (const file of files) {
  const src = readFileSync(file, 'utf8');
  for (const m of src.matchAll(/\b(?:t|tf|tr|say)\(\s*'([^']+)'/g)) used.add(m[1]);
  for (const m of src.matchAll(/\b(?:t|tf|tr|say)\(\s*`([^`$]*)\$\{/g)) { prefixes.add(m[1]); dynamic.push(`${file}: ${m[0]}`); }
  for (const m of src.matchAll(/\b(?:t|tf|tr|say)\(\s*'([^']*)'\s*\+/g)) { prefixes.add(m[1]); dynamic.push(`${file}: ${m[0]}`); }
  for (const m of src.matchAll(/\b(?:t|tf|tr|say)\(\s*([A-Za-z_$][\w$]*)\s*[,)]/g)) dynamic.push(`${file}: ${m[0]}`);
}

const unused = [...keys].filter((k) => !used.has(k) && ![...prefixes].some((p) => p && k.startsWith(p))).sort();
console.log(`keys defined: ${keys.size}`);
console.log(`used by name: ${used.size}`);
console.log(`dynamic call sites: ${dynamic.length}`);
console.log(`prefixes built at runtime: ${[...prefixes].filter(Boolean).join(', ') || '(none)'}`);
console.log(`unused after allowing for dynamic keys: ${unused.length}`);
if (process.argv.includes('--list')) for (const k of unused) console.log(`  ${k}`);
