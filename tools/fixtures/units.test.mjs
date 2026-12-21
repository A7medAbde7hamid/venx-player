import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// Positions cross the bridge in seconds; the plugin multiplies by 1000 to reach the
// milliseconds the player wants. One caller converted first, so the phone was asked to
// start a thousand times further in than the track had played: it clamped to the end,
// ended, and moved to the next item. This guards the convention at the call sites, which
// is the only place the two sides can disagree.
const src = readFileSync(new URL('../../js/player.js', import.meta.url), 'utf8');

function callArgs(line) {
  const i = line.indexOf('native.setPlaylist(');
  const open = line.indexOf('(', i);
  let depth = 0;
  for (let k = open; k < line.length; k++) {
    if (line[k] === '(') depth++;
    else if (line[k] === ')') { depth--; if (!depth) return line.slice(open + 1, k); }
  }
  return line.slice(open + 1);
}

test('no setPlaylist call converts its position to milliseconds', () => {
  const calls = src.split('\n').filter((l) => l.includes('native.setPlaylist('));
  assert.ok(calls.length >= 4, `expected the queue calls to be found, saw ${calls.length}`);
  for (const line of calls) {
    const args = callArgs(line);
    // the third argument is the position
    const parts = [];
    let depth = 0, cur = '';
    for (const ch of args) {
      if (ch === '(' || ch === '[' || ch === '{') depth++;
      if (ch === ')' || ch === ']' || ch === '}') depth--;
      if (ch === ',' && !depth) { parts.push(cur.trim()); cur = ''; continue; }
      cur += ch;
    }
    parts.push(cur.trim());
    assert.ok(!/\*\s*1000/.test(parts[2] || ''), `position is in seconds: ${line.trim()}`);
  }
});

test('the plugin is the side that converts, once', () => {
  const java = readFileSync(new URL('../../android/app/src/main/java/com/venx/music/VenxMediaPlugin.java', import.meta.url), 'utf8');
  assert.ok(/\(long\)\s*\(position\s*\*\s*1000\)/.test(java), 'the plugin still converts seconds to milliseconds');
});
