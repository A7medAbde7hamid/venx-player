// When an "ended" from the phone is really the end of a track.
//
// The phone reports ENDED for a moment while a playlist is being replaced, and for an item
// that could not be opened at all. Advancing on those walks down the queue one track at a
// time while the first track never plays - the regression 0.2.270 shipped. The same rule
// exists in Java (playback/EndedRule) for the notification side.
export const END_SLACK_MS = 500;

/** True when a track that reported "ended" actually reached its end. */
export function endIsReal({ pos = 0, dur = 0 } = {}) {
  const p = Number(pos) || 0;
  const d = Number(dur) || 0;
  if (d <= 0) return false;                     // no duration: the item never opened
  return p * 1000 >= d * 1000 - END_SLACK_MS;   // seconds in, compared in ms
}
