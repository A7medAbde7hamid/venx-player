// Venx — finding the same recording twice. Pure and self-contained so it can be
// tested without a browser: it takes tracks and returns groups, and it decides
// nothing about what to delete. Removing a file is his call, in his file
// manager; the app only puts the copies side by side with the numbers that
// settle it.

// Words inside brackets that describe the same recording, not a different one.
// A remaster, an official upload, a bitrate note: all the same song.
const NOISE = /\b(remaster|remastered|remasterizado|deluxe|official|lyrics?|audio|video|hd|hq|320|128|kbps|explicit|clean|digital|remastered\s+version|album\s+version)\b/gi;
const FEAT = /\b(feat|ft|featuring|with)\b\.?.*$/i;

function stripNoise(s) {
  // bracketed parts are judged one by one: "(Remastered 2011)" goes, "(Live at
  // Wembley)" stays, because a live take is not the same recording
  return String(s || '').replace(/[([{]([^)\]}]*)[)\]}]/g, (whole, inner) => {
    NOISE.lastIndex = 0;
    return NOISE.test(inner) ? ' ' : whole;
  });
}

export function normName(s) {
  let v = stripNoise(s).toLowerCase();
  v = v.replace(/[^\p{L}\p{N}]+/gu, ' ').replace(/\s+/g, ' ').trim();
  return v;
}

function normArtist(s) {
  const v = String(s || '').toLowerCase().replace(FEAT, '').replace(/[^\p{L}\p{N}]+/gu, ' ').replace(/\s+/g, ' ').trim();
  return v === 'unknown artist' ? '' : v;
}

export function approxBitrate(t) {
  const size = Number(t?.size) || 0;
  const dur = Number(t?.duration) || 0;
  if (!size || !dur) return 0;
  return Math.round((size * 8) / dur / 1000);
}

export function findDuplicates(tracks, { minDurationGap = 5 } = {}) {
  const list = (tracks || []).filter((t) => t && t.title);
  const buckets = new Map();
  for (const t of list) {
    const name = normName(t.title);
    if (!name) continue;
    const artist = normArtist(t.artist);
    // an artist decides between two songs that share a title; when the file has
    // no artist, the title alone is the only thing to go on
    const key = artist ? `${name}||${artist}` : name;
    if (!buckets.has(key)) buckets.set(key, []);
    buckets.get(key).push(t);
  }

  const groups = [];
  let copies = 0;
  let bytes = 0;
  for (const [key, rows] of buckets) {
    if (rows.length < 2) continue;
    // the same name but a very different length is not a duplicate: it is two
    // recordings that share a title, and it is shown as something to check
    const byLength = new Map();
    for (const r of rows) {
      const dur = Number(r.duration) || 0;
      const bucket = dur ? Math.round(dur / Math.max(1, minDurationGap)) : 'unknown';
      const k = String(bucket);
      if (!byLength.has(k)) byLength.set(k, []);
      byLength.get(k).push(r);
    }
    for (const [, same] of byLength) {
      if (same.length < 2) continue;
      const sorted = same.slice().sort((a, b) => (Number(b.size) || 0) - (Number(a.size) || 0));
      const total = sorted.reduce((n, r) => n + (Number(r.size) || 0), 0);
      const largest = Number(sorted[0].size) || 0;
      const first = sorted[0];
      const identical = sorted.every((r) => Number(r.size) === Number(first.size)
        && Math.round(Number(r.duration) || 0) === Math.round(Number(first.duration) || 0));
      groups.push({
        key,
        title: first.title,
        artist: first.artist || '',
        reason: identical ? 'sameFile' : 'sameName',
        rows: sorted,
        savings: Math.max(0, total - largest),
        bytes: total,
      });
      copies += sorted.length - 1;
      bytes += Math.max(0, total - largest);
    }
  }
  groups.sort((a, b) => b.savings - a.savings);
  return { groups, checked: list.length, copies, bytes };
}

// The line under a copy: size, rough bitrate, length, and where it lives.
export function rowFacts(t) {
  const size = Number(t?.size) || 0;
  const dur = Number(t?.duration) || 0;
  const mb = size ? `${(size / (1024 * 1024)).toFixed(1)} MB` : '';
  const br = approxBitrate(t);
  const len = dur ? `${Math.floor(dur / 60)}:${String(Math.round(dur % 60)).padStart(2, '0')}` : '';
  return { mb, bitrate: br ? `${br} kbps` : '', length: len, path: t?.relPath || t?.path || t?.folder || '' };
}
