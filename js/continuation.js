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
