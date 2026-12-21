// Which exported names nothing imports.
//
// A static search is not proof: a module can be imported with `import * as`, a symbol can
// be reached through a namespace object, or a test can import it. This script looks for
// all three, and prints what is left so a person can decide. It does not delete anything.
import { readFileSync, readdirSync, existsSync } from 'node:fs';

const modules = readdirSync('js').filter((f) => f.endsWith('.js'));
const sources = new Map();
for (const f of modules) sources.set(`js/${f}`, readFileSync(`js/${f}`, 'utf8'));
for (const f of readdirSync('tools/fixtures')) {
  if (f.endsWith('.mjs')) sources.set(`tools/fixtures/${f}`, readFileSync(`tools/fixtures/${f}`, 'utf8'));
}
if (existsSync('index.html')) sources.set('index.html', readFileSync('index.html', 'utf8'));
for (const f of ['android/app/src/main/assets/public/js', 'www/js']) {
  // the packaged copies are generated from js/, never edited, so they are not readers
}

const namespaces = [];
for (const [file, src] of sources) {
  for (const m of src.matchAll(/import \* as (\w+) from '([^']+)'/g)) namespaces.push({ file, ns: m[1] });
}

const report = [];
for (const f of modules) {
  const path = `js/${f}`;
  const src = sources.get(path);
  const exported = new Set();
  for (const m of src.matchAll(/export (?:async )?function (\w+)/g)) exported.add(m[1]);
  for (const m of src.matchAll(/export (?:const|let|var) (\w+)/g)) exported.add(m[1]);
  for (const m of src.matchAll(/export class (\w+)/g)) exported.add(m[1]);
  for (const name of exported) {
    let used = false;
    for (const [other, text] of sources) {
      if (other === path) continue;
      if (new RegExp(`\\b${name}\\b`).test(text)) { used = true; break; }
    }
    if (!used) report.push({ path, name });
  }
}

console.log(`exports nothing else names: ${report.length}`);
for (const r of report) console.log(`  ${r.path}: ${r.name}`);
