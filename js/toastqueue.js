// The rule for what a toast may interrupt, with no DOM in it so the rule can be tested.
//
// The app has one toast element and one timer. A plain toast used to clear the timer and
// overwrite the text, which meant a toast arriving while an undo was on screen took the
// undo button with it: the queue clear was offered, then silently withdrawn. An offer is
// not interrupted; plain messages wait behind it, bounded, and show when it is done.
export function createToastQueue(now = () => Date.now()) {
  let waiting = [];
  let actionUntil = 0;
  const MAX_WAITING = 4;

  return {
    /** An offer with an undo button is on screen until this many ms have passed.
     *  Returns false when an offer is already showing: two offers at once means the
     *  first one's button vanishes, which is the same loss as a plain toast replacing it. */
    offer(ms) {
      if (actionUntil > now()) return false;
      actionUntil = now() + ms;
      return true;
    },
    /** The offer was taken or expired. */
    clearOffer() { actionUntil = 0; },
    /** True while an offer owns the toast. */
    blocked() { return actionUntil > now(); },
    /** A plain message that arrived while an offer was on screen. Bounded on purpose: a
     *  burst behind an undo must not become a backlog that outlives it. */
    push(item) {
      waiting.push(item);
      if (waiting.length > MAX_WAITING) waiting.shift();
    },
    /** The next message to show, or null. Nothing is handed out while an offer owns the
     *  toast, so a caller cannot show a message over it by asking for one. */
    next() {
      if (actionUntil > now()) return null;
      return waiting.length ? waiting.shift() : null;
    },
    /** Takes back a message that has not been shown yet. A failure message that a later
     *  attempt disproved must not arrive afterwards and be the last word on it. */
    drop(pred) {
      const before = waiting.length;
      waiting = waiting.filter((item) => !pred(item));
      return before - waiting.length;
    },
    waiting() { return waiting.length; },
  };
}
