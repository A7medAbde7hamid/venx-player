import test from 'node:test';
import assert from 'node:assert/strict';

const { pushWithAnswer } = await import('../../js/continuation.js');

// One press produced five or six restarts because the page gave the queue push 2.5 seconds
// and treated silence as a refusal: the call was abandoned while it was still going to
// succeed, a replacement was scheduled, and every send that landed replaced the phone's
// timeline and restarted the item that was playing. These tests hold the rule that stops
// it: send once, wait for the phone's own answer, send again only on a real refusal.

const noPause = async () => {};

test('a late answer is waited for, and sent once', async () => {
  let sends = 0;
  const { sends: count, result } = await pushWithAnswer({
    send: () => { sends += 1; return new Promise((r) => setTimeout(() => r({ ok: true, count: 43 }), 120)); },
    wait: 5000,
    pause: noPause,
  });
  assert.equal(sends, 1, 'one send, not a send per deadline');
  assert.equal(count, 1);
  assert.equal(result.ok, true);
});

test('a refusal is sent again, once', async () => {
  let sends = 0;
  const { result } = await pushWithAnswer({
    send: () => { sends += 1; return Promise.resolve(sends === 1 ? { ok: false, error: 'service' } : { ok: true, count: 43 }); },
    wait: 1000,
    pause: noPause,
  });
  assert.equal(sends, 2);
  assert.equal(result.ok, true, 'the second send is the one that lands');
});

test('a call that never answers is unknown, and is not sent again', async () => {
  let sends = 0;
  const { result } = await pushWithAnswer({
    send: () => { sends += 1; return new Promise(() => {}); },
    wait: 30,
    pause: noPause,
  });
  assert.equal(sends, 1, 'silence is not a refusal, so nothing is re-sent');
  assert.equal(result.error, 'no-answer');
});

test('two refusals stop at two sends', async () => {
  let sends = 0;
  const { result } = await pushWithAnswer({
    send: () => { sends += 1; return Promise.resolve({ ok: false, error: 'service' }); },
    wait: 1000,
    pause: noPause,
  });
  assert.equal(sends, 2);
  assert.equal(result.ok, false);
});

test('an answer that arrives after the selection changed is not applied', async () => {
  let sends = 0;
  let gen = 1;
  const { stale, sends: count } = await pushWithAnswer({
    send: () => { sends += 1; gen = 2; return new Promise((r) => setTimeout(() => r({ ok: true, count: 43 }), 40)); },
    current: () => gen === 1,
    wait: 1000,
    pause: noPause,
  });
  assert.equal(stale, true, 'the queue it answered about is not the one on screen');
  assert.equal(count, 1);
});

test('a selection that has already moved on sends nothing at all', async () => {
  let sends = 0;
  const { stale } = await pushWithAnswer({
    send: () => { sends += 1; return Promise.resolve({ ok: true, count: 1 }); },
    current: () => false,
    wait: 1000,
    pause: noPause,
  });
  assert.equal(sends, 0);
  assert.equal(stale, true);
});

// The same bridge, the same late answer, both policies - the arithmetic of the six restarts
// he heard, at a scaled clock so the test stays fast. The old shape: a deadline, a late
// replacement scheduled behind it, and three attempts around both.
const lateBridge = () => {
  let sends = 0;
  return {
    get sends() { return sends; },
    send: () => { sends += 1; return new Promise((r) => setTimeout(() => r({ ok: true, count: 43 }), 120)); },
  };
};

test('the old policy sends six times for one press; the new one sends once', async () => {
  const old = lateBridge();
  const deadline = (call, ms) => Promise.race([
    call(),
    new Promise((r) => setTimeout(() => r({ ok: false, error: 'no-answer' }), ms)),
  ]);
  for (let attempt = 0; attempt < 3; attempt++) {
    const res = await deadline(old.send, 30);
    if (res.error === 'no-answer') setTimeout(() => old.send(), 0);   // the late replacement
    await new Promise((r) => setTimeout(r, 10));                       // the retry gap
  }
  await new Promise((r) => setTimeout(r, 200));                        // let the stragglers land

  const now = lateBridge();
  await pushWithAnswer({ send: now.send, wait: 5000, pause: noPause });
  await new Promise((r) => setTimeout(r, 200));

  assert.equal(old.sends, 6, 'three attempts, a replacement behind each: six sends');
  assert.equal(now.sends, 1, 'one press, one send');
});
