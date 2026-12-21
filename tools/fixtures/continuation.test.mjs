import test from 'node:test';
import assert from 'node:assert/strict';

const { Continuation } = await import('../../js/continuation.js');

// The shape of the real failure: the phone's acknowledgement can arrive late, and the
// page used to start appending the moment it sent the tail. These three cases are the
// ones that decide whether a segment is played twice.

test('a delayed acknowledgement keeps the page from appending in the meantime', () => {
  const c = new Continuation(4, 20);
  assert.equal(c.claim(4), true);          // the tail is on its way to the phone
  assert.equal(c.canAppend(4), false);     // nothing is appended before the answer
  assert.equal(c.begin(4), false);
  assert.equal(c.ack(4, true), 'service');
  assert.equal(c.canAppend(4), false);     // the phone owns it now
});

test('a refusal hands ownership to the page, one chunk at a time', () => {
  const c = new Continuation(5, 20);
  c.claim(5);
  assert.equal(c.ack(5, false), 'page');
  assert.equal(c.canAppend(5), true);
  assert.equal(c.begin(5), true);
  assert.equal(c.canAppend(5), false, 'a second request while one is in flight is refused');
  assert.equal(c.begin(5), false);
  c.end(5, 20, true);
  assert.equal(c.cursor, 40, 'the cursor advances only after a chunk lands');
  assert.equal(c.begin(5), true);
  c.end(5, 20, false);
  assert.equal(c.cursor, 40, 'a failed chunk does not advance the cursor');
  c.end(5, 0, false);
  assert.equal(c.begin(5), true);
  c.end(5, 20, true);
  assert.equal(c.cursor, 60);
  assert.equal(c.chunks, 2);
});

test('an answer for an old selection cannot touch a new one', () => {
  const old = new Continuation(6, 20);
  old.claim(6);
  const fresh = new Continuation(7, 0);     // he picked something else
  assert.equal(old.ack(6, false), 'page');
  assert.equal(old.canAppend(7), false, 'the old continuation cannot append into the new selection');
  assert.equal(fresh.canAppend(7), false, 'the new one is still pending its own tail');
  assert.equal(old.ack(7, true), 'stale');
  assert.equal(old.end(7, 20, true), false);
  assert.equal(old.cursor, 20, 'the old cursor is unchanged by a newer selection');
});

test('silence past the wait does not hand the queue to the page', () => {
  let t = 1000;
  const c = new Continuation(8, 20, () => t);
  c.claim(8);
  t += 5000;
  assert.equal(c.expired(), true, 'the wait has passed');
  assert.equal(c.canAppend(8), false, 'and the page still appends nothing');
  assert.equal(c.begin(8), false);
});

test('a success arriving after the wait is still authoritative', () => {
  let t = 1000;
  const c = new Continuation(9, 20, () => t);
  c.claim(9);
  t += 5000;
  assert.equal(c.ack(9, true), 'service');
  assert.equal(c.canAppend(9), false, 'the phone holds the rows, so the page never adds them');
  assert.equal(c.expired(), false);
});

test('a refusal arriving after the wait hands the page its chunk', () => {
  let t = 1000;
  const c = new Continuation(10, 20, () => t);
  c.claim(10);
  t += 5000;
  assert.equal(c.ack(10, false), 'page');
  assert.equal(c.begin(10), true);
  c.end(10, 20, true);
  assert.equal(c.cursor, 40);
});

test('the tail is the whole remaining queue, not the first four hundred rows', async () => {
  const { tailRows, chunksOf } = await import('../../js/continuation.js');
  const order = Array.from({ length: 900 }, (_, i) => i);
  const rest = tailRows(order, 20, 'off');
  assert.equal(rest.length, 880, 'every row after the window, with no cap');
  const batches = chunksOf(rest, 400);
  assert.deepEqual(batches.map((b) => b.length), [400, 400, 80]);
  assert.equal(batches.flat().length, 880, 'no row is lost between batches');
});

test('repeat all wraps the whole remaining queue, once', async () => {
  const { tailRows } = await import('../../js/continuation.js');
  const order = [0, 1, 2, 3];
  assert.deepEqual(tailRows(order, 2, 'all'), [2, 3, 0, 1]);
  assert.deepEqual(tailRows(order, 2, 'off'), [2, 3]);
});

test('a shuffle toggle continues from the playing track, not from an old offset', async () => {
  const { rehandRows } = await import('../../js/continuation.js');
  const before = [0, 1, 2, 3, 4, 5];
  const after = [4, 2, 0, 5, 1, 3];
  // the playing track is queue row 2; the old cursor was 4, which in the new order would
  // skip two rows and end on a duplicate
  assert.deepEqual(rehandRows(after, 2, 'off'), [0, 5, 1, 3]);
  assert.deepEqual(rehandRows(before, 2, 'off'), [3, 4, 5]);
  assert.deepEqual(rehandRows(after, 99, 'off'), []);
});

test('a window that already covered the queue has nothing to hand over', async () => {
  const { tailRows } = await import('../../js/continuation.js');
  const twenty = Array.from({ length: 20 }, (_, i) => i);
  assert.deepEqual(tailRows(twenty, 20, 'off'), [], 'no row is repeated at the end');
  assert.deepEqual(tailRows(twenty, 19, 'off'), [19]);
  assert.equal(tailRows(twenty, 20, 'all').length, 20, 'the cycle is the whole queue');
  assert.deepEqual(tailRows(twenty, 20, 'all').slice(0, 3), [0, 1, 2], 'and it starts at the first row');
});
