// Venx — listening history by month. Until now the app kept a total per track
// and the last time it was played, which cannot answer "what did I listen to in
// October". This keeps one small row per month from here on: plays and measured
// milliseconds. It cannot invent the months before it existed, and the stats
// screen says so rather than drawing a chart over a gap.
import { getMeta, setMeta } from './db.js';

const KEY = 'listenMonths';
const MAX_MONTHS = 36;

// Pure: fold one listening event into the map of months.
export function foldMonth(months, month, { plays = 0, ms = 0 } = {}) {
  const map = { ...(months && typeof months === 'object' ? months : {}) };
  if (!/^\d{4}-\d{2}$/.test(String(month || ''))) return map;
  const cur = map[month] && typeof map[month] === 'object' ? map[month] : { plays: 0, ms: 0 };
  map[month] = {
    plays: Math.max(0, (Number(cur.plays) || 0) + (Number(plays) || 0)),
    ms: Math.max(0, (Number(cur.ms) || 0) + (Number(ms) || 0)),
  };
  // keep the newest few months and let the rest go: this is a view, not an archive
  const keys = Object.keys(map).sort();
  while (keys.length > MAX_MONTHS) delete map[keys.shift()];
  return map;
}

// Pure: the list the screen draws, newest first.
export function monthRows(months) {
  const map = months && typeof months === 'object' ? months : {};
  return Object.entries(map)
    .filter(([month, v]) => /^\d{4}-\d{2}$/.test(month) && v && typeof v === 'object')
    .map(([month, v]) => ({ month, plays: Number(v.plays) || 0, ms: Number(v.ms) || 0 }))
    .sort((a, b) => (a.month < b.month ? 1 : -1));
}

export async function getMonths() {
  const raw = await getMeta(KEY, {});
  return raw && typeof raw === 'object' ? raw : {};
}

// Called from the same place a track's own counters are written, so the two can
// never disagree about what happened.
export async function recordMonth(month, delta) {
  try {
    const months = await getMonths();
    await setMeta(KEY, foldMonth(months, month, delta));
  } catch { /* a history that cannot be written must not stop playback */ }
}
