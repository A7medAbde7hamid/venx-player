// Venx — adopting a live session on a cold start.
//
// The service keeps its own queue and keeps playing with the app closed, so on the way
// back in the page has nothing. This turns what the session reports into the queue, the
// index and the transport state the screen needs. Pure on purpose: a wrong index here is
// a skip that plays the wrong track, so it is tested on its own.

/**
 * @param {object|null} state  what the native session reported:
 *   { queue: [{uri,title,artist,album}], index, position, duration, playing, shuffle, repeat }
 * @param {Array} tracks       the library's tracks, matched back by uri
 * @returns {null|{queue,index,current,playing,position,duration,shuffle,repeat}}
 *   null when the session is empty, which is the signal to open clean.
 */
export function adoptFromSession(state, tracks) {
  const items = Array.isArray(state?.queue) ? state.queue : [];
  if (!items.length) return null;

  const byUri = new Map();
  for (const t of (tracks || [])) if (t && t.uri) byUri.set(t.uri, t);

  // One to one with the session, including items the library no longer has: a skip is
  // sent back to the session by index, so dropping one would point every later skip at
  // the wrong track.
  const queue = items.map((it, i) => byUri.get(it.uri) || {
    id: 'session:' + (it.uri || i),
    title: it.title || '',
    artist: it.artist || '',
    album: it.album || '',
    uri: it.uri || '',
    duration: 0,
    sessionOnly: true,
  });

  const rawIndex = Number(state.index);
  const index = Number.isFinite(rawIndex)
    ? Math.max(0, Math.min(queue.length - 1, Math.trunc(rawIndex)))
    : 0;

  const repeat = ['one', 'all', 'off'].includes(state.repeat) ? state.repeat : 'off';
  return {
    queue,
    index,
    current: queue[index],
    playing: !!state.playing,
    position: Number(state.position) > 0 ? Number(state.position) : 0,
    duration: Number(state.duration) > 0 ? Number(state.duration) : (queue[index].duration || 0),
    shuffle: !!state.shuffle,
    repeat,
  };
}
