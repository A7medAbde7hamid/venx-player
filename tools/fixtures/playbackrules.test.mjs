import test from 'node:test';
import assert from 'node:assert/strict';

const { endIsReal } = await import('../../js/playbackrules.js');

// The regression: a folder tap played a moment and jumped to the next track, repeatedly,
// because a transient "ended" was treated as a real end.

test('an item that never opened is not an end', () => {
  assert.equal(endIsReal({ pos: 0, dur: 0, hasNext: true }), false);
  assert.equal(endIsReal({ pos: 0.4, dur: 0, hasNext: true }), false);
});

test('the last item with no wrap is an end even with no duration', () => {
  assert.equal(endIsReal({ pos: 0, dur: 0, hasNext: false, repeatAll: false }), true);
});

test('the last item with repeat-all is not an end: the queue wraps', () => {
  assert.equal(endIsReal({ pos: 0, dur: 0, hasNext: false, repeatAll: true }), false);
});

test('a track abandoned a second in is not an end', () => {
  assert.equal(endIsReal({ pos: 1.2, dur: 210 }), false);
});

test('a track that reached its end is an end', () => {
  assert.equal(endIsReal({ pos: 210, dur: 210 }), true);
  assert.equal(endIsReal({ pos: 209.6, dur: 210 }), true);
});

test('the slack is half a second, not more', () => {
  assert.equal(endIsReal({ pos: 209.4, dur: 210 }), false);
  assert.equal(endIsReal({ pos: 209.6, dur: 210 }), true);
});
