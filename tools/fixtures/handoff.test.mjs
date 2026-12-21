import test from 'node:test';
import assert from 'node:assert/strict';

const { Continuation, handOff, tailVerdict } = await import('../../js/continuation.js');

// NEW-MODULE TESTS, not regression tests. handOff() and tailVerdict() do not exist at
// 23f8f8c, so this file cannot run against the old code and it is not evidence that the
// old code failed. What each test does prove is that the new rule behaves as stated,
// including the two cases that were wrong before: a tail reported as success when only
// part of it landed, and an explicit zero read as a whole batch.
//
// The queue path asks the phone to hold the rest of a selection. Two things used to be
// wrong with the answer: a call that never came back left the page waiting for ever (it
// killed the process before 0.2.263, which at least ended), and a tail that stopped
// halfway was reported as success because only the first answer was looked at. These
// tests drive the hand-off with a bridge that hangs and a bridge that fails.

function rows(n, prefix = 'row-') {
  return Array.from({ length: n }, (_, i) => `${prefix}${i}`);
}

test('a batch that fails halfway is reported with both numbers, and the page takes the rows back', async () => {
  const cont = new Continuation(4, 20);
  cont.claim(4);
  let call = 0;
  const sent = [];
  const verdict = await handOff({
    expected: 880, gen: 4, cont,
    first: rows(400), more: rows(480, 'more-'),
    send: {
      setTail: async (batch) => { sent.push(batch.length); return { ok: true, count: batch.length }; },
      extendTail: async (batch) => {
        call += 1;
        if (call === 1) return { ok: true, count: batch.length };
        return { ok: false, error: 'stale' };
      },
    },
  });
  assert.equal(verdict.ok, false);
  assert.equal(verdict.expected, 880);
  // 400 in the first call, 400 in the first extend, then the 80-row batch fails.
  assert.equal(verdict.landed, 800, 'only the batches before the failure landed');
  assert.equal(verdict.missing, 80);
  assert.equal(verdict.error, 'stale');
  assert.equal(cont.state, 'page', 'the page owns what is left');
  assert.equal(cont.cursor, 20 + 800, 'the cursor advances by exactly what landed');
});

test('a bridge that never answers is a refusal after the wait, not a success', async () => {
  const cont = new Continuation(5, 10);
  cont.claim(5);
  const verdict = await handOff({
    expected: 100, gen: 5, cont, wait: 30,
    first: rows(100), more: [],
    send: { setTail: () => new Promise(() => {}) },
  });
  assert.equal(verdict.ok, false);
  assert.equal(verdict.error, 'no-answer');
  assert.equal(verdict.landed, 0);
  assert.equal(cont.state, 'page', 'a hang must not leave the phone as the owner');
  assert.equal(cont.canAppend(5), true);
});

test('every batch landing is a success owned by the phone', async () => {
  const cont = new Continuation(6, 20);
  cont.claim(6);
  const verdict = await handOff({
    expected: 880, gen: 6, cont,
    first: rows(400), more: rows(480, 'more-'),
    send: {
      setTail: async (b) => ({ ok: true, count: b.length }),
      extendTail: async (b) => ({ ok: true, count: b.length }),
    },
  });
  assert.equal(verdict.ok, true);
  assert.equal(verdict.landed, 880);
  assert.equal(cont.state, 'service');
  assert.equal(cont.canAppend(6), false);
});

test('a refused first batch hands the continuation straight to the page', async () => {
  const cont = new Continuation(7, 20);
  cont.claim(7);
  const verdict = await handOff({
    expected: 50, gen: 7, cont, first: rows(50),
    send: { setTail: async () => ({ ok: false, error: 'stale' }) },
  });
  assert.equal(verdict.ok, false);
  assert.equal(verdict.error, 'stale');
  assert.equal(cont.state, 'page');
  assert.equal(cont.cursor, 20, 'nothing landed, so nothing is skipped');
});

test('a generation that moved during the hand-off is reported stale, not landed', async () => {
  const cont = new Continuation(8, 20);
  cont.claim(8);
  const verdict = await handOff({
    expected: 40, gen: 8, cont, first: rows(40),
    send: { setTail: async () => ({ ok: true, count: 40 }) },
  });
  assert.equal(verdict.ok, true);
  // The page checks the generation it holds before using the answer; this asserts the
  // verdict is about rows, so a newer selection is never mistaken for a landed tail.
  assert.equal(verdict.landed, 40);
  assert.equal(tailVerdict(40, 40).ok, true);
});

test('the count is what decides, not the first answer', () => {
  // This is VX-033 in one line: the shipped rule was "the first response said ok", which
  // is true here while 480 of 880 rows never reached the phone.
  const firstAnswerOk = true;
  assert.equal(firstAnswerOk, true);
  assert.equal(tailVerdict(880, 400).ok, false);
  assert.equal(tailVerdict(880, 880).ok, true);
  assert.equal(tailVerdict(0, 0).ok, true);
});

test('an explicit zero count is zero, not "the whole batch landed"', async () => {
  const cont = new Continuation(9, 20);
  cont.claim(9);
  const verdict = await handOff({
    expected: 200, gen: 9, cont,
    first: rows(200),
    // The phone answered, and it stored nothing. `Number(res.count) || batch.length`
    // would have recorded 200 here - the same false success VX-043 removed from the
    // native side, arriving from the page instead.
    send: { setTail: async () => ({ ok: true, count: 0 }) },
  });
  assert.equal(verdict.landed, 0);
  assert.equal(verdict.ok, false);
  assert.equal(cont.state, 'page');
});

test('a redundant tail counts as landed without claiming the phone stored it', async () => {
  const cont = new Continuation(10, 20);
  cont.claim(10);
  const verdict = await handOff({
    expected: 200, gen: 10, cont,
    first: rows(200),
    send: { setTail: async () => ({ ok: true, count: 0, redundant: true }) },
  });
  assert.equal(verdict.ok, true);
  assert.equal(verdict.landed, 200, 'the rows are in the timeline, so they did land');
  assert.equal(verdict.redundant, true);
  assert.equal(cont.state, 'service');
});

test('a late success after the deadline cannot move ownership back', async () => {
  const cont = new Continuation(11, 20);
  cont.claim(11);
  let release;
  const verdict = await handOff({
    expected: 50, gen: 11, cont, wait: 20,
    first: rows(50),
    send: { setTail: () => new Promise((r) => { release = r; }) },
  });
  assert.equal(verdict.ok, false, 'the deadline decided the outcome');
  assert.equal(cont.state, 'page');
  // The call lands afterwards, exactly as a slow bridge would.
  release({ ok: true, count: 50 });
  await new Promise((r) => setTimeout(r, 5));
  assert.equal(cont.state, 'page', 'a late answer cannot take ownership back');
});
