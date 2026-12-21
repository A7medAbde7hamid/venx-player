// When an "ended" from the phone is really the end of a track.
//
// The phone reports ENDED for a moment while a playlist is being replaced, and for an item
// that could not be opened at all. Advancing on those walks down the queue one track at a
// time while the first track never plays - the regression 0.2.270 shipped. The same rule
// exists in Java (playback/EndedRule) for the notification side.
export const END_SLACK_MS = 500;

/** True when a track that reported "ended" actually reached its end.
 *
 *  Two ways to be a real end, the same two the Java side uses: the position reached the end
 *  of a track that had a duration, or this is the last item and repeat-all is not going to
 *  wrap. Without the second clause a queue whose final track has no known duration would
 *  stop with the screen still saying it is playing. */
export function endIsReal({ pos = 0, dur = 0, hasNext = true, repeatAll = false } = {}) {
  const p = Number(pos) || 0;
  const d = Number(dur) || 0;
  if (d > 0 && p * 1000 >= d * 1000 - END_SLACK_MS) return true;
  return !hasNext && !repeatAll;
}
