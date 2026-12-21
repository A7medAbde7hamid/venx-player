// Venx — IndexedDB layer. One database, small focused stores.
import { settingsHash, settingsFromRow } from './settingsguard.js';
const DB_NAME = 'venx';
const DB_VERSION = 3;

let _db = null;

export function openDB() {
  if (_db) return Promise.resolve(_db);
  return new Promise((resolve, reject) => {
    // A blocked upgrade or a store the browser refuses can leave this request
    // pending for ever. Without these two the app showed nothing at all and said
    // nothing about why - the worst failure there is.
    let settled = false;
    const fail = (err) => { if (!settled) { settled = true; reject(err instanceof Error ? err : new Error(String(err))); } };
    const timer = setTimeout(() => fail(new Error('open-timeout')), 8000);
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onblocked = () => { clearTimeout(timer); fail(new Error('open-blocked')); };
    req.onupgradeneeded = (e) => {
      const db = req.result;
      if (!db.objectStoreNames.contains('tracks')) {
        const s = db.createObjectStore('tracks', { keyPath: 'id' });
        s.createIndex('album', 'albumKey');
        s.createIndex('artist', 'artistKey');
        s.createIndex('folder', 'folder');
        s.createIndex('fav', 'fav');
        s.createIndex('added', 'added');
        s.createIndex('playedAt', 'playedAt');
        s.createIndex('fp', 'fp');
      }
      if (!db.objectStoreNames.contains('art')) db.createObjectStore('art', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('lyrics')) db.createObjectStore('lyrics', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('sources')) db.createObjectStore('sources', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('playlists')) db.createObjectStore('playlists', { keyPath: 'id' });
      if (!db.objectStoreNames.contains('meta')) db.createObjectStore('meta', { keyPath: 'k' });
      // v2: the app's own snapshots of the library, so a backup does not depend
      // on him remembering to make one
      if (!db.objectStoreNames.contains('backups')) db.createObjectStore('backups', { keyPath: 'id' });
      // v3: the bytes of a track that came in as a file - shared from another app,
      // a Drive link, a URL. Those have no folder to point at, and holding them in
      // memory alone made the track a ghost after a restart.
      if (!db.objectStoreNames.contains('files')) db.createObjectStore('files', { keyPath: 'id' });
      void e;
    };
    req.onsuccess = () => { settled = true; clearTimeout(timer); _db = req.result; resolve(_db); };
    req.onerror = () => { clearTimeout(timer); fail(req.error); };
  });
}

/** Throws away the app's own index and starts again. The music is untouched: it
 *  lives in MediaStore, and a scan rebuilds every row from it. */
export function resetLocalData() {
  return new Promise((resolve) => {
    try { if (_db) { _db.close(); _db = null; } } catch { /* already closed */ }
    try {
      const req = indexedDB.deleteDatabase(DB_NAME);
      req.onsuccess = () => resolve(true);
      req.onerror = () => resolve(false);
      req.onblocked = () => resolve(false);
    } catch { resolve(false); }
  });
}

function tx(store, mode = 'readonly') {
  return openDB().then((db) => db.transaction(store, mode).objectStore(store));
}

const wrap = (r) => new Promise((res, rej) => { r.onsuccess = () => res(r.result); r.onerror = () => rej(r.error); });

// A write is only done when its transaction commits. Resolving on the request
// alone reports success for a write the database can still abort.
function write(store, work) {
  return openDB().then((database) => new Promise((resolve, reject) => {
    const transaction = database.transaction(store, 'readwrite');
    let result;
    transaction.oncomplete = () => resolve(result);
    transaction.onabort = () => reject(transaction.error || new Error('write aborted'));
    transaction.onerror = () => reject(transaction.error);
    try {
      const request = work(transaction.objectStore(store));
      if (request) request.onsuccess = () => { result = request.result; };
    } catch (error) {
      try { transaction.abort(); } catch { /* already finishing */ }
      reject(error);
    }
  }));
}

export const db = {
  get: (store, key) => tx(store).then((s) => wrap(s.get(key))),
  getAll: (store) => tx(store).then((s) => wrap(s.getAll())),
  put: (store, value) => write(store, (s) => s.put(value)),
  del: (store, key) => write(store, (s) => s.delete(key)),
  clear: (store) => write(store, (s) => s.clear()),
  count: (store) => tx(store).then((s) => wrap(s.count())),

  bulkPut(store, values) {
    if (!values.length) return Promise.resolve(true);
    return write(store, (s) => { for (const v of values) s.put(v); return null; }).then(() => true);
  },

  // Walk a store one row at a time and keep only what the caller returns: a
  // store of covers is too large to read into memory just to measure it.
  cursor(store, onRow) {
    return openDB().then((database) => new Promise((resolve, reject) => {
      const transaction = database.transaction(store, 'readonly');
      const request = transaction.objectStore(store).openCursor();
      const out = [];
      request.onsuccess = () => {
        const cursor = request.result;
        if (!cursor) { resolve(out); return; }
        try {
          const keep = onRow(cursor.value);
          if (keep !== undefined) out.push(keep);
        } catch { /* one unreadable row must not stop the walk */ }
        cursor.continue();
      };
      request.onerror = () => reject(request.error);
    }));
  },

  async byIndex(store, index, value) {
    const s = await tx(store);
    return wrap(s.index(index).getAll(value));
  },

  async allFromIndex(store, index) {
    const s = await tx(store);
    return wrap(s.index(index).getAll());
  },
};

// Commit restore as one transaction, or leave all three stores unchanged.
export async function commitLibraryRestore({ tracks, playlists, settings, months }) {
  const database = await openDB();
  const stores = ['tracks', 'playlists', 'meta'];
  return new Promise((resolve, reject) => {
    const transaction = database.transaction(stores, 'readwrite');
    transaction.oncomplete = () => { settingsCache = null; resolve(); };
    transaction.onabort = () => reject(transaction.error || new Error('Restore transaction aborted'));
    try {
      for (const row of tracks) transaction.objectStore('tracks').put(row);
      for (const row of playlists) transaction.objectStore('playlists').put(row);
      const meta = transaction.objectStore('meta');
      const current = meta.get('settings');
      current.onsuccess = () => meta.put({ k:'settings', v:{ ...(current.result?.v || {}), ...settings } });
      // the month history is merged, never lowered: a restore must not erase a
      // month that happened on this phone after the copy was made
      if (months && typeof months === 'object') {
        const readMonths = meta.get('listenMonths');
        readMonths.onsuccess = () => {
          const now = readMonths.result?.v && typeof readMonths.result.v === 'object' ? readMonths.result.v : {};
          const merged = { ...now };
          for (const [month, v] of Object.entries(months)) {
            const have = merged[month] || { plays: 0, ms: 0 };
            merged[month] = {
              plays: Math.max(Number(have.plays) || 0, Number(v.plays) || 0),
              ms: Math.max(Number(have.ms) || 0, Number(v.ms) || 0),
            };
          }
          meta.put({ k: 'listenMonths', v: merged });
        };
      }
    } catch (error) {
      transaction.abort();
      reject(error);
    }
  });
}

// ---- settings ------------------------------------------------------------
export const DEFAULTS = {
  theme: 'ink',             // ink | amoled | porcelain | dune | tide | system
  layout: 'cover',          // cover | console
  seek: 'bar',              // bar | ring | arc | wave | segments | playring | side
  accent: 'art',            // art | theme | blue | brass | rose | moss | ice | clay
  accentFromArt: true,      // kept in sync with accent === 'art'
  npMotion: null,          // null follows the phone; true/false is his own choice
  lang: 'ar',              // en | ar - the app speaks Arabic to him; English is a switch
  autoPlay: { wired: false, bluetooth: false },  // start on connect: off by default
  normalise: true,         // even out loudness between tracks
  crossfade: 0,            // seconds of fade at the join; 0 is off
  hideCalls: true,         // keep phone call recordings out of the library
  onlineLookups: true,     // covers, lyrics and translation may use the internet           // a slow drift on the player while a track plays
  volume: 1,
  rate: 1,
  sort: 'title',            // title | artist | album | added | duration
  sortDir: 'asc',
  view: 'songs',            // songs | albums | artists | folders
  libraryView: 'list',
  showIndexNumbers: true,
  lastQueue: null,
};

let settingsCache = null;
let lastBackupHash = null;

export async function getSettings() {
  if (settingsCache) return settingsCache;
  const row = await db.get('meta', 'settings').catch(() => null);
  const good = settingsFromRow(row);
  if (good) {
    settingsCache = Object.assign({}, DEFAULTS, good);
    return settingsCache;
  }
  // Missing is normal on a first launch. Damaged is not, and it must not look like a
  // fresh install: try the copy kept for exactly this, then the defaults, and leave a
  // line Device check can show.
  const backup = await db.get('meta', 'settings.bak').catch(() => null);
  const recovered = settingsFromRow(backup);
  if (recovered) {
    settingsCache = Object.assign({}, DEFAULTS, recovered);
    import('./diag.js').then((d) => d.log('settings', { restored: true })).catch(() => {});
    return settingsCache;
  }
  if (row) import('./diag.js').then((d) => d.log('settings', { damaged: true })).catch(() => {});
  settingsCache = Object.assign({}, DEFAULTS);
  return settingsCache;
}

export async function setSettings(patch) {
  const cur = await getSettings();
  settingsCache = Object.assign({}, cur, patch);
  const prev = await db.get('meta', 'settings').catch(() => null);
  const prevOk = settingsFromRow(prev);
  await db.put('meta', { k: 'settings', v: settingsCache, h: settingsHash(settingsCache) });
  // The previous good copy, so one bad write cannot take every preference with it. Written
  // only when it actually differs, because the volume and the position pass through here.
  if (prevOk) {
    const hash = settingsHash(prevOk);
    if (hash && hash !== lastBackupHash) {
      lastBackupHash = hash;
      await db.put('meta', { k: 'settings.bak', v: prevOk, h: hash });
    }
  }
  return settingsCache;
}

// A library written by a newer build must not be read by an older one: the
// stores are created additively, so an old build would silently mis-read
// records it does not know about. The version is recorded on every clean boot
// and checked before anything is opened.
export const SCHEMA_VERSION = DB_VERSION;

export async function recordSchemaVersion() {
  try { await setMeta('schemaVersion', DB_VERSION); } catch { /* a full disk is not a boot failure */ }
}

export async function newerLibraryVersion() {
  try {
    const v = await getMeta('schemaVersion', 0);
    return Number(v) > DB_VERSION ? Number(v) : 0;
  } catch { return 0; }
}

// One switch for everything that leaves the phone: artwork lookup, lyrics
// lookup and lyric translation. Every one of them asks here first, so turning
// it off is one condition in one place rather than a promise.
export async function lookupsEnabled() {
  try { const s = await getSettings(); return s.onlineLookups !== false; } catch { return true; }
}

export async function getMeta(k, fallback = null) {
  const row = await db.get('meta', k);
  return row ? row.v : fallback;
}
export async function setMeta(k, v) {
  return db.put('meta', { k, v });
}
