// The fade at a join is a curve, so it can be checked without a phone. The page
// and the Android service draw the same curve; this pins the numbers both use.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const src = readFileSync(join(here, '../../js/player.js'), 'utf8');
const start = src.indexOf('export function fadeCurve');
if (start < 0) { console.log('fadeCurve not found in player.js'); process.exit(1); }
const body = src.slice(start, src.indexOf('\n}\n', start) + 3).replace('export ', '');
const fadeCurve = new Function(body + ';return fadeCurve;')();

const near = (a, b) => Math.abs(a - b) < 1e-9;
let bad = 0;
const check = (label, got, want) => {
  const ok = near(got, want);
  if (!ok) { bad++; console.log(`FAIL ${label}: got ${got}, want ${want}`); }
};

// off is off: no fade, full level, at any position
check('off start', fadeCurve({ pos: 0, dur: 200, ms: 0 }), 1);
check('off end', fadeCurve({ pos: 199.9, dur: 200, ms: 0 }), 1);

// the middle of a track is never touched
check('middle', fadeCurve({ pos: 100, dur: 200, ms: 4000, since: 999999 }), 1);

// down over the last 4 s, and nothing before that
check('4s left of 4s', fadeCurve({ pos: 196, dur: 200, ms: 4000, since: 999999 }), 1);
check('2s left of 4s', fadeCurve({ pos: 198, dur: 200, ms: 4000, since: 999999 }), 0.5);
check('at the very end', fadeCurve({ pos: 200, dur: 200, ms: 4000, since: 999999 }), 0);
check('just before the window', fadeCurve({ pos: 195.5, dur: 200, ms: 4000, since: 999999 }), 1);

// up over the first 4 s of the next one
check('at the start', fadeCurve({ pos: 0, dur: 200, ms: 4000, since: 0 }), 0);
check('1s in', fadeCurve({ pos: 1, dur: 200, ms: 4000, since: 1000 }), 0.25);
check('past the window', fadeCurve({ pos: 5, dur: 200, ms: 4000, since: 5000 }), 1);

// a track shorter than the fade is never above its own length: it eases out
// from the first second rather than jumping
check('short track', fadeCurve({ pos: 1, dur: 2, ms: 4000, since: 999999 }), 0.25);

// both windows at once take the lower of the two, so nothing jumps
check('both windows', fadeCurve({ pos: 1, dur: 2, ms: 4000, since: 1000 }), 0.25);

// a missing duration cannot fade out, but still fades in
check('no duration', fadeCurve({ pos: 0, dur: 0, ms: 4000, since: 2000 }), 0.5);

console.log(bad ? `${bad} fade checks failed` : '12 fade checks passed');
process.exit(bad ? 1 : 0);
