// Venx — the player. One audio element, a queue, and the small extras that
import { t, tf } from './i18n.js';
// make a phone player feel finished: speed, volume, sleep timer, media keys.
import { bus, clamp, fmtTime, toast, withdrawToast, ensureArt } from './ui.js';
import { getMeta, setMeta, getSettings, setSettings } from './db.js';
import { native } from './native.js';
import { endIsReal } from './playbackrules.js';
import { failureAction, isConsecutive } from './failpolicy.js';
import { Continuation, tailRows, rehandRows, chunksOf, handOff, answer, pushWithAnswer } from './continuation.js';

const audio = () => document.getElementById('audio');
const isNative = () => native.available();

// The Android build never touches an <audio> element: WebView audio dies when
// the app goes to the background. Position and duration come from ExoPlayer.
// The session always carries a second line. An untagged file used to leave it
// empty, which reads as an unfinished card on the launcher.
function sessionArtist(t) {
  const clean = (v) => (v && !/^<unknown>$/i.test(String(v).trim()) ? String(v).trim() : '');
  return clean(t?.artist) || clean(t?.album) || 'Venx';
}

export function setLoading(on) {
  const v = !!on;
  if (player.loading === v) return;
  player.loading = v;
  syncPlayState();
  bus.emit('state', player);
}

export function position() {
  // while a track is opening, the clock belongs to that track, not to the one
  // that is still finishing: the screen already shows the new title
  if (player.loading) return 0;
  if (isNative()) return player._pos || 0;
  const a = audio();
  return a && isFinite(a.currentTime) ? a.currentTime : 0;
}
export function duration() {
  if (isNative()) return player._dur || player.current?.duration || 0;
  const a = audio();
  return a && isFinite(a.duration) && a.duration > 0 ? a.duration : (player.current?.duration || 0);
}

export const player = {
  queue: [],          // array of track objects
  index: -1,
  playing: false,
  // true from the moment the screen switches to a new track until sound is
  // actually coming out of it. The artwork and title change on the tap; this is
  // what stops the transport claiming "playing" while the file is still opening.
  loading: false,
  shuffle: false,
  repeat: 'off',      // off | all | one
  rate: 1,
  volume: 1,
  muted: false,
  sleep: null,        // { mode:'time', endsAt } | { mode:'track' }
  context: 'Library',
  current: null,
  _order: [],         // shuffle order (indices into queue)
  _orderPos: 0,
  _resolve: null,     // fn(track) -> Promise<url>
  _persistTimer: null,
  _sleepTimer: null,
};

// The selection counter continues from the last page load, never from 1 again. See
// bumpQueueGen: the phone refuses a tail it has already seen owned by the page.
try { player._queueGen = Number(localStorage.getItem('venx.qgen')) || 0; } catch { player._queueGen = 0; }

// What counts as listening: position that moved forward while playing. A jump
// is a seek, a long gap is a stall or a backgrounded tab, and neither is time
// spent listening. One start becomes one play, however many screens ask.
const listen = { id: '', ms: 0, saved: 0, lastPos: null, lastAt: 0, counted: false };

function flushListen(countPlay = false) {
  const id = listen.id;
  const add = listen.ms - listen.saved;
  if (!id || (add < 1000 && !countPlay)) return;
  listen.saved = listen.ms;
  import('./library.js').then((m) => m.recordListening(id, add, countPlay)).catch(() => {});
}

function listenReset(track) {
  flushListen();
  listen.id = track?.id || '';
  listen.ms = 0; listen.saved = 0; listen.lastPos = null; listen.lastAt = Date.now(); listen.counted = false;
}

function listenSample(pos, dur) {
  if (!listen.id || !player.playing) { listen.lastPos = pos; listen.lastAt = Date.now(); return; }
  const now = Date.now();
  if (listen.lastPos != null) {
    const dt = (now - listen.lastAt) / 1000;
    const moved = pos - listen.lastPos;
    if (moved > 0 && dt > 0 && dt < 10 && moved <= Math.max(2.5, dt * 2)) {
      listen.ms += moved * 1000;
      const need = Math.min(30, Math.max(5, (dur || player.current?.duration || 0) * 0.5));
      if (!listen.counted && listen.ms >= need * 1000) {
        listen.counted = true;
        flushListen(true);
      } else if (listen.ms - listen.saved >= 15000) {
        flushListen();
      }
    }
  }
  listen.lastPos = pos;
  listen.lastAt = now;
}

export function initPlayer({ resolve }) {
  player._resolve = resolve;
  bus.on('track', (track) => { if ((track?.id || '') !== listen.id) listenReset(track); });
  const a = audio();
  a.volume = player.volume;
  a.playbackRate = player.rate;

  a.addEventListener('timeupdate', () => {
    bus.emit('time', { t: a.currentTime, d: isFinite(a.duration) ? a.duration : player.current?.duration || 0 });
    listenSample(a.currentTime, isFinite(a.duration) ? a.duration : 0);
    schedulePersist();
  });
  a.addEventListener('loadedmetadata', () => {
    bus.emit('time', { t: a.currentTime, d: a.duration });
    if (player.current && (!player.current.duration || Math.abs(player.current.duration - a.duration) > 2)) {
      player.current.duration = Math.round(a.duration);
      bus.emit('track-meta', player.current);
    }
    applyRate();
  });
  a.addEventListener('play', () => { player.playing = true; syncPlayState(); startFadeLoop(); });
  a.addEventListener('pause', () => { player.playing = false; flushListen(); syncPlayState(); stopFadeLoop(); });
  a.addEventListener('ended', onEnded);
  a.addEventListener('error', () => {
    if (!player.current) return;
    console.warn('audio error', a.error);
    const gone = player.current;
    player.playing = false;
    player.loading = false;
    syncPlayState();
    // clear the dead source, or every later press of play retries the same broken URL
    try { a.removeAttribute('src'); a.load(); } catch {}
    import('./library.js').then(async ({ forgetResolved, markMissing, removeTrack }) => {
      forgetResolved(gone.id);
      await markMissing(gone.id, true);
      const { toastAction } = await import('./ui.js');
      toastAction(tf('cantPlayMoved', { title: gone.title }), t('removeFromLibrary'), async () => {
        await removeTrack(gone.id);
        bus.emit('library', null);
      }, 9000);
    }).catch(() => { toast(tf('cantPlay', { title: gone.title })); });
  });

  if (isNative()) {
    native.onModes?.((m) => mirrorModes(m));
    native.onProgress((d) => {
      // A progress tick from the track that is still finishing arrives after the screen
      // has already switched. Taking its position put the lyrics a minute into a song
      // that had not started - which is why the words led the audio on the slow starts
      // and looked fine on the fast ones. While a track is opening, a position further
      // in than the tap could account for is the old track's, not this one's.
      if (player.loading) {
        // how far into the track could it possibly be, counting from the moment the
        // load started plus wherever it was asked to begin
        const elapsed = performance.now() - (player._trackStartAt || performance.now());
        const ceiling = (player._loadSeek || 0) * 1000 + elapsed + 2500;
        if (Number(d.position) > ceiling) return;      // the track that is still finishing
      }
      player._pos = d.position || 0;
      player._dur = d.duration || player.current?.duration || 0;
      if (d.playing !== player.playing) { player.playing = !!d.playing; syncPlayState(); }
      if (d.playing && player.loading) {
        setLoading(false);
        if (player._pressAt) {
          const ms = Math.round(performance.now() - player._pressAt);
          player._pressAt = 0;
          player._pressEpoch = 0;
          // A track that started playing is proof the run of failures is over: waiting for a
      // five-second gap would count a folder where every other file is broken as a run.
      failedInARow = 0;
      failedAt = 0;
      import('./diag.js').then((d2) => d2.playback('started', { ms })).catch(() => {});
        }
      }
      bus.emit('time', { t: player._pos, d: player._dur });
      listenSample(player._pos, player._dur);
      schedulePersist();
    });
    native.onEnded(() => onEnded());
    native.onItemChanged?.((d) => {
      // The phone's timeline does not have to start at the first row of the queue: a
      // seeded window starts at the track he tapped. The base says which queue row
      // the phone's item 0 is, so a transition maps back to the right track.
      const rows = player._nativeRows || [];
      const raw = Number(d?.index);
      const i = Number.isFinite(raw) && rows[raw] != null
        ? rows[raw]
        : (Number(player._nativeBase) || 0) + raw;
      if (!Number.isFinite(i) || i === player.index || !player.queue[i]) return;
      import('./diag.js').then((d) => d.playback('advance', {
        by: 'service', why: 'item-changed', from: player.index, to: i, raw,
      })).catch(() => {});
      setIndex(i);
      player.current = player.queue[i];
      player._trackStartAt = performance.now();
      player._dur = player.current.duration || 0;
      bus.emit('track', player.current);
      setMediaSession(player.current);
      syncPlayState();
      topUpNativeWindow();
    });
    native.onError((msg) => {
      player.lastError = msg;
      // A track that cannot play must never stop an album. Consecutive failures are counted
      // so a broken folder cannot run through every row in silence either.
      failedInARow = isConsecutive(failedAt, performance.now()) ? failedInARow + 1 : 1;
      failedAt = performance.now();
      const stuck = player.current;
      const action = failureAction({ consecutive: failedInARow, index: player.index, length: player.queue.length });
      if (action.advance) {
        setTimeout(() => {
          if (player.current !== stuck) return;
          import('./diag.js').then((d) => d.playback('advance', {
            by: 'page', why: 'track-failed', from: player.index, to: player.index + 1,
          })).catch(() => {});
          next(true);
        }, 300);
      } else if (action.say) {
        // Also when the failed row is the last one: nowhere to advance to is still a thing
        // to say, not silence.
        toast(t('playbackFailedPlain'), 6000);
      }
      import('./diag.js').then((d) => d.log('playback-error', { where: 'native', message: msg })).catch(() => {});
      player.playing = false;
      setLoading(false);
      syncPlayState();
      bus.emit('playback-error', msg);
      // The native handler is the one that fires on his phone, and it used to say only
      // "something went wrong, try again" - which asks him to retry a file that is not
      // there, and leaves the dead row looking playable. Same treatment as the web
      // path: name the track, say it moved, offer to take it out, mark it missing.
      const gone = player.current;
      if (!gone) { toast(t('playbackErrorPlain'), 5000); return; }
      import('./library.js').then(async ({ forgetResolved, markMissing, removeTrack }) => {
        forgetResolved(gone.id);
        await markMissing(gone.id, true);
        const { toastAction } = await import('./ui.js');
        toastAction(tf('cantPlayMoved', { title: gone.title }), t('removeFromLibrary'), async () => {
          await removeTrack(gone.id);
          bus.emit('library', null);
        }, 9000);
      }).catch(() => { toast(tf('cantPlay', { title: gone.title })); });
    });
  }

  if ('mediaSession' in navigator) {
    navigator.mediaSession.setActionHandler('play', () => play());
    navigator.mediaSession.setActionHandler('pause', () => pause());
    navigator.mediaSession.setActionHandler('nexttrack', () => player.next());
    navigator.mediaSession.setActionHandler('previoustrack', () => player.prev());
    navigator.mediaSession.setActionHandler('seekbackward', () => player.seekBy(-10));
    navigator.mediaSession.setActionHandler('seekforward', () => player.seekBy(10));
    navigator.mediaSession.setActionHandler('seekto', (e) => { if (e.seekTime != null) player.seekTo(e.seekTime); });
  }

  restore();
}

function syncPlayState() {
  document.body.dataset.playing = String(player.playing);
  bus.emit('state', player);
  if ('mediaSession' in navigator) {
    try { navigator.mediaSession.playbackState = player.playing ? 'playing' : 'paused'; } catch { /* noop */ }
  }
}

async function restore() {
  const s = await getSettings();
  player.volume = typeof s.volume === 'number' ? s.volume : 1;
  player.rate = s.rate || 1;
  player.crossfade = Number(s.crossfade) || 0;
  if (isNative()) native.setCrossfade(player.crossfade);
  const a = audio();
  a.volume = player.volume;
  a.playbackRate = player.rate;
  bus.emit('volume', player.volume);
  bus.emit('rate', player.rate);
}

// ---------- queue ----------
/** The bounded window the phone is given before the sound starts: the track he asked
 *  for and the ones after it, up to `size`. Repeat all wraps; repeat off stops at the
 *  end of the list, because inventing a track past the end is not the same as playing
 *  one. Pure, so the window can be tested without a phone. */
export function windowOf(order, at0, repeat, size = 20) {
  const list = Array.isArray(order) ? order : [];
  if (!list.length) return [];
  const at = Math.max(0, Math.min(at0, list.length - 1));
  const out = [list[at]];
  for (let k = 1; k < size; k++) {
    const i = at + k;
    if (i < list.length) { out.push(list[i]); continue; }
    // Past the end only repeat all has anywhere to go, and it stops when it comes
    // back round to the track it started on - by position, not by id, because a
    // queue may legitimately hold the same track twice.
    if (repeat !== 'all') break;
    const j = i % list.length;
    if (j === at) break;
    out.push(list[j]);
  }
  return out;
}

/** The same window, over a queue of tracks rather than a list of positions. */
export function windowAfter(queue, start, repeat, size = 20) {
  const list = Array.isArray(queue) ? queue : [];
  if (!list.length) return [];
  return windowOf(list, start, repeat, size);
}

/** The queue indices in the order they will play: his shuffle order when shuffle is
 *  on, the library order when it is not. The phone is given rows from this order, so a
 *  backgrounded app plays the same next track the screen would have played. */
function playbackOrder() {
  if (!player.shuffle || !player._order.length) return player.queue.map((_, i) => i);
  return player._order.slice();
}

export async function setQueue(tracks, startIndex = 0, context = 'Library', { autoplay = true } = {}) {
  // One song tapped on its own used to be a queue of one: no next, no previous, and a
  // notification that honestly offered neither. If he tapped a single song, the album
  // it belongs to (or the library, when it belongs to no album) is the queue.
  // A list is played as it was given, however short: widening one row into an album
  // changed what he had chosen.
  player.queue = tracks.slice();
  player.context = context;
  player.index = clamp(startIndex, 0, tracks.length - 1);
  buildShuffleOrder();
  // On the phone the queue belongs to ExoPlayer: that is what makes next and
  // previous in the notification work, and what keeps playing across tracks
  // with the screen off. One item at a time stays as the fallback.
  player._nativeQueue = false;
  bumpQueueGen();
  if (isNative() && player.queue.length > 1) {
    const ok = await handQueueToNative();
    if (ok) return;
  }
  await loadCurrent({ autoplay });
}

// Land the whole queue behind the sound, then say how long it took. The two numbers
// on Device check are now different moments: tap to first sound, and tap to the queue
// being in place. When the first is small and the second is large, the trade is
// visible instead of invisible.
// What the session actually holds, written down where Device check can read it. Next
// is only offered by Android when the timeline has an item after the current one, so
// this number is the difference between a shade row with next and one without.
function logTimeline(where) {
  if (!isNative()) return;
  Promise.resolve(native.getState()).then((s) => {
    const items = Number(s?.count || 0);
    const index = Number(s?.index || 0);
    const next = items > index + 1 || player.repeat === 'all';
    import('./diag.js').then((d) => d.playback('timeline', { where, items, index, next })).catch(() => {});
  }).catch(() => {});
}

function landFullQueue(track, pressAt) {
  const deadline = performance.now() + 3000;
  let tries = 0;
  const attempt = () => {
    if (player.current !== track) return;                 // a newer tap owns the player
    if (player.loading && performance.now() < deadline) { setTimeout(attempt, 80); return; }
    if (player.current !== track) return;
    pushQueueToPlayer().then((res) => {
      // The push used to fail into silence three times and leave the phone holding one
      // item while the screen showed 224. The answer is written down now, with the
      // numbers, so the next report says which of the two it was.
      import('./diag.js').then((d) => d.playback('queue-push', {
        ok: !!res?.ok, sent: player.queue.length, got: Number(res?.count || 0),
        error: String(res?.error || ''), ms: Number(res?.ms || 0),
      })).catch(() => {});
      if (!res?.ok) {
        const refused = new Error('queue push refused');
        refused.unknown = !!res?.unknown;      // silence is not a refusal, and is not retried
        throw refused;
      }
      if (Number(res?.count || 0) < Math.min(player.queue.length, 2)) throw new Error('queue landed short');
      if (player.current !== track) return;
      // The phone took every row, or it did not. The flag is set from the count the push
      // reported, not from the call having answered: a truncated timeline that the page
      // believes is whole is worse than a slow one.
      if (Number(res?.count || 0) !== player.queue.length) {
        import('./diag.js').then((d) => d.playback('queue-short', {
          where: 'land', sent: player.queue.length, landed: Number(res?.count || 0),
        })).catch(() => {});
        return;
      }
      player._nativeQueue = true;
      player._nativeBase = 0;            // the whole queue is on the phone, from row 0
      // And the phone's rows are now the queue, not the seed window. Leaving the seed
      // here made every transition after the queue landed map through it: row 0 was the
      // identity by luck, every other row moved by the window's start.
      player._nativeRows = null;
      // The queue landed, so whatever was said about the tail or the push is no longer
      // true: a message that outlives the failure it described is the same lie as
      // silence was, in the other direction.
      withdrawToast('queue-push');
      withdrawToast('tail');
      const ms = Math.round(performance.now() - pressAt);
      import('./diag.js').then((d) => d.playback('queue-ready', { ms, items: player.queue.length })).catch(() => {});
      logTimeline('queue-landed');
    }).catch((err) => {
      // A push the phone never answered is unknown, not failed: sending again would replace
      // a timeline that may already be the right one, which is what he hears as the song
      // restarting. Unknown is written down and left alone.
      if (err && err.unknown) {
        import('./diag.js').then((d) => d.playback('queue-unknown', { items: player.queue.length })).catch(() => {});
        return;
      }
      // One failed push used to leave the service holding a single item for the rest of
      // the session, and with one item the shade offers no next button. Keep trying a
      // few times, then say so where Device check can read it.
      if (++tries <= 3 && player.current === track) { setTimeout(attempt, 500); return; }
      import('./diag.js').then((d) => d.playback('queue-failed', { tries })).catch(() => {});
      // The same treatment the tail failure got: if the phone never took the queue, next
      // and previous stop working with the app closed, and silence leaves him pressing a
      // button that looks fine. Its own sentence and its own name: "the queue" and "the
      // rest of the queue" are two different failures, and one message for both was
      // unreadable without the log. Keyed, so a later push that works takes it back.
      toast(t('queuePushFailed'), 6000, 'queue-push');
    });
  };
  setTimeout(attempt, 60);
}

async function handQueueToNative() {
  const start = player.index;
  const track = player.queue[start];
  if (!track) return false;
  // A list of one is played as one. This used to widen a single-row queue to the whole
  // library so the shade would offer a next button, which changed what he had chosen;
  // a broader list is only ever used when he opened the song from that list.
  try {
    // No artwork here: it used to be fetched before the items were built, which put
    // 50-300ms in front of the first sample on a large cover. The cover is pushed
    // onto the playing track afterwards.
    const item = nativeItem;
    // The queue lands behind the sound, not in front of it - and so does the work of
    // building it. Mapping the whole library (473 items on his phone) and pushing it
    // across the bridge used to happen before the first sample, which is where a
    // 1.4-second tap came from. One item goes over now; the rest follows once sound
    // is coming out.
    const pressAt = player._pressAt || performance.now();
    // What the bridge is given is a wall-clock stamp: the plugin measures against
    // System.currentTimeMillis(). The page keeps _pressAt for its own measurement.
    const tapAt = player._pressEpoch || 0;
    // The phone is given the track he asked for and the one after it, before the sound
    // starts. One item alone meant that a song ending in the background had nowhere to
    // go until the page woke up - which is exactly the report.
    // A bounded window, not one item: the track he asked for and the ones after it,
    // up to twenty. The phone can then move to the next track on its own when a song
    // ends with the app in the background, which is the whole point - and the rest of
    // the queue still follows behind the sound.
    const order = playbackOrder();
    const at = player.shuffle ? Math.max(0, player._orderPos) : start;
    const seedRows = windowOf(order, at, player.repeat, 20);
    const seed = seedRows.map((qi) => item(player.queue[qi]));
    // Which queue row each of the phone's items is. A window that wraps, or one built
    // from a shuffle order, cannot be described by a single starting number.
    player._nativeRows = seedRows;
    player._nativeBase = seedRows[0] ?? start;
    player._seedEnd = at + seedRows.length;
    player._cont = new Continuation(player._queueGen, player._seedEnd);
    const pending = native.setPlaylist(seed, 0, 0, tapAt, player._queueGen);
    // The seed keeps its 150ms window, and it is a deadline like any other: a call that
    // never answers is reported as no-answer and the tap carries on with the fallback,
    // which is what the null from the old race meant.
    const res = await answer(() => pending, 150);
    if (res && !res.ok && res.error !== 'superseded' && res.error !== 'no-answer') return false;
    if (res && res.error === 'superseded') return true;      // a newer tap owns the player
    pending.then((late) => {
      // A late failure used to leave a spinner and no sound: the 150ms path had already
      // set current, playing and loading, and setQueue had returned without ever calling
      // loadCurrent. Fall back to the single-item path instead of a dead tap.
      if (late && !late.ok && late.error !== 'superseded') {
        // A tap he has already left must not start playing over the one he is on:
        // handQueueToNative never supersedes a load, so nothing else guards this.
        if (player.current !== track) return;
        player._nativeQueue = false;
        loadCurrent({ autoplay: true }).catch((err) => {
          player.loading = false;
          syncPlayState();
          toast(t('playbackFailedPlain'), 4000);
        });
      }
    }).catch(() => {});
    // only if this is still the track that is playing: a cover that arrives after a
    // skip must not land on the next track
    native.artDataUrl(track).then((a) => { if (a && player.current === track) native.setArt?.(a); }).catch(() => {});
    // The queue is in place a moment after the sound, not before it. Until it lands
    // next/previous fall back to the single-item path, which plays the right track -
    // a skip in that window lands on the song he asked for, it just does not use the
    // native queue for that one move.
    player._nativeQueue = false;
    landFullQueue(track, pressAt);
    player.current = track;
    player.loading = true;      // the ticker clears it, and logs the tap's ms
    player._trackStartAt = performance.now();
    player._pos = 0;
    player._loadSeek = 0;
    player._dur = track.duration || 0;
    player.playing = true;
    bus.emit('track', track);
    setMediaSession(track);
    syncPlayState();
    schedulePersist();
    return true;
  } catch { return false; }
}

// The selection counter is what the phone compares a tail against. It used to restart at
// 1 with every page load, so a reloaded page could hand the phone a generation it had
// already seen - and once a generation could be marked page-owned, that tail was refused
// for the rest of the session. It is persisted and only ever moves forward.
/** The service's counter is the one that matters if it is ahead: a page that lost its
 *  storage must not spend a selection per track catching up while playback drops to the
 *  webview path. Ahead is safe, behind is not. */
export function reconcileQueueGen(serviceGen) {
  const svc = Number(serviceGen) || 0;
  if (svc > (Number(player._queueGen) || 0)) {
    player._queueGen = svc;
    try { localStorage.setItem('venx.qgen', String(svc)); } catch { /* it still moves */ }
  }
}

function bumpQueueGen() {
  const next = (Number(player._queueGen) || 0) + 1;
  player._queueGen = next;
  // A new selection starts with a fresh budget and a fresh replacement counter: both are
  // per-selection, so one tap can never be starved by the one before it.
  player._pushTries = 0;
  player._queueEpoch = 0;
  try { localStorage.setItem('venx.qgen', String(next)); } catch { /* it still moves */ }
  return next;
}

function buildShuffleOrder() {
  const n = player.queue.length;
  const idx = Array.from({ length: n }, (_, i) => i);
  if (player.shuffle && n > 1) {
    for (let i = n - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [idx[i], idx[j]] = [idx[j], idx[i]];
    }
    const cur = idx.indexOf(player.index);
    if (cur > 0) { [idx[0], idx[cur]] = [idx[cur], idx[0]]; }
  }
  player._order = idx;
  player._orderPos = Math.max(0, idx.indexOf(player.index));
}

// One owner per load. A second tap supersedes the first: the older load stops
// touching the player as soon as it notices, so a track can never be started,
// interrupted and then restarted by the load that was already on its way.
let loadToken = 0;
function supersedeLoads() { loadToken += 1; return loadToken; }

/** Stops the webview stream, if the fallback is the thing making sound. */
function stopWebFallback() {
  try {
    const a = audio();
    if (a && !a.paused) { a.pause(); a.removeAttribute('src'); a.load?.(); }
  } catch { /* nothing was playing */ }
}

/** The web view's own audio, used only when the phone will not play at all. Returns true
 *  when sound started, so the caller knows whether to keep the error path. */
async function webFallback(track) {
  try {
    const path = await native.stageFile(track.uri || `content://media/external/audio/media/${track.nativeId}`);
    if (!path) return false;
    const a = audio();
    a.src = window.Capacitor.convertFileSrc(path);
    a.playbackRate = player.rate;
    a.volume = player.volume;
    await a.play();
    player.playing = true;
    syncPlayState();
    bus.emit('playback-error', `${player.lastError} (playing through the fallback)`);
    toast(t('fallbackPlaying'), 3500);
    return true;
  } catch {
    return false;
  }
}

async function loadCurrent({ autoplay = true, seek = 0 } = {}) {
  const track = player.queue[player.index];
  if (!track) return;
  const token = supersedeLoads();
  bumpQueueGen();
  const pressAt = performance.now();
  player._pressAt = pressAt;
  player._pressEpoch = Date.now();
  player.current = track;
  advancedFor = null;
  player._trackStartAt = performance.now();
  // The screen switches on the tap, not when Android has finished preparing the
  // file. Waiting for the bridge (artwork read + load round trip) is what made
  // next and back feel like four seconds. Sound follows on its own, and the
  // controls stay honest about the state through syncPlayState.
  player._pos = seek || 0;
  player._loadSeek = seek || 0;
  player._dur = track.duration || 0;
  player.playing = autoplay;
  player.loading = !!autoplay;
  bus.emit('track', track);
  syncPlayState();
  schedulePersist();
  setMediaSession(track);
  prefetchArtForNext();
  // Loudness: apply the measured gain on top of the volume he set, without
  // changing the volume he set.
  applyGain(track);
  // A track can remember its own speed.
  if (typeof track.rate === 'number' && track.rate > 0 && track.rate !== player.rate) {
    player.rate = track.rate;
    applyRate();
    bus.emit('rate', player.rate);
  }
  if (isNative()) {
    try {
      // the art is fetched alongside the load, not in front of it: a track with
      // a large cover must not delay the first sample
      // The cover is not part of the load. Even a 150 ms race put a bridge round trip
      // and an artwork read in front of the first sample; now the item is built and
      // started, and the cover is pushed onto it once it exists.
      const artPromise = native.artDataUrl(track).catch(() => null);
      // A skip lands here, and this used to send one item - which put the phone back
      // in exactly the state that stopped playback in the background. The window goes
      // over again, so a skip keeps the timeline it had.
      const order = playbackOrder();
      const at = player.shuffle ? Math.max(0, player._orderPos) : player.index;
      const seedRows = windowOf(order, at, player.repeat, 20);
      player._nativeRows = seedRows;
      player._seedEnd = at + seedRows.length;
      player._cont = new Continuation(player._queueGen, player._seedEnd);
      player._nativeBase = seedRows[0] ?? player.index;
      const pending = seedRows.length > 1
        ? native.setPlaylist(seedRows.map((qi) => nativeItem(player.queue[qi])), 0, seek || 0, player._pressEpoch || 0, player._queueGen)
        : native.load({
          uri: track.uri || `content://media/external/audio/media/${track.nativeId}`,
          title: track.title, artist: sessionArtist(track), album: track.album || '',
          position: seek || 0,
          t0: player._pressEpoch || 0,
          gen: player._queueGen,
        });
      const res = await answer(() => pending, 2500);
      if (token !== loadToken) return;          // it began, but a newer tap wins
      // A call that has not answered is unknown, not failed. Bringing the service up is
      // the slow part of a cold start, and calling that a failure started the webview
      // fallback while the native call could still land - two players, one of them with no
      // notification. It stays unknown until either the real answer arrives or the
      // backstop below decides.
      const unknown = !res || res.error === 'no-answer';
      if (!unknown && !res.ok) throw new Error(res.error || res.message || 'native load failed');
      let answered = !unknown;
      if (unknown) {
        pending.then((late) => {
          if (!late || !late.ok || token !== loadToken) return;
          answered = true;
          player.lastError = null;
          // The backstop may already have started the webview stream. Two streams is the
          // thing this was supposed to remove, not delay, so the fallback stops here.
          stopWebFallback();
          import('./diag.js').then((d) => d.log('playback', { late: true })).catch(() => {});
        }).catch(() => {});
      }
      artPromise.then((art) => { if (art && token === loadToken) native.setArt?.(art); }).catch(() => {});
      handTailToService(token);
      // the screen was already switched on the tap; this only settles the state
      player._pos = seek || 0;
      player._dur = track.duration || 0;
      player.playing = autoplay;
      syncPlayState();
      // the progress ticker clears loading the moment ExoPlayer is really
      // playing; this is the backstop for a file that never opens
      setTimeout(() => {
        if (token !== loadToken) return;
        setLoading(false);
        // Still nothing at all after the backstop: now the fallback is the only way there
        // is sound, and it is entered with the reason written down.
        if (!answered && !player.playing) {
          player.lastError = 'native load did not answer within 6s';
          webFallback(track).catch(() => {});
        }
      }, 6000);
      return;
    } catch (err) {
      console.warn('native playback failed', err);
      player.lastError = String(err?.message || err);
      import('./diag.js').then((d) => d.log('playback-error', { where: 'load', message: player.lastError })).catch(() => {});
      // Last resort: stage the one track in cache and let the web view play it.
      // It keeps sound working while the app is on screen, and the error stays
      // visible so the native path can be fixed rather than hidden.
      if (await webFallback(track)) return;
      player.playing = false;
      syncPlayState();
      bus.emit('playback-error', player.lastError);
      toast(t('playbackFailedPlain'), 6000);
      return;
    }
  }
  const a = audio();
  try {
    const url = await player._resolve(track);
    if (!url) throw new Error('no source');
    a.src = url;
    a.load();
    applyRate();
    a.currentTime = seek || 0;
    if (autoplay) {
      await a.play().catch(() => { player.playing = false; syncPlayState(); });
      if (token === loadToken) setLoading(false);
      if (player._pressAt) {
        const ms = Math.round(performance.now() - player._pressAt);
        player._pressAt = 0;
        player._pressEpoch = 0;
        import('./diag.js').then((d2) => d2.playback('started', { ms, track: player.current?.title || '' })).catch(() => {});
      }
      prefetchSourceForNext();
    } else {
      setLoading(false);
    }
  } catch (err) {
    console.warn('resolve failed', err);
    toast(tf('couldntOpen', { title: track.title }));
    player.playing = false;
    syncPlayState();
    return;
  }
  bus.emit('state', player);
  schedulePersist();
}

// In a tab the next file has to be opened before the current one ends, or the
// join is silent for as long as that file takes to read. The phone does not
// need this: it already holds the whole queue. This warms the same URL cache
// the player reads from, so the join only pays for the decoder, not the file.
let prefetchSrc = null;
function prefetchSourceForNext() {
  if (isNative() || prefetchSrc || !player._resolve) return;
  const n = player.queue.length;
  if (!n) return;
  let nextIndex;
  if (player.shuffle) {
    nextIndex = player._order[player._orderPos + 1];
    if (nextIndex == null && player.repeat === 'all') nextIndex = player._order[0];
  } else {
    nextIndex = player.index + 1 < n ? player.index + 1 : (player.repeat === 'all' ? 0 : -1);
  }
  const track = player.queue[nextIndex];
  if (!track || track.id === player.current?.id) return;
  prefetchSrc = (async () => {
    try {
      const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 300));
      await new Promise((r) => idle(r, { timeout: 1500 }));
      if (player.current?.id === track.id) return;   // already there
      await player._resolve(track);
    } catch { /* a prefetch that fails changes nothing */ }
    finally { prefetchSrc = null; }
  })();
}

let prefetching = null;
function prefetchArtForNext() {
  if (!isNative() || prefetching) return;
  const nextTrack = player.queue[(player.index + 1) % Math.max(1, player.queue.length)];
  if (!nextTrack || !nextTrack.artId) return;
  prefetching = (async () => {
    try {
      const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 400));
      await new Promise((r) => idle(r, { timeout: 1500 }));
      if (player.current?.id === nextTrack.id) return;   // already there
      await ensureArt(nextTrack.artId);                  // fills the art cache
    } catch { /* a prefetch that fails changes nothing */ }
    finally { prefetching = null; }
  })();
}

async function setMediaSession(track) {
  if (!('mediaSession' in navigator) || !window.MediaMetadata) return;
  try {
    let artwork = [];
    if (track.artId) {
      const url = await ensureArt(track.artId);
      if (url) artwork = [{ src: url, sizes: '512x512', type: 'image/jpeg' }];
    }
    navigator.mediaSession.metadata = new MediaMetadata({
      title: track.title,
      artist: sessionArtist(track),
      album: track.album || '',
      artwork,
    });
  } catch { /* noop */ }
}

/** The current row and its place in the play order move together, or they do not move.
 *  They were set by hand in several places, and a path that moved one without the other
 *  left the seed starting from a row the screen was not showing. */
function setIndex(i) {
  player.index = i;
  player._orderPos = Math.max(0, player._order.indexOf(i));
}

export function playIndex(i, { autoplay = true } = {}) {
  if (i < 0 || i >= player.queue.length) return;
  setIndex(i);
  if (player._nativeQueue && isNative()) {
    supersedeLoads();
    const track = player.queue[i];
    player.current = track;
    player._trackStartAt = performance.now();
    player._pos = 0;
    player._dur = track.duration || 0;
    player.playing = autoplay;
    player.loading = !!autoplay;
    // the audio command leaves before anything is drawn: the skip is what he is
    // waiting for, and the artwork must never stand in front of it
    const skip = native.skipToIndex(i);
    bus.emit('track', track);
    setMediaSession(track);
    syncPlayState();
    skip.then((r) => {
      if (r?.ok) return;
      player._nativeQueue = false;
      loadCurrent({ autoplay });
    }).catch(() => { player._nativeQueue = false; loadCurrent({ autoplay }); });
    return;
  }
  loadCurrent({ autoplay });
}

export async function playTracks(tracks, track, context) {
  const i = tracks.findIndex((t) => t.id === track.id);
  // A list that was chosen on purpose - a playlist, an album, a folder - is played as
  // it is, even when it holds one row. Widening is opt-in per call, never a default.
  await setQueue(tracks, i < 0 ? 0 : i, context);
}

// The equaliser lives on the native audio session, so it has to be re-applied
// whenever the session is recreated by a new track.
export async function applyEqualizer() {
  const { getSettings } = await import('./db.js');
  const st = await getSettings();
  const eq = st.eq;
  if (!eq) return;
  const { native } = await import('./native.js');
  if (!native.available()) return;
  const res = await native.setEqualizer(!!eq.enabled, eq.bands || [0, 0, 0, 0, 0]);
  import('./diag.js').then((d) => d.equalizer(res)).catch(() => {});
}

export function toggle() { if (player.playing) pause(); else play(); }
export function play() {
  // A track that starts again may end for real, so the end guard is cleared here and
  // on every load: it exists to catch the same end arriving twice, not a replay.
  advancedFor = null;
  const expect = player._pausedAt ?? 0;
  import('./diag.js').then((d) => {
    d.playback('resume', { pos: Math.round(position() * 10) / 10, expect, native: isNative() });
  }).catch(() => {});
  if (isNative()) { native.play(); player.playing = true; syncPlayState(); return; }
  audio().play().catch(() => {});
}
export function pause() {
  player._pausedAt = Math.round(position() * 10) / 10;
  import('./diag.js').then((d) => {
    d.playback('pause', { pos: player._pausedAt, native: isNative() });
  }).catch(() => {});
  if (isNative()) { native.pause(); player.playing = false; syncPlayState(); return; }
  audio().pause();
}

export function next(auto = false) {
  if (auto) lastAdvanceAt = performance.now();
  if (!player.queue.length) return;
  if (auto && player.repeat === 'one') { seekTo(0); play(); return; }
  if (player.shuffle) {
    if (player._orderPos < player._order.length - 1) { player._orderPos++; playIndex(player._order[player._orderPos]); }
    else if (player.repeat === 'all') { buildShuffleOrder(); player._orderPos = 0; playIndex(player._order[0]); }
    else { pause(); seekTo(0); }
    return;
  }
  if (player.index < player.queue.length - 1) playIndex(player.index + 1);
  else if (player.repeat === 'all') playIndex(0);
  else { pause(); seekTo(0); }
}

export function prev() {
  if (!player.queue.length) return;
  if (position() > 3.5) { seekTo(0); return; }
  if (player.shuffle) {
    if (player._orderPos > 0) { player._orderPos--; playIndex(player._order[player._orderPos]); }
    else { seekTo(0); }
    return;
  }
  if (player.index > 0) playIndex(player.index - 1);
  else seekTo(0);
}

let lastAdvanceAt = 0;
let advancedFor = null;
// Consecutive failures and when the last one was: one broken file advances the queue, a
// broken folder stops and says so.
let failedInARow = 0;
let failedAt = 0;

// The rest of the queue, handed to the service so it can keep going on its own. This
// runs after the seed has already started the sound: the rows are mapped on a worker
// thread on the native side, and nothing here waits for it, so the tap-to-first-sound
// path is untouched.
function handTailToService(token) {
  if (!isNative() || player._nativeQueue) return;
  const from = Number(player._seedEnd) || 0;
  const order = playbackOrder();
  // Every row after the window, with no cap: the whole queue goes over, in the batches
  // the bridge takes. With repeat all it wraps to the start as well.
  const rest = tailRows(order, from, player.repeat).map((qi) => player.queue[qi]).filter(Boolean);
  if (!rest.length) return;
  const gen = player._queueGen;
  const cont = player._cont;
  const CHUNK = 400;
  const batches = chunksOf(rest, CHUNK);
  // Ownership is claimed before the bridge call, not after it: until the phone answers,
  // the page appends nothing, so a delayed acknowledgement cannot race a fallback.
  if (cont) cont.claim(gen);
  // The batches, the deadlines and the ownership hand-back all live in continuation.js,
  // where they are tested with a bridge that hangs and a bridge that fails halfway.
  // Nothing here waits on an answer that may never come: a call that never settles is a
  // refusal after the wait, and the page takes the rows back.
  handOff({
    expected: rest.length,
    first: (batches[0] || []).map(nativeItem),
    more: batches.slice(1).flat().map(nativeItem),
    gen,
    cont,
    chunk: CHUNK,
    send: {
      setTail: (rows, g) => native.setTail?.(rows, g),
      extendTail: (rows, g) => native.extendTail?.(rows, g),
    },
  }).then((v) => {
    if (player._cont !== cont) return;              // a newer selection owns the player now
    if (v.ok) player._tailRows = v.landed;
    if (v.ok) withdrawToast('tail');                // the rows landed after all
    // Named, not swallowed, and with both numbers: how many rows were sent and how many
    // the phone took. "ok" alone said success for a tail that stopped halfway.
    import('./diag.js').then((d) => d.playback('tail', {
      ok: v.ok, landed: v.landed, expected: v.expected, error: v.error || '', owner: v.state,
    })).catch(() => {});
    // Said once, not every track: if the phone did not get the rest of the queue, next
    // and previous stop working with the app closed, and silence would leave him
    // pressing a button that looks fine.
    if (!v.ok) {
      toast(t('queueTailFailed'), 6000, 'tail');
    }
  }).catch(() => {});
}

// The phone holds a window of twenty, so a long album would run out of next item
// after the twentieth track if the full queue never landed. When the window gets
// short, the rows that follow it are appended instead of the queue being replaced,
// which would restart the track that is playing.
// The order changed under a queue the phone is already playing. The rows still waiting
// are replaced with the new order; what is already in the timeline stays, so the track
// that is playing is never restarted.
function rehandOrder() {
  if (!isNative() || player._nativeQueue || !player._cont) return;
  const gen = player._queueGen;
  const cont = player._cont;
  // By identity, not by index: the cursor is an offset in the old order and means
  // nothing in the new one. The rows after the track that is playing are the rows to
  // hand over.
  const order = playbackOrder();
  // No anchor, no re-hand. An empty answer from the identity lookup means the playing
  // row is not in the new order at all, and sending that empty list would clear the rows
  // still waiting: the timeline would play out and the queue would stop.
  if (order.indexOf(player.index) < 0) return;
  const rows = rehandRows(order, player.index, player.repeat);
  const items = rows.map((qi) => player.queue[qi]).filter(Boolean).map(nativeItem);
  handOff({
    expected: items.length,
    first: items,
    more: [],
    gen,
    cont,
    send: { setTail: (list, g) => native.resetTail?.(list, g) },
    wait: 2500,
  }).then((v) => {
    if (player._cont !== cont) return;
    if (v.ok) { withdrawToast('rehand'); return; }
    import('./diag.js').then((d) => d.playback('rehand', {
      ok: false, landed: v.landed, expected: v.expected, error: v.error || '',
    })).catch(() => {});
    // A dropped re-hand used to be a diagnostic only: the phone kept the order it had
    // before the shuffle, and nothing on screen said so. Its own sentence now - the
    // order is what failed, not the rows - and keyed, so a re-hand that lands later
    // takes the message back.
    toast(t('queueRehandFailed'), 6000, 'rehand');
  }).catch(() => {});
}

/** The rows the next append should carry, or none. Pure, so the numbering rule can be
 *  tested without a phone: the cursor and the current row are both positions in the
 *  playback order, and the window only runs when the phone is close to the end of what
 *  it holds. */
export function topUpRows(order, cursor, at, repeat, size = 20) {
  if (!Array.isArray(order) || !order.length) return [];
  if (repeat !== 'all' && cursor >= order.length) return [];
  if (cursor - at > 4) return [];
  // Past the end with repeat all the cursor wraps to the start of the order. windowOf
  // clamps an index past the end back onto the last row instead, which would have
  // appended the track that just finished a second time.
  const start = repeat === 'all' ? cursor % order.length : cursor;
  return windowOf(order, start, repeat === 'all' ? 'all' : 'off', size);
}

function topUpNativeWindow() {
  if (!isNative() || player._nativeQueue) return;
  const gen = player._queueGen;
  const cont = player._cont;
  // One owner per selection: while the phone holds the tail the page appends nothing,
  // and while a chunk is in flight a second request cannot send the same rows again.
  if (!cont || !cont.canAppend(gen)) return;
  // The cursor counts in the playback order - that is what the continuation documents and
  // what windowOf consumes - so the row that is playing has to be measured the same way.
  // It was compared against the queue length and subtracted from the queue index, and
  // with shuffle on those are two different numbering schemes: the window then appended
  // the wrong rows, or stopped early.
  const order = playbackOrder();
  const at = player.shuffle ? Math.max(0, player._orderPos) : player.index;
  const rows = topUpRows(order, cont.cursor, at, player.repeat, 20);
  if (!rows.length) return;
  if (!cont.begin(gen)) return;
  const items = rows.map((qi) => nativeItem(player.queue[qi]));
  // Appended, not inserted at a counted index: the index was read and then used, so a
  // change in between put the rows one place off. Appending has no index to get wrong.
  // The same deadline as the tail: a call that never answers must not leave the
  // continuation marked busy, which would stop the page appending for the session.
  handOff({
    expected: items.length,
    first: items,
    more: [],
    gen,
    cont,
    acknowledge: false,          // the page already owns this one; only the cursor moves
    send: { setTail: (rows, g) => native.appendQueueItems?.(rows, g) },
  }).then((v) => {
    if (player._cont !== cont) return;              // a newer selection took over
    cont.end(gen, v.landed, v.ok);
  }).catch(() => {
    if (player._cont === cont) cont.end(gen, 0, false);
  });
}

function onEnded() {
  if (player.sleep?.mode === 'track') { stopSleep(); pause(); seekTo(0); return; }
  // Replacing the timeline makes the phone end the item it was on, and that arrives as an
  // end a moment after a load. A track that has only just started cannot have ended.
  if (performance.now() - (player._trackStartAt || 0) < 1200) {
    import('./diag.js').then((d) => d.playback('advance-ignored', {
      by: 'page', why: 'ended-just-started', index: player.index,
      ms: Math.round(performance.now() - (player._trackStartAt || 0)),
    })).catch(() => {});
    return;
  }
  // A transient "ended" - a playlist being replaced, an item that never opened - is not an
  // end. Advancing on one walked down the queue a track at a time, which is what a folder
  // tap did at 0.2.270: the first song played a moment and the next one started.
  if (!endIsReal({
    pos: Number(player._pos) || 0,
    dur: Number(player._dur) || 0,
    hasNext: player.index < player.queue.length - 1,
    repeatAll: player.repeat === 'all',
  })) {
    import('./diag.js').then((d) => d.playback('advance-ignored', {
      by: 'page', why: 'ended-not-real', index: player.index,
      pos: Number(player._pos) || 0, dur: Number(player._dur) || 0,
    })).catch(() => {});
    return;
  }
  // The end can arrive twice for one track. Remember which track was advanced for
  // rather than timing it: a stopwatch guard swallowed a real end on any track
  // shorter than the guard, which is a sting or a broken file, not a duplicate.
  if (advancedFor === player.current) return;
  advancedFor = player.current;
  lastAdvanceAt = performance.now();
  import('./diag.js').then((d) => d.playback('advance', {
    by: 'page', why: 'ended', from: player.index, to: Math.min(player.queue.length - 1, player.index + 1),
  })).catch(() => {});
  next(true);
}

export function seekTo(sec) {
  if (isNative()) {
    const d = duration();
    const t = clamp(sec, 0, d || sec);
    native.seek(t);
    player._pos = t;
    bus.emit('time', { t, d: d || 0 });
    return;
  }
  const a = audio();
  if (!isFinite(a.duration)) return;
  a.currentTime = clamp(sec, 0, a.duration);
  bus.emit('time', { t: a.currentTime, d: a.duration });
}
export function seekFraction(f) {
  const d = duration();
  if (!d) return;
  seekTo(f * d);
}
export function seekBy(delta) {
  seekTo(position() + delta);
}

// Loudness normalisation: the measured level of the current track becomes a
// gain, clamped so nothing is boosted into clipping. A track that has not been
// measured plays at its natural level, which is the honest default.
// A fade at the join: the outgoing track eases down over the last N seconds and
// the incoming one eases up over the first N. The decoder still joins tracks
// without a hole, so this changes loudness, not timing. It is not an overlap -
// that needs two decoders playing at once and a mixer between them, which is
// why the setting is called a fade and not a crossfade.
//
// The phone applies this itself, from the same curve, in the playback service;
// this copy is what a browser tab uses.
export function fadeCurve({ pos = 0, dur = 0, ms = 0, since = Infinity } = {}) {
  if (!ms) return 1;
  let f = 1;
  const remainMs = Math.max(0, (dur - pos) * 1000);
  if (dur > 0 && remainMs < ms) f = Math.min(f, remainMs / ms);
  if (since < ms) f = Math.min(f, since / ms);
  return Math.max(0, Math.min(1, f));
}

function fadeFactor() {
  return fadeCurve({
    pos: position(),
    dur: duration(),
    ms: (Number(player.crossfade) || 0) * 1000,
    since: player._trackStartAt ? performance.now() - player._trackStartAt : Infinity,
  });
}

// In a browser tab there is no service to do the fading, so a small loop does
// it here. It runs only while a fade is switched on and sound is coming out.
let fadeTimer = null;
function startFadeLoop() {
  if (fadeTimer || isNative()) return;
  if (!(Number(player.crossfade) > 0)) return;
  fadeTimer = setInterval(() => {
    if (!player.playing || !(Number(player.crossfade) > 0)) { stopFadeLoop(); return; }
    applyGain(player.current);
  }, 50);
}
function stopFadeLoop() { clearInterval(fadeTimer); fadeTimer = null; }

// what the fade is doing right now, 1 = full volume: used by the tests and by
// anything that wants to show the fade working
export function fadeNow() { return fadeFactor(); }

export function setCrossfade(sec) {
  player.crossfade = Math.max(0, Math.min(12, Number(sec) || 0));
  if (isNative()) native.setCrossfade(player.crossfade);
  applyGain(player.current);
  if (player.crossfade && player.playing) startFadeLoop(); else stopFadeLoop();
}

function applyGain(track) {
  // One owner for the measured gain: the service's normGain, written by setLoudness.
  // Sending volume*gain here as well applied every cut twice - a 6 dB cut played at
  // 0.25 instead of 0.5 - while boosts took the enhancer path and were not doubled,
  // so the two directions disagreed. The slider and the fade own this number.
  const v = clamp(player.volume, 0, 1);
  if (isNative()) native.setVolume(v);
  else {
    const g = gainFor(track, player._settings || { normalise: player.normalise !== false });
    try { audio().volume = clamp(v * g, 0, 1) * fadeFactor(); } catch { /* noop */ }
  }
}

export function gainFor(track, settings) {
  if (!track || settings?.normalise === false) return 1;
  const db = typeof track.loudDb === 'number' ? track.loudDb : null;
  if (db === null) return 1;
  const target = -16;
  const delta = Math.max(-10, Math.min(10, target - db));
  return Math.pow(10, delta / 20);
}

export function setVolume(v, { persist = true } = {}) {
  player.volume = clamp(v, 0, 1);
  player.muted = player.volume === 0;
  if (isNative()) native.setVolume(player.volume); else audio().volume = player.volume;
  bus.emit('volume', player.volume);
  if (persist) setSettings({ volume: player.volume });
}
export function toggleMute() {
  if (player.volume > 0) { player._lastVol = player.volume; setVolume(0); }
  else setVolume(player._lastVol || 0.7);
}

export function setRate(r, { rememberForTrack = true } = {}) {
  player.rate = r;
  applyRate();
  setSettings({ rate: r });
  // remembered per track, because a podcast at 1.5x is not the same wish as a
  // song at 1.5x
  const t = player.current;
  if (rememberForTrack && t && r !== 1) {
    t.rate = r;
    import('./library.js').then((m) => m.updateTrackInfo([t.id], { rate: r })).catch(() => {});
  }
  bus.emit('rate', r);
}
function applyRate() {
  if (isNative()) { native.setRate(player.rate); return; }
  const a = audio();
  if (a) a.playbackRate = player.rate;
  a?.preservesPitch !== undefined && (a.preservesPitch = true);
}

// The session owns shuffle and repeat: the widget writes them there, and a tap on
// the card can leave the app's own flags behind. This keeps the page's idea of the
// mode equal to the phone's, so the button never shows a mode that is not playing.
export function mirrorModes({ shuffle, repeat }) {
  let changed = false;
  let orderStale = false;
  if (typeof shuffle === 'boolean' && player.shuffle !== shuffle) {
    player.shuffle = shuffle;
    orderStale = true;
    changed = true;
  }
  if (repeat && player.repeat !== repeat) { player.repeat = repeat; changed = true; }
  // The order has to follow the mode. Adopting the flag without rebuilding left the
  // shuffle button telling the truth about the phone while the queue still played
  // in the order it had before the tap.
  if (orderStale) buildShuffleOrder();
  if (changed) bus.emit('state', player);
  return changed;
}

export function toggleShuffle() {
  const want = !player.shuffle;
  if (isNative() && native.setShuffleMode) {
    // No local flip: the session sets it, reports back, and the page takes that
    // answer. A second owner is exactly what made the two disagree. The promise
    // resolves after the mode has landed, so a caller that builds a queue right
    // after this gets a shuffled order and not the old one.
    toast(want ? t('shuffleOn') : t('shuffleOff'), 1200);
    return native.setShuffleMode(want).then((m) => {
      if (m) mirrorModes(m);
      rehandOrder();
      return want;
    }).catch(() => want);
  } else {
    player.shuffle = want;
    buildShuffleOrder();
    bus.emit('state', player);
  }
  toast(want ? t('shuffleOn') : t('shuffleOff'), 1200);
}

export function cycleRepeat() {
  const want = player.repeat === 'off' ? 'all' : player.repeat === 'all' ? 'one' : 'off';
  if (isNative() && native.setRepeatMode) {
    toast(want === 'off' ? t('repeatOff') : want === 'all' ? t('repeatQueue') : t('repeatOne'), 1200);
    return native.setRepeatMode(want).then((m) => {
      if (m) mirrorModes(m);
      // Repeat changes what follows the seed: repeat all wraps to the start of the
      // order, repeat off stops at the end of the timeline. Only shuffle used to re-hand
      // the tail, so turning repeat all on left the phone wrapping at the seed window -
      // the track he tapped - and the rows before it never played.
      rehandOrder();
      return want;
    }).catch(() => want);
  } else {
    player.repeat = want;
    bus.emit('state', player);
  }
  toast(want === 'off' ? t('repeatOff') : want === 'all' ? t('repeatQueue') : t('repeatOne'), 1200);
}

// ---------- the queue as something he can change ----------
// Reordering the list without telling the player would leave two orders that
// disagree, so the player is re-sent the whole queue with the current track's
// new index and the position it is already at.
function nativeItem(t) {
  return {
    uri: t.uri || `content://media/external/audio/media/${t.nativeId}`,
    title: t.title || '', artist: sessionArtist(t), album: t.album || '', artUrl: '',
  };
}

// The one place a queue edit becomes real. Every screen goes through these, so
// the list on screen and the queue on the phone cannot drift apart.
export async function insertNext(tracks) {
  const add = (tracks || []).filter(Boolean);
  if (!add.length) return 0;
  const at = player.index + 1;
  player.queue.splice(at, 0, ...add);
  if (native.available()) {
    const epoch = Number(player._queueEpoch) || 0;
    const res = await answer(() => native.insertQueueItems(at, add.map(nativeItem)), 2500);
    // An insert that answers after the timeline was replaced has added its row to a
    // timeline the page no longer describes, and the replacement it lost to did not
    // contain it: the row is in the phone's queue once more than it is in ours. One
    // replacement rewrites the timeline from the page's queue, which is the queue with
    // the row in it exactly once. An insert that simply failed gets the same treatment.
    if (!res?.ok || epoch !== (Number(player._queueEpoch) || 0)) await pushQueueToPlayer();
  }
  bus.emit('queue', player.queue);
  return add.length;
}

export async function addToQueue(tracks) {
  const add = (tracks || []).filter(Boolean);
  if (!add.length) return 0;
  const at = player.queue.length;
  player.queue = player.queue.concat(add);
  if (native.available()) {
    const epoch = Number(player._queueEpoch) || 0;
    const res = await answer(() => native.insertQueueItems(at, add.map(nativeItem)), 2500);
    // An insert that answers after the timeline was replaced has added its row to a
    // timeline the page no longer describes, and the replacement it lost to did not
    // contain it: the row is in the phone's queue once more than it is in ours. One
    // replacement rewrites the timeline from the page's queue, which is the queue with
    // the row in it exactly once. An insert that simply failed gets the same treatment.
    if (!res?.ok || epoch !== (Number(player._queueEpoch) || 0)) await pushQueueToPlayer();
  }
  bus.emit('queue', player.queue);
  return add.length;
}

export async function reorderQueue(from, to) {
  if (from === to || from < 0 || to < 0) return false;
  const q = player.queue.slice();
  if (from >= q.length || to >= q.length) return false;
  const current = q[player.index];
  const [moved] = q.splice(from, 1);
  q.splice(to, 0, moved);
  player.queue = q;
  const at = current ? q.indexOf(current) : 0;
  player.index = at < 0 ? 0 : at;
  if (native.available()) {
    const res = await native.moveQueueItem(from, to);
    if (!res?.ok) await pushQueueToPlayer();
  }
  bus.emit('queue', player.queue);
  return true;
}

/** Empty the queue and stop. The sheet offers this back with an undo, so the caller
 *  keeps the rows it removed. */
export async function clearQueue() {
  pause();
  player.queue = [];
  player.index = 0;
  player.current = null;
  player._pos = 0;
  player._dur = 0;
  player.playing = false;
  syncPlayState();
  bus.emit('queue', null);
  if (isNative()) { try { await native.setPlaylist([], 0, 0); } catch { /* nothing to clear */ } }
  schedulePersist();
}

export async function removeFromQueue(i) {
  if (i < 0 || i >= player.queue.length) return false;
  const wasCurrent = i === player.index;
  const q = player.queue.slice();
  q.splice(i, 1);
  if (!q.length) {
    // removing the last track used to leave it playing with an empty queue: the
    // transport said nothing was queued while the audio kept going. Stop it, clear
    // the current track, and tell both the UI and the phone's own player.
    pause();
    player.playing = false;
    player.loading = false;
    player.queue = [];
    player.index = 0;
    player._pos = 0;
    player._dur = 0;
    player.current = null;
    bus.emit('track', null);
    bus.emit('queue', player.queue);
    if (native.available()) { try { await native.setPlaylist([], 0, 0); } catch {} }
    return true;
  }
  player.queue = q;
  if (wasCurrent) { player.index = Math.min(i, q.length - 1); }
  else if (i < player.index) player.index -= 1;
  if (native.available()) {
    const res = await answer(() => native.removeQueueItem(i), 2500);
    if (!res?.ok) await pushQueueToPlayer();
  }
  bus.emit('queue', player.queue);
  return true;
}

async function pushQueueToPlayer() {
  const gen = player._queueGen;
  const push = async () => {
    if (!native.available()) return { ok: true };
    // Bounded, and bounded here rather than at each caller: the retry below, the late
    // replacement and a queue edit falling back to a push all come through this one
    // place, and together they could keep rewriting the timeline for one selection.
    player._pushTries = (Number(player._pushTries) || 0) + 1;
    if (player._pushTries > 4) {
      import('./diag.js').then((d) => d.playback('queue-push-budget', { tries: player._pushTries })).catch(() => {});
      return { ok: false, error: 'budget' };
    }
    // Seconds, like every other position in the app: the plugin multiplies by 1000 to
    // reach the millisecond the player wants. This used to convert here as well, so the
    // phone was asked to start a thousand times further in than the track had played -
    // past the end of almost every song, which ended it at once and moved to the next
    // item. That is why the row he tapped started and the song below it played.
    const pos = player._pos || 0;
    // The whole queue, so the phone's timeline is the queue and nothing has to be
    // appended behind it: the last argument says so, and the service clears whatever
    // tail it was still holding for this selection.
    return await native.setPlaylist(player.queue.map(nativeItem), player.index, pos, 0, player._queueGen, true);
  };
  // One send, the phone's own answer, and a second send only if the phone refused. A call
  // that has not answered is not a call that failed, and every re-send is a replacement -
  // which restarts the item that is playing. Six restarts came out of one press that way.
  // How long the phone took to answer, in the same units as the rest of the timing lines.
  // This is the number that decides whether the whole queue can go on in the first call:
  // it is the cost of a 152-row set, measured rather than estimated.
  const sentAt = performance.now();
  const { result: res, stale } = await pushWithAnswer({
    send: push,
    current: () => gen === player._queueGen,
  });
  const tookMs = Math.round(performance.now() - sentAt);
  if (stale) {
    // A newer selection owns the player. The answer was about a queue nobody is looking at
    // any more, and applying it would put a stale timeline under a different row.
    import('./diag.js').then((d) => d.playback('queue-stale-answer', { gen })).catch(() => {});
    return { ok: false, stale: true };
  }
  if (res && res.error === 'no-answer') {
    import('./diag.js').then((d) => d.playback('queue-unknown', { items: player.queue.length })).catch(() => {});
    bus.emit('queueStale');
    return { ok: false, unknown: true };
  }
  if (!res?.ok) {
    bus.emit('queueStale');
    return { ok: false, refused: true, error: String(res?.error || '') };
  }
  // A replacement landed: the budget starts again, and the epoch moves so an insert that
  // was in flight knows the timeline changed under it.
  player._queueEpoch = (Number(player._queueEpoch) || 0) + 1;
  player._pushTries = 0;
  // The queue landed after all, so the sentence the failed attempts put on screen is no
  // longer true. Every completed push passes through here, including the retry and the
  // late replacement, which is where the message was being left to time out on its own.
  withdrawToast('queue-push');
  withdrawToast('tail');
  // The phone holds the whole queue only if it says it took every row. A push that
  // answers ok with fewer rows - rows with no address are dropped - is a truncated
  // timeline, and claiming the queue for it would stop the page feeding the phone and
  // send every later skip off the end of what it actually has.
  const landed = Number(res?.count || 0);
  if (landed === player.queue.length) {
    player._nativeQueue = true;
    player._nativeBase = 0;
    player._nativeRows = null;
  } else {
    import('./diag.js').then((d) => d.playback('queue-short', {
      sent: player.queue.length, landed,
    })).catch(() => {});
  }
  return { ok: true, count: landed, ms: tookMs };
}

// ---------- sleep timer ----------
export function setSleep(minutes) {
  clearInterval(player._sleepTimer);
  if (!minutes) {
    player.sleep = null;
    import('./native.js').then(({ native }) => native.setSleepTimer(0)).catch(() => {});
    bus.emit('sleep', null);
    return;
  }
  if (minutes === 'track') {
    player.sleep = { mode: 'track' };
  } else {
    player.sleep = { mode: 'time', endsAt: Date.now() + minutes * 60000 };
    setMeta('sleepEndsAt', player.sleep.endsAt).catch(() => {});
    // the phone keeps the deadline too, so it still fires with the screen off
    import('./native.js').then(({ native }) => native.setSleepTimer(player.sleep.endsAt)).catch(() => {});
    player._sleepTimer = setInterval(() => {
      if (!player.sleep || player.sleep.mode !== 'time') return;
      const left = player.sleep.endsAt - Date.now();
      if (left <= 0) {
        setVolume(1, { persist: false });
        pause();
        stopSleep();
        toast(t('sleepEnded'), 3000);
      } else {
        // fade over the last five seconds instead of cutting the music off
        if (left <= 5000) setVolume(Math.max(0.02, left / 5000), { persist: false });
        bus.emit('sleep', player.sleep);
      }
    }, 500);
  }
  bus.emit('sleep', player.sleep);
  toast(minutes === 'track' ? t('sleepAfterTrack') : tf('sleepTimer', { n: minutes }), 1800);
}
// A sleep timer has to survive the app going to the background, where timers are
// throttled. On the way back in, the stored deadline decides: if it has passed,
// the music stops rather than resuming into the night.
export async function resumeSleepAfterBackground() {
  const endsAt = await getMeta('sleepEndsAt', 0);
  if (!endsAt) return;
  if (Date.now() >= endsAt) {
    pause();
    stopSleep();
    return;
  }
  setSleepMinutesFromDeadline(endsAt);
}

function setSleepMinutesFromDeadline(endsAt) {
  player.sleep = { mode: 'time', endsAt };
  clearInterval(player._sleepTimer);
  player._sleepTimer = setInterval(() => {
    if (!player.sleep || player.sleep.mode !== 'time') return;
    const left = player.sleep.endsAt - Date.now();
    if (left <= 0) { setVolume(1, { persist: false }); pause(); stopSleep(); toast(t('sleepEnded'), 3000); return; }
    if (left <= 5000) setVolume(Math.max(0.02, left / 5000), { persist: false });
    bus.emit('sleep', player.sleep);
  }, 500);
  bus.emit('sleep', player.sleep);
}

export function stopSleep() {
  clearInterval(player._sleepTimer);
  setMeta('sleepEndsAt', 0).catch(() => {});
  player.sleep = null;
  bus.emit('sleep', null);
}
export function sleepLabel() {
  if (!player.sleep) return null;
  if (player.sleep.mode === 'track') return t('endOfTrack');
  const left = Math.max(0, Math.round((player.sleep.endsAt - Date.now()) / 1000));
  return fmtTime(left);
}

// ---------- persistence ----------
function schedulePersist() {
  clearTimeout(player._persistTimer);
  player._persistTimer = setTimeout(persist, 2500);
}
function persist() {
  if (!player.current) return;
  setMeta('lastPlayback', {
    ids: player.queue.map((t) => t.id),
    index: player.index,
    position: position(),
    context: player.context,
    at: Date.now(),
  });
}
export async function restoreQueue() {
  // He chose a clean open: the app comes up on the library with nothing loaded,
  // no current track, no mini player and no restored position. The saved
  // session is not offered back in any form, dormant or otherwise, so no path
  // can bring a stale track into a fresh start.
  return false;
}

/**
 * A cold start while the service is still playing.
 *
 * The service keeps its own queue and keeps playing with the app closed, so on the way
 * back in the page has nothing: no track, no queue, and a mini player that hides itself
 * while the music carries on. The session knows both, so ask it once and adopt what it
 * holds. An empty session adopts nothing and the app opens clean, which is what
 * restoreQueue protects.
 *
 * The queue is adopted one to one with the session, including items the library no
 * longer has, because a skip is sent back to the session by index: dropping one would
 * point every later skip at the wrong track.
 */
export async function adoptSession() {
  if (!isNative() || player.current) return false;
  let s = null;
  try { s = await native.getState(); } catch { return false; }
  let lib = null;
  try { ({ lib } = await import('./library.js')); } catch { /* no library yet */ }
  const { adoptFromSession } = await import('./session.js');
  const adopted = adoptFromSession(s, lib?.tracks || []);
  if (!adopted) return false;   // an empty session opens clean
  player.queue = adopted.queue;
  player.index = adopted.index;
  player.current = adopted.current;
  // the service owns this queue: a skip must go to it, not reload the track here
  player._nativeQueue = true;
  player.playing = adopted.playing;
  player.loading = false;
  player._pos = adopted.position;
  player._dur = adopted.duration;
  player.shuffle = adopted.shuffle;
  player.repeat = adopted.repeat;
  player._trackStartAt = performance.now() - player._pos * 1000;
  buildShuffleOrder();
  bus.emit('track', player.current);
  bus.emit('state', player);
  bus.emit('time', { t: player._pos, d: player._dur });
  setMediaSession(player.current);
  // A session restored from the service can hold one item - the widget's own restore
  // path, or the single item the first tap hands over. With one item in the timeline
  // Android offers no next button at all, which is the missing Next he saw in the
  // shade. Give the service the queue the app actually has, keeping the current track.
  try {
    if (player.queue.length <= 1) {
      const order = lib?.tracks || [];
      const at = order.findIndex((x) => x.id === player.current?.id);
      if (at >= 0 && order.length > 1) {
        player.queue = order;
        player.index = at;
        pushQueueToPlayer().catch(() => {});
      }
    }
  } catch { /* a single item still plays */ }
  return true;
}
