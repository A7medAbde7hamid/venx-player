import test from 'node:test';
import assert from 'node:assert/strict';

const { createToastQueue } = await import('../../js/toastqueue.js');

// UX-01: the queue clear offers an undo for eight seconds, and any toast arriving inside
// that window used to replace it, taking the button with it. The rule that prevents that
// is here, with a clock the test owns.

function clock(start = 1000) {
  let t = start;
  return { now: () => t, tick: (ms) => { t += ms; } };
}

test('a message that arrives during an offer waits instead of replacing it', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.offer(8000);
  assert.equal(q.blocked(), true);
  q.push(['saved', 2200]);
  assert.equal(q.waiting(), 1, 'the message is held, not shown over the offer');
  // The offer is still the thing on screen: nothing has been handed out.
  assert.equal(q.next(), null);
});

test('when the offer ends, the held message is shown', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.offer(8000);
  q.push(['saved', 2200]);
  c.tick(8000);
  assert.equal(q.blocked(), false);
  assert.deepEqual(q.next(), ['saved', 2200]);
  assert.equal(q.waiting(), 0);
});

test('taking the offer ends it and lets the held message through', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.offer(8000);
  q.push(['one', 100]);
  q.clearOffer();                       // the undo button was pressed
  assert.equal(q.blocked(), false);
  assert.deepEqual(q.next(), ['one', 100]);
});

test('a burst behind an offer is bounded', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.offer(8000);
  for (let i = 0; i < 10; i++) q.push([`m${i}`, 100]);
  assert.equal(q.waiting(), 4, 'the newest four are kept, the backlog cannot grow');
  c.tick(8000);
  assert.deepEqual(q.next(), ['m6', 100]);
});

test('a second offer does not replace a live one', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  assert.equal(q.offer(8000), true);
  // A second undo offer arriving inside the first one would take its button away, which
  // is the same loss as a plain toast doing it.
  assert.equal(q.offer(8000), false);
  assert.equal(q.blocked(), true);
});

// A failure message that a later attempt disproved must not arrive afterwards and be the
// last word on it: a queued message has to be takeable back before it is shown.
test('a message can be taken back while it is still waiting', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.offer(8000);
  q.push(['the phone did not take the queue', 6000, 'queue-push']);
  q.push(['saved', 2200]);
  assert.equal(q.drop((item) => item[2] === 'queue-push'), 1, 'exactly one message was dropped');
  c.tick(8000);
  assert.deepEqual(q.next(), ['saved', 2200], 'the other message still shows');
  assert.equal(q.waiting(), 0);
});

test('dropping a message that is not waiting changes nothing', () => {
  const c = clock();
  const q = createToastQueue(c.now);
  q.push(['saved', 2200]);
  assert.equal(q.drop((item) => item[2] === 'tail'), 0);
  assert.equal(q.waiting(), 1);
});
