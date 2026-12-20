// Venx — one loudness for the whole library.
//
// Two albums mastered years apart can differ by 10 dB, which is why one track
// makes him reach for the volume and the next one is too quiet. Each track is
// measured once, the measurement is kept with the track, and a gain is applied
// on the real audio path: the phone's own audio effect for a boost, the player's
// volume for a cut, and the element's volume in the browser.
import { db, getSettings, setSettings } from './db.js';
import { native } from './native.js';

export const TARGET_DB = -14;   // what a track should measure, in dBFS RMS
export const MAX_BOOST = 8;     // never push a quiet master further than this
export const MAX_CUT = 12;      // and never pull a loud one down more than this

// A measured level and the gain that brings it to the target. The clamp matters:
// a track with ten seconds of silence and a loud chorus must not be boosted into
// distortion, and a crushed master must not be pulled down to nothing.
export function gainFor(rmsDb, target = TARGET_DB) {
  if (!Number.isFinite(rmsDb)) return 0;
  const raw = target - rmsDb;
  const clamped = Math.max(-MAX_CUT, Math.min(MAX_BOOST, raw));
  return Math.round(clamped * 10) / 10;
}

// RMS of interleaved 16-bit PCM, in dBFS. Pure, so the number can be checked
// against a known tone instead of trusted.
export function rmsDbFromPcm16(channels, sampleRate) {
  const data = channels?.length ? channels[0] : null;
  if (!data || !data.length) return null;
  let sum = 0;
  for (let i = 0; i < data.length; i++) {
    const v = data[i];
    sum += v * v;
  }
  const rms = Math.sqrt(sum / data.length) / 32768;
  if (!rms) return null;
  return Math.round(20 * Math.log10(rms) * 10) / 10;
}

// The browser path: decode and measure. Bounded to the first two minutes so a
// long file cannot take the phone's memory with it, and the first two minutes of
// a song are as representative as the whole of it.
export async function measureInBrowser(blob) {
  const Ctx = window.OfflineAudioContext || window.webkitOfflineAudioContext;
  const ctx = new (window.AudioContext || window.webkitAudioContext)();
  try {
    const buf = await ctx.decodeAudioData(await blob.arrayBuffer());
    const limit = Math.min(buf.length, Math.floor(buf.sampleRate * 120));
    const data = buf.getChannelData(0).subarray(0, limit);
    let sum = 0;
    for (let i = 0; i < data.length; i++) sum += data[i] * data[i];
    const rms = Math.sqrt(sum / data.length);
    if (!rms) return null;
    return Math.round(20 * Math.log10(rms) * 10) / 10;
  } finally {
    try { ctx.close(); } catch { /* already closed */ }
  }
}

// Measure once per track, whichever path is available, and keep it.
export async function ensureLoudness(track, blobOrPath) {
  if (!track) return null;
  if (Number.isFinite(track.loudDb)) return track.loudDb;
  let db_ = null;
  try {
    if (native.available() && typeof native.measureLoudness === 'function' && typeof blobOrPath === 'string') {
      const res = await native.measureLoudness(blobOrPath);
      if (res && Number.isFinite(res.rmsDb)) db_ = Math.round(res.rmsDb * 10) / 10;
    }
    if (db_ === null && blobOrPath instanceof Blob) {
      db_ = await measureInBrowser(blobOrPath);
    }
  } catch { db_ = null; }
  if (db_ === null) return null;
  track.loudDb = db_;
  track.loudGain = gainFor(db_);
  try { await db.put('tracks', track); } catch { /* the measurement still applies now */ }
  return db_;
}

// The service keeps the last gain until something writes it, so a track with no
// measurement, or normalisation turned off, has to say "no gain" out loud instead
// of returning quietly and inheriting the previous track's cut.
async function clearGain(el) {
  if (native.available() && typeof native.setLoudness === 'function') {
    try { await native.setLoudness(0); } catch { /* the next track tries again */ }
    return;
  }
  if (el) { try { el.volume = Number.isFinite(el.__baseVolume) ? el.__baseVolume : 1; } catch { /* noop */ } }
}

// Put the gain on the real audio path.
export async function applyLoudness(track, el) {
  const st = await getSettings();
  if (st.normalise === false) { await clearGain(el); return { applied: 0, reason: 'off' }; }
  const gain = Number.isFinite(track?.loudGain) ? track.loudGain : (Number.isFinite(track?.loudDb) ? gainFor(track.loudDb) : 0);
  if (!gain) { await clearGain(el); return { applied: 0, reason: 'none' }; }
  if (native.available() && typeof native.setLoudness === 'function') {
    // The measurement is async, so the check at the top of the caller is not enough:
    // a track measured three seconds ago must not write its gain onto the session
    // after he has skipped. The gain belongs to whatever is playing now.
    const { player } = await import('./player.js');
    if (player?.current && track && player.current !== track) return { applied: 0, reason: 'stale' };
    const res = await native.setLoudness(gain);
    return { applied: gain, native: true, res };
  }
  if (el) {
    const base = Number.isFinite(el.__baseVolume) ? el.__baseVolume : (el.__baseVolume = el.volume || 1);
    // a cut is a volume below one; a boost cannot go past one, so it is capped
    // rather than pretended
    el.volume = Math.max(0, Math.min(1, base * Math.pow(10, gain / 20)));
    return { applied: gain, volume: Math.round(el.volume * 1000) / 1000, boostCapped: gain > 0 };
  }
  return { applied: 0, reason: 'no-output' };
}

export async function normaliseEnabled() {
  const st = await getSettings();
  return st.normalise !== false;
}

export async function setNormalise(on) {
  await setSettings({ normalise: !!on });
}

// What happens on every track change: use the measurement if the track has one,
// take it now if it does not, and put the gain on the output either way. A track
// that cannot be measured is left at its own level rather than guessed at.
export async function normaliseTrack(track) {
  if (!track) return null;
  if (!(await normaliseEnabled())) { await clearGain(null); return null; }
  const { player } = await import('./player.js');
  // The measurement is already stored for most tracks. Staging the file first and
  // only then noticing meant every track change copied the whole audio file into the
  // cache - on a twelve-track album, twelve full write-and-delete cycles.
  if (!Number.isFinite(track.loudDb)) {
    let blob = null;
    let path = null;
    try {
      if (native.available() && track.uri) path = await native.stageFile(track.uri);
      else if (track.file instanceof Blob) blob = track.file;
      else if (track.blob instanceof Blob) blob = track.blob;
    } catch { path = null; }
    const got = await ensureLoudness(track, path || blob);
    if (got === null) { await clearGain(null); return null; }
  }
  const el = !native.available() ? document.getElementById('audio') : null;
  return applyLoudness(track, el || player?._el || null);
}
