// What to do when a track cannot play.
//
// A file that cannot play must never stop an album, and a folder full of broken files must
// not run through every row in silence either. The rule is here, with no DOM in it, so both
// halves can be tested: three consecutive failures stop the walk and say so, and a failure
// on the last row says so even though there is nowhere to advance to.
export const MAX_CONSECUTIVE = 3;

/** A failure is consecutive when the previous one was recent. */
export function isConsecutive(lastAt, now, windowMs = 5000) {
  return !!lastAt && now - lastAt < windowMs;
}

/**
 * @param consecutive how many failures in a row, this one included
 * @param index       the row that failed
 * @param length      how many rows the queue has
 * @returns {{advance: boolean, say: boolean, reason: string}}
 */
export function failureAction({ consecutive = 1, index = 0, length = 0 } = {}) {
  const hasNext = index >= 0 && index < length - 1;
  if (consecutive > MAX_CONSECUTIVE) return { advance: false, say: true, reason: 'run-of-failures' };
  if (!hasNext) return { advance: false, say: true, reason: 'nowhere-to-go' };
  return { advance: true, say: false, reason: 'advance' };
}
