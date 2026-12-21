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
  //
  // What it actually is, because a row must not pretend otherwise: transfers of shellac
  // records from the 1900s to the 1950s. They are public domain, the metadata is
  // transliterated ("om kalthoum", never "أم كلثوم"), and the sound is what a 78 sounds
  // like after eighty years and one needle - surface noise, narrow band, uneven levels
  // between items. Every row says "Public domain 78" for that reason.
  archive78: { label: 'Great 78 Project', short: '78rpm', kind: 'full' },
  // Independent-label releases published under Creative Commons, in their own collection.
  netlabels: { label: 'Netlabels', short: 'Netlabels', kind: 'full' },
  // Public-domain classical recordings Musopen put on the Archive. Their own API is gone;
  // the collection is what survived, and it is reachable through the same door as the rest.
  musopen: { label: 'Musopen', short: 'Musopen', kind: 'full' },
  // Public-domain audiobooks, read by volunteers. Not music: it is its own labelled section,
  // never mixed into a music search.
  librivox: { label: 'LibriVox', short: 'LibriVox', kind: 'full', spoken: true },
  commons: { label: 'Wikimedia Commons', short: 'Commons', kind: 'full' },
};

const first = (v) => String(Array.isArray(v) ? v[0] : v || '').trim();

// Commons reports OGG audio as application/ogg, not audio/ogg, and OGG is the
// commonest audio format there. A gate that only accepted audio/* kept the mp3s
// and dropped most of what the search returned, which is why the source looked
// empty while the search behind it was working.
export function audioMimeOk(mime) {
  const m = String(mime || '').toLowerCase();
  return /^audio\//.test(m)
    || m === 'application/ogg' || m === 'application/x-ogg'
    || m === 'application/x-flac' || m === 'application/ogg-flac';
}

// Wikimedia's search backend answers "too busy" with HTTP 200 and an error
// object, so a busy moment arrives looking like an empty result. One retry tells
// a busy moment apart from a source with nothing to say; a second busy answer is
// reported as a failure rather than shown as "no results".
async function getJsonBusyOk(url, { tries = 2, gapMs = 400 } = {}) {
  for (let i = 0; i < tries; i++) {
    const json = await getJson(url, { strict: true });
    if (!json?.error) return json;
    if (json.error.code !== 'cirrussearch-too-busy-error') throw new Error(String(json.error.code || 'search error'));
    if (i + 1 < tries) await new Promise((r) => setTimeout(r, gapMs));
  }
  throw new Error('search busy');
}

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
  netlabels: '(collection:(netlabels))',
  musopen: '(collection:(musopen))',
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
      license: source === 'archive78' ? 'Public domain 78'
        : source === 'musopen' ? 'Public domain'
        : source === 'netlabels' ? 'Creative Commons'
        : '',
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
  const json = await getJsonBusyOk(url);
  const pages = Object.values(json?.query?.pages || {});
  return pages.map((page) => {
    const info = (page.imageinfo || [])[0] || {};
    const meta = info.extmetadata || {};
    const raw = String(page.title || '').replace(/^File:/, '');
    const name = raw.replace(/\.[a-z0-9]+$/i, '').replace(/_/g, ' ');
    if (!info.url || !audioMimeOk(info.mime)) return null;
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

// LibriVox: public-domain audiobooks, one row per chapter. Its own API searches an
// exact title — "pride" answers 404, "Pride and Prejudice" answers the book — so the
// catalogue is searched where the books actually live, the Archive's librivoxaudio
// collection, and each chapter resolves to its mp3 on archive.org. Same host, same
// CORS and range behaviour as the rest of the Archive, and a query that behaves like
// a query. The old endpoint is still alive; it was the search that was wrong.
export function parseLength(v) {
  const s = String(v ?? '').trim();
  if (!s) return 0;
  if (s.includes(':')) return s.split(':').reduce((acc, part) => acc * 60 + (Number(part) || 0), 0);
  return Math.round(Number(s) || 0);
}

export function librivoxChapters(identifier, bookTitle, author, files, limit = 3) {
  const list = (Array.isArray(files) ? files : [])
    .filter((f) => /\.mp3$/i.test(f?.name || '') && f.source !== 'metadata');
  // every chapter is published twice, at 128kb and 64kb: streaming the smaller one
  // costs half the data, and listing both would double every book in the results
  const small = list.filter((f) => /_64kb\.mp3$/i.test(f.name));
  return (small.length ? small : list).slice(0, limit).map((f) => {
    const name = String(f.name || '');
    const title = String(f.title || name.replace(/\.mp3$/i, '')).trim().slice(0, 80);
    return {
      id: `librivox:${identifier}:${name}`,
      rawId: String(identifier),
      title: title || bookTitle,
      artist: bookTitle,
      album: author || '',
      art: '',
      seconds: parseLength(f.length),
      preview: '',
      source: 'librivox',
      full: true,
      spoken: true,
      url: `https://archive.org/download/${encodeURIComponent(identifier)}/${encodeURIComponent(name)}`,
      license: 'Public domain',
    };
  });
}

export async function searchLibrivox(query, { rows = 3, chapters = 3 } = {}) {
  const q = String(query || '').trim();
  if (!q) return [];
  const url = 'https://archive.org/advancedsearch.php'
    + `?q=${encodeURIComponent(`(${q}) AND mediatype:(audio) AND collection:(librivoxaudio)`)}`
    + '&fl%5B%5D=identifier&fl%5B%5D=title&fl%5B%5D=creator'
    + `&rows=${rows}&page=1&output=json`;
  const json = await getJson(url, { strict: true });
  const docs = json?.response?.docs || [];
  const ids = docs.map((d) => first(d.identifier)).filter(Boolean);
  // the chapter list lives in each item's metadata, and a search that waits for
  // three of those one after another is a search that feels broken on a phone
  const metas = await Promise.all(ids.map((id) => getJson(`https://archive.org/metadata/${encodeURIComponent(id)}`).catch(() => null)));
  const out = [];
  ids.forEach((id, i) => {
    const doc = docs[i];
    out.push(...librivoxChapters(id, first(doc.title) || id, first(doc.creator), metas[i]?.files, chapters));
  });
  return out;
}

// Resolve the downloadable file for a result, whichever source it came from.
export async function downloadUrlFor(item) {
  if (!item) return null;
  if (item.source === 'commons' || item.source === 'librivox') return item.url || null;
  if (item.source === 'archive' || item.source === 'archive78'
      || item.source === 'netlabels' || item.source === 'musopen') return archiveFileUrl(item.rawId);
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
// ---------- sources that need a key ----------
// Two catalogues answer properly only with a key of his own: Jamendo and Pixabay Music.
// The key is the only thing that turns them on - with no key there is no source, no failed
// request and no row in the search - and there is exactly one place it is read from.
export async function sourceKeys() {
  try {
    const { getSettings } = await import('./db.js');
    const s = await getSettings();
    const k = (s && s.sourceKeys) || {};
    return { jamendo: String(k.jamendo || '').trim(), pixabay: String(k.pixabay || '').trim() };
  } catch { return { jamendo: '', pixabay: '' }; }
}

export async function searchJamendo(query, { rows = 10, key = '' } = {}) {
  const q = String(query || '').trim();
  if (!q || !key) return [];
  const url = 'https://api.jamendo.com/v3.0/tracks/?client_id=' + encodeURIComponent(key)
    + '&format=json&limit=' + encodeURIComponent(rows)
    + '&search=' + encodeURIComponent(q)
    + '&audioformat=mp32&imagesize=300&include=licenses';
  const json = await getJson(url, { strict: true });
  const list = Array.isArray(json?.results) ? json.results : [];
  return list.filter((t) => t && t.audio).map((t) => ({
    id: `jamendo:${t.id}`,
    rawId: String(t.id || ''),
    title: String(t.name || '').trim(),
    artist: String(t.artist_name || '').trim(),
    album: String(t.album_name || '').trim(),
    art: t.image || t.album_image || '',
    seconds: Number(t.duration) || 0,
    preview: '',
    source: 'jamendo',
    full: true,
    url: t.audio,
    license: String(t.license_ccurl || '').replace(/^https?:\/\/creativecommons.org\/licenses\//, 'CC ').replace(/\/$/, ''),
  }));
}

export async function searchPixabay(query, { rows = 10, key = '' } = {}) {
  const q = String(query || '').trim();
  if (!q || !key) return [];
  const url = 'https://pixabay.com/api/audio/?key=' + encodeURIComponent(key)
    + '&q=' + encodeURIComponent(q) + '&per_page=' + encodeURIComponent(Math.min(20, rows));
  const json = await getJson(url, { strict: true });
  const list = Array.isArray(json?.hits) ? json.hits : [];
  return list.filter((h) => h && (h.audio || h.previewURL)).map((h) => ({
    id: `pixabay:${h.id}`,
    rawId: String(h.id || ''),
    title: String(h.title || h.tags || '').trim(),
    artist: String(h.user || '').trim(),
    album: '',
    art: h.picture_id ? `https://i.vimeocdn.com/video/${h.picture_id}_295x166.jpg` : '',
    seconds: Number(h.duration) || 0,
    preview: '',
    source: 'pixabay',
    full: true,
    url: h.audio || h.previewURL,
    license: 'Pixabay',
  }));
}

// ---------- the same search in the other script ----------
// The Archive's older material carries transliterated names: "om kalthoum" finds a record
// and "أم كلثوم" finds nothing. A handful of names are known exactly; anything else is
// transliterated letter by letter, which is a guess and is labelled as one.
const ARABIC_NAMES = {
  'أم كلثوم': 'om kalthoum', 'ام كلثوم': 'om kalthoum',
  'فيروز': 'fairuz', 'محمد عبد الوهاب': 'mohammed abdel wahab',
  'عبد الحليم حافظ': 'abdel halim hafez', 'عمرو دياب': 'amr diab',
  'وردة': 'warda', 'فايزة أحمد': 'fayza ahmed', 'نجاة الصغيرة': 'najat al saghira',
  'محمد منير': 'mohamed mounir', 'كاظم الساهر': 'kadim al sahir',
  'طلال مداح': 'talal maddah', 'ماجدة الرومي': 'majida el roumi',
  'صابر الرباعي': 'saber rebai', 'لطيفة': 'latifa', 'شيرين': 'sherine',
  'تامر حسني': 'tamer hosny', 'عمرو دياب': 'amr diab', 'راشد الماجد': 'rashed al majed',
};

const AR_LETTERS = [
  [/[أإآا]/g, 'a'], [/ب/g, 'b'], [/ت/g, 't'], [/ث/g, 'th'], [/ج/g, 'j'], [/ح/g, 'h'],
  [/خ/g, 'kh'], [/د/g, 'd'], [/ذ/g, 'dh'], [/ر/g, 'r'], [/ز/g, 'z'], [/س/g, 's'],
  [/ش/g, 'sh'], [/ص/g, 's'], [/ض/g, 'd'], [/ط/g, 't'], [/ظ/g, 'z'], [/ع/g, ''], [/غ/g, 'gh'],
  [/ف/g, 'f'], [/ق/g, 'q'], [/ك/g, 'k'], [/ل/g, 'l'], [/م/g, 'm'], [/ن/g, 'n'], [/ه/g, 'h'],
  [/و/g, 'ou'], [/ي/g, 'i'], [/ى/g, 'a'], [/ة/g, 'a'], [/[ءئؤ]/g, ''],
];

export function hasArabic(text) {
  return /[\u0600-\u06FF]/.test(String(text || ''));
}

/** The Latin spellings worth trying for an Arabic query: the known name first, then a
 *  letter-by-letter transliteration. Deduplicated, and never the query itself. */
export function latinForms(query) {
  const q = String(query || '').trim();
  if (!q) return [];
  const out = [];
  const known = ARABIC_NAMES[q] || ARABIC_NAMES[norm(q)];
  if (known) out.push(known);
  let t = q;
  for (const [re, rep] of AR_LETTERS) t = t.replace(re, rep);
  t = t.replace(/\s+/g, ' ').trim();
  if (t && t !== q) out.push(t);
  return out.filter((v, i) => v && out.indexOf(v) === i);
}

export async function searchAllSources(query, { previews = 20, full = 10 } = {}) {
  const q = String(query || '').trim();
  if (!q) return { items: [], failed: [] };
  const keys = await sourceKeys();
  const jobs = [
    ['itunes', searchCatalog(q, { limit: previews })],
    ['archive', searchArchive(q, { rows: full })],
    ['archive78', searchArchive(q, { rows: full, source: 'archive78' })],
    ['netlabels', searchArchive(q, { rows: full, source: 'netlabels' })],
    ['musopen', searchArchive(q, { rows: full, source: 'musopen' })],
    ['commons', searchCommons(q, { rows: full })],
    ['librivox', searchLibrivox(q, { rows: 3 })],
  ];
  // A source with no key is not a source: it is not queried, it cannot fail, and it never
  // appears as a row. One place reads the key, and this is it.
  if (keys.jamendo) jobs.push(['jamendo', searchJamendo(q, { rows: full, key: keys.jamendo })]);
  if (keys.pixabay) jobs.push(['pixabay', searchPixabay(q, { rows: full, key: keys.pixabay })]);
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
  // An Arabic query that found nothing in the whole-file sources gets one second attempt in
  // Latin letters, because that is how the Archive's older records are named. The rows it
  // returns are marked, and the screen shows them under their own line: he asked in Arabic,
  // and he is told that these are not the same search.
  let transliterated = null;
  const fullFound = items.filter((i) => i.full).length;
  if (!fullFound && hasArabic(q)) {
    for (const latin of latinForms(q)) {
      const pass = await Promise.allSettled([
        searchArchive(latin, { rows: full }),
        searchArchive(latin, { rows: full, source: 'archive78' }),
      ]);
      const rows = pass.flatMap((o) => (o.status === 'fulfilled' && Array.isArray(o.value) ? o.value : []));
      if (rows.length) {
        transliterated = { from: q, as: latin, count: rows.length };
        items.push(...rows.map((r) => ({ ...r, translit: latin })));
        break;
      }
    }
  }
  for (const item of items.sort((a, b) => score(b, qn) - score(a, qn))) {
    // Collapse exact repeats from the same source; two different recordings of
    // the same title stay two rows.
    const key = `${item.source}|${norm(item.title)}|${norm(item.artist)}|${Math.round((item.seconds || 0) / 3)}`;
    if (seen.has(key)) continue;
    seen.add(key);
    kept.push({ ...item, match: Math.round(score(item, qn)) });
  }
  return { items: kept, failed, transliterated };
}
