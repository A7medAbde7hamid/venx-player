// Looking up the info a file did not carry. Same source the covers already come
// from, so there is one network dependency in the app, not two.
const ENDPOINT = 'https://itunes.apple.com/search';

const FILENAME = /^(\d+[\s._-]|[a-z0-9]{1,4}[._-])|\.(mp3|m4a|flac|wav|ogg|opus)$/i;
const blank = (v) => v == null || String(v).trim() === '' || /^unknown artist$/i.test(String(v).trim());

// A track needs help when a field is empty, or when the title is really a file
// name. Anything he typed is not touched: a field he filled is not blank, and
// the write only ever goes into a blank one.
export function needsInfo(t) {
  if (!t) return false;
  const weakTitle = !t.title || FILENAME.test(String(t.title)) || /^\d+$/.test(String(t.title).trim());
  return weakTitle || blank(t.artist) || blank(t.album) || !t.year;
}

function norm(s) {
  return String(s || '').toLowerCase()
    .replace(/[._\-–—]+/g, ' ')
    .replace(/\((official|lyrics|audio|video|clip)[^)]*\)/g, ' ')
    .replace(/[^\p{L}\p{N} ]+/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function similarity(a, b) {
  const A = new Set(norm(a).split(' ').filter(Boolean));
  const B = new Set(norm(b).split(' ').filter(Boolean));
  if (!A.size || !B.size) return 0;
  let hit = 0;
  for (const w of A) if (B.has(w)) hit += 1;
  return hit / Math.max(A.size, B.size);
}

// The search itself. A candidate only wins if its title really is this track's
// title; a wrong artist on a right song is worse than an empty field.
export async function lookup(t) {
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) return null;
  const title = norm(t.title);
  const artist = norm(t.artist);
  const term = [artist && !/^unknown artist$/.test(artist) ? t.artist : '', t.title].filter(Boolean).join(' ').trim();
  if (!term) return null;
  const url = `${ENDPOINT}?term=${encodeURIComponent(term)}&entity=song&limit=6`;
  const res = await fetch(url);
  if (!res.ok) throw new Error(`lookup ${res.status}`);
  const data = await res.json();
  const rows = Array.isArray(data?.results) ? data.results : [];
  const folder = norm(t.folder);
  let best = null;
  let bestScore = 0;
  // A file called "03" has no title to match: the artist or the folder is the
  // only signal, so that is what decides, and the title comes from the answer.
  const weakTitle = !t.title || FILENAME.test(String(t.title)) || /^\d+$/.test(String(t.title).trim());
  for (const r of rows) {
    const titleScore = similarity(title, r.trackName);
    if (!weakTitle && titleScore < 0.6) continue;    // a different song
    if (weakTitle) {
      const who = artist && !/^unknown artist$/.test(artist) ? similarity(artist, r.artistName) : similarity(folder, r.artistName);
      if (who < 0.5) continue;                       // not this artist at all
    }
    let score = titleScore * 2;
    if (norm(r.trackName) === title) score += 1;    // the same song, not a cover
    if (artist && !/^unknown artist$/.test(artist)) {
      // with an artist on the file, the artist decides between covers
      score += similarity(artist, r.artistName) * 2;
    } else if (folder) {
      // with no artist on the file, the folder he keeps it in is the next best
      // hint: his library is laid out by artist and album
      score += similarity(folder, r.artistName) * 2;
      score += similarity(folder, r.collectionName);
    }
    if (score > bestScore) { bestScore = score; best = r; }
  }
  if (!best) return null;
  const year = best.releaseDate ? Number(String(best.releaseDate).slice(0, 4)) : null;
  return {
    title: best.trackName || null,
    artist: best.artistName || null,
    album: best.collectionName || null,
    year: Number.isFinite(year) && year > 1800 ? year : null,
    score: Math.round(bestScore * 100) / 100,
  };
}

// Build the patch for one track: only the fields that are blank, and only when
// the lookup actually found something for them.
export function patchFor(t, found) {
  if (!found) return null;
  const patch = {};
  const weakTitle = !t.title || FILENAME.test(String(t.title)) || /^\d+$/.test(String(t.title).trim());
  if (weakTitle && found.title) patch.title = found.title;
  if (blank(t.artist) && found.artist) patch.artist = found.artist;
  if (blank(t.album) && found.album) patch.album = found.album;
  if (!t.year && found.year) patch.year = found.year;
  return Object.keys(patch).length ? patch : null;
}

// The automatic pass. New music should not wait for him to find a sheet and
// press a button: every track that arrives with a blank field or a file name
// for a title is looked up once, and only the blank fields are written. It runs
// only with the switch on, it never touches something he typed, and each track
// it fills records where the values came from so its menu can say so.
export async function autoFill(tracks, { limit = 25 } = {}) {
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) return { skipped: 'lookups off', filled: 0, tried: 0 };
  const { lib } = await import('./library.js');
  const seen = new Set();
  const targets = [];
  for (const given of tracks || []) {
    const t = (given && lib.byId.get(given.id)) || given;
    if (!t || seen.has(t.id) || !needsInfo(t)) continue;
    if (t.autoFillTriedAt && Date.now() - t.autoFillTriedAt < 7 * 864e5) continue;
    seen.add(t.id);
    targets.push(t);
    if (targets.length >= limit) break;
  }
  if (!targets.length) return { filled: 0, tried: 0 };
  const proposals = [];
  const tried = [];
  for (const tr of targets) {
    tried.push(tr);
    try {
      const found = await lookup(tr);
      const patch = patchFor(tr, found);
      if (patch) proposals.push({ id: tr.id, patch, source: 'itunes' });
    } catch { /* one track that cannot be looked up is not a failed run */ }
  }
  const stamp = Date.now();
  for (const tr of tried) tr.autoFillTriedAt = stamp;
  if (tried.length) {
    const { saveTracks } = await import('./library.js');
    await saveTracks(tried);
  }
  if (!proposals.length) return { filled: 0, tried: targets.length };
  const { applyTagFills } = await import('./library.js');
  const filled = await applyTagFills(proposals);
  return { filled, tried: targets.length };
}
