import test from 'node:test';
import assert from 'node:assert/strict';

const { topUpRows } = await import('../../js/player.js');

// The continuation's cursor counts in the playback order, and so does the row that is
// playing. They were compared against queue numbers, which are the same numbers only
// while shuffle is off: with it on, the window appended the wrong rows or stopped early.

const order = (n) => Array.from({ length: n }, (_, i) => i);
const shuffled = [7, 2, 11, 0, 5, 9, 1, 3, 4, 6, 8, 10];

test('the next window starts where the cursor is', () => {
  const rows = topUpRows(order(30), 20, 18, 'off', 20);
  assert.equal(rows[0], 20);
  assert.equal(rows.length, 10, 'a window that runs off the end is short, not padded');
});

test('nothing is appended while the phone still has more than four rows ahead', () => {
  assert.deepEqual(topUpRows(order(30), 20, 15, 'off', 20), []);
  assert.equal(topUpRows(order(30), 20, 16, 'off', 20).length, 10, 'four ahead is close enough');
});

test('at the end of the order nothing is appended unless repeat is all', () => {
  assert.deepEqual(topUpRows(order(20), 20, 19, 'off', 20), []);
  assert.equal(topUpRows(order(20), 20, 19, 'all', 20)[0], 0, 'repeat all wraps to the start');
  assert.deepEqual(topUpRows(order(20), 20, 19, 'all', 20).slice(0, 3), [0, 1, 2],
    'and carries on from the first row, not from the last one twice');
});

test('with shuffle on the cursor is a position in the order, not a queue row', () => {
  // The playing row is order position 4. The cursor is at 8, exactly four ahead in the
  // order: that is close enough, and the window carries order rows 8 onward.
  const rows = topUpRows(shuffled, 8, 4, 'off', 20);
  assert.equal(rows[0], 4, 'the row at order position 8');
  // Measured against queue numbers instead, 8 - 0 = 8 would have been "too far ahead"
  // and nothing would ever have been appended.
  assert.deepEqual(topUpRows(shuffled, 8, 0, 'off', 20), []);
});

test('an empty order asks for nothing', () => {
  assert.deepEqual(topUpRows([], 0, 0, 'off'), []);
  assert.deepEqual(topUpRows(null, 0, 0, 'off'), []);
});
