import test from 'node:test';
import assert from 'node:assert/strict';

const { trimEntries, isEvidence } = await import('../../js/diag.js');

// The record the app keeps about itself is bounded at 160 lines. On the phone, a toast
// fired and the line saying which failure it was had already been pushed out by later
// lines before anyone opened Device check. These tests hold the rule that stops that:
// evidence keeps its own slice, and nothing is reordered.

const pause = (i) => ({ kind: 'playback', action: 'pause', pos: i });
const resume = (i) => ({ kind: 'playback', action: 'resume', pos: i });
const tail = (ok) => ({ kind: 'playback', action: 'tail', ok, error: ok ? '' : 'stale' });
const failed = () => ({ kind: 'playback', action: 'queue-failed', tries: 3 });
const jsError = () => ({ kind: 'error', message: 'x' });

test('a record under the cap is left exactly as it was', () => {
  const list = [tail(false), pause(1), pause(2)];
  assert.deepEqual(trimEntries(list), list);
});

test('the tail line survives a hundred later pauses', () => {
  const list = [tail(false)];
  for (let i = 0; i < 400; i++) list.push(pause(i));
  const kept = trimEntries(list, 160);
  assert.equal(kept.length, 160, 'the cap still holds');
  assert.equal(kept.filter((e) => e.action === 'tail').length, 1, 'the evidence is still there');
  assert.equal(kept[0].action, 'tail', 'and in the place it arrived in');
});

test('more evidence than the reserved slice keeps the newest of it', () => {
  const list = [];
  for (let i = 0; i < 100; i++) list.push(tail(i === 99));
  for (let i = 0; i < 400; i++) list.push(resume(i));
  const kept = trimEntries(list, 160, 40);
  const tails = kept.filter((e) => e.action === 'tail');
  assert.equal(tails.length, 40, 'exactly the reserved slice');
  assert.equal(tails[tails.length - 1].ok, true, 'the newest tail line is among them');
  assert.equal(kept.length, 160);
});

test('a js error and a failed push both count as evidence', () => {
  assert.equal(isEvidence(jsError()), true);
  assert.equal(isEvidence(failed()), true);
  assert.equal(isEvidence(pause(1)), false);
  assert.equal(isEvidence({ kind: 'selfcheck' }), false);
  assert.equal(isEvidence(null), false);
});

test('the cap is never exceeded even when everything is evidence', () => {
  const list = [];
  for (let i = 0; i < 300; i++) list.push(failed());
  const kept = trimEntries(list, 160, 40);
  assert.equal(kept.length, 160);
  assert.equal(kept.every((e) => e.action === 'queue-failed'), true);
});

test('order is the order things happened in, not the order they were kept', () => {
  const list = [pause(0), tail(false), pause(1)];
  for (let i = 0; i < 400; i++) list.push(resume(i));
  const kept = trimEntries(list, 160);
  const where = kept.map((e) => list.indexOf(e));
  assert.deepEqual(where, where.slice().sort((a, b) => a - b), 'kept lines are in arrival order');
  assert.equal(kept[0].action, 'tail', 'the evidence outlives the pauses around it');
  assert.equal(kept.some((e) => e.action === 'tail'), true);
});
