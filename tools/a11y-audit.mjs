// A static pass over the controls: which ones have no accessible name.
//
// It cannot replace a screen reader, and it does not claim to. What it can do is find
// the case that matters most and is entirely mechanical: a button whose only child is
// an icon, with no aria-label, so a screen reader announces "button" and nothing else.
import { readFileSync, readdirSync } from 'node:fs';

const files = ['index.html', ...readdirSync('js').filter((f) => f.endsWith('.js')).map((f) => `js/${f}`)];
const found = [];

for (const file of files) {
  const src = readFileSync(file, 'utf8');
  const re = /<button\b([^>]*)>([\s\S]*?)<\/button>/g;
  let m;
  while ((m = re.exec(src))) {
    const attrs = m[1];
    const inner = m[2];
    if (/aria-label\s*=/.test(attrs) || /aria-labelledby\s*=/.test(attrs)) continue;
    const text = inner
      .replace(/<svg[\s\S]*?<\/svg>/g, '')
      .replace(/<[^>]+>/g, '')
      .replace(/\$\{[^}]*\}/g, 'X')
      .replace(/\s+/g, ' ')
      .trim();
    const hasInterpolatedText = /\$\{[^}]*\}/.test(inner.replace(/<svg[\s\S]*?<\/svg>/g, ''));
    if (text.length > 0 || hasInterpolatedText) continue;
    const line = src.slice(0, m.index).split('\n').length;
    found.push({ file, line, snippet: m[0].slice(0, 90).replace(/\s+/g, ' ') });
  }
}

console.log(`icon-only buttons with no accessible name: ${found.length}`);
for (const f of found) console.log(`  ${f.file}:${f.line}  ${f.snippet}`);
process.exitCode = found.length ? 1 : 0;
