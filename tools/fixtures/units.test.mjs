import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// Positions cross the bridge in seconds; the plugin multiplies by 1000 to reach the
// milliseconds the player wants. One caller converted first, so the phone was asked to
// start a thousand times further in than the track had played: it clamped to the end,
// ended, and moved to the next item. This guards the convention at the call sites, which
// is the only place the two sides can disagree.
const src = readFileSync(new URL('../../js/player.js', import.meta.url), 'utf8');

/** Every call's argument list, read from the whole file rather than line by line: a call
 *  formatted across several lines has to yield the same arguments as a one-line call, or
 *  the guard passes on a call it never actually read. */
export function callsOf(text, name) {
  const out = [];
  let from = 0;
  for (;;) {
    const i = text.indexOf(name, from);
    if (i < 0) break;
    const open = text.indexOf('(', i);
    if (open < 0) break;
    let depth = 0, quote = '';
    let end = -1;
    for (let k = open; k < text.length; k++) {
      const ch = text[k];
      if (quote) {
        if (ch === '\\') { k++; continue; }
        if (ch === quote) quote = '';
        continue;
      }
      if (ch === '"' || ch === "'" || ch === '`') { quote = ch; continue; }
      if (ch === '(' || ch === '[' || ch === '{') depth++;
      else if (ch === ')' || ch === ']' || ch === '}') {
        depth--;
        if (depth === 0) { end = k; break; }
      }
    }
    if (end < 0) break;
    out.push(text.slice(open + 1, end));
    from = end;
  }
  return out;
}

/** The top-level arguments of one argument list. */
export function argsOf(list) {
  const parts = [];
  let depth = 0, quote = '', cur = '';
  for (let k = 0; k < list.length; k++) {
    const ch = list[k];
    if (quote) {
      cur += ch;
      if (ch === '\\') { cur += list[++k] || ''; continue; }
      if (ch === quote) quote = '';
      continue;
    }
    if (ch === '"' || ch === "'" || ch === '`') { quote = ch; cur += ch; continue; }
    if (ch === '(' || ch === '[' || ch === '{') depth++;
    if (ch === ')' || ch === ']' || ch === '}') depth--;
    if (ch === ',' && depth === 0) { parts.push(cur.trim()); cur = ''; continue; }
    cur += ch;
  }
  parts.push(cur.trim());
  return parts;
}

test('no setPlaylist call converts its position to milliseconds', () => {
  const calls = callsOf(src, 'native.setPlaylist(');
  assert.ok(calls.length >= 4, `expected the queue calls to be found, saw ${calls.length}`);
  for (const call of calls) {
    const args = argsOf(call);
    const position = args[2] || '';
    assert.ok(position.length > 0, `the position argument was not read: ${call.slice(0, 60)}`);
    assert.ok(!/\*\s*1000/.test(position), `position is in seconds: ${call.replace(/\s+/g, ' ').slice(0, 80)}`);
  }
});

test('a call split across lines is read as one call, not skipped', () => {
  // The blind spot this guard had: a call formatted over several lines produced no third
  // argument at all when the scan was line-based, and the assertion passed on nothing.
  const sample = `x = await native.setPlaylist(
    player.queue.map(nativeItem),
    player.index,
    Math.round(pos * 1000),
    player._queueGen,
    true
  );`;
  const calls = callsOf(sample, 'native.setPlaylist(');
  assert.equal(calls.length, 1);
  const args = argsOf(calls[0]);
  assert.equal(args.length, 5);
  assert.match(args[2], /\*\s*1000/, 'the conversion in a multi-line call is seen');
});

test('the plugin is the side that converts, once', () => {
  const java = readFileSync(new URL('../../android/app/src/main/java/com/venx/music/VenxMediaPlugin.java', import.meta.url), 'utf8');
  assert.ok(/\(long\)\s*\(position\s*\*\s*1000\)/.test(java), 'the plugin still converts seconds to milliseconds');
});
