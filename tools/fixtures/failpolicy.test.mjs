import test from 'node:test';
import assert from 'node:assert/strict';

const { failureAction, isConsecutive, MAX_CONSECUTIVE } = await import('../../js/failpolicy.js');

// A track that cannot play must not stop an album; a folder of broken files must not run
// through every row in silence. Both halves are asserted here.

test('one broken file in the middle advances the queue', () => {
  assert.deepEqual(failureAction({ consecutive: 1, index: 2, length: 10 }),
    { advance: true, say: false, reason: 'advance' });
});

test('a broken file on the last row says something, because there is nowhere to go', () => {
  const a = failureAction({ consecutive: 1, index: 9, length: 10 });
  assert.equal(a.advance, false);
  assert.equal(a.say, true);
  assert.equal(a.reason, 'nowhere-to-go');
});

test('three failures in a row are allowed, the fourth stops the walk', () => {
  for (let n = 1; n <= MAX_CONSECUTIVE; n++) {
    assert.equal(failureAction({ consecutive: n, index: 0, length: 10 }).advance, true, `failure ${n}`);
  }
  const stop = failureAction({ consecutive: MAX_CONSECUTIVE + 1, index: 4, length: 10 });
  assert.equal(stop.advance, false);
  assert.equal(stop.say, true);
  assert.equal(stop.reason, 'run-of-failures');
});

test('a play in between resets what counts as consecutive', () => {
  assert.equal(isConsecutive(0, 10_000), false, 'no previous failure');
  assert.equal(isConsecutive(9_000, 10_000), true, 'a second ago');
  assert.equal(isConsecutive(1_000, 10_000), false, 'nine seconds later is a new run');
});

test('an empty queue never advances', () => {
  const a = failureAction({ consecutive: 1, index: 0, length: 0 });
  assert.equal(a.advance, false);
  assert.equal(a.say, true);
});
