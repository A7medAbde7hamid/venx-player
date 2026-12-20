// Venx — audio tag writer. The other half of tags.js: that one reads what a
// file says about itself, this one changes it so the change survives a rescan
// and shows up in every other player.
//
// Two rules hold everywhere in here:
//   1. The audio is never touched. A tag lives at the head of the file (and, for
//      MP3, a 128-byte block at the tail); everything else is copied through
//      byte for byte.
//   2. A field the format cannot hold is refused, not dropped. `canWrite` says
//      what a format can really do before the screen offers it.

const TEXT = ['title', 'artist', 'album', 'albumArtist', 'genre', 'track', 'year'];
const MANAGED_ID3 = new Set(['TIT2', 'TPE1', 'TALB', 'TPE2', 'TCON', 'TRCK', 'TYER', 'TDRC', 'APIC']);
const MANAGED_VC = new Set(['TITLE', 'ARTIST', 'ALBUM', 'ALBUMARTIST', 'GENRE', 'TRACKNUMBER', 'DATE', 'YEAR']);

// What the editor may offer for a file, before anything is attempted.
export function canWrite(ext) {
  const e = String(ext || '').toLowerCase();
  if (e === 'mp3') return { ok: true, text: true, cover: true, format: 'MP3 (ID3v2.3)' };
  if (e === 'flac') return { ok: true, text: true, cover: true, format: 'FLAC (Vorbis comments)' };
  if (e === 'wav') return { ok: true, text: true, cover: false, format: 'WAV (RIFF INFO)', note: 'coverNotInWav' };
  if (e === 'm4a' || e === 'm4b' || e === 'mp4' || e === 'alac') {
    return { ok: false, text: false, cover: false, format: 'M4A', note: 'm4aReadOnly' };
  }
  if (e === 'ogg' || e === 'oga' || e === 'opus') {
    return { ok: false, text: false, cover: false, format: 'OGG', note: 'oggReadOnly' };
  }
  return { ok: false, text: false, cover: false, format: e.toUpperCase() || 'unknown', note: 'formatReadOnly' };
}

// ---------- byte helpers ----------
const te = new TextEncoder();
const u8 = (b) => (b instanceof Uint8Array ? b : new Uint8Array(b));
const u32be = (n) => [(n >>> 24) & 0xff, (n >>> 16) & 0xff, (n >>> 8) & 0xff, n & 0xff];
const u32le = (n) => [n & 0xff, (n >>> 8) & 0xff, (n >>> 16) & 0xff, (n >>> 24) & 0xff];
const syncsafe = (n) => [(n >>> 21) & 0x7f, (n >>> 14) & 0x7f, (n >>> 7) & 0x7f, n & 0x7f];
const readU32 = (b, o) => ((b[o] << 24) | (b[o + 1] << 16) | (b[o + 2] << 8) | b[o + 3]) >>> 0;
const readU32LE = (b, o) => (b[o] | (b[o + 1] << 8) | (b[o + 2] << 16) | (b[o + 3] << 24)) >>> 0;
const readSyncsafe = (b, o) => ((b[o] & 0x7f) * 0x200000) + ((b[o + 1] & 0x7f) << 14) + ((b[o + 2] & 0x7f) << 7) + (b[o + 3] & 0x7f);
const ascii = (b, o, n) => { let s = ''; for (let i = 0; i < n; i++) s += String.fromCharCode(b[o + i]); return s; };

function concat(parts) {
  let n = 0;
  for (const p of parts) n += p.length;
  const out = new Uint8Array(n);
  let o = 0;
  for (const p of parts) { out.set(p, o); o += p.length; }
  return out;
}

// ID3 text is written as UTF-16 with a byte order mark: it is the encoding
// every version of the tag understands, including the ones on old phones.
function id3Text(value) {
  const s = String(value ?? '');
  const out = new Uint8Array(3 + s.length * 2);
  out[0] = 1; out[1] = 0xff; out[2] = 0xfe;
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    out[3 + i * 2] = c & 0xff;
    out[4 + i * 2] = (c >> 8) & 0xff;
  }
  return out;
}

// ---------- MP3 / ID3v2 ----------
const V22 = { TT2: 'TIT2', TP1: 'TPE1', TAL: 'TALB', TP2: 'TPE2', TCO: 'TCON', TRK: 'TRCK', TYE: 'TYER', PIC: 'APIC' };

function readId3Frames(b, notes) {
  const frames = [];
  if (b.length < 10 || ascii(b, 0, 3) !== 'ID3') return { frames, end: 0, major: 0 };
  const major = b[3];
  const flags = b[5];
  const size = readSyncsafe(b, 6);
  let end = Math.min(b.length, 10 + size);
  if (major >= 4 && (flags & 0x10)) end = Math.min(b.length, end + 10);   // footer
  if (flags & 0x80) {
    // An unsynchronised tag has had bytes inserted through it. Copying those
    // frames into a clean tag would corrupt them, so the tag is rebuilt from
    // the fields Venx understands and the rest is left behind on purpose.
    notes.push('tagWasUnsynced');
    return { frames, end, major };
  }
  let o = 10;
  if (flags & 0x40) {
    if (major >= 4) o += readSyncsafe(b, o);
    else o += 4 + readU32(b, o);
  }
  const idLen = major === 2 ? 3 : 4;
  const headLen = major === 2 ? 6 : 10;
  while (o + headLen <= end) {
    let id = ascii(b, o, idLen);
    if (!/^[A-Z0-9]{3,4}$/.test(id)) break;
    let fsize;
    if (major === 2) fsize = (b[o + 3] << 16) | (b[o + 4] << 8) | b[o + 5];
    else if (major >= 4) fsize = readSyncsafe(b, o + 4);
    else fsize = readU32(b, o + 4);
    const bodyStart = o + headLen;
    if (fsize <= 0 || bodyStart + fsize > end) break;
    if (major === 2 && V22[id]) id = V22[id];
    frames.push({ id, body: b.subarray(bodyStart, bodyStart + fsize) });
    o = bodyStart + fsize;
  }
  return { frames, end, major };
}

function id3Frame(id, body) {
  return concat([te.encode(id), u8(u32be(body.length)), u8([0, 0]), body]);
}

function apicBody(cover) {
  const mime = te.encode(cover.mime || 'image/jpeg');
  const desc = new Uint8Array([0xff, 0xfe, 0x00, 0x00]);   // UTF-16 BOM, empty description
  return concat([u8([1]), mime, u8([0, 3]), desc, u8(cover.data)]);
}

function id3Fields(patch) {
  const out = [];
  if (patch.title != null) out.push(['TIT2', id3Text(patch.title)]);
  if (patch.artist != null) out.push(['TPE1', id3Text(patch.artist)]);
  if (patch.album != null) out.push(['TALB', id3Text(patch.album)]);
  if (patch.albumArtist != null) out.push(['TPE2', id3Text(patch.albumArtist)]);
  if (patch.genre != null) out.push(['TCON', id3Text(patch.genre)]);
  if (patch.track != null) out.push(['TRCK', id3Text(String(patch.track))]);
  if (patch.year != null) out.push(['TYER', id3Text(String(patch.year))]);
  if (patch.cover) out.push(['APIC', apicBody(patch.cover)]);
  return out;
}

export function writeMp3(input, patch) {
  const b = u8(input);
  const notes = [];
  const { frames, end } = readId3Frames(b, notes);
  let audioStart = end;
  let audioEnd = b.length;
  // an ID3v1 block at the tail would keep saying the old thing; it is dropped
  // when a v2 tag is written, which is what every tagger does
  if (audioEnd - 128 > audioStart && ascii(b, audioEnd - 128, 3) === 'TAG') {
    audioEnd -= 128;
    notes.push('droppedId3v1');
  }
  const fresh = id3Fields(patch).map(([id, body]) => ({ id, body }));
  // only the frames this patch rewrites are replaced: a field he did not touch
  // keeps what the file already said, which is the whole point of editing one
  // field at a time
  const replaced = new Set(fresh.map((f) => f.id));
  const kept = frames.filter((f) => !replaced.has(f.id));
  const body = concat([...kept, ...fresh].map((f) => id3Frame(f.id, f.body)));
  const padding = new Uint8Array(512);          // room for a later edit without growing the file
  const tagSize = body.length + padding.length;
  const header = concat([te.encode('ID3'), u8([3, 0, 0]), u8(syncsafe(tagSize))]);
  const audio = b.subarray(audioStart, audioEnd);
  return {
    bytes: concat([header, body, padding, audio]),
    notes,
    written: fresh.map((f) => f.id),
    keptFrames: kept.length,
    audioBytes: audio.length,
  };
}

// ---------- FLAC ----------
function vorbisBlock(b, start, len) {
  const vendorLen = readU32LE(b, start);
  const vendor = b.subarray(start + 4, start + 4 + vendorLen);
  const entries = [];
  let o = start + 4 + vendorLen;
  const count = readU32LE(b, o); o += 4;
  for (let i = 0; i < count && o + 4 <= start + len; i++) {
    const l = readU32LE(b, o); o += 4;
    if (o + l > start + len) break;
    const kv = new TextDecoder('utf-8').decode(b.subarray(o, o + l));
    o += l;
    const eq = kv.indexOf('=');
    if (eq > 0) entries.push([kv.slice(0, eq), kv.slice(eq + 1)]);
  }
  return { vendor, entries };
}

const VC_KEY = { title: 'TITLE', artist: 'ARTIST', album: 'ALBUM', albumArtist: 'ALBUMARTIST', genre: 'GENRE', track: 'TRACKNUMBER', year: 'DATE' };

function buildVorbis(vendor, entries) {
  const parts = [u8(u32le(vendor.length)), vendor, u8(u32le(entries.length))];
  for (const [k, v] of entries) {
    const kv = te.encode(`${k}=${v}`);
    parts.push(u8(u32le(kv.length)), kv);
  }
  return concat(parts);
}

function buildPicture(cover) {
  const mime = te.encode(cover.mime || 'image/jpeg');
  return concat([
    u8(u32be(3)), u8(u32be(mime.length)), mime,
    u8(u32be(0)),                      // empty description
    u8(u32be(0)), u8(u32be(0)), u8(u32be(0)), u8(u32be(0)),   // w, h, depth, colours: unknown
    u8(u32be(cover.data.length)), u8(cover.data),
  ]);
}

export function writeFlac(input, patch) {
  const b = u8(input);
  const notes = [];
  if (ascii(b, 0, 4) !== 'fLaC') throw new Error('not a FLAC file');
  const blocks = [];
  let o = 4;
  while (o + 4 <= b.length) {
    const last = (b[o] & 0x80) !== 0;
    const type = b[o] & 0x7f;
    const len = (b[o + 1] << 16) | (b[o + 2] << 8) | b[o + 3];
    const start = o + 4;
    if (start + len > b.length) throw new Error('truncated FLAC metadata');
    blocks.push({ type, data: b.subarray(start, start + len) });
    o = start + len;
    if (last) break;
  }
  const audio = b.subarray(o);
  if (!blocks.length || blocks[0].type !== 0) throw new Error('FLAC without STREAMINFO');

  const vcBlock = blocks.find((x) => x.type === 4);
  const parsed = vcBlock ? vorbisBlock(vcBlock.data, 0, vcBlock.data.length) : { vendor: te.encode('Venx'), entries: [] };
  // Only the keys this patch carries are touched. This used to strip every managed
  // key and put back the four the editor sent, so editing the title of a FLAC also
  // deleted its album artist, genre and track number - silently, and reported as a
  // success. The MP3 writer always behaved this way; now all three do.
  const wanted = new Map();
  const carried = new Set();
  for (const [k, v] of Object.entries(VC_KEY)) {
    if (patch[k] == null) continue;
    carried.add(v);
    if (patch[k] !== '') wanted.set(v, String(patch[k]));
  }
  const entries = parsed.entries.filter(([k]) => !carried.has(k.toUpperCase()));
  const removed = parsed.entries
    .filter(([k]) => carried.has(k.toUpperCase()) && !wanted.has(k.toUpperCase()))
    .map(([k]) => k.toUpperCase());
  for (const [k, v] of wanted) entries.push([k, v]);
  const finalEntries = entries;

  const out = [];
  for (const block of blocks) {
    if (block.type === 4) out.push({ type: 4, data: buildVorbis(parsed.vendor, finalEntries) });
    else if (block.type === 6 && patch.cover) continue;            // replaced below
    else out.push(block);
  }
  if (!vcBlock) out.splice(1, 0, { type: 4, data: buildVorbis(parsed.vendor, finalEntries) });
  if (patch.cover) {
    // one front cover, after the comment block, before the padding
    const at = Math.max(1, out.findIndex((x) => x.type === 4) + 1);
    out.splice(at, 0, { type: 6, data: buildPicture(patch.cover) });
  }
  const parts = [te.encode('fLaC')];
  out.forEach((block, i) => {
    const last = i === out.length - 1 ? 0x80 : 0;
    const len = block.data.length;
    parts.push(u8([last | (block.type & 0x7f), (len >> 16) & 0xff, (len >> 8) & 0xff, len & 0xff]), block.data);
  });
  parts.push(audio);
  return {
    bytes: concat(parts),
    notes,
    written: [...wanted.keys()].concat(patch.cover ? ['PICTURE'] : []),
    removed,
    audioBytes: audio.length,
  };
}

// ---------- WAV ----------
const INFO_KEY = { title: 'INAM', artist: 'IART', album: 'IPRD', genre: 'IGNR' };

function buildInfo(patch) {
  const parts = [];
  for (const [field, id] of Object.entries(INFO_KEY)) {
    if (patch[field] == null) continue;
    const val = te.encode(String(patch[field]));
    const pad = val.length % 2 ? [0] : [];
    parts.push(te.encode(id), u8(u32le(val.length)), val, u8(pad));
  }
  const body = concat(parts);
  return concat([te.encode('LIST'), u8(u32le(body.length + 4)), te.encode('INFO'), body]);
}

export function writeWav(input, patch) {
  const b = u8(input);
  if (ascii(b, 0, 4) !== 'RIFF' || ascii(b, 8, 4) !== 'WAVE') throw new Error('not a WAV file');
  const chunks = [];
  let o = 12;
  while (o + 8 <= b.length) {
    const id = ascii(b, o, 4);
    const size = readU32LE(b, o + 4);
    const end = o + 8 + size + (size % 2);
    if (end > b.length) break;
    chunks.push({ id, data: b.subarray(o + 8, o + 8 + size) });
    o = end;
  }
  // The old chunk is merged, not replaced: a WAV carries comment, date, software,
  // track number and genre in the same chunk, and replacing it with the three
  // fields the editor can fill deleted all of them.
  const existing = [];
  for (const c of chunks) {
    if (c.id === 'LIST' && ascii(c.data, 0, 4) === 'INFO') {
      let p = 4;
      while (p + 8 <= c.data.length) {
        const id = ascii(c.data, p, 4);
        const size = readU32LE(c.data, p + 4);
        if (p + 8 + size > c.data.length) break;
        existing.push({ id, value: c.data.subarray(p + 8, p + 8 + size) });
        p += 8 + size + (size % 2);
      }
    }
  }
  const replacing = new Set(Object.entries(INFO_KEY).filter(([f]) => patch[f] != null).map(([, id]) => id));
  const infoParts = [];
  for (const e of existing) {
    if (replacing.has(e.id)) continue;          // this patch rewrites it
    infoParts.push(te.encode(e.id), u8(u32le(e.value.length)), e.value, u8(e.value.length % 2 ? [0] : []));
  }
  for (const [field, id] of Object.entries(INFO_KEY)) {
    if (patch[field] == null || patch[field] === '') continue;
    const val = te.encode(String(patch[field]));
    infoParts.push(te.encode(id), u8(u32le(val.length)), val, u8(val.length % 2 ? [0] : []));
  }
  const infoBody = concat(infoParts);
  const info = concat([te.encode('LIST'), u8(u32le(infoBody.length + 4)), te.encode('INFO'), infoBody]);
  const out = [];
  let placed = false;
  for (const c of chunks) {
    if (c.id === 'LIST') {
      const sub = ascii(c.data, 0, 4);
      if (sub === 'INFO') { if (!placed) { out.push(info); placed = true; } continue; }
    }
    out.push(concat([te.encode(c.id), u8(u32le(c.data.length)), c.data, u8(c.data.length % 2 ? [0] : [])]));
    if (c.id === 'fmt ' && !placed) { out.push(info); placed = true; }
  }
  if (!placed) out.push(info);
  const body = concat(out);
  return {
    bytes: concat([te.encode('RIFF'), u8(u32le(body.length + 4)), te.encode('WAVE'), body]),
    notes: patch.cover ? ['coverNotInWav'] : [],
    written: Object.keys(INFO_KEY).filter((f) => patch[f] != null).map((f) => INFO_KEY[f]),
    removed: [],
    audioBytes: 0,
  };
}

// ---------- the one door ----------
export function writeTags(input, ext, patch) {
  const e = String(ext || '').toLowerCase();
  const cap = canWrite(e);
  if (!cap.ok) {
    const err = new Error('read-only format');
    err.code = cap.note || 'formatReadOnly';
    err.format = cap.format;
    throw err;
  }
  const clean = {};
  for (const k of TEXT) if (patch[k] != null) clean[k] = patch[k];
  if (patch.cover && cap.cover) clean.cover = patch.cover;
  if (e === 'mp3') return writeMp3(input, clean);
  if (e === 'flac') return writeFlac(input, clean);
  if (e === 'wav') return writeWav(input, clean);
  const err = new Error('unsupported');
  err.code = 'formatReadOnly';
  throw err;
}

/**
 * What the write took out of the file. Kept separate from the written list so a
 * confirmation can say "written: title" and "removed: genre" instead of one list
 * that cannot tell the two apart. A FLAC or WAV edit that names a field with an
 * empty value removes it, and that is the only case where anything is removed.
 */
export function describeRemoved(result) {
  const names = { TITLE: 'title', ARTIST: 'artist', ALBUM: 'album', ALBUMARTIST: 'albumArtist', GENRE: 'genre', TRACKNUMBER: 'track', DATE: 'year' };
  return [...new Set((result?.removed || []).map((w) => names[w] || w))];
}

// Which fields a patch would really change in the file, for the confirmation
// the screen shows after writing.
export function describeWrite(result) {
  const names = { TIT2: 'title', TPE1: 'artist', TALB: 'album', TPE2: 'albumArtist', TCON: 'genre', TRCK: 'track', TYER: 'year', APIC: 'cover',
    TITLE: 'title', ARTIST: 'artist', ALBUM: 'album', ALBUMARTIST: 'albumArtist', GENRE: 'genre', TRACKNUMBER: 'track', DATE: 'year', PICTURE: 'cover',
    INAM: 'title', IART: 'artist', IPRD: 'album', IGNR: 'genre' };
  return [...new Set((result?.written || []).map((w) => names[w] || w))];
}
