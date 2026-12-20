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
