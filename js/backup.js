// A backup contains metadata only. Validate the whole file before staging writes.
const object = (x) => x !== null && typeof x === 'object' && !Array.isArray(x);
const count = (x) => Number.isInteger(x) && x >= 0 && x <= 1e9;
const text = (x, max = 1024) => typeof x === 'string' && x.length <= max;
const enums = {
  theme:['ink','amoled','porcelain','dune','tide','system'], accent:['blue','auto','brass','rose','moss','ice','clay','art'],
  layout:['cover','console'], lang:['en','ar'], seek:['bar','ring','arc','wave','segments','playring','side'],
  sort:['title','artist','album','added','duration'],
};

export const MAX_BACKUP_BYTES = 8 * 1024 * 1024;

export function validateBackup(data) {
  if (!object(data) || data.app !== 'venx' || data.version !== 1 || !Array.isArray(data.tracks) || data.tracks.length > 20000) return null;
  const tracks = [], seen = new Set();
  for (const row of data.tracks) {
    if (!object(row) || !text(row.key, 4096) || !row.key.trim() || seen.has(row.key)) return null;
    seen.add(row.key);
    const clean = { key: row.key };
    for (const key of ['title','artist','album','albumArtist','genre','composer']) {
      if (row[key] == null) continue;
      if (!text(row[key])) return null;
      clean[key] = row[key];
    }
    for (const key of ['trackNo','discNo','playCount']) {
      if (row[key] == null) continue;
      const value = /^(trackNo|discNo)$/.test(key) && row[key] === '' ? 0 : row[key];
      if (!count(value)) return null;
      clean[key] = value;
    }
    if (row.year != null && row.year !== '') {
      if (!/^[0-9]{4}$/.test(String(row.year))) return null;
      clean.year = Number(row.year);
    }
    if (row.loudDb != null) {
      if (!Number.isFinite(row.loudDb) || row.loudDb < -120 || row.loudDb > 12) return null;
      clean.loudDb = row.loudDb;
    }
    if (row.fav != null) {
      if (typeof row.fav !== 'boolean') return null;
      clean.fav = row.fav;
    }
    tracks.push(clean);
  }
  const settings = {};
  if (data.settings != null) {
    if (!object(data.settings)) return null;
    for (const [key, choices] of Object.entries(enums)) {
      if (choices.includes(data.settings[key])) settings[key] = data.settings[key];
    }
    for (const key of ['normalise','hideCalls']) {
      if (typeof data.settings[key] === 'boolean') settings[key] = data.settings[key];
    }
  }
  const playlists = [];
  if (data.playlists != null) {
    if (!Array.isArray(data.playlists) || data.playlists.length > 2000) return null;
    for (const row of data.playlists) {
      if (!object(row) || !text(row.name) || !row.name.trim() || !Array.isArray(row.trackKeys)
          || row.trackKeys.length > 20000 || !row.trackKeys.every((k) => text(k,4096) && k.trim())) return null;
      const playlist = { name:row.name.trim(), trackKeys:row.trackKeys };
      if (row.smart != null) {
        const r = row.smart;
        if (!object(r)) return null;
        const rules = {};
        if (text(r.genre)) rules.genre = r.genre;
        if (text(r.artist)) rules.artist = r.artist;
        if (text(r.album)) rules.album = r.album;
        if (text(r.sort, 12) && ['plays', 'recent', 'added', 'title'].includes(r.sort)) rules.sort = r.sort;
        if (typeof r.favOnly === 'boolean') rules.favOnly = r.favOnly;
        for (const k of ['yearMin','yearMax','minPlays','addedWithinDays','playedWithinDays','notPlayedDays']) if (count(r[k])) rules[k] = r[k];
        if (rules.yearMin != null && rules.yearMax != null && rules.yearMin > rules.yearMax) return null;
        playlist.smart = rules;
      }
      playlists.push(playlist);
    }
  }
  // the header is optional: an older backup has none, and a restore still works
  let meta = null;
  if (data.meta != null && object(data.meta)) {
    const m = {};
    if (text(data.meta.appVersion, 32)) m.appVersion = data.meta.appVersion;
    for (const k of ['tracks', 'playlists', 'withArt']) if (count(data.meta[k])) m[k] = data.meta[k];
    if (text(data.meta.note, 512)) m.note = data.meta.note;
    if (object(data.meta.includes)) {
      const inc = {};
      for (const k of ['trackInfo', 'playlists', 'settings', 'audio', 'covers']) {
        if (typeof data.meta.includes[k] === 'boolean') inc[k] = data.meta.includes[k];
      }
      m.includes = inc;
    }
    meta = m;
  }
  // listening by month travels with the copy: it is a reading of his own plays,
  // and losing it on a new phone would reset a year of history
  let months = null;
  if (data.months != null) {
    if (!object(data.months)) return null;
    const clean = {};
    for (const [month, v] of Object.entries(data.months)) {
      if (!/^\d{4}-\d{2}$/.test(month) || !object(v)) continue;
      if (!count(v.plays) || !count(v.ms)) continue;
      clean[month] = { plays: v.plays, ms: v.ms };
    }
    months = clean;
  }
  return { tracks, playlists, settings, meta, months };
}

export function uniqueTrackKeys(tracks) {
  const index = new Map();
  for (const track of tracks) {
    const key = track.relPath || track.name;
    if (!key) continue;
    index.set(key, index.has(key) ? null : track);
  }
  return index;
}
