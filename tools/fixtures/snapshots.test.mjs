// Snapshots: when one is due, and which ones survive. Both are pure so the
// rules can be checked without a database, and both decide whether a library
// survives a bad day.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { dueForSnapshot, planSnapshots, SNAPSHOT_KEEP, SNAPSHOT_EVERY } = await import(join(here, '../../js/snapshots.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };
const HOUR = 60 * 60 * 1000;

// due
check('never made one is due', dueForSnapshot(0, 1e12) === true);
check('made a minute ago is not due', dueForSnapshot(1e12 - 60000, 1e12) === false);
check('made 23 hours ago is not due', dueForSnapshot(1e12 - 23 * HOUR, 1e12) === false);
check('made 24 hours ago is due', dueForSnapshot(1e12 - 24 * HOUR, 1e12) === true);
check('a week old is due', dueForSnapshot(1e12 - 7 * 24 * HOUR, 1e12) === true);
// a clock that jumped backwards must not stop snapshots
check('clock went backwards is due', dueForSnapshot(1e12 + 5 * HOUR, 1e12) === true);
check('garbage timestamp is due', dueForSnapshot('nonsense', 1e12) === true);

// keep the newest, drop the rest
{
  const rows = [1, 2, 3, 4, 5, 6, 7].map((n) => ({ id: `s${n}`, at: n * 1000 }));
  const plan = planSnapshots(rows, 5);
  check('keeps five', plan.keep.length === 5, String(plan.keep.length));
  check('drops the rest', plan.drop.length === 2);
  check('newest kept', plan.keep[0].id === 's7', plan.keep[0].id);
  check('oldest dropped', plan.drop.map((r) => r.id).sort().join(',') === 's1,s2', plan.drop.map((r) => r.id).join(','));
}
{
  const plan = planSnapshots([{ id: 'a', at: 100 }], 5);
  check('under the limit drops nothing', plan.drop.length === 0 && plan.keep.length === 1);
}
{
  check('empty list is safe', planSnapshots([]).keep.length === 0);
  check('missing list is safe', planSnapshots(null).drop.length === 0);
  check('rows without ids are ignored', planSnapshots([{ at: 5 }]).keep.length === 0);
}
{
  // unsorted input, as the database returns it
  const plan = planSnapshots([{ id: 'old', at: 1 }, { id: 'new', at: 3 }, { id: 'mid', at: 2 }], 2);
  check('sorts before choosing', plan.keep.map((r) => r.id).join(',') === 'new,mid', plan.keep.map((r) => r.id).join(','));
}
check('five are kept by default', SNAPSHOT_KEEP === 5);
check('a day is the default interval', SNAPSHOT_EVERY === 24 * 60 * 60 * 1000);

console.log(bad ? `${bad} snapshot checks failed` : 'snapshots: all checks passed');
process.exit(bad ? 1 : 0);
