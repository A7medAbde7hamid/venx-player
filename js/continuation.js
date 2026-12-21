// Who appends the rows after the phone's first window.
//
// Two things can add rows behind the sound: the service, which holds the tail, and the
// page, which can push more across the bridge. Both adding the same segment plays a
// track twice, so exactly one of them owns the continuation at any moment, per
// selection. The phone is asked first; until it answers, nobody else appends. If it
// refuses, the page takes over and advances a cursor after each chunk it lands, so a
// second request cannot re-send the same rows.
//
// Every callback carries the selection it was made for: an answer that arrives after he
// has picked something else must not touch the new selection.
export class Continuation {
  constructor(gen, cursor, now = () => Date.now()) {
    this.gen = gen;          // the selection this belongs to
    this.cursor = cursor;    // where the next chunk starts in the playback order
    this.state = 'pending';  // pending -> service | page
    this.busy = false;       // one request in flight, never two
    this.chunks = 0;
    this.now = now;
    this.claimedAt = 0;
    this.waitMs = 2500;      // how long the phone's silence counts as a refusal
  }

  /** Called before the bridge call: the phone is asked first, so nobody else appends. */
  claim(gen) {
    if (gen !== this.gen) return false;
    this.state = 'pending';
    this.claimedAt = this.now();
    return true;
  }

  /** The phone's answer. A refusal hands ownership to the page. */
  ack(gen, ok) {
    if (gen !== this.gen) return 'stale';
    this.state = ok ? 'service' : 'page';
    return this.state;
  }

  /** May the page append right now? */
  canAppend(gen) {
    if (gen !== this.gen || this.busy) return false;
    // Silence never transfers ownership. A slow answer may still be an acceptance that
    // has not arrived yet, and the phone would then hold rows the page had already
    // appended - the duplicate this whole object exists to prevent. Only a definite
    // refusal (ack with false) hands the page the continuation.
    return this.state === 'page';
  }

  /** True when the phone has been silent past the wait. Used to say so, nothing more. */
  expired() {
    return this.state === 'pending' && this.claimedAt > 0 && this.now() - this.claimedAt > this.waitMs;
  }

  begin(gen) {
    if (!this.canAppend(gen)) return false;
    this.busy = true;
    return true;
  }

  /** The chunk landed (or did not). Only a success advances the cursor. */
  end(gen, rows, ok) {
    if (gen !== this.gen) return false;
    this.busy = false;
    if (ok) { this.cursor += Number(rows) || 0; this.chunks++; }
    return true;
  }

  /** True when the phone owns the rest and the page must keep its hands off. */
  get serviceOwns() { return this.state === 'service'; }
}

/** Every row after `from` in the playback order. No cap: the phone can hold the whole
 *  queue, and the caller sends it in chunks. */
export function tailRows(order, from, repeat) {
  const list = Array.isArray(order) ? order : [];
  if (!list.length) return [];
  const start = Math.max(0, Number(from) || 0);
  if (repeat === 'all') {
    // a cycle starting at that position: past the end wraps to the first row rather than
    // repeating the last one
    const at = start % list.length;
    return list.slice(at).concat(list.slice(0, at));
  }
  // nothing follows the end of the list. Clamping here used to hand the last row over
  // again, which played it twice on any queue the window already covered.
  if (start >= list.length) return [];
  return list.slice(start);
}

/** The rows after the track that is playing, found by identity in the new order. An
 *  index from the old order means nothing in the new one: it would skip rows or repeat
 *  the last one. */
export function rehandRows(order, playingQueueIndex, repeat) {
  const list = Array.isArray(order) ? order : [];
  const at = list.indexOf(playingQueueIndex);
  if (at < 0) return [];
  return tailRows(list, at + 1, repeat);
}

/** Split rows into the batches the bridge takes. */
export function chunksOf(rows, size) {
  const list = Array.isArray(rows) ? rows : [];
  const n = Math.max(1, Number(size) || 400);
  const out = [];
  for (let i = 0; i < list.length; i += n) out.push(list.slice(i, i + n));
  return out;
}

/** Did every row the page sent reach the phone?
 *
 *  A hand-off is only a success when the count the phone reports matches the count that
 *  was sent. A batch that fails halfway used to be reported as success because the first
 *  answer had already made the phone the owner, so the page never took the rest back and
 *  the queue simply stopped where the batches did. */
/** How many rows an answer says landed.
 *
 *  An explicit zero is zero. The fallback is only for an answer that carries no count at
 *  all, because `Number(res.count) || batch.length` turns a legitimate 0 into "the whole
 *  batch landed", which is the same false success as reading only the first answer. */
function countOf(res, fallback) {
  const raw = res ? res.count : undefined;
  if (raw === undefined || raw === null || raw === '') return fallback;
  const n = Number(raw);
  return Number.isFinite(n) ? Math.max(0, n) : fallback;
}

export function tailVerdict(expected, landed) {
  const want = Math.max(0, Number(expected) || 0);
  const got = Math.max(0, Math.min(want, Number(landed) || 0));
  return { ok: got >= want, expected: want, landed: got, missing: want - got };
}

/**
 * Hand the rest of a selection to the phone, batch by batch, and report what landed.
 *
 * Every batch carries its own deadline. A bridge call that never answers used to kill
 * the process; now the process survives and the call never settles, which is worse for
 * the queue because the continuation would sit in "the phone owns it" for ever. Expiry
 * is therefore treated exactly like a refusal: the phone does not own the rows, the page
 * takes them back, and the cursor advances only by what actually landed.
 */
/**
 * One bridge call with a deadline. A call that never answers used to kill the process and
 * now would simply never settle, so every call in the queue path goes through this: the
 * deadline always produces an answer, and an answer that arrives afterwards cannot
 * reopen it.
 */
export async function answer(call, wait = 2500) {
  let timer = null;
  const deadline = new Promise((resolve) => {
    timer = setTimeout(() => resolve({ ok: false, error: 'no-answer', expired: true }), wait);
  });
  try {
    const settled = Promise.resolve()
      .then(call)
      .then((r) => r || { ok: false, error: 'absent' })
      .catch((e) => ({ ok: false, error: String((e && e.message) || e) }));
    return await Promise.race([settled, deadline]);
  } finally {
    if (timer) clearTimeout(timer);
  }
}

/**
 * One replacement, sent and waited for.
 *
 * The queue push used to be given 2.5 seconds and to treat silence as a refusal, so a call
 * that was still going to succeed was abandoned and sent again - and every send that landed
 * replaced the phone's timeline and restarted the item that was playing. One press produced
 * five or six restarts that way, which is what he heard.
 *
 * The rule now: send once, wait for the phone's own answer, and send again only when the
 * phone actually refused. A call that never settles is unknown, not failed, and an unknown
 * is never retried, because a retry is a replacement.
 *
 * `current()` is asked before every send and again before an answer is applied: a newer
 * selection owns the player, and an answer about a queue nobody is looking at any more must
 * not land on the one they are.
 */
export async function pushWithAnswer({ send, current = () => true, wait = 20000,
                                       retryDelay = 250,
                                       pause = (ms) => new Promise((r) => setTimeout(r, ms)) } = {}) {
  let sends = 0;
  const attempt = async () => {
    if (!current()) return { sends, result: { ok: false, error: 'stale' }, stale: true };
    sends += 1;
    const result = await answer(send, wait);
    if (!current()) return { sends, result, stale: true };
    return { sends, result, stale: false };
  };
  const first = await attempt();
  if (first.stale) return first;
  if (first.result && first.result.ok) return first;
  // Silence is not a refusal. The phone is still working, and the answer may still be a
  // success; sending again would replace a timeline that is about to be correct.
  if (first.result && first.result.error === 'no-answer') return first;
  await pause(retryDelay);
  const second = await attempt();
  return { sends: second.sends, result: second.result, stale: second.stale };
}

export async function handOff({ expected = 0, first = [], more = [], gen = 0, cont = null,
                                chunk = 400, send = {}, wait = 2500, acknowledge = true } = {}) {
  const ask = (fn) => answer(fn, wait);

  const handBack = (landed) => {
    // With acknowledge:false the caller owns the continuation's bookkeeping - an append
    // to a queue the page already owns must not hand ownership to the phone.
    if (!cont || !acknowledge) return;
    // The rows that landed are behind us: advance the cursor by exactly those, so the
    // page appends what is missing and never the same rows again.
    cont.end(gen, landed, true);
    cont.ack(gen, false);
  };

  const firstRes = await ask(() => send.setTail && send.setTail(first, gen));
  if (cont && acknowledge) cont.ack(gen, !!firstRes.ok);
  if (!firstRes.ok) {
    return { ...tailVerdict(expected, 0), state: 'page', error: String(firstRes.error || 'absent') };
  }

  // "Redundant" is the phone saying the whole queue is already in its timeline: the rows
  // are there, just not because of this call. That is a landed tail, and the count it
  // reports is honestly zero.
  const redundant = !!firstRes.redundant;
  let landed = redundant ? expected : countOf(firstRes, first.length);
  for (let at = 0; at < more.length; at += chunk) {
    const slice = more.slice(at, at + chunk);
    const res = await ask(() => send.extendTail && send.extendTail(slice, gen));
    if (!res.ok) {
      handBack(landed);
      return { ...tailVerdict(expected, landed), state: 'page', error: String(res.error || 'absent') };
    }
    landed += countOf(res, slice.length);
  }

  const verdict = tailVerdict(expected, landed);
  if (redundant) verdict.redundant = true;
  if (!verdict.ok) {
    handBack(landed);
    return { ...verdict, state: 'page', error: 'short' };
  }
  return { ...verdict, state: acknowledge && cont ? 'service' : 'page', error: '' };
}
