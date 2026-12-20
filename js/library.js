// Venx — library: importing, storing, resolving files and querying.
// Files stay where they are. We keep a handle to the folder (File System
// Access API) or the Android media id, never a copy of the audio.
import { db, getSettings, setSettings, getMeta, setMeta, commitLibraryRestore } from './db.js';
import { parseTags, shrinkArt, isAudioName, extOf } from './tags.js';
import { canWrite, writeTags, describeWrite, describeRemoved } from './tags-write.js';
import { bus, hash, toast } from './ui.js';
import { native } from './native.js';
import { t } from './i18n.js';
import { validateBackup, uniqueTrackKeys } from './backup.js';

export const lib = {
  tracks: [],
  byId: new Map(),
  sources: [],
  loaded: false,
  needsReconnect: false,
};

const collator = new Intl.Collator(undefined, { sensitivity: 'base', numeric: true });
const sessionFiles = new Map();      // trackId -> File (this session only)
const dirHandles = new Map();        // "sourceId:path" -> dir handle
let fileHandles = new Map();         // relPath -> FileSystemFileHandle for 'files' sources
const fpIndex = new Map();           // fingerprint -> track id

// ---------- load ----------
// ---------- naming an untagged folder ----------
// Files called "1", "2", "3" with no album tag still live in folders, and the
// folder name is the only real information they carry. Group by it, and let the
// user name the group once.
export function folderName(t) {
  const parts = String(t.folder || '').split(/[\\/]/).filter(Boolean);
  return parts.length ? parts[parts.length - 1] : '';
}

export function albumKeyOf(t) {
  if (t.album) return `${t.albumArtist || t.artist || ''}||${t.album}`.toLowerCase();
  const dir = folderName(t);
  return dir ? `dir||${dir.toLowerCase()}` : `single||${t.id}`;
}

export function albumTitleOf(t) {
  if (t.album) return t.album;
  return folderName(t) || 'Singles';
}

// A file called "3.mp3" with no tags is named "3" by the filename fallback, and
// "3" tells a person nothing. The folder it lives in does. This rewrites those
// titles once to "Folder · 3", keeps the original in titleRaw, and never touches
// a title a person typed or a tag supplied.
const NUMERIC_TITLE = /^\d{1,3}$/;
export async function fixUntaggedTitles() {
  const done = await getMeta('untaggedTitles', false);
  if (done) return 0;
  const tracks = await db.getAll('tracks');
  const changed = [];
  for (const t of tracks) {
    const dir = folderName(t);
    if (!dir || !NUMERIC_TITLE.test(String(t.title || '').trim())) continue;
    t.titleRaw = t.title;
    t.title = `${dir} · ${String(t.title).trim()}`;
    changed.push(t);
  }
  if (changed.length) await db.bulkPut('tracks', changed);
  await setMeta('untaggedTitles', true);
  return changed.length;
}

// A phone's media database treats call recordings as music. They are not: they
// are named "1", "2", "Call", they live in a Call folder, and they sit between
// songs. They stay in the database, they just do not come into the library
// unless the switch in Settings brings them back.
// A phone's media database treats call recordings and voice memos as music.
// They are not: they sit in folders called Call, Recordings or Voice Recorder,
// they are named "1", "2" or "New Recording 3", and they have no artist. They
// stay in the database and out of the library unless the switch brings them back.
const RECORDING_FOLDER = /(^|[\\/])\s*(call(s)?( recordings?)?|recordings?|call ?recorder|voice ?recorder|voice ?memos?|recorder)\s*([\\/]|$)/i;
const RECORDING_TITLE = /^(call|call recording|recording|record|voice ?note|voice ?memo|new recording( \d+)?|rec(ording)? ?\d+)$/i;
/** How many recording files were hidden and across how many folders, with no folder
 *  name kept: those names are people's names, and Device check is a screen he
 *  screenshots and a text he pastes. Pure, so the shape can be tested directly. */
export function hiddenFoldersOf(tracks) {
  const by = new Map();
  for (const t of tracks || []) {
    if (!isCallRecording(t)) continue;
    const f = (t.relPath || t.folder || '').split('/').slice(0, -1).join('/') || '(root)';
    by.set(f, (by.get(f) || 0) + 1);
  }
  return [...by.values()].map((n) => ({ n }));
}

export function isCallRecording(t) {
  const path = `${t.relPath || ''} ${t.folder || ''}`.trim();
  const title = String(t.title || '').trim();
  const name = String(t.name || '');
  if (RECORDING_TITLE.test(title)) return true;
  if (RECORDING_FOLDER.test(path)) return true;
  // "New Recording 3.m4a", "rec_20240101.m4a" and similar file names
  if (/^(new recording|voice ?\d*|rec(ording)?[_ -]?\d|call[_ -]?\d)/i.test(name)) return true;
  // a bare number with no artist and no album living in a recording folder
  if (/^\d{1,3}$/.test(title) && !t.album && (!t.artist || /^<unknown>$/i.test(t.artist)) && /call|record|voice/i.test(path)) return true;
  return false;
}

export async function loadLibrary() {
  await loadHidden();
  try { await fixUntaggedTitles(); } catch { /* a naming pass must never block the library */ }
  const [tracks, sources] = await Promise.all([db.getAll('tracks'), db.getAll('sources')]);
  const settings = await getSettings();
  lib.tracks = settings.hideCalls === false ? tracks : tracks.filter((t) => !isCallRecording(t));
  lib.hiddenCalls = tracks.length - lib.tracks.length;
  // How many files were treated as recordings, and how many folders they came from.
  // The folder names are not kept: a recording folder is named after whoever was on
  // the call, and Device check is a screen he screenshots and a text he pastes.
  lib.hiddenFolders = settings.hideCalls === false ? [] : hiddenFoldersOf(tracks);
  lib.sources = sources;
  const pendingHay = [];
  lib.byId = new Map(tracks.map((t) => [t.id, t]));
  fpIndex.clear();
  for (const t of tracks) fpIndex.set(t.fp, t.id);
  // keys are derived, so recompute them: tracks imported before the folder
  // grouping existed would otherwise all collapse into one unknown album
  for (const t of tracks) {
    const key = albumKeyOf(t);
    if (t.albumKey !== key) t.albumKey = key;
    // The search index is derived too, and it changed when Arabic normalisation
    // arrived. Rebuilding it here made a big library wait before its first
    // paint (481 ms of blocked main thread on four thousand tracks), so the
    // stale ones are only noted now and built in the background afterwards.
    // Search still works meanwhile: it normalises a track on the fly when it has
    // no index, which costs one string pass per keystroke, not a blocked boot.
    if (t.hayV !== 2) pendingHay.push(t);
  }
  lib.hayPending = pendingHay;
  lib.loaded = true;
  bus.emit('library', lib);
  return lib;
}

export function saveTracks(list) {
  return db.bulkPut('tracks', list);
}

// ---------- fingerprint / ids ----------
function fingerprint(file, relPath) {
  return `${relPath}|${file.size}`;
}

// ---------- reading tag bytes ----------
async function readTagBuffers(file) {
  const headSize = Math.min(file.size, 160 * 1024);
  const head = await file.slice(0, headSize).arrayBuffer();
  let tail = null;
  const ext = extOf(file.name);
  if (['m4a', 'm4b', 'mp4', 'aac', 'alac'].includes(ext) && file.size > headSize) {
    const tSize = Math.min(file.size, 320 * 1024);
    tail = await file.slice(file.size - tSize).arrayBuffer();
  }
  return { head, tail };
}

// ---------- import: File System Access directory ----------
export async function importDirectory(handle) {
  const sourceId = `src_${hash(handle.name + Date.now())}`;
  const source = { id: sourceId, kind: 'dir', name: handle.name, handle, added: Date.now() };
  await db.put('sources', source);
  lib.sources.push(source);
  const found = [];
  await walkDirectory(handle, '', found, 0);
  await ingestEntries(found, { source, kind: 'dir' });
  return found.length;
}

async function walkDirectory(dir, prefix, out, depth) {
  if (depth > 9) return;
  const entries = [];
  for await (const entry of dir.values()) entries.push(entry);
  for (const entry of entries) {
    if (entry.name.startsWith('.')) continue;
    if (entry.kind === 'directory') {
      if (/^(android|\.|lost\+found|dcim|whatsapp)/i.test(entry.name) && depth === 0) continue;
      await walkDirectory(entry, `${prefix}${entry.name}/`, out, depth + 1);
    } else if (isAudioName(entry.name)) {
      out.push({ entry, relPath: `${prefix}${entry.name}` });
    }
  }
  bus.emit('import', { phase: 'scan', found: out.length });
}

// ---------- import: plain file picker / drag-drop ----------
export async function importFiles(fileList, { label = t('selectedFiles') } = {}) {
  const files = Array.from(fileList).filter((f) => isAudioName(f.name));
  if (!files.length) { toast(t('tNoAudioSelection')); return 0; }
  const sourceId = `src_${hash(label + Date.now())}`;
  const source = { id: sourceId, kind: 'input', name: label, added: Date.now() };
  await db.put('sources', source);
  lib.sources.push(source);
  const entries = files.map((f) => ({ file: f, relPath: f.webkitRelativePath || f.name }));
  await ingestEntries(entries, { source, kind: 'input' });
  return files.length;
}

// A direct link to an audio file is another way in. It downloads to a temporary
// file, checks it is audio, and only then becomes a track: a failed or
// interrupted download leaves nothing behind in the library.
// Google Drive share links do not serve the file: they redirect through a
// confirmation page. The phone follows the redirect and reports plainly when a
// link is not shared publicly, which is the failure people actually hit.
export function driveFileId(url) {
  const u = String(url || '');
  const patterns = [/\/file\/d\/([\w-]{10,})/, /[?&]id=([\w-]{10,})/, /\/d\/([\w-]{10,})/];
  for (const re of patterns) {
    const m = u.match(re);
    if (m) return m[1];
  }
  return null;
}

export function driveDirectUrl(url) {
  const id = driveFileId(url);
  if (!id) return null;
  return `https://drive.usercontent.google.com/download?id=${encodeURIComponent(id)}&export=download&confirm=t`;
}

export async function addFromDriveLink(url) {
  const direct = driveDirectUrl(url);
  if (!direct) return { ok: false, reason: 'not-drive' };
  const name = `drive-${driveFileId(url)}.mp3`;
  const res = await native.downloadUrl(direct, name);
  if (!res?.ok) return { ok: false, reason: res?.reason || 'network' };
  try {
    const src = window.Capacitor?.convertFileSrc ? window.Capacitor.convertFileSrc(res.path) : res.path;
    const blob = await (await fetch(src)).blob();
    const file = new File([blob], name, { type: blob.type || 'audio/mpeg' });
    const added = await importFiles([file], { label: 'Drive' });
    return { ok: added > 0, added };
  } catch (e) {
    return { ok: false, reason: 'import', error: String(e?.message || e) };
  }
}

export async function addFromUrl(rawUrl) {
  const url = String(rawUrl || '').trim();
  if (!/^https?:\/\//i.test(url)) return { ok: false, error: 'link' };
  let blob;
  try {
    const res = await fetch(url);
    if (!res.ok) return { ok: false, error: `http ${res.status}` };
    const type = res.headers.get('content-type') || '';
    blob = await res.blob();
    if (!blob || blob.size < 1024) return { ok: false, error: 'empty' };
    if (!/audio|octet-stream/i.test(type) && !isAudioName(url)) return { ok: false, error: 'not audio' };
  } catch (e) {
    return { ok: false, error: String(e?.message || e) };
  }
  const name = decodeURIComponent(url.split('?')[0].split('/').pop() || 'download.mp3');
  const safe = isAudioName(name) ? name : `${name.replace(/\.[^.]+$/, '')}.mp3`;
  const file = new File([blob], safe, { type: blob.type || 'audio/mpeg' });
  const added = await importFiles([file], { label: 'Link' });
  return { ok: added > 0, added };
}

// ---------- shared ingest ----------
async function ingestEntries(entries, { source, kind }) {
  const total = entries.length;
  let done = 0;
  let added = 0;
  let updated = 0;
  const batch = [];

  for (const item of entries) {
    done++;
    if (done % 3 === 0 || done === total) bus.emit('import', { phase: 'read', done, total, name: item.relPath });
    try {
      const file = item.file || (await item.entry.getFile());
      const fp = fingerprint(file, item.relPath);
      if (hiddenFps.has(fp)) continue;
      const existingId = fpIndex.get(fp);
      if (existingId) {
        const t = lib.byId.get(existingId);
        if (t && (t.sourceId !== source.id || t.relPath !== item.relPath)) {
          t.sourceId = source.id; t.relPath = item.relPath; t.src = kind;
          batch.push(t); updated++;
        }
        if (kind === 'input') { sessionFiles.set(existingId, file); await putStoredFile(existingId, file); }
        continue;
      }
      const { head, tail } = await readTagBuffers(file);
      const tags = parseTags(head, tail, file.name);
      const id = `t_${hash(fp + (tags.title || ''))}`;
      const addedAt = Date.now();
      let artId = null;
      const pic = tags.pictures?.find((p) => p.type === 3) || tags.pictures?.[0];
      if (pic) {
        artId = `art_${hash(fp)}`;
        const blob = await shrinkArt(pic);
        await putArt(artId, blob);
      }
      const folder = item.relPath.includes('/') ? item.relPath.slice(0, item.relPath.lastIndexOf('/')) : '';
      const track = {
        id, fp, name: file.name, relPath: item.relPath, folder,
        title: tags.title, artist: tags.artist, album: tags.album,
        albumArtist: tags.albumArtist || tags.artist,
        genre: tags.genre, composer: tags.composer,
        trackNo: tags.track, discNo: tags.disc, year: tags.year,
        duration: 0, size: file.size, mtime: file.lastModified,
        artId, sourceId: source.id, src: kind,
        added: Date.now(), playedAt: 0, playCount: 0, fav: false,
        hay: `${tags.title} ${tags.artist} ${tags.album} ${folder} ${tags.genre}`.toLowerCase(),
      };
      track.albumKey = `${track.albumArtist || track.artist}||${track.album || ''}`.toLowerCase();
      track.artistKey = (track.artist || '').toLowerCase();
      fpIndex.set(fp, id);
      lib.byId.set(id, track);
      lib.tracks.push(track);
      if (kind === 'input') sessionFiles.set(id, file);
      if (kind === 'input') { sessionFiles.set(id, file); await putStoredFile(id, file); }
      batch.push(track);
      added++;
      if (batch.length >= 40) { await saveTracks(batch.splice(0, batch.length)); }
    } catch (err) {
      console.warn('import failed for', item.relPath, err);
    }
  }
  if (batch.length) await saveTracks(batch);
  bus.emit('import', { phase: 'done', added, updated, total });
  bus.emit('library', lib);
  if (added || updated) toast(added ? t('addedTracks')(added) : t('refreshed')(updated), 2600);
  queueDurations();
}

// ---------- durations (lazy, background) ----------
let durationRunning = false;
async function queueDurations() {
  if (durationRunning) return;
  durationRunning = true;
  const missing = lib.tracks.filter((t) => !t.duration);
  const probe = new Audio();
  probe.preload = 'metadata';
  for (const t of missing.slice(0, 4000)) {
    if (!document.hasFocus() && missing.length > 400) { await new Promise((r) => setTimeout(r, 120)); }
    try {
      const url = await resolveUrl(t, { forProbe: true });
      if (!url) continue;
      const d = await new Promise((res) => {
        const timer = setTimeout(() => res(0), 4000);
        probe.onloadedmetadata = () => { clearTimeout(timer); res(probe.duration || 0); };
        probe.onerror = () => { clearTimeout(timer); res(0); };
        probe.src = url;
      });
      if (d && isFinite(d)) {
        t.duration = Math.round(d);
        await db.put('tracks', t);
        bus.emit('track-meta', t);
      }
    } catch { /* skip */ }
    await new Promise((r) => setTimeout(r, 8));
  }
  durationRunning = false;
  bus.emit('library', lib);
}

// ---------- resolving a playable url ----------
// Every call used to mint a fresh object URL and never release it, so each
// track played left its file pinned in memory. Three are kept (enough for the
// one playing, the one before it and the one being prepared); the rest are
// released as they fall out.
const resolvedUrls = new Map();
const MAX_RESOLVED = 3;

function rememberUrl(id, url) {
  if (!url) return url;
  const prev = resolvedUrls.get(id);
  if (prev && prev.url === url) return url;
  if (prev) URL.revokeObjectURL(prev.url);
  resolvedUrls.delete(id);
  resolvedUrls.set(id, { url, at: Date.now() });
  while (resolvedUrls.size > MAX_RESOLVED) {
    const oldest = resolvedUrls.keys().next().value;
    if (oldest === id) break;
    const entry = resolvedUrls.get(oldest);
    try { URL.revokeObjectURL(entry.url); } catch { /* already gone */ }
    resolvedUrls.delete(oldest);
  }
  return url;
}

export async function resolveUrl(track, { forProbe = false } = {}) {
  if (!track) return null;
  const cached = resolvedUrls.get(track.id);
  if (cached) return cached.url;
  if (sessionFiles.has(track.id)) return rememberUrl(track.id, URL.createObjectURL(sessionFiles.get(track.id)));
  if (track.src === 'input') {
    const stored = await getStoredFile(track.id);
    if (stored) { sessionFiles.set(track.id, stored); return rememberUrl(track.id, URL.createObjectURL(stored)); }
  }
  if (track.src === 'native') {
    // measuring a native track would mean copying the whole song into cache just
    // to read its length, and the media scan already knows it
    if (forProbe) return null;
    return native.prepareTrack(track, { forProbe });
  }
  const source = lib.sources.find((s) => s.id === track.sourceId);
  if (!source) return null;
  if (source.kind === 'dir' && source.handle) {
    const file = await fileFromDir(source.handle, track.relPath);
    return file ? rememberUrl(track.id, URL.createObjectURL(file)) : null;
  }
  if (source.kind === 'files') {
    const h = fileHandles.get(track.relPath);
    if (h) {
      const perm = await h.queryPermission?.({ mode: 'read' });
      if (perm === 'granted' || !h.queryPermission) {
        const f = await h.getFile();
        return rememberUrl(track.id, URL.createObjectURL(f));
      }
    }
  }
  return null;
}

// The handle itself, not just the File it gives: writing a tag needs the
// handle, because only the handle can be asked for permission to write.
async function handleFromDir(root, relPath) {
  const parts = relPath.split('/');
  const name = parts.pop();
  let dir = root;
  let key = `${root.name}`;
  for (const part of parts) {
    key += `/${part}`;
    let cached = dirHandles.get(key);
    if (!cached) {
      cached = await dir.getDirectoryHandle(part);
      dirHandles.set(key, cached);
    }
    dir = cached;
  }
  try { return await dir.getFileHandle(name); } catch { return null; }
}

async function fileFromDir(root, relPath) {
  const parts = relPath.split('/');
  const name = parts.pop();
  let dir = root;
  let key = `${root.name}`;
  for (const part of parts) {
    key += `/${part}`;
    let cached = dirHandles.get(key);
    if (!cached) {
      cached = await dir.getDirectoryHandle(part);
      dirHandles.set(key, cached);
    }
    dir = cached;
  }
  try {
    const fh = await dir.getFileHandle(name);
    return await fh.getFile();
  } catch {
    return null;
  }
}

// ---------- permissions ----------
export async function permissionState() {
  const dirs = lib.sources.filter((s) => s.kind === 'dir' && s.handle);
  if (!dirs.length) return 'none';
  let state = 'granted';
  for (const s of dirs) {
    try {
      const p = await s.handle.queryPermission({ mode: 'read' });
      if (p === 'prompt') state = 'prompt';
      else if (p === 'denied') state = 'denied';
    } catch { state = 'prompt'; }
  }
  return state;
}

export async function requestAccess() {
  let granted = false;
  for (const s of lib.sources.filter((x) => x.kind === 'dir' && x.handle)) {
    try {
      const p = await s.handle.requestPermission({ mode: 'read' });
      if (p === 'granted') granted = true;
    } catch { /* ignore */ }
  }
  if (granted) {
    lib.needsReconnect = false;
    bus.emit('permission', 'granted');
    queueDurations();
    return true;
  }
  return false;
}

// ---------- queries ----------
export function sortedTracks(list = lib.tracks, sort = 'title', dir = 'asc') {
  const arr = list.slice();
  const mul = dir === 'desc' ? -1 : 1;
  const key = {
    title: (t) => t.title || '',
    artist: (t) => `${t.artist || ''} ${t.album || ''}`,
    album: (t) => `${t.album || ''} ${String(t.trackNo).padStart(3, '0')}`,
    added: (t) => t.added || 0,
    duration: (t) => t.duration || 0,
    played: (t) => t.playedAt || 0,
  }[sort] || ((t) => t.title || '');
  arr.sort((a, b) => {
    const va = key(a), vb = key(b);
    if (typeof va === 'number' && typeof vb === 'number') return (va - vb) * mul;
    return collator.compare(String(va), String(vb)) * mul;
  });
  return arr;
}

export function albums() {
  const map = new Map();
  for (const t of lib.tracks) {
    const key = t.albumKey || albumKeyOf(t);
    if (!map.has(key)) {
      map.set(key, {
        key, album: albumTitleOf(t), artist: t.albumArtist || t.artist,
        artId: t.artId, tracks: [], year: t.year, duration: 0,
      });
    }
    const a = map.get(key);
    a.tracks.push(t);
    if (!a.artId && t.artId) a.artId = t.artId;
    a.duration += t.duration || 0;
  }
  const out = Array.from(map.values());
  out.forEach((a) => a.tracks.sort((x, y) => (x.discNo - y.discNo) || (x.trackNo - y.trackNo) || collator.compare(x.title, y.title)));
  out.sort((a, b) => collator.compare(a.album, b.album));
  return out;
}

// ---------- mixes ----------
// Built only from what the phone already knows: how often something was played,
// when it was added, when it was last heard. No metadata, no network.
// Mixes are built from what he actually does, and each one says what it is.
// Play counts are the only real signal this app has, so the most-played mix is
// weighted by them and nothing pretends to be a taste model.
let currentTrackId = null;
export function setMixContext(trackId) { currentTrackId = trackId || null; }

export function mixes() {
  const now = Date.now();
  const day = Math.floor(now / 86400000);
  const week = 7 * 86400000;
  const out = [];

  const played = lib.tracks
    .filter((t) => (t.playCount || 0) >= 2)
    .sort((a, b) => (b.playCount - a.playCount) || ((b.playedAt || 0) - (a.playedAt || 0)));
  if (played.length >= 3) {
    out.push({ id: 'repeat', title: t('mixRepeat'), sub: t('mixRepeatSub'), tracks: played.slice(0, 40), artId: played[0].artId });
  }

  const fresh = lib.tracks
    .filter((t) => t.added && now - t.added < week)
    .sort((a, b) => (b.added || 0) - (a.added || 0));
  if (fresh.length >= 3) {
    out.push({ id: 'new', title: t('mixNewWeek'), sub: t('mixNewWeekSub'), tracks: fresh.slice(0, 40), artId: fresh[0].artId });
  }

  const forgotten = lib.tracks
    .filter((t) => t.playedAt && now - t.playedAt > 21 * 86400000)
    .sort((a, b) => a.playedAt - b.playedAt);
  if (forgotten.length >= 5) {
    out.push({ id: 'forgotten', title: t('mixForgotten'), sub: t('mixForgottenSub'), tracks: forgotten.slice(0, 40), artId: forgotten[0].artId });
  }

  // Similar to whatever is playing: same artist, then same album, never the
  // track itself and never the same list twice.
  const cur = currentTrackId ? lib.byId.get(currentTrackId) : null;
  if (cur) {
    const same = lib.tracks.filter((x) => x.id !== cur.id && (
      (cur.artistKey && x.artistKey === cur.artistKey) || (cur.albumKey && x.albumKey === cur.albumKey)
    ));
    if (same.length >= 3) {
      out.push({ id: 'similar', title: t('mixSimilar'), sub: t('mixSimilarSub')(cur.artist || cur.album || ''), tracks: same.slice(0, 40), artId: same[0].artId });
    }
  }

  if (lib.tracks.length >= 12) {
    const shuffled = lib.tracks
      .map((x) => ({ t: x, r: hash(`${x.id}:${day}`) }))
      .sort((a, b) => a.r - b.r)
      .map((x) => x.t);
    out.push({ id: 'daily', title: t('mixShuffle'), sub: t('mixShuffleSub'), tracks: shuffled.slice(0, 50), artId: shuffled[0].artId });
  }
  return out;
}


// Files credit several people in one string: "Afroto/El Waili", "A & B",
// "A feat. B". A person should find their artist once, so the credit is split
// into names and the track belongs to each of them.
const ARTIST_SPLIT = /\s*(?:\/|,|&|×|\+)\s*|\s+(?:feat\.?|ft\.?|featuring|with|x)\s+/i;
export function splitArtists(credit) {
  const raw = String(credit || '').trim();
  if (!raw || /^<unknown>$/i.test(raw)) return [];
  return [...new Set(raw.split(ARTIST_SPLIT).map((x) => x.trim()).filter(Boolean))];
}

// Merging is the manual counterpart to parsing: "Afroto", "AFROTO" and
// "Afroto " are the same person, and no rule can be sure of that.
export async function mergeArtists(fromName, intoName) {
  const from = String(fromName || '').trim();
  const into = String(intoName || '').trim();
  if (!from || !into || from.toLowerCase() === into.toLowerCase()) return 0;
  const touched = [];
  for (const t of lib.tracks) {
    const names = splitArtists(t.artist);
    if (!names.some((n) => n.toLowerCase() === from.toLowerCase())) continue;
    const next = [...new Set(names.map((n) => (n.toLowerCase() === from.toLowerCase() ? into : n)))];
    t.artist = next.join(', ');
    t.artistKey = t.artist.toLowerCase();
    touched.push(t);
  }
  if (touched.length) await saveTracks(touched);
  bus.emit('library', lib);
  return touched.length;
}

export function artists() {
  const map = new Map();
  for (const t of lib.tracks) {
    const names = splitArtists(t.artist);
    const list = names.length ? names : ['Unknown artist'];
    for (const name of list) {
      const key = name.toLowerCase();
      if (!map.has(key)) map.set(key, { key, artist: name, artId: t.artId, tracks: [], albums: new Set() });
      const a = map.get(key);
      if (!a.tracks.includes(t)) a.tracks.push(t);
      if (!a.artId && t.artId) a.artId = t.artId;
      a.albums.add(t.albumKey);
    }
  }
  const out = Array.from(map.values());
  out.forEach((a) => { a.albumCount = a.albums.size; delete a.albums; });
  out.sort((a, b) => collator.compare(a.artist, b.artist));
  return out;
}

// A folder is shown by its own name, the way a person says it. When two
// folders share a name the parent line tells them apart; a full path never
// appears on screen.
export function folders() {
  const map = new Map();
  for (const t of lib.tracks) {
    const f = t.folder || '(root)';
    if (!map.has(f)) map.set(f, { key: f, folder: f, name: folderName({ folder: f }) || f, tracks: [] });
    map.get(f).tracks.push(t);
  }
  const list = Array.from(map.values());
  const counts = new Map();
  for (const f of list) counts.set(f.name, (counts.get(f.name) || 0) + 1);
  for (const f of list) {
    const parts = String(f.folder).split(/[\\/]/).filter(Boolean);
    const parent = parts.slice(0, -1).pop() || '';
    f.parent = counts.get(f.name) > 1 ? parent : '';
    // four different pictures, never the same cover four times
    const seen = new Set();
    const covers = [];
    for (const t of f.tracks) {
      if (!t.artId || seen.has(t.artId)) continue;
      seen.add(t.artId);
      covers.push(t.artId);
      if (covers.length === 4) break;
    }
    f.covers = covers;
  }
  return list.sort((a, b) => collator.compare(a.name, b.name) || collator.compare(a.parent, b.parent));
}

// The same song twice is the most common mess in a library assembled from
// folders, SD cards and other players. Two files count as the same song when the
// title and artist match and the lengths agree within a second.
export function duplicateGroups() {
  const by = new Map();
  for (const t of lib.tracks) {
    const key = `${String(t.title || '').toLowerCase().trim()}|${String(t.artist || '').toLowerCase().trim()}|${Math.round((t.duration || 0) / 1)}`;
    if (!by.has(key)) by.set(key, []);
    by.get(key).push(t);
  }
  return [...by.values()].filter((g) => g.length > 1).sort((a, b) => b.length - a.length);
}

// Keep the copy that carries the most work (a cover, plays, a favourite) and
// drop the rest from the library. The files themselves are never touched.
export async function keepOneOf(group) {
  const score = (t) => (t.artId ? 4 : 0) + (t.fav ? 3 : 0) + Math.min(3, (t.playCount || 0)) + (t.title && !/^\d+$/.test(t.title) ? 2 : 0);
  const sorted = [...group].sort((a, b) => score(b) - score(a));
  const keep = sorted[0];
  let removed = 0;
  for (const t of sorted.slice(1)) { await removeTrack(t.id); removed++; }
  return { keep, removed };
}

export function favourites() {
  return lib.tracks.filter((t) => t.fav);
}

// When a file entered the library, which is not the file's own date: he moves
// audio in from the laptop and the file's date is whatever that file says.
export function recentlyAdded(limit = 12) {
  const when = (t) => (typeof t.added === 'number' ? t.added : (typeof t.addedAt === 'number' ? t.addedAt : 0));
  return lib.tracks.filter((t) => when(t) > 0).sort((a, b) => when(b) - when(a)).slice(0, limit);
}

export function recentlyPlayed(limit = 12) {
  return lib.tracks.filter((t) => t.playedAt).sort((a, b) => b.playedAt - a.playedAt).slice(0, limit);
}

// One normaliser, used on both sides. Arabic is written several ways: the same
// name with a hamza or without, with a yaa or an alef maqsura, with a taa
// marbuta or a haa, with or without diacritics and tatweel. A person types the
// name they say, not the spelling the file happens to carry.
export function normaliseArabic(input) {
  return String(input || '')
    .toLowerCase()
    .replace(/[\u064B-\u065F\u0670\u06D6-\u06ED]/g, '')   // diacritics
    .replace(/\u0640/g, '')                                    // tatweel
    .replace(/[\u0622\u0623\u0625\u0671]/g, '\u0627')      // alef forms -> alef
    .replace(/\u0649/g, '\u064A')                             // alef maqsura -> yaa
    .replace(/\u0629/g, '\u0647')                             // taa marbuta -> haa
    .replace(/[\u0624]/g, '\u0648')                           // waw with hamza -> waw
    .replace(/[\u0626]/g, '\u064A');                          // yaa with hamza -> yaa
}

// Build the search index for a slice of the library, off the boot path. Each
// call does a bounded amount of work and saves what it built, so the app can
// run it while nothing else is happening and stop at any point.
export function buildHayChunk(size = 250) {
  const pending = lib.hayPending;
  if (!pending || !pending.length) return 0;
  const batch = pending.splice(0, size);
  for (const t of batch) {
    t.hay = normaliseArabic(`${t.title} ${t.artist} ${t.album} ${t.folder || ''}`);
    t.hayV = 2;
  }
  saveTracks(batch).catch(() => {});
  return pending.length;
}

export function search(query, limit = 60) {
  const q = normaliseArabic(query).trim();
  if (!q) return [];
  const tokens = q.split(/\s+/).filter(Boolean);
  const scored = [];
  for (const t of lib.tracks) {
    const hay = t.hay || (t.hay = normaliseArabic(`${t.title} ${t.artist} ${t.album} ${t.folder || ''}`));
    let score = 0;
    let ok = true;
    for (const tok of tokens) {
      const at = hay.indexOf(tok);
      if (at < 0) { ok = false; break; }
      score += at === 0 ? 6 : 2;
    }
    if (!ok) continue;
    // Normalising the title and artist inside this loop meant two extra regex
    // passes per track on every keystroke, which is what made typing feel heavy
    // on a big library. The normalised forms are computed once and kept on the
    // track in memory.
    const nt = t.nt || (t.nt = normaliseArabic(t.title));
    if (nt.startsWith(q)) score += 8;
    const na = t.na || (t.na = normaliseArabic(t.artist));
    if (na.startsWith(q)) score += 4;
    score += Math.min(3, (t.playCount || 0) / 4);
    scored.push([score, t]);
  }
  scored.sort((a, b) => b[0] - a[0]);
  return scored.slice(0, limit).map((x) => x[1]);
}

// ---------- mutations ----------
export async function toggleFavourite(trackId) {
  const t = lib.byId.get(trackId);
  if (!t) return false;
  t.fav = !t.fav;
  await db.put('tracks', t);
  bus.emit('library', lib);
  return t.fav;
}

// Listening is measured, not inferred. The player reports time that actually
// played and says once per start whether that start became a play; nothing here
// multiplies a duration by a count, and no history is rewritten.
export async function recordListening(trackId, ms, countPlay = false) {
  const t = lib.byId.get(trackId);
  if (!t) return;
  if (ms > 0) t.listenMs = (t.listenMs || 0) + Math.round(ms);
  if (countPlay) { t.playCount = (t.playCount || 0) + 1; t.playedAt = Date.now(); }
  if (ms <= 0 && !countPlay) return;
  await db.put('tracks', t);
  // the same event goes into the month it happened in, so the month view and
  // the per-track counters are two readings of one fact
  import('./history.js').then((h) => h.recordMonth(cairoMonth(), { plays: countPlay ? 1 : 0, ms: Math.max(0, Math.round(ms || 0)) })).catch(() => {});
  bus.emit('library', lib, { reason: 'play' });
}

export async function recordPlay(track) {
  if (!track) return;
  track.playedAt = Date.now();
  track.playCount = (track.playCount || 0) + 1;
  await db.put('tracks', track);
  // a play is not a change to the library: nothing on screen needs rebuilding,
  // and rebuilding it under the person's thumb is what threw the list to the top
  bus.emit('library', lib, { reason: 'play' });
}

// A duplicate removed from the library must not walk back in on the next scan.
// The fingerprint is remembered, not the file: nothing on the device is touched.
let hiddenFps = new Set();

export async function loadHidden() {
  const list = await getMeta('hiddenFps', []);
  hiddenFps = new Set(Array.isArray(list) ? list : []);
}

export async function hideTracks(ids) {
  const removed = await removeTracks(ids);
  for (const t of removed) if (t.fp) hiddenFps.add(t.fp);
  await setMeta('hiddenFps', [...hiddenFps]);
  return removed;
}

export async function unhideTracks(removed) {
  for (const t of removed || []) if (t.fp) hiddenFps.delete(t.fp);
  await setMeta('hiddenFps', [...hiddenFps]);
  return restoreTracks(removed);
}

export function hiddenCount() {
  return hiddenFps.size;
}

// A track whose file has gone: drop the cached object URL so the next play attempt
// resolves the file again from scratch (the old code kept handing back the same dead
// URL, so pressing play again did nothing at all), and remember on the record that
// the file is not where it was.
export function forgetResolved(trackId) {
  const prev = resolvedUrls.get(trackId);
  if (prev?.url) { try { URL.revokeObjectURL(prev.url); } catch {} }
  resolvedUrls.delete(trackId);
}

export async function markMissing(trackId, missing = true) {
  const t = lib.byId.get(trackId);
  if (!t || !!t.missing === missing) return;
  t.missing = missing;
  try { await db.put('tracks', t); } catch {}
  bus.emit('library', lib);
}

export async function removeTrack(trackId) {
  await dropStoredFile(trackId);
  const t = lib.byId.get(trackId);
  if (!t) return;
  await db.del('tracks', trackId);
  lib.tracks = lib.tracks.filter((x) => x.id !== trackId);
  lib.byId.delete(trackId);
  fpIndex.delete(t.fp);
  bus.emit('library', lib);
}

// Removal keeps the entire track record, so putting it back is a write of the
// same object: tags, cover reference, play counts, everything the rescan would
// have lost.
export async function removeTracks(ids) {
  const removed = (ids || []).map((id) => lib.byId.get(id)).filter(Boolean);
  if (!removed.length) return [];
  const gone = new Set(removed.map((t) => t.id));
  for (const t of removed) {
    await db.del('tracks', t.id);
    lib.byId.delete(t.id);
    if (t.fp) fpIndex.delete(t.fp);
  }
  lib.tracks = lib.tracks.filter((x) => !gone.has(x.id));
  bus.emit('library', lib);
  return removed;
}

export async function restoreTracks(tracks) {
  const back = (tracks || []).filter(Boolean);
  if (!back.length) return 0;
  await db.bulkPut('tracks', back);
  for (const t of back) {
    lib.byId.set(t.id, t);
    if (t.fp) fpIndex.set(t.fp, t.id);
  }
  const have = new Set(lib.tracks.map((x) => x.id));
  lib.tracks = lib.tracks.concat(back.filter((t) => !have.has(t.id)));
  bus.emit('library', lib);
  return back.length;
}

export async function forgetSource(sourceId) {
  const ids = lib.tracks.filter((t) => t.sourceId === sourceId).map((t) => t.id);
  for (const id of ids) await db.del('tracks', id);
  lib.tracks = lib.tracks.filter((t) => t.sourceId !== sourceId);
  lib.byId = new Map(lib.tracks.map((t) => [t.id, t]));
  await db.del('sources', sourceId);
  lib.sources = lib.sources.filter((s) => s.id !== sourceId);
  bus.emit('library', lib);
}

export async function clearLibrary() {
  await db.clear('tracks');
  await db.clear('art');
  await db.clear('sources');
  lib.tracks = []; lib.byId.clear(); lib.sources = []; fpIndex.clear();
  bus.emit('library', lib);
}

// ---------- listening history ----------
// His data, his call: clearing history zeroes every counter the analysis reads
// and touches nothing else. Saved monthly reports are kept, because they are
// what he asked to be able to look back at.
export async function clearListeningHistory() {
  let cleared = 0;
  for (const t of lib.tracks) {
    if (!t.playCount && !t.playedAt && !t.listenMs) continue;
    t.playCount = 0;
    t.playedAt = 0;
    t.listenMs = 0;
    await db.put('tracks', t);
    cleared += 1;
  }
  bus.emit('library', lib, { reason: 'play' });
  return cleared;
}

// The month a date belongs to, in the timezone he actually lives in.
export function cairoMonth(date = new Date()) {
  const parts = new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Cairo', year: 'numeric', month: '2-digit' }).formatToParts(date);
  const get = (type) => parts.find((x) => x.type === type)?.value || '';
  return `${get('year')}-${get('month')}`;
}

export async function listenReports() {
  const list = await getMeta('listenReports', []);
  return Array.isArray(list) ? list : [];
}

// The past month is written down first, then the counters start clean. The
// check runs on open, so a month that ended while the app was closed is still
// reported once, and the same month can never be wiped twice.
export async function rollListeningMonth(now = new Date()) {
  const month = cairoMonth(now);
  const cycle = await getMeta('listenCycle', null);
  if (!cycle?.month) { await setMeta('listenCycle', { month }); return { rolled: false }; }
  if (cycle.month === month) return { rolled: false };
  const st = listeningStats();
  const hadData = st.totalPlays > 0 || st.hours > 0;
  if (hadData) {
    const reports = await listenReports();
    reports.unshift({
      month: cycle.month,
      plays: st.totalPlays,
      tracks: st.played,
      listenMs: Math.round(st.hours * 3600000),
      topTracks: st.topTracks.slice(0, 5).map((t) => ({ title: t.title, artist: t.artist || '', plays: t.playCount || 0 })),
      topArtists: st.topArtists.slice(0, 5).map((a) => ({ name: a.name, plays: a.plays })),
      savedAt: Date.now(),
    });
    await setMeta('listenReports', reports.slice(0, 24));
    await clearListeningHistory();
  }
  await setMeta('listenCycle', { month });
  return { rolled: hadData, month: cycle.month };
}

// What the play counts already know, put in one place.
export function listeningStats() {
  const played = lib.tracks.filter((t) => (t.playCount || 0) > 0);
  const totalPlays = played.reduce((n, t) => n + (t.playCount || 0), 0);
  const topTracks = played.slice()
    .sort((a, b) => (b.playCount - a.playCount) || ((b.playedAt || 0) - (a.playedAt || 0)))
    .slice(0, 10);
  const byArtist = new Map();
  for (const t of played) {
    const names = splitArtists(t.artist);
    for (const name of (names.length ? names : ['Unknown artist'])) {
      const e = byArtist.get(name) || { name, plays: 0, tracks: 0 };
      e.plays += t.playCount || 0;
      e.tracks += 1;
      byArtist.set(name, e);
    }
  }
  const topArtists = [...byArtist.values()].sort((a, b) => b.plays - a.plays).slice(0, 10);
  const byAlbum = new Map();
  for (const t of played) {
    const name = t.album || albumTitleOf(t);
    const key = t.albumKey || albumKeyOf(t);
    const e = byAlbum.get(key) || { key, name, artist: t.albumArtist || t.artist || '', plays: 0, tracks: 0, artId: t.artId };
    e.plays += t.playCount || 0;
    e.tracks += 1;
    if (!e.artId && t.artId) e.artId = t.artId;
    byAlbum.set(key, e);
  }
  const topAlbums = [...byAlbum.values()].sort((a, b) => b.plays - a.plays).slice(0, 10);
  // Time listened is what the player measured, never the library's length and
  // never a play count times a duration. The library's own length is reported
  // separately so the two numbers cannot be mistaken for each other.
  const measuredMs = lib.tracks.reduce((n, t) => n + (t.listenMs || 0), 0);
  const librarySeconds = lib.tracks.reduce((n, t) => n + (t.duration || 0), 0);
  const untimed = played.some((t) => !(t.listenMs > 0));
  const lastPlayed = played.reduce((max, t) => Math.max(max, t.playedAt || 0), 0);
  return {
    played: played.length,
    totalPlays,
    hours: measuredMs / 3600000,
    measured: measuredMs > 0,
    untimed,
    librarySeconds,
    libraryTracks: lib.tracks.length,
    topTracks, topArtists, topAlbums, lastPlayed,
  };
}

export function stats() {
  const total = lib.tracks.reduce((n, t) => n + (t.duration || 0), 0);
  const albumsCount = new Set(lib.tracks.map((t) => t.albumKey)).size;
  return { tracks: lib.tracks.length, albums: albumsCount, seconds: total, art: lib.tracks.filter((t) => t.artId).length };
}

// ---------- playlists and folders ----------
// Two different things, kept apart on purpose: a folder is a real directory on
// the phone under Music, a playlist is a saved list inside the app. They share a
// store and `kind` tells them apart, because he was shown one and given the
// other. A playlist never moves or copies a song; a folder is where a download
// is put.
export async function listPlaylists() {
  const { evaluate } = await import('./smart.js');
  const rows = (await db.getAll('playlists')).filter((p) => p.kind !== 'folder');
  // a smart playlist has rules instead of ids: fill its list here, so every
  // screen that reads a playlist sees the current answer
  for (const p of rows) {
    if (p.smart) p.trackIds = evaluate(lib.tracks, p.smart).map((t) => t.id);
  }
  return rows.sort((a, b) => (b.updated || 0) - (a.updated || 0));
}

export async function listFolders() {
  const rows = (await db.getAll('playlists')).filter((p) => p.kind === 'folder');
  return rows.sort((a, b) => collator.compare(a.name || '', b.name || ''));
}

export async function createPlaylist(name) {
  const p = { id: `pl_${hash(name + Date.now())}`, name, trackIds: [], created: Date.now(), updated: Date.now() };
  await db.put('playlists', p);
  return p;
}

// A folder made here is a folder on the phone: Music/<name>. When Android will
// not let an app make a directory, it is made by the first song saved into it,
// and `dir.method` records which way it happened so the app can say so.
export async function createFolder(name) {
  const clean = String(name || '').trim();
  if (!clean) return null;
  const f = { id: `fd_${hash(clean + Date.now())}`, kind: 'folder', name: clean, trackIds: [], created: Date.now(), updated: Date.now() };
  await db.put('playlists', f);
  if (native.available()) {
    let r = { ok: false };
    try { r = await native.createMusicFolder(clean); } catch { r = { ok: false }; }
    f.dir = {
      name: r?.name || clean,
      path: r?.path || '',
      onDisk: !!r?.ok,
      method: r?.method || '',
      sdk: r?.sdk || 0,
      error: r?.error || '',
      at: Date.now(),
    };
    await db.put('playlists', f);
  }
  return f;
}
export async function updateFolder(f) { f.updated = Date.now(); await db.put('playlists', f); return f; }
export async function deleteFolder(id) { await db.del('playlists', id); }

export async function updatePlaylist(p) {
  p.updated = Date.now();
  await db.put('playlists', p);
  return p;
}
export async function deletePlaylist(id) { await db.del('playlists', id); }

export async function addToPlaylist(playlistId, trackIds) {
  const p = (await db.getAll('playlists')).find((x) => x.id === playlistId);
  if (!p) return null;
  for (const id of trackIds) if (!p.trackIds.includes(id)) p.trackIds.push(id);
  return updatePlaylist(p);
}

// Where a download goes: the folder he last chose, and Music/Venx until he does.
export async function downloadTarget() {
  const s = await getSettings();
  return (s && s.downloadFolder) || 'Venx';
}
export async function setDownloadTarget(name) {
  await setSettings({ downloadFolder: String(name || 'Venx') });
}

// ---------- native (Android) import ----------
// Walk what he already granted and add only what is new. Nothing is removed and
// nothing he edited is touched: a file that has moved is reported, not deleted,
// because the library is his and a refresh is not a cleanup.
export async function refreshLibrary() {
  const before = lib.tracks.length;
  // A file that is not where it was is marked and kept: the row, its metadata and its
  // place in every playlist stay exactly as they are, and nothing is removed. Only a
  // count is returned, because the caller puts it on screen and into a diagnostic and
  // a file path is not something either of those should carry.
  let marked = 0;
  let restored = 0;
  for (const src of lib.sources.slice()) {
    try {
      if (src.kind === 'native') {
        await importNativeLibrary();
        // The Android side needs the same treatment as a folder: a row whose file is
        // gone from the phone's media store is marked and kept, not dropped. Before
        // this, a deleted file was only noticed when he tried to play it, and the
        // "not in place" sentence could never appear on his phone at all.
        try {
          const scanned = await native.scan();
          const known = lib.tracks.filter((t) => t.sourceId === src.id && t.fp).length;
          // A short scan is a hint, never proof: a permission that lapsed or busy
          // storage looks exactly like deleted files. So a row is only called missing
          // after the phone has been asked about that row on its own.
          const partial = !Array.isArray(scanned) || !scanned.length;
          if (!partial) {
            const present = new Set(scanned.map((r) => `native:${r.id}|${r.size || 0}`));
            const hereIds = new Set(lib.tracks.filter((t) => t.sourceId === src.id && t.fp).map((t) => t.fp));
            for (const t of lib.tracks) {
              if (t.sourceId !== src.id || !t.fp || !hereIds.has(t.fp)) continue;
              const gone = !present.has(t.fp);
              if (gone && !t.missing) {
                const check = await native.exists(t.uri || `content://media/external/audio/media/${t.nativeId}`);
                if (check && check.ok && check.exists === false) {
                  t.missing = true; marked++; await db.put('tracks', t);
                }
              } else if (!gone && t.missing) { t.missing = false; restored++; await db.put('tracks', t); }
            }
          }
        } catch { /* a scan that cannot run marks nothing, and removes nothing */ }
        continue;
      }
      if (src.kind !== 'dir' || !src.handle) continue;
      const found = [];
      await walkDirectory(src.handle, '', found, 0);
      await ingestEntries(found, { source: src, kind: 'dir' });
      const here = new Set(found.map((f) => f.relPath));
      for (const t of lib.tracks) {
        if (t.sourceId !== src.id || !t.relPath) continue;
        const gone = !here.has(t.relPath);
        if (gone && !t.missing) { t.missing = true; marked++; await db.put('tracks', t); }
        else if (!gone && t.missing) { t.missing = false; restored++; await db.put('tracks', t); }
      }
    } catch { /* a folder that is no longer readable is skipped, not fatal */ }
  }
  await loadLibrary();
  bus.emit('library', lib);
  return { added: Math.max(0, lib.tracks.length - before), missing: marked, restored };
}

export async function importNativeLibrary() {
  const info = await native.requestPermission();
  if (!info.ok) {
    // three different failures, three different sentences: a granted permission with a
    // failed scan is not a permission problem, and telling him it is sends him to fix
    // the wrong thing
    if (info?.blocked) {
      // the dialog will not come back; say what happened and lead to the one place
      // that can change it
      const { openSheet, closeSheet } = await import('./ui.js');
      openSheet({
        title: t('permBlockedTitle'),
        body: `<p class="ef-note" style="padding:2px 16px 14px">${t('permBlockedBody')}</p>
          <button class="opt" data-open-settings><svg class="ico"><use href="#i-settings"/></svg>${t('permOpenSettings')}</button>`,
        onMount: (host) => host.addEventListener('click', async (e) => {
          if (!e.target.closest('[data-open-settings]')) return;
          await native.openAppSettings();
          closeSheet();
        }),
      });
    } else if (info?.granted === false) toast(t('permissionNeeded'));
    else if (info?.message) toast(t('scanFailed'));
    else toast(t('permissionNeeded'));
    return 0;
  }
  let found = await native.scan();
  if (found && !Array.isArray(found) && found.needsPermission) {
    const again = await native.requestPermission();
    if (!again.ok) { toast(t('tNoAccess')); return 0; }
    found = await native.scan();
  }
  if (!Array.isArray(found)) found = [];
  if (!found.length) {
    toast(t('tNoAudioPhone'), 3200);
    return 0;
  }
  const sourceId = 'src_native';
  let source = lib.sources.find((s) => s.id === sourceId);
  if (!source) {
    source = { id: sourceId, kind: 'native', name: t('thisDevice'), added: Date.now() };
    await db.put('sources', source);
    lib.sources.push(source);
  }
  const batch = [];
  let added = 0;
  const artCacheKeys = new Set();
  for (const row of found) {
    const fp = `native:${row.id}|${row.size || 0}`;
    if (hiddenFps.has(fp) || fpIndex.has(fp)) continue;
    const id = `t_${hash(fp)}`;
    // Embedded cover art lives in the audio file, so the lookup needs the
    // track id; the legacy albumart provider returns nothing on modern Android.
    let artId = null;
    if (row.albumId && !artCacheKeys.has(row.albumId)) {
      artCacheKeys.add(row.albumId);
      try {
        const dataUrl = await native.getArtwork(row.albumId, row.id);
        if (dataUrl) {
          const blob = await (await fetch(dataUrl)).blob();
          artId = `art_a${row.albumId}`;
          await putArt(artId, blob);
        }
      } catch { /* no art */ }
    }
    if (!artId && row.albumId && artCacheKeys.has(row.albumId)) {
      const known = lib.tracks.find((t) => t.albumId === row.albumId && t.artId);
      if (known) artId = known.artId;
    }
    const track = {
      id, fp, name: row.title, relPath: row.path || row.title, folder: row.folder || '',
      title: row.title, artist: row.artist || 'Unknown artist', album: row.album || '',
      albumArtist: row.albumArtist || row.artist || 'Unknown artist',
      genre: row.genre || '', composer: '', trackNo: row.track || 0, discNo: row.disc || 0, year: row.year || '',
      duration: row.duration ? Math.round(row.duration / 1000) : 0,
      size: row.size || 0, mtime: row.mtime || 0, artId,
      sourceId, src: 'native', nativeId: row.id, uri: row.uri, albumId: row.albumId,
      added: Date.now(), playedAt: 0, playCount: 0, fav: false,
      hay: `${row.title} ${row.artist} ${row.album} ${row.folder || ''}`.toLowerCase(),
    };
    track.albumKey = `${track.albumArtist}||${track.album}`.toLowerCase();
    track.artistKey = (track.artist || '').toLowerCase();
    fpIndex.set(fp, id);
    lib.byId.set(id, track);
    lib.tracks.push(track);
    batch.push(track);
    added++;
    if (batch.length >= 50) { await saveTracks(batch.splice(0)); bus.emit('import', { phase: 'read', done: added, total: found.length }); }
  }
  if (batch.length) await saveTracks(batch);
  bus.emit('library', lib);
  toast(added ? t('addedDevice')(added) : t('libraryUpToDate'));
  return added;
}

export async function checkNativePermission() {
  if (!native.available()) return 'unavailable';
  return native.hasPermission();
}


// ---------- file access for tag + lyric readers ----------
export async function fileForTrack(track) {
  if (!track) return null;
  if (sessionFiles.has(track.id)) return sessionFiles.get(track.id);
  if (track.src === 'native') return null;
  const source = lib.sources.find((s) => s.id === track.sourceId);
  if (!source) return null;
  if (source.kind === 'dir' && source.handle) return fileFromDir(source.handle, track.relPath);
  if (source.kind === 'files') {
    const h = fileHandles.get(track.relPath);
    if (h) return h.getFile();
  }
  return null;
}

// A .lrc sitting next to the audio file wins over any lookup.
export async function lrcForTrack(track) {
  const source = lib.sources.find((s) => s.id === track.sourceId);
  if (!source || source.kind !== 'dir' || !source.handle) return null;
  const rel = track.relPath.replace(/\.[^.]+$/, '.lrc');
  try {
    const f = await fileFromDir(source.handle, rel);
    if (!f) return null;
    const text = await f.text();
    return text?.trim() ? text : null;
  } catch { return null; }
}

// A cover.jpg / folder.jpg beside the files, used when a tag has no art.
export async function folderArtFor(track) {
  const source = lib.sources.find((s) => s.id === track.sourceId);
  if (!source || source.kind !== 'dir' || !source.handle) return null;
  const dir = track.folder ? `${track.folder}/` : '';
  for (const name of ['cover.jpg', 'folder.jpg', 'Cover.jpg', 'front.jpg', 'cover.png']) {
    try {
      const f = await fileFromDir(source.handle, dir + name);
      if (f) return f;
    } catch { /* next */ }
  }
  return null;
}


// Covers found after import: try each album once, in the background, so a
// library imported before the artwork lookup worked fills itself in.
let backfillRunning = false;
// A single cover has a ceiling of its own: a 3000px scan stored as-is is a
// megabyte of cover per album, and a grid only ever draws it at 56px. Anything
// over the cap is redrawn at 640px and stored as JPEG; if it is still over, it is
// not stored at all rather than quietly eating the budget.
export const MAX_ART_BYTES = 400 * 1024;

// A file that arrived from outside the app has no folder to read again, so its
// bytes are kept in the database. Without this the track played once and then
// pointed at nothing after a restart.
export async function putStoredFile(trackId, file) {
  if (!trackId || !file) return false;
  try { await db.put('files', { id: trackId, blob: file, size: file.size || 0, at: Date.now() }); return true; }
  catch { return false; }
}

export async function getStoredFile(trackId) {
  try { const row = await db.get('files', trackId); return row?.blob || null; }
  catch { return null; }
}

async function dropStoredFile(trackId) {
  try { await db.delete('files', trackId); } catch { /* already gone */ }
}

export async function putArt(artId, blob) {
  if (!artId || !blob || !blob.size) return false;
  let out = blob;
  if (out.size > MAX_ART_BYTES) {
    try {
      const bmp = await createImageBitmap(out);
      const scale = Math.min(1, 640 / Math.max(bmp.width, bmp.height));
      const w = Math.max(1, Math.round(bmp.width * scale));
      const h = Math.max(1, Math.round(bmp.height * scale));
      const canvas = document.createElement('canvas');
      canvas.width = w; canvas.height = h;
      canvas.getContext('2d').drawImage(bmp, 0, 0, w, h);
      bmp.close?.();
      const small = await new Promise((res) => canvas.toBlob(res, 'image/jpeg', 0.82));
      if (small && small.size < out.size) out = small;
    } catch { /* an unreadable picture is not stored */ }
  }
  if (out.size > MAX_ART_BYTES) return false;
  await db.put('art', { id: artId, blob: out, used: Date.now() });
  return true;
}

// ---------- the cover store's ceiling ----------
// A cover that is evicted loses the track's pointer to it, so the backfill can
// build it again from the file. Nothing is thrown away that cannot come back.
let prunedThisRun = false;

export async function pruneArt({ budget } = {}) {
  const { planPrune, artInventory, MIGRATE_AGE } = await import('./artstore.js');
  const rows = await artInventory();
  const plan = planPrune(rows, budget ? { budget } : {});
  // rows written before this existed have no age; give them one and wait for a
  // later pass before deciding they are the oldest
  for (const id of plan.stamp.slice(0, 500)) {
    const row = await db.get('art', id);
    if (row) await db.put('art', { ...row, used: Date.now() - MIGRATE_AGE });
  }
  if (!plan.evict.length) return { evicted: 0, stamped: plan.stamp.length, bytes: plan.bytes };
  const gone = new Set(plan.evict);
  const touched = lib.tracks.filter((t) => t.artId && gone.has(t.artId));
  for (const t of touched) t.artId = null;
  if (touched.length) await saveTracks(touched);
  for (const id of plan.evict) await db.del('art', id);
  await setMeta('artPrunedAt', Date.now()).catch(() => {});
  if (touched.length) bus.emit('library', lib);
  return { evicted: plan.evict.length, stamped: plan.stamp.length, bytes: plan.bytes, tracks: touched.length };
}

// Once per launch, on idle, and only when the store is over its budget.
export function scheduleArtPrune() {
  if (prunedThisRun) return;
  prunedThisRun = true;
  const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 4000));
  idle(() => { pruneArt().catch(() => { /* a tidy that fails changes nothing */ }); }, { timeout: 12000 });
}

export async function backfillArt() {
  if (backfillRunning || !native.available()) return 0;
  backfillRunning = true;
  let fixed = 0;
  try {
    const pending = new Map();
    for (const t of lib.tracks) {
      if (t.src !== 'native' || t.artId || !t.albumId) continue;
      if (!pending.has(t.albumId)) pending.set(t.albumId, []);
      pending.get(t.albumId).push(t);
    }
    for (const [albumId, group] of pending) {
      const dataUrl = await native.getArtwork(albumId, group[0].nativeId);
      if (!dataUrl) continue;
      const artId = `art_a${albumId}`;
      try {
        const blob = await (await fetch(dataUrl)).blob();
        await putArt(artId, blob);
      } catch { continue; }
      const touched = [];
      for (const t of group) { t.artId = artId; touched.push(t); }
      await saveTracks(touched);
      fixed += touched.length;
      if (fixed % 40 === 0) bus.emit('library', lib);
    }
    if (fixed) bus.emit('library', lib);
  } catch { /* keep whatever we found */ }
  backfillRunning = false;
  return fixed;
}


// ---------- filling blanks from folder and file names ----------
// Most of this library is untagged, and the names on disk already say what the
// tags would: "Artist/Album/03 - Title.mp3". This proposes values for fields that
// are EMPTY and nothing else - a tag that is there is never touched, because the
// person's own tags are the truth and this is only a guess about blanks.
const GENERIC_DIR = /^(music|musics|download|downloads|telegram|whatsapp|audio|songs|song|recordings?|voice|dcim|storage|emulated|0|sdcard|android|media|movies|podcasts|untagged|unknown|misc|other|new folder|tracks|albums?)$/i;

function blank(v) {
  const s = String(v == null ? '' : v).trim();
  if (!s || /^<unknown>$/i.test(s) || s === '0') return true;
  return /^\d{1,3}$/.test(s);          // a title that is only a track number
}

function cleanName(name) {
  return String(name || '')
    .replace(/\.[a-z0-9]{2,4}$/i, '')
    .replace(/_+/g, ' ')
    .replace(/^\s*\d{1,3}\s*[-.·)]\s*/, '')
    .replace(/^\s*\d{1,3}\s+/, '')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

export function proposeTagFills() {
  const out = [];
  for (const t of lib.tracks) {
    const parts = String(t.relPath || t.folder || '').split('/').filter(Boolean);
    const fileName = parts.length ? parts[parts.length - 1] : (t.name || '');
    const dirs = parts.slice(0, -1).filter((d) => !GENERIC_DIR.test(d));
    const parent = dirs[dirs.length - 1] || '';
    const grand = dirs[dirs.length - 2] || '';
    const patch = {};
    if (blank(t.title)) {
      const guess = cleanName(fileName);
      if (guess && !/^\d{1,3}$/.test(guess)) patch.title = guess;
    }
    // Two meaningful folders means Artist/Album; one means the folder is the
    // artist and there is no album to name.
    if (blank(t.artist)) {
      if (grand) patch.artist = grand;
      else if (parent) patch.artist = parent;
    }
    if (blank(t.album) && parent) patch.album = parent;
    if (Object.keys(patch).length) out.push({ id: t.id, patch });
  }
  return out;
}

export async function applyTagFills(proposals) {
  const undo = [];
  const touched = [];
  for (const p of proposals || []) {
    const t = lib.byId.get(p.id);
    if (!t) continue;
    const before = {};
    let changed = false;
    for (const [k, v] of Object.entries(p.patch || {})) {
      // never overwrite something real; "Unknown artist" is a placeholder, not a value
      const placeholder = k === 'artist' && /^unknown artist$/i.test(String(t[k] || '').trim());
      if (!blank(t[k]) && !placeholder) continue;
      before[k] = t[k] === undefined ? null : t[k];
      t[k] = v;
      changed = true;
    }
    if (!changed) continue;
    // where the filled values came from, so the track's own menu can say it and
    // offer the way back
    undo.push({ id: t.id, before, autoBefore: t.autoFilled ?? null });
    t.autoFilled = { source: p.source || 'itunes', at: Date.now(), fields: Object.keys(before) };
    if (t.artist) t.artistKey = String(t.artist).toLowerCase();
    t.albumKey = albumKeyOf(t);
    t.hay = normaliseArabic(`${t.title} ${t.artist} ${t.album} ${t.folder || ''}`);
    t.hayV = 2;
    touched.push(t);
  }
  if (touched.length) {
    await saveTracks(touched);
    await setMeta('tagUndo', { at: Date.now(), items: undo });
  }
  bus.emit('library', lib);
  return touched.length;
}

export async function tagUndoState() {
  const u = await getMeta('tagUndo');
  return u && u.items?.length ? u : null;
}

export async function undoTags() {
  const u = await getMeta('tagUndo');
  if (!u || !u.items?.length) return 0;
  const touched = [];
  for (const item of u.items) {
    const t = lib.byId.get(item.id);
    if (!t) continue;
    for (const [k, v] of Object.entries(item.before || {})) t[k] = v === null ? '' : v;
    if ('autoBefore' in item) { if (item.autoBefore) t.autoFilled = item.autoBefore; else delete t.autoFilled; }
    t.artistKey = String(t.artist || '').toLowerCase();
    t.albumKey = albumKeyOf(t);
    t.hay = normaliseArabic(`${t.title} ${t.artist} ${t.album} ${t.folder || ''}`);
    t.hayV = 2;
    touched.push(t);
  }
  if (touched.length) await saveTracks(touched);
  await setMeta('tagUndo', null);
  bus.emit('library', lib);
  return touched.length;
}

// ---------- editing what a file says about itself ----------
// Nothing here touches the file on disk: Venx keeps its own names, so an edit
// survives a rescan and works for files that have no tags at all.
export async function updateTrackInfo(trackIds, patch, { wholeAlbum = false } = {}) {
  const seeds = trackIds.map((id) => lib.byId.get(id)).filter(Boolean);
  if (!seeds.length) return 0;
  const targets = new Map();
  for (const seed of seeds) {
    targets.set(seed.id, seed);
    if (!wholeAlbum) continue;
    const key = seed.albumKey || albumKeyOf(seed);
    for (const t of lib.tracks) if ((t.albumKey || albumKeyOf(t)) === key) targets.set(t.id, t);
  }
  const touched = [];
  for (const t of targets.values()) {
    for (const [k, v] of Object.entries(patch)) {
      if (v === undefined) continue;
      if (k === 'album' && wholeAlbum && t.id !== seeds[0].id && patch.album !== undefined) t.album = patch.album;
      else t[k] = v;
    }
    t.albumArtist = t.albumArtist && t.album ? t.albumArtist : (t.artist || 'Unknown artist');
    t.artistKey = (t.artist || '').toLowerCase();
    t.albumKey = albumKeyOf(t);
    t.hay = normaliseArabic(`${t.title} ${t.artist} ${t.album} ${t.folder || ''}`);
    t.hayV = 2;
    touched.push(t);
  }
  await saveTracks(touched);
  bus.emit('library', lib);
  return touched.length;
}

export async function setCoverFor(trackIds, blob, { wholeAlbum = false } = {}) {
  const seeds = trackIds.map((id) => lib.byId.get(id)).filter(Boolean);
  if (!seeds.length || !blob) return 0;
  const key = wholeAlbum ? (seeds[0].albumKey || albumKeyOf(seeds[0])) : seeds[0].id;
  const artId = `art_u${Math.abs(hash(`${key}|${Date.now()}`))}`;
  await putArt(artId, blob);
  const targets = wholeAlbum
    ? lib.tracks.filter((t) => (t.albumKey || albumKeyOf(t)) === key)
    : seeds;
  for (const t of targets) t.artId = artId;
  await saveTracks(targets);
  bus.emit('library', lib);
  return targets.length;
}

// Album covers from the public iTunes catalogue. Only used when the user asks
// for it, for a name they typed, so nothing about the library leaves the phone.
export async function searchCovers(query) {
  const q = String(query || '').trim();
  if (!q) return [];
  // with online lookups off, not one album or artist name leaves the phone
  const { lookupsEnabled } = await import('./db.js');
  if (!(await lookupsEnabled())) return [];
  const url = `https://itunes.apple.com/search?term=${encodeURIComponent(q)}&entity=album&limit=12`;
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
  } catch { return []; }
  try {
    const json = JSON.parse(text);
    return (json.results || [])
      .map((r) => ({
        url: String(r.artworkUrl100 || '').replace('100x100bb', '600x600bb'),
        album: r.collectionName || '',
        artist: r.artistName || '',
      }))
      .filter((r) => r.url);
  } catch { return []; }
}

// Fill covers only where there is nothing. A cover the person set is never
// touched, and every fetched cover carries its source so it can be undone.
export async function fillMissingCovers({ limit = 25, onProgress = null } = {}) {
  const missing = lib.tracks.filter((t) => !t.artId).slice(0, limit);
  let filled = 0; let missed = 0;
  for (const t of missing) {
    try {
      const artist = t.artist && !/^<unknown>$/i.test(t.artist) ? t.artist : '';
      const query = [artist, t.album || t.title].filter(Boolean).join(' ').trim();
      if (!query) { missed++; continue; }
      const hits = await searchCovers(query);
      const hit = hits[0];
      if (!hit?.url) { missed++; continue; }
      const blob = await coverBlobFromUrl(hit.url);
      if (!blob) { missed++; continue; }
      const artId = `art_l${Math.abs(hash(`${t.id}|${hit.url}`))}`;
      await putArt(artId, blob);
      t.artId = artId;
      t.artSource = 'lookup';
      await saveTracks([t]);
      filled++;
      bus.emit('library', lib);
    } catch { missed++; }
    if (onProgress) onProgress({ filled, missed, done: filled + missed, total: missing.length });
  }
  return { filled, missed, remaining: lib.tracks.filter((t) => !t.artId).length };
}

// Undo: forget every cover that came from a lookup, leave the rest alone.
// Measure the loudness of tracks that have not been measured yet. The number is
// written onto the track so it is paid for once, not on every play.
// A backup is the part that cannot be rebuilt from his files: tags he set,
// favourites, play counts, measured loudness, playlists and settings. The audio
// stays where it is.
export async function exportLibrary() {
  const settings = await getSettings();
  const playlists = await db.getAll('playlists');
  const months = await (await import('./history.js')).getMonths();
  const byKey = uniqueTrackKeys(lib.tracks);
  const backupKey = (id) => {
    const track = lib.byId.get(id);
    const key = track?.relPath || track?.name;
    return byKey.get(key) === track ? key : null;
  };
  return {
    // self-describing on purpose: a file he keeps for two years has to be
    // readable by a version that did not exist when it was written
    schema: 'venx-library',
    app: 'venx', version: 1, exportedAt: new Date().toISOString(),
    // what made this file and what it holds, so a restore can say what it is
    // looking at instead of only how many rows it found
    meta: {
      appVersion: (globalThis.__venxVersion || ''),
      tracks: byKey.size,
      playlists: playlists.length,
      withArt: lib.tracks.filter((t) => t.artId).length,
      // what travels and what does not, written into the file so the answer
      // does not depend on remembering this conversation
      includes: { trackInfo: true, playlists: true, settings: true, audio: false, covers: false },
      note: 'Audio files and cover pictures are not in this file. Tracks are matched by their path inside the folder you added.',
    },
    settings: Object.fromEntries(['theme','accent','layout','lang','seek','normalise','hideCalls','sort'].map((k) => [k,settings[k]])),
    tracks: [...byKey.entries()].filter(([, tr]) => tr).map(([key, tr]) => ({
      key, title:tr.title, artist:tr.artist, album:tr.album, albumArtist:tr.albumArtist,
      trackNo:tr.trackNo, discNo:tr.discNo, year:tr.year, genre:tr.genre, composer:tr.composer,
      fav:!!tr.fav, playCount:tr.playCount || 0, loudDb:tr.loudDb,
    })),
    // listening by month, so a new phone does not start the history at zero
    months,
    playlists: playlists.map((p) => ({
      name:p.name, trackKeys:p.smart ? [] : (p.trackIds || []).map(backupKey).filter(Boolean),
      ...(p.smart ? { smart:p.smart } : {}),
    })),
  };
}

export async function prepareLibraryRestore(data) {
  const backup = validateBackup(data);
  if (!backup) return null;
  const byKey = uniqueTrackKeys(lib.tracks);
  const tracks = [];
  let updated = 0;
  let unchanged = 0;
  for (const { key, ...fields } of backup.tracks) {
    const existing = byKey.get(key);
    if (!existing) continue;
    // a row that is already what the backup says is not a change; counting it
    // as one would make every restore look like it did something
    const differs = Object.entries(fields).some(([k, v]) => {
      const was = existing[k];
      if (k === 'year') return String(was || '') !== String(v || '');
      if (typeof v === 'boolean') return !!was !== v;
      if (typeof v === 'number') return Number(was || 0) !== v;
      return String(was ?? '') !== String(v ?? '');
    });
    if (differs) updated += 1; else unchanged += 1;
    const track = { ...existing, ...fields };
    track.artistKey = String(track.artist || '').toLowerCase();
    track.albumKey = albumKeyOf(track);
    track.hay = normaliseArabic(`${track.title} ${track.artist} ${track.album} ${track.folder || ''}`);
    track.hayV = 2;
    tracks.push(track);
  }
  const playlists = [], saved = await db.getAll('playlists');
  const signature = (p) => JSON.stringify([p.name, p.smart || null, p.smart ? [] : p.trackIds]);
  const seen = new Set(saved.map(signature));
  for (const p of backup.playlists) {
    const trackIds = p.trackKeys.map((key) => byKey.get(key)?.id).filter(Boolean);
    const playlist = { id:`pl_${crypto.randomUUID()}`, name:p.name, trackIds, updated:Date.now(),
      ...(p.smart ? { smart:p.smart } : {}) };
    const sig = signature(playlist);
    if (!seen.has(sig)) { seen.add(sig); playlists.push(playlist); }
  }
  // nothing matching is not a failure, it is the normal state of a fresh
  // install before the music folder is added back: say so instead of applying
  // nothing and calling it done
  const guidance = (!tracks.length && backup.tracks.length) ? 'addFolderFirst' : null;
  return {
    tracks, playlists, settings:backup.settings, months: backup.months || null,
    missing: backup.tracks.length - tracks.length,
    updated, unchanged, meta: backup.meta || null, guidance,
    wanted: backup.tracks.length,
  };
}

export async function applyLibraryRestore(plan) {
  await commitLibraryRestore(plan);
  await loadLibrary();
  // a restore that only reports what it intended to write is a claim, not a
  // result: the database is read back and compared with the copy
  const check = await verifyRestore(plan);
  return { ok:true, applied:plan.tracks.length, playlists:plan.playlists.length, missing:plan.missing, check };
}

// Read what the database holds now and compare it, field by field, with what
// the copy said. Returns the count that matches, the fields that did not, and a
// plain verdict the screen can show.
export async function verifyRestore(plan) {
  const wanted = Array.isArray(plan?.tracks) ? plan.tracks : [];
  if (!wanted.length) return { checked: 0, matched: 0, mismatched: [], verdict: 'empty' };
  const stored = new Map((await db.getAll('tracks')).map((t) => [t.id, t]));
  const mismatched = [];
  let matched = 0;
  for (const want of wanted) {
    const got = stored.get(want.id);
    if (!got) { mismatched.push({ id: want.id, title: want.title, field: 'track', want: 'present', got: 'missing' }); continue; }
    let bad = null;
    for (const field of ['title', 'artist', 'album', 'fav', 'playCount']) {
      if (want[field] === undefined) continue;
      const a = field === 'fav' ? !!want[field] : field === 'playCount' ? Number(want[field] || 0) : String(want[field] ?? '');
      const b = field === 'fav' ? !!got[field] : field === 'playCount' ? Number(got[field] || 0) : String(got[field] ?? '');
      if (a !== b) { bad = { id: want.id, title: want.title, field, want: a, got: b }; break; }
    }
    if (bad) mismatched.push(bad); else matched += 1;
  }
  const verdict = mismatched.length === 0 ? 'match' : (matched === 0 ? 'none' : 'partial');
  return { checked: wanted.length, matched, mismatched: mismatched.slice(0, 20), mismatchedCount: mismatched.length, verdict };
}

export async function restoreLibrary(data) {
  const plan = await prepareLibraryRestore(data);
  return plan ? applyLibraryRestore(plan) : { ok:false, error:'not a Venx backup' };
}

export async function analyseLoudness({ limit = 20, onProgress = null } = {}) {
  const todo = lib.tracks.filter((t) => typeof t.loudDb !== 'number').slice(0, limit);
  let done = 0; let failed = 0;
  for (const t of todo) {
    const res = await native.analyseLoudness(t.uri || t.relPath || t.name);
    if (res?.ok && typeof res.db === 'number') {
      t.loudDb = res.db;
      t.loudSource = 'measured';
      await saveTracks([t]);
      done++;
    } else { failed++; }
    if (onProgress) onProgress({ done, failed, total: todo.length });
  }
  const remaining = lib.tracks.filter((t) => typeof t.loudDb !== 'number').length;
  bus.emit('library', lib);
  return { done, failed, remaining };
}

export async function clearLookupCovers() {
  const targets = lib.tracks.filter((t) => t.artSource === 'lookup');
  for (const t of targets) { t.artId = null; delete t.artSource; }
  if (targets.length) await saveTracks(targets);
  bus.emit('library', lib);
  return targets.length;
}

export async function coverBlobFromUrl(url) {
  try {
    const r = await fetch(url);
    if (!r.ok) return null;
    return await r.blob();
  } catch { return null; }
}

// ---------- writing tags back into the file ----------
// A change that only lives in this app is lost the moment the file is rescanned
// or opened anywhere else, so an edit is written into the file itself. The
// format decides what is possible, and the answer is shown before he commits
// rather than after.
const WRITE_LIMIT = 48 * 1024 * 1024;      // beyond this the bridge copy is the problem, not the tag

export function canWriteTrack(track) {
  const name = track?.relPath || track?.fileName || track?.title || '';
  return canWrite(extOf(String(name)));
}

async function bytesForTrack(track) {
  if (native.available() && track.src === 'native') {
    const uri = track.uri || `content://media/external/audio/media/${track.nativeId}`;
    const bytes = await native.readBytes(uri);
    return bytes && bytes.length ? { bytes, uri } : null;
  }
  const source = lib.sources.find((s) => s.id === track.sourceId);
  if (!source) return null;
  if (source.kind === 'dir' && source.handle) {
    const h = await handleFromDir(source.handle, track.relPath);
    if (!h) return null;
    const f = await h.getFile();
    return { bytes: new Uint8Array(await f.arrayBuffer()), handle: h };
  }
  if (source.kind === 'files') {
    const h = fileHandles.get(track.relPath);
    if (!h) return null;
    const f = await h.getFile();
    return { bytes: new Uint8Array(await f.arrayBuffer()), handle: h };
  }
  return null;
}

function toBase64(bytes) {
  let out = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    out += String.fromCharCode.apply(null, bytes.subarray(i, Math.min(bytes.length, i + chunk)));
  }
  return btoa(out);
}

// The one door an edit goes through. Every path returns the same shape so the
// screen can say exactly what happened: what was written, whether the file
// itself was read back and agreed, and anything the format could not carry.
export async function writeTrackTags(track, patch) {
  const cap = canWriteTrack(track);
  if (!cap.ok) return { ok: false, code: cap.note || 'formatReadOnly', format: cap.format };
  let src = null;
  try { src = await bytesForTrack(track); } catch { src = null; }
  if (!src || !src.bytes || !src.bytes.length) return { ok: false, code: 'unreadable', format: cap.format };
  if (src.bytes.length > WRITE_LIMIT) return { ok: false, code: 'tooLarge', format: cap.format };

  let built = null;
  try { built = writeTags(src.bytes, extOf(String(track.relPath || track.fileName || '')), patch); }
  catch (e) { return { ok: false, code: e.code || 'writeFailed', format: cap.format, detail: String(e?.message || e) }; }

  if (src.handle) {
    try {
      const perm = src.handle.requestPermission ? await src.handle.requestPermission({ mode: 'readwrite' }) : 'granted';
      if (perm && perm !== 'granted') return { ok: false, code: 'noPermission', format: cap.format };
      // createWritable writes beside the file and swaps it in when it closes,
      // so a half-written file never replaces a good one
      const w = await src.handle.createWritable();
      await w.write(built.bytes);
      await w.close();
    } catch (e) {
      return { ok: false, code: 'writeFailed', format: cap.format, detail: String(e?.message || e) };
    }
    let readBack = null;
    try {
      const f = await src.handle.getFile();
      const head = await f.slice(0, Math.min(262144, f.size)).arrayBuffer();
      const tail = await f.slice(Math.max(0, f.size - 262144)).arrayBuffer();
      readBack = parseTags(head, tail, String(track.relPath || ''));
    } catch { readBack = null; }
    return finishWrite(track, patch, built, { readBack }, cap);
  }

  if (src.uri) {
    const res = await native.writeTags(src.uri, toBase64(built.bytes), {
      title: patch.title != null ? String(patch.title) : null,
      artist: patch.artist != null ? String(patch.artist) : null,
      album: patch.album != null ? String(patch.album) : null,
    });
    if (!res?.ok) {
      // "the file refused the change" is the wrong thing to say when we refused it
      // on purpose because the track is playing
      if (res?.code === 'playing') return { ok: false, code: 'playing', format: cap.format };
      return { ok: false, code: 'writeFailed', format: cap.format, detail: res?.reason || 'failed' };
    }
    return finishWrite(track, patch, built, { readBack: res.readBack, verified: res.verified }, cap);
  }
  return { ok: false, code: 'noFile', format: cap.format };
}

async function finishWrite(track, patch, built, extra, cap) {
  const rb = extra.readBack || null;
  let verified = !!extra.verified;
  if (extra.verified === undefined) {
    verified = !!rb
      && (patch.title == null || rb.title === patch.title)
      && (patch.artist == null || rb.artist === patch.artist)
      && (patch.album == null || rb.album === patch.album);
  }
  // the index follows the file: whatever the file now says is what the app shows
  if (rb) {
    const back = {};
    if (rb.title) back.title = rb.title;
    if (rb.artist) back.artist = rb.artist;
    if (rb.album != null) back.album = rb.album || '';
    if (Object.keys(back).length) await updateTrackInfo([track.id], back).catch(() => {});
  }
  return {
    ok: true,
    verified,
    readBack: rb,
    written: describeWrite(built),
    removed: describeRemoved(built),
    notes: built.notes || [],
    format: cap.format,
    coverPossible: cap.cover,
  };
}
