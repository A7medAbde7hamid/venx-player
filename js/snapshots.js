// Venx — the app's own snapshots. A backup he has to remember to make is a
// backup that does not exist, so the library is copied into the app once a day
// and the newest few are kept. This is the same data the manual backup writes,
// stored where a restore can reach it without a file picker.
import { db, getMeta, setMeta } from './db.js';

export const SNAPSHOT_KEEP = 5;
export const SNAPSHOT_EVERY = 24 * 60 * 60 * 1000;

// Pure: is a new snapshot due? No stored time means yes.
export function dueForSnapshot(lastAt, now = Date.now(), every = SNAPSHOT_EVERY) {
  if (!lastAt) return true;
  const last = Number(lastAt) || 0;
  if (!last) return true;
  // a clock that went backwards must not block snapshots for a week
  if (now < last) return true;
  return now - last >= every;
}

// Pure: which snapshots to keep when there are more than the limit. Newest win.
export function planSnapshots(rows, keep = SNAPSHOT_KEEP) {
  const list = (rows || []).filter((r) => r && r.id).slice().sort((a, b) => (Number(b.at) || 0) - (Number(a.at) || 0));
  return { keep: list.slice(0, keep), drop: list.slice(keep) };
}

export async function listSnapshots() {
  const rows = await db.getAll('backups');
  return (rows || [])
    .map((r) => ({ id: r.id, at: Number(r.at) || 0, bytes: Number(r.bytes) || 0, tracks: Number(r.tracks) || 0, playlists: Number(r.playlists) || 0 }))
    .sort((a, b) => b.at - a.at);
}

export async function writeSnapshot(data, { now = Date.now() } = {}) {
  const text = JSON.stringify(data);
  const row = {
    id: `snap_${now}`,
    at: now,
    bytes: text.length,
    tracks: Array.isArray(data?.tracks) ? data.tracks.length : 0,
    playlists: Array.isArray(data?.playlists) ? data.playlists.length : 0,
    data,
  };
  await db.put('backups', row);
  await setMeta('lastSnapshotAt', now).catch(() => {});
  const pruned = await pruneSnapshots();
  return { id: row.id, at: now, bytes: row.bytes, tracks: row.tracks, playlists: row.playlists, dropped: pruned };
}

export async function pruneSnapshots(keep = SNAPSHOT_KEEP) {
  const plan = planSnapshots(await db.getAll('backups'), keep);
  for (const row of plan.drop) await db.del('backups', row.id);
  return plan.drop.length;
}

export async function readSnapshot(id) {
  const row = await db.get('backups', id);
  return row?.data || null;
}

// Called once per launch, on idle. A library with nothing in it is not worth a
// snapshot, and a failed snapshot must never take a launch with it.
export async function autoSnapshot(exportLibrary, { now = Date.now(), every = SNAPSHOT_EVERY, keep = SNAPSHOT_KEEP } = {}) {
  try {
    const last = await getMeta('lastSnapshotAt', 0);
    if (!dueForSnapshot(last, now, every)) return { skipped: 'fresh' };
    const data = await exportLibrary();
    if (!data || !Array.isArray(data.tracks) || !data.tracks.length) return { skipped: 'empty' };
    const written = await writeSnapshot(data, { now });
    return { ...written, keep };
  } catch (e) {
    return { error: String(e?.message || e) };
  }
}

export function scheduleSnapshot(exportLibrary) {
  const idle = window.requestIdleCallback || ((fn) => setTimeout(fn, 5000));
  idle(() => { autoSnapshot(exportLibrary).catch(() => {}); }, { timeout: 15000 });
}
