// Venx — the cover store's ceiling. Covers are kept in IndexedDB so a grid of a
// thousand albums does not re-read a thousand files, and nothing used to remove
// one: the store grew with every cover ever seen. This gives it a budget and an
// eviction order, and it never deletes a cover it cannot bring back: an evicted
// cover loses the track's pointer to it, so the existing backfill can rebuild it
// from the file the next time it is needed.
import { db } from './db.js';

// A phone library with a thousand albums at ~90 KB a cover is about 90 MB. The
// budget sits above that, so an ordinary library never sees an eviction.
export const ART_BUDGET = 96 * 1024 * 1024;
// Rows written before this feature existed have no "last used" time. They are
// stamped once, in the past, and only evicted on a later pass: a first run must
// not empty a library it cannot yet tell apart.
export const MIGRATE_AGE = 45 * 24 * 60 * 60 * 1000;

// Pure: what to do with an inventory of covers, given a budget.
// rows: [{ id, size, used }] where used is ms or 0 when unknown.
export function planPrune(rows, { budget = ART_BUDGET, keepAtLeast = 1 } = {}) {
  const list = (rows || []).filter((r) => r && r.id);
  const stamp = list.filter((r) => !r.used).map((r) => r.id);
  let total = list.reduce((n, r) => n + (Number(r.size) || 0), 0);
  const evict = [];
  // a pass that had to stamp rows decides nothing: it cannot tell which of them
  // is old, and emptying a library it cannot read is worse than being over
  // budget for one more launch
  if (total > budget && !stamp.length) {
    // least recently used first: the cover he has not looked at in months is the
    // one to lose, never the album he is playing
    const oldest = list.slice().sort((a, b) => (Number(a.used) || 0) - (Number(b.used) || 0));
    for (const row of oldest) {
      if (total <= budget) break;
      if (list.length - evict.length <= keepAtLeast) break;
      evict.push(row.id);
      total -= Number(row.size) || 0;
    }
  }
  return { stamp, evict, bytes: total, rows: list.length };
}

// One row at a time: a cover store is too big to load into memory to measure.
export function artInventory() {
  return db.cursor('art', (value) => ({
    id: value?.id,
    size: Number(value?.blob?.size) || 0,
    used: Number(value?.used) || 0,
  })).then((rows) => rows.filter((r) => r && r.id));
}
