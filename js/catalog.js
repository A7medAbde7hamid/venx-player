// Venx — the catalog. Search a public music catalog and play its 30-second
// preview. A preview is never added to the library: it is a listen-before-you-
// decide, and the source of every result is labelled so it is obvious why one
// result can be played in full and another cannot.
import { native } from './native.js';

const ENDPOINT = 'https://itunes.apple.com/search';

// A provider that cannot be reached must say so instead of quietly returning
// nothing: an empty answer and a broken source are different facts.
async function getJson(url, { strict = false } = {}) {
  // the switch covers the phone path too: with lookups off nothing is sent
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) { if (strict) throw new Error('lookups off'); return null; }
  let text = '';
  try {
    if (native.available()) {
      const res = await native.httpGet(url);
      if (res?.ok) text = res.data;
    }
    if (!text) {
      const r = await fetch(url);
      if (r.ok) text = await r.text();
    }
  } catch { if (strict) throw new Error('unreachable'); return null; }
  if (!text) { if (strict) throw new Error('empty'); return null; }
  try { return JSON.parse(text); } catch { if (strict) throw new Error('bad json'); return null; }
}

export async function searchCatalog(query, { limit = 20 } = {}) {
  const q = String(query || '').trim();
  if (!q) return [];
  const url = `${ENDPOINT}?term=${encodeURIComponent(q)}&entity=song&limit=${limit}`;
  const json = await getJson(url, { strict: true });
  if (!json?.results) return [];
  return json.results
    .map((r) => ({
      id: String(r.trackId || r.collectionId || ''),
      title: r.trackName || '',
      artist: r.artistName || '',
      album: r.collectionName || '',
      art: String(r.artworkUrl100 || '').replace('100x100bb', '600x600bb'),
      seconds: Math.round((r.trackTimeMillis || 0) / 1000),
      preview: r.previewUrl || '',
      source: 'itunes',
      full: false,
    }))
    .filter((r) => r.title);
}

// One preview at a time, through its own element so the library queue is never
// disturbed by something that is not in the library.
let el = null;
let playingId = null;
// Whether what is playing is the whole track rather than a clip: the countdown and the
// button label both depend on it, and neither can guess it from the element.
let playingFull = false;

export function stopPreview() {
  if (el) { try { el.pause(); } catch { /* noop */ } }
  playingId = null;
  playingFull = false;
}

export function previewing() { return playingId; }

// What a preview means depends on the source: a clip where the source only serves a clip,
// and the whole track where the source serves the whole file. The second is the one he
// asked for - hear the song before deciding - and it needs no new source: Archive and
// Commons both send the whole file with range requests and a CORS header.
export function previewIsFull(item) {
  return SOURCES[item?.source]?.kind === 'full';
}

// How much is left. A clip that does not report its length is 30 seconds; a whole track
// that has not started reporting yet is not thirty seconds of anything, so it says 0 and
// the screen shows no countdown rather than a wrong one.
export function previewSecondsLeft() {
  if (!el || !playingId) return 0;
  const known = isFinite(el.duration) && el.duration > 0;
  if (!known) return playingFull ? 0 : 30;
  return Math.max(0, Math.round(el.duration - el.currentTime));
}

export async function playPreview(item) {
  stopPreview();
  if (!item) return { ok: false, error: 'no item' };
  // A whole-file source plays the whole file. The URL is resolved the same way the
  // download resolves it, so there is one answer to "where is this track".
  const full = previewIsFull(item);
  let src = full ? (item.url || await downloadUrlFor(item).catch(() => null)) : item.preview;
  if (!src) return { ok: false, error: full ? 'no file' : 'no preview' };
  try {
    el = el || new Audio();
    el.crossOrigin = 'anonymous';
    el.src = src;
    el.currentTime = 0;
    playingFull = full;
    await el.play();
    playingId = item.id;
    el.onended = () => { playingId = null; playingFull = false; document.dispatchEvent(new CustomEvent('venx:preview-ended')); };
    return { ok: true, full };
  } catch (e) {
    playingFull = false;
    return { ok: false, error: String(e?.message || e) };
  }
}


// ---------- full-file sources ----------
// Every result says where it came from and whether it is a clip or a whole
// file. A full file is only ever offered by a collection that allows the
// download; a streaming catalog's preview is never dressed up as one.
export const SOURCES = {
  itunes: { label: 'iTunes catalog', short: 'iTunes', kind: 'preview' },
  archive: { label: 'Internet Archive', short: 'Archive', kind: 'full' },
  // The Great 78 Project: 78rpm records digitised by the Archive, public domain, and the
  // one place in a licensed catalogue where Arabic music exists in any number - 312 items
  // for "arabic" alone. Same API, same host, same licence discipline as the rest of the
  // Archive: the collection is the one that says the recording may be downloaded.
  archive78: { label: 'Great 78 Project', short: '78rpm', kind: 'full' },
  commons: { label: 'Wikimedia Commons', short: 'Commons', kind: 'full' },
};

const first = (v) => String(Array.isArray(v) ? v[0] : v || '').trim();

function norm(s) {
  return String(s || '')
    .toLowerCase()
    .normalize('NFKD')
    .replace(/[\u0300-\u036f]/g, '')
    .replace(/[^\p{L}\p{N} ]+/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

// Internet Archive: public audio collections whose items may be downloaded.
const ARCHIVE_SCOPE = {
  archive: '(collection:(audio_music) OR collection:(etree) OR collection:(opensource_audio))',
  archive78: '(collection:(georgeblood))',
};

export async function searchArchive(query, { rows = 10, source = 'archive' } = {}) {
  const q = String(query || '').trim();
  if (!q) return [];
  const scoped = `(${q}) AND mediatype:(audio) AND ${ARCHIVE_SCOPE[source] || ARCHIVE_SCOPE.archive}`;
  const url = 'https://archive.org/advancedsearch.php'
    + `?q=${encodeURIComponent(scoped)}`
    + '&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator&fl%5B%5D=downloads'
    + `&rows=${rows}&page=1&output=json`;
  const json = await getJson(url, { strict: true });
  const docs = json?.response?.docs || [];
  return docs.map((d) => {
    const id = first(d.identifier);
    return {
      id: `archive:${id}`,
      rawId: id,
      title: first(d.title) || id,
      artist: first(d.creator),
      album: '',
      art: `https://archive.org/services/img/${encodeURIComponent(id)}`,
      seconds: 0,
      preview: '',
      source,
      full: true,
      url: '',
    };
  }).filter((r) => r.rawId);
}

// The first audio file inside an archive item, ready to download.
export async function archiveFileUrl(identifier) {
  const json = await getJson(`https://archive.org/metadata/${encodeURIComponent(identifier)}`);
  const files = json?.files || [];
  // The smallest thing that will play, not the first one in the listing. An etree item can
  // hold a 40-minute FLAC, and a preview that takes half a minute to start is worse than the
  // clip it replaced; an mp3 of the same track starts in a second and costs a tenth of the
  // data. FLAC stays as the last resort, because it does play.
  const order = [/\.mp3$/i, /\.(ogg|oga)$/i, /\.m4a$/i, /\.flac$/i];
  for (const want of order) {
    const audio = files.find((f) => want.test(f.name || '') && f.source !== 'metadata');
    if (audio) {
      return `https://archive.org/download/${encodeURIComponent(identifier)}/${encodeURIComponent(audio.name)}`;
    }
  }
  return null;
}

// Wikimedia Commons: free-licensed audio with a stable direct file URL.
export async function searchCommons(query, { rows = 10 } = {}) {
  const q = String(query || '').trim();
  if (!q) return [];
  const url = 'https://commons.wikimedia.org/w/api.php?action=query&format=json&origin=*'
    + '&generator=search&gsrnamespace=6'
    + `&gsrsearch=${encodeURIComponent(`filetype:audio ${q}`)}`
    + `&gsrlimit=${rows}`
    + '&prop=imageinfo&iiprop=url%7Csize%7Cmime%7Cextmetadata'
    + '&iiextmetadatafilter=Artist%7CLicenseShortName';
  const json = await getJson(url, { strict: true });
  const pages = Object.values(json?.query?.pages || {});
  return pages.map((page) => {
    const info = (page.imageinfo || [])[0] || {};
    const meta = info.extmetadata || {};
    const raw = String(page.title || '').replace(/^File:/, '');
    const name = raw.replace(/\.[a-z0-9]+$/i, '').replace(/_/g, ' ');
    if (!info.url || !/^audio\//.test(info.mime || '')) return null;
    return {
      id: `commons:${page.title}`,
      rawId: page.title,
      title: name,
      artist: first((meta.Artist || {}).value || '').replace(/<[^>]*>/g, '').slice(0, 60),
      album: '',
      art: '',
      seconds: 0,
      preview: '',
      source: 'commons',
      full: true,
      url: info.url,
      bytes: Number(info.size || 0),
      license: first((meta.LicenseShortName || {}).value || ''),
    };
  }).filter(Boolean);
}

// Resolve the downloadable file for a result, whichever source it came from.
export async function downloadUrlFor(item) {
  if (!item) return null;
  if (item.source === 'commons') return item.url || null;
  if (item.source === 'archive' || item.source === 'archive78') return archiveFileUrl(item.rawId);
  return null;
}

// How well a result answers what was typed: the exact song and artist first,
// then a real file over a clip, then anything that reports a length.
function score(item, qn) {
  const title = norm(item.title);
  const artist = norm(item.artist);
  const hay = `${title} ${artist}`;
  const words = qn.split(' ').filter(Boolean);
  let s = words.length ? (words.filter((w) => hay.includes(w)).length / words.length) * 50 : 0;
  if (title === qn) s += 45;
  else if (title.includes(qn)) s += 22;
  if (artist && artist === qn) s += 30;
  else if (artist && qn.includes(artist)) s += 18;
  if (item.full) s += 6;
  if (item.seconds) s += 2;
  if (item.full && item.seconds > 600) s -= 8;
  if (/\b(talk|interview|podcast|lecture|audiobook|sermon|radio show)\b/.test(title)) s -= 25;
  return s;
}

// One search across every source. A source that fails is reported and the
// others still come back: one bad provider must not empty the screen.
export async function searchAllSources(query, { previews = 20, full = 10 } = {}) {
  const q = String(query || '').trim();
  if (!q) return { items: [], failed: [] };
  const jobs = [
    ['itunes', searchCatalog(q, { limit: previews })],
    ['archive', searchArchive(q, { rows: full })],
    ['archive78', searchArchive(q, { rows: full, source: 'archive78' })],
    ['commons', searchCommons(q, { rows: full })],
  ];
  const settled = await Promise.allSettled(jobs.map(([, p]) => p));
  const items = [];
  const failed = [];
  settled.forEach((outcome, i) => {
    const [id] = jobs[i];
    if (outcome.status === 'fulfilled' && Array.isArray(outcome.value)) items.push(...outcome.value);
    else failed.push(id);
  });
  const qn = norm(q);
  const seen = new Set();
  const kept = [];
  for (const item of items.sort((a, b) => score(b, qn) - score(a, qn))) {
    // Collapse exact repeats from the same source; two different recordings of
    // the same title stay two rows.
    const key = `${item.source}|${norm(item.title)}|${norm(item.artist)}|${Math.round((item.seconds || 0) / 3)}`;
    if (seen.has(key)) continue;
    seen.add(key);
    kept.push({ ...item, match: Math.round(score(item, qn)) });
  }
  return { items: kept, failed };
}
