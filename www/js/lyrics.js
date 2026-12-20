// Venx — lyrics engine.
// Order per track: embedded tag -> .lrc next to the file -> LRCLIB -> Arabic
// lyric sites (by title and artist) -> manual paste. Every result is cached,
// including "not found", so a track is never re-searched on every play.
import { db } from './db.js';
import { native } from './native.js';
import { lib } from './library.js';

const UA = 'Venx/0.1 (+https://github.com/A7medAbde7hamid/venx)';
const AR_SITES = ['ghanniha.com', 'araablyrics.com', 'wneen.com', 'lyricsat.com', 'fnanen.com'];

// ---------- normalisation ----------
const AR_MAP = { 'أ': 'ا', 'إ': 'ا', 'آ': 'ا', 'ٱ': 'ا', 'ى': 'ي', 'ة': 'ه', 'ؤ': 'و', 'ئ': 'ي' };
export function norm(s = '') {
  return String(s).toLowerCase()
    .replace(/[\u064B-\u0652\u0670\u0640]/g, '')
    .replace(/[أإآٱىةؤئ]/g, (c) => AR_MAP[c] || c)
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();
}

function cleanQuery(s = '') {
  return String(s)
    .replace(/\((?:feat\.?|ft\.?|with)[^)]*\)/gi, '')
    .replace(/\[[^\]]*\]/g, '')
    .replace(/\s*[-–]\s*(?:remaster(?:ed)?|official\s*\w*|lyrics?|audio|video|clip).*$/gi, '')
    .replace(/\s*\(\s*(?:remaster(?:ed)?|deluxe|bonus)[^)]*\)/gi, '')
    .replace(/\s+/g, ' ')
    .trim();
}

// ---------- LRC parsing ----------
const TIME_RE = /\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?\]/g;
export function parseLrc(text) {
  if (!text) return null;
  const lines = [];
  let hasWordTags = false;
  for (const raw of text.split(/\r?\n/)) {
    const stamps = [...raw.matchAll(TIME_RE)];
    if (!stamps.length) continue;
    const body = raw.replace(TIME_RE, '').trim();
    if (!body) continue;
    const words = parseWords(body);
    if (words.length) hasWordTags = true;
    for (const m of stamps) {
      const min = Number(m[1]);
      const sec = Number(m[2]);
      const frac = m[3] ? Number(`0.${m[3].padEnd(3, '0')}`) : 0;
      lines.push({
        t: min * 60 + sec + frac,
        text: body.replace(/<\d{1,3}:\d{2}[.:]\d{1,3}>/g, '').trim(),
        ...(words.length ? { words } : {}),
      });
    }
  }
  if (!lines.length) return null;
  lines.sort((a, b) => a.t - b.t);
  // drop duplicate timestamps
  const out = [];
  for (const l of lines) if (!out.length || Math.abs(out[out.length - 1].t - l.t) > 0.01) out.push(l);
  return { lines: out, wordLevel: hasWordTags };
}

// Enhanced LRC carries a time before each word: "<00:12.34>Night <00:12.90>bus".
// Those times used to be thrown away here, which is why the lyric screen could
// only ever light up a whole line. They are kept now, so the words can follow
// the voice.
const WORD_RE = /<(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?>/g;
export function parseWords(body) {
  const marks = [...String(body || '').matchAll(WORD_RE)];
  if (!marks.length) return [];
  const words = [];
  for (let i = 0; i < marks.length; i++) {
    const m = marks[i];
    const start = m.index + m[0].length;
    const end = i + 1 < marks.length ? marks[i + 1].index : body.length;
    const text = body.slice(start, end);
    if (!text) continue;
    const min = Number(m[1]);
    const sec = Number(m[2]);
    const frac = m[3] ? Number(`0.${m[3].padEnd(3, '0')}`) : 0;
    words.push({ t: min * 60 + sec + frac, text });
  }
  return words;
}

// How many of a line's words have been sung by this moment. Pure, so the answer
// can be checked against a made-up line instead of trusted.
export function sungWords(words, time) {
  if (!Array.isArray(words) || !words.length) return 0;
  let n = 0;
  for (const w of words) if (time >= w.t - 0.02) n++; else break;
  return n;
}

export function toLrc(lines) {
  return lines.map((l) => {
    const m = Math.floor(l.t / 60);
    const s = (l.t % 60).toFixed(2).padStart(5, '0');
    return `[${String(m).padStart(2, '0')}:${s}]${l.text}`;
  }).join('\n');
}

function plainToLines(text) {
  return text.split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
}

// ---------- cache ----------
export async function getCached(trackId) {
  return db.get('lyrics', trackId);
}

export async function put(record) {
  record.updatedAt = Date.now();
  await db.put('lyrics', record);
  return record;
}

const inflight = new Map();

// ---------- network ----------
// Every request in this file goes through here, and the switch is checked
// before the request is built, on both paths. The native one used to go out
// without asking, which meant a track title could leave the phone after he had
// turned online lookups off.
async function fetchText(url, { json = false } = {}) {
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) throw new Error('lookups off');
  if (native.available() && native.httpGet) {
    const res = await native.httpGet(url);
    if (!res?.ok) throw new Error(`HTTP ${res?.status}`);
    return json ? JSON.parse(res.data) : res.data;
  }
  // Offline, a fetch can hang for as long as the radio wants to try. Eight seconds of
  // "…" is indistinguishable from a broken screen, so give up early and let the caller
  // say the offline sentence.
  const ctl = typeof AbortController === 'function' ? new AbortController() : null;
  const timer = ctl ? setTimeout(() => ctl.abort(), 4000) : null;
  const res = await fetch(url, { headers: { Accept: json ? 'application/json' : 'text/html' }, signal: ctl ? ctl.signal : undefined })
    .finally(() => { if (timer) clearTimeout(timer); });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  return json ? res.json() : res.text();
}

// ---------- LRCLIB ----------
async function lrclib(track, override = null) {
  const artist = cleanQuery(override?.artist ?? track.artist);
  const title = cleanQuery(override?.title ?? track.title);
  const album = cleanQuery(track.album || '');
  const dur = Math.round(track.duration || 0);
  const qs = new URLSearchParams({ artist_name: artist, track_name: title });
  if (album) qs.set('album_name', album);
  if (dur) qs.set('duration', String(dur));
  // An exact lookup without an artist is not exact: the API answers with
  // something else, so the artist has to be there before it is trusted.
  if (artist) {
    const tries = [qs, new URLSearchParams({ artist_name: artist, track_name: title })];
    if (dur) tries[1].set('duration', String(dur));
    for (const params of tries) {
      try {
        const rec = await fetchText(`https://lrclib.net/api/get?${params}`, { json: true });
        const rt = norm(rec?.trackName || '');
        const want = norm(title);
        const sameSong = !rt || !want || rt === want || rt.includes(want) || want.includes(rt);
        // The title alone is not the song: "Albi" is a dozen different tracks by a
        // dozen people, and this path used to accept whichever one the catalogue
        // answered with. The artist has to match too, and the length has to be the
        // same song rather than a live version or a remix.
        const ra = norm(rec?.artistName || '');
        const wantA = norm(artist);
        const artistOk = !ra || !wantA || ra === wantA || ra.includes(wantA) || wantA.includes(ra);
        const lenOk = !dur || !rec?.duration || Math.abs((rec.duration || 0) - dur) <= 10;
        if (rec && sameSong && artistOk && lenOk && (rec.syncedLyrics || rec.plainLyrics)) return fromLrclib(rec, 'exact');
      } catch { /* try the next shape, then search */ }
    }
  }

  const queries = [
    new URLSearchParams({ track_name: title, artist_name: artist }),
    new URLSearchParams({ q: `${title} ${artist}`.trim() }),
    new URLSearchParams({ q: title }),
  ];
  const want = norm(title);
  const wantArtist = norm(artist);
  for (const params of queries) {
    try {
      const list = await fetchText(`https://lrclib.net/api/search?${params}`, { json: true });
      if (!Array.isArray(list) || !list.length) continue;
      const best = list
        .filter((r) => (r.syncedLyrics || r.plainLyrics) && !r.instrumental)
        .map((r) => {
          const rt = norm(r.trackName || r.name || '');
          const ra = norm(r.artistName || '');
          const titleHit = rt && want && (rt === want || rt.includes(want) || want.includes(rt));
          if (!titleHit) return null;
          let score = 3;
          // "Mond" is how the file tags the artist; the catalogue calls them
          // "Ilmond". One containing the other is the same act, not a different
          // song, so the title plus that is enough to accept it.
          const artistHit = ra && wantArtist && (ra === wantArtist || ra.includes(wantArtist) || wantArtist.includes(ra));
          if (artistHit) score += 2;
          const diff = Math.abs((r.duration || 0) - dur);
          if (dur && diff <= 5) score += 2;
          else if (dur && diff <= 15) score += 1;
          return { r, score, artistHit, diff };
        })
        .filter(Boolean)
        .filter((x) => x.score >= 5 || (x.artistHit && x.score >= 3))
        .sort((a, b) => b.score - a.score || a.diff - b.diff);
      if (best.length) return fromLrclib(best[0].r, best[0].artistHit ? 'search' : 'title+duration');
    } catch { /* next query shape */ }
  }
  return null;
}

function fromLrclib(rec, how) {
  if (rec.instrumental) return { state: 'instrumental', source: 'lrclib', how };
  const synced = rec.syncedLyrics ? parseLrc(rec.syncedLyrics) : null;
  if (synced) return { state: 'synced', lines: synced.lines, wordLevel: synced.wordLevel, source: 'lrclib', how, plain: rec.plainLyrics || null };
  if (rec.plainLyrics) return { state: 'plain', plain: rec.plainLyrics, source: 'lrclib', how };
  return null;
}

// ---------- second global source ----------
// lrclib's exact lookup needs the tags to be right; a free-text search still
// finds the song when the artist tag is junk, and lyrics.ovh is a second
// independent provider so one site's gap does not end the search.
async function lrclibFreeText(track, override = null) {
  const title = cleanQuery(override?.title ?? track.title);
  const artist = cleanQuery(override?.artist ?? track.artist);
  // A title on its own is not an identity: "Yellow" is also a different song by
  // a different artist. Without an artist this would be a guess, not lyrics.
  if (!artist) return null;
  const q = new URLSearchParams({ q: `${title} ${artist}`.trim() });
  try {
    const list = await fetchText(`https://lrclib.net/api/search?${q}`, { json: true });
    if (!Array.isArray(list)) return null;
    const wantTitle = norm(title);
    const wantArtist = norm(artist);
    const hit = list
      .filter((r) => (r.syncedLyrics || r.plainLyrics) && !r.instrumental)
      .map((r) => {
        const rt = norm(r.trackName || '');
        const ra = norm(r.artistName || '');
        let score = 0;
        if (rt && wantTitle && (rt === wantTitle || rt.includes(wantTitle) || wantTitle.includes(rt))) score += 3;
        if (ra && wantArtist && (ra.includes(wantArtist) || wantArtist.includes(ra))) score += 2;
        return { r, score };
      })
      .filter((x) => x.score >= 3)
      .sort((a, b) => b.score - a.score);
    if (hit.length) return fromLrclib(hit[0].r, 'free-text');
  } catch { /* try the next provider */ }
  return null;
}

async function lyricsOvh(track, override = null) {
  const title = cleanQuery(override?.title ?? track.title);
  const artist = cleanQuery(override?.artist ?? track.artist);
  if (!title) return null;
  if (!artist) return null;
  const url = `https://api.lyrics.ovh/v1/${encodeURIComponent(artist)}/${encodeURIComponent(title)}`;
  try {
    const rec = await fetchText(url, { json: true });
    const text = String(rec?.lyrics || '').replace(/\r/g, '').trim();
    // A stub of one or two lines is not lyrics; it is a placeholder page.
    if (text && text.split('\n').filter((l) => l.trim()).length >= 4) {
      return { state: 'plain', plain: text, source: 'lyrics.ovh' };
    }
  } catch { /* try the next provider */ }
  return null;
}

// ---------- Arabic sites ----------
// These pages are server-rendered HTML with no CORS headers, so on the web
// build the browser cannot read them; in the Android wrapper the request goes
// through the native HTTP bridge and works. Either way the result is cached.
async function arabicSites(track, override = null) {
  if (!native.available()) return null;
  const title = cleanQuery(override?.title ?? track.title);
  const artist = cleanQuery(override?.artist ?? track.artist);
  for (const site of AR_SITES) {
    try {
      const searchUrl = `https://${site}/?s=${encodeURIComponent(`${title} ${artist}`)}`;
      const html = await fetchText(searchUrl);
      const link = pickLyricLink(html, site, title);
      if (!link) continue;
      const page = await fetchText(link);
      const text = extractLyricBlock(page);
      if (text && text.split('\n').length >= 4) {
        return { state: 'plain', plain: text, source: site };
      }
    } catch { /* try the next site */ }
  }
  return null;
}

function pickLyricLink(html, site, title) {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  const want = norm(title);
  let best = null, bestScore = 0;
  for (const a of doc.querySelectorAll('a[href]')) {
    const href = a.getAttribute('href');
    if (!href || href.startsWith('#')) continue;
    const abs = href.startsWith('http') ? href : `https://${site}${href.startsWith('/') ? '' : '/'}${href}`;
    if (!abs.includes(site)) continue;
    const label = norm(a.textContent || '');
    if (!label) continue;
    let score = 0;
    if (want && label.includes(want)) score = 2;
    else if (want && want.split(' ').every((w) => label.includes(w))) score = 1.2;
    if (score > bestScore) { bestScore = score; best = abs; }
  }
  return bestScore >= 1 ? best : null;
}

function extractLyricBlock(html) {
  const doc = new DOMParser().parseFromString(html, 'text/html');
  doc.querySelectorAll('script,style,nav,header,footer,aside,form,iframe').forEach((n) => n.remove());
  let best = null, bestScore = 0;
  for (const el of doc.querySelectorAll('div,article,section,pre,p')) {
    const breaks = el.querySelectorAll('br').length;
    const text = el.textContent.trim();
    if (text.length < 60) continue;
    const score = breaks * 3 + text.length / 120;
    if (score > bestScore) { bestScore = score; best = el; }
  }
  if (!best) return null;
  const clone = best.cloneNode(true);
  clone.querySelectorAll('br').forEach((br) => br.replaceWith('\n'));
  clone.querySelectorAll('p,div').forEach((d) => d.append('\n'));
  return clone.textContent
    .split('\n')
    .map((l) => l.replace(/\s+/g, ' ').trim())
    .filter((l) => l && l.length < 160)
    .join('\n');
}

// ---------- embedded / sidecar ----------
async function embedded(track) {
  try {
    const { fileForTrack } = await import('./library.js');
    const file = await fileForTrack(track);
    if (!file) return null;
    const { parseUslt } = await import('./tags.js');
    const head = await file.slice(0, Math.min(file.size, 512 * 1024)).arrayBuffer();
    const text = parseUslt(head);
    if (!text) return null;
    const synced = parseLrc(text);
    return synced ? { state: 'synced', lines: synced.lines, source: 'embedded' } : { state: 'plain', plain: text, source: 'embedded' };
  } catch { return null; }
}

async function sidecar(track) {
  try {
    const { lrcForTrack } = await import('./library.js');
    const text = await lrcForTrack(track);
    if (!text) return null;
    const synced = parseLrc(text);
    return synced ? { state: 'synced', lines: synced.lines, source: 'sidecar' } : { state: 'plain', plain: text, source: 'sidecar' };
  } catch { return null; }
}

// A file the person hands over themselves beats anything we could look up. It is
// parsed the same way as a sidecar .lrc and cached for good.
// ---------- searching by a line ----------
// He remembers a line, not a title. lrclib's free-text search matches loosely,
// so every result is checked against the words that actually came back: one that
// does not contain the line is offered as a maybe, never as a match.
export async function searchByLine(line, { limit = 12 } = {}) {
  const q = String(line || '').trim();
  if (norm(q).length < 3) return { state: 'tooShort', results: [] };
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) return { state: 'off', results: [] };
  let list;
  try {
    list = await fetchText(`https://lrclib.net/api/search?q=${encodeURIComponent(q)}`, { json: true });
  } catch (err) {
    return { state: 'failed', results: [], error: String(err?.message || err) };
  }
  const results = rankResults(list, q);
  if (!results.length) return { state: 'none', results: [] };
  return { state: 'found', results: results.slice(0, limit), total: results.length };
}

// The loose search answer, put in order and marked. A result that does not
// contain the line is kept, because the words may still be in a translation or
// a different verse, but it is marked as a maybe rather than a match.
// Search matching ignores punctuation and apostrophes too, because a line he
// half-remembers is rarely typed with the same commas as the lyric sheet.
function loose(s) {
  return String(s || '').toLowerCase().replace(/['\u2019]/g, '').replace(/[^\p{L}\p{N}]+/gu, ' ').trim();
}

export function rankResults(list, line) {
  if (!Array.isArray(list)) return [];
  const want = loose(line);
  const out = [];
  for (const r of list.slice(0, 40)) {
    const title = r?.trackName || r?.name || '';
    if (!title) continue;
    const body = `${r.plainLyrics || ''} ${String(r.syncedLyrics || '').replace(/\[[^\]]*\]/g, ' ')}`;
    out.push({
      id: r.id,
      title,
      artist: r.artistName || '',
      album: r.albumName || '',
      duration: Number(r.duration) || 0,
      synced: !!r.syncedLyrics,
      instrumental: !!r.instrumental,
      lineHit: want ? loose(body).includes(want) : false,
      plain: r.plainLyrics || null,
      syncedText: r.syncedLyrics || null,
    });
  }
  out.sort((a, b) => (Number(b.lineHit) - Number(a.lineHit)) || (Number(b.synced) - Number(a.synced)));
  return out;
}

// A search hit becomes the same record the player already understands, so a
// lyric found by a line behaves exactly like one found by title.
export function recordFromResult(result, track) {
  if (!result) return null;
  const id = track?.id ?? result.id ?? null;
  const base = { id, source: 'lrclib', how: 'by line', fetchedAt: Date.now() };
  if (result.instrumental) return { ...base, state: 'instrumental' };
  const synced = result.syncedText ? parseLrc(result.syncedText) : null;
  if (synced) return { ...base, state: 'synced', lines: synced.lines, wordLevel: synced.wordLevel, plain: result.plain || null };
  if (result.plain) return { ...base, state: 'plain', plain: result.plain };
  return null;
}

export async function importLrcFile(track, text) {
  if (!track || !text) return null;
  const synced = parseLrc(text);
  const record = synced
    ? { id: track.id, state: 'synced', lines: synced.lines, source: 'file', fetchedAt: Date.now() }
    : { id: track.id, state: 'plain', plain: String(text), source: 'file', fetchedAt: Date.now() };
  await put(record);
  return record;
}

// The first provider with a real answer wins; the rest are skipped.
async function firstOf(steps, arg) {
  for (const step of steps) {
    try {
      const got = await step(arg);
      if (got) return got;
    } catch { /* next provider */ }
  }
  return null;
}

// ---------- public ----------
export async function ensureLyrics(track, { force = false, query = null } = {}) {
  if (!track) return null;
  // with online lookups off a lookup never starts: nothing is requested, and no
  // "not found" is written, so turning it back on searches normally
  const gate = await import('./db.js');
  if (!(await gate.lookupsEnabled())) return (await getCached(track.id)) || null;
  if (inflight.has(track.id)) return inflight.get(track.id);
  const run = (async () => {
    const cached = await getCached(track.id);
    if (cached && !force) {
      // 'offline' is not an answer, it is a failed question: ask again next time
      if (cached.state !== 'notfound' && cached.state !== 'offline') return cached;
      const age = Date.now() - (cached.updatedAt || 0);
      if (age < 30 * 864e5) return cached;      // negative cache: 30 days
    }
    await put({ id: track.id, state: 'searching', startedAt: Date.now() });
    // A file called "1" with artist "<unknown>" cannot be found by its own
    // tags, so the user can hand over the name to search for instead.
    // Providers are tried in order and the first real answer wins; a miss at
    // one site never ends the search, and the record says which one answered.
    const chain = [
      (q) => lrclib(track, q),
      (q) => lrclibFreeText(track, q),
      (q) => lyricsOvh(track, q),
      (q) => arabicSites(track, q),
    ];
    // The name he typed for this track outlives the search that used it: a later
    // lookup asks for the same song instead of guessing at the file's tags again.
    const remembered = query || cached?.manual || null;
    const found = remembered
      ? await firstOf(chain, remembered)
      : await firstOf([() => embedded(track), () => sidecar(track), ...chain]);
    const record = found
      ? { id: track.id, offset: cached?.offset || 0, fetchedAt: Date.now(), manual: remembered || undefined, ...found }
      : { id: track.id,
          // "no lyrics found" and "the lookup never reached anyone" are different
          // sentences; saying the first when it was the second sends him looking for
          // a problem in his own files
          state: (typeof navigator !== 'undefined' && navigator.onLine === false) ? 'offline' : 'notfound',
          source: null, fetchedAt: Date.now() };
    return put(record);
  })();
  inflight.set(track.id, run);
  try { return await run; } finally { inflight.delete(track.id); }
}

export async function saveManual(track, text, { synced = null } = {}) {
  const base = { id: track.id, source: 'manual', offset: 0, fetchedAt: Date.now() };
  if (synced) return put({ ...base, state: 'synced', lines: synced });
  const parsed = parseLrc(text);
  if (parsed) return put({ ...base, state: 'synced', lines: parsed.lines });
  return put({ ...base, state: 'plain', plain: text });
}

export async function saveTiming(track, lines) {
  const rec = (await getCached(track.id)) || { id: track.id };
  return put({ ...rec, id: track.id, state: 'synced', lines, source: rec.source || 'manual', timedByHand: true, offset: rec.offset || 0, fetchedAt: rec.fetchedAt || Date.now() });
}

export async function setOffset(track, offset) {
  const rec = (await getCached(track.id)) || { id: track.id, state: 'notfound' };
  return put({ ...rec, offset });
}

export function linesAt(record, time) {
  if (!record?.lines?.length) return { index: -1, line: null };
  const t = time - (record.offset || 0);
  let idx = -1;
  for (let i = 0; i < record.lines.length; i++) {
    if (record.lines[i].t <= t + 0.15) idx = i; else break;
  }
  return { index: idx, line: record.lines[idx] || null };
}

export { plainToLines, AR_SITES };
