import test from 'node:test';
import assert from 'node:assert/strict';

// The phone is given a window, not a single item, before the sound starts. These are
// the boundaries that matter: the end of the list, repeat on and off, and a queue
// shorter than the window.
const q = (n) => Array.from({ length: n }, (_, i) => ({ id: `t${i}`, title: `T${i}` }));

test('the window starts at the track he asked for and keeps going forward', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const w = windowAfter(q(30), 5, 'off', 20);
  assert.equal(w.length, 20);
  assert.equal(w[0].id, 't5');
  assert.equal(w[19].id, 't24');
});

test('repeat off stops at the end of the list instead of inventing tracks', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const w = windowAfter(q(5), 3, 'off', 20);
  assert.deepEqual(w.map((t) => t.id), ['t3', 't4']);
});

test('repeat all wraps past the end', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const w = windowAfter(q(5), 3, 'all', 6);
  assert.deepEqual(w.map((t) => t.id), ['t3', 't4', 't0', 't1', 't2']);
});

test('a single-track queue is a window of one', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const w = windowAfter(q(1), 0, 'all', 20);
  assert.equal(w.length, 1);
});

test('an empty queue yields nothing rather than throwing', async () => {
  const { windowAfter } = await import('../../js/player.js');
  assert.deepEqual(windowAfter([], 0, 'off', 20), []);
});

test('an out-of-range start is clamped, not crashed', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const w = windowAfter(q(3), 99, 'off', 20);
  assert.equal(w[0].id, 't2');
});

test('a queue holding the same track twice keeps both, and repeat all still stops at the start', async () => {
  const { windowAfter } = await import('../../js/player.js');
  const q2 = [{ id: 'a' }, { id: 'b' }, { id: 'a' }, { id: 'c' }];
  assert.deepEqual(windowAfter(q2, 0, 'off', 20).map((t) => t.id), ['a', 'b', 'a', 'c']);
  assert.deepEqual(windowAfter(q2, 0, 'all', 6).map((t) => t.id), ['a', 'b', 'a', 'c']);
  assert.deepEqual(windowAfter(q2, 2, 'all', 6).map((t) => t.id), ['a', 'c', 'a', 'b']);
});

test('a window built from the shuffle order follows that order, not the library', async () => {
  const { windowOf } = await import('../../js/player.js');
  // queue rows 0..5, shuffled to 4,1,5,0,3,2: the phone must be given 4 then 1 then 5
  const order = [4, 1, 5, 0, 3, 2];
  assert.deepEqual(windowOf(order, 0, 'off', 3), [4, 1, 5]);
  assert.deepEqual(windowOf(order, 4, 'off', 5), [3, 2]);
  assert.deepEqual(windowOf(order, 4, 'all', 4), [3, 2, 4, 1]);
});
