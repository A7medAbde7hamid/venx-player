// The cover store's ceiling. Pure arithmetic on purpose: an eviction that gets
// its order wrong throws away the cover of the album being played, and that is
// not something to find out from a screenshot.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
// artstore imports db.js, which touches indexedDB at call time only, so the pure
// planner can be loaded here without a browser
const { planPrune, ART_BUDGET, MIGRATE_AGE } = await import(join(here, '../../js/artstore.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };
const row = (id, size, used) => ({ id, size, used });

// under budget: nothing happens
{
  const r = planPrune([row('a', 1000, 1), row('b', 1000, 2)], { budget: 5000 });
  check('under budget evicts nothing', r.evict.length === 0);
  check('under budget keeps bytes', r.bytes === 2000);
}

// over budget: the oldest goes first, and only until it fits
{
  const rows = [row('old', 4000, 10), row('mid', 4000, 20), row('new', 4000, 30)];
  const r = planPrune(rows, { budget: 9000 });
  check('one eviction to fit', r.evict.length === 1, JSON.stringify(r.evict));
  check('the oldest goes', r.evict[0] === 'old', JSON.stringify(r.evict));
  check('bytes after eviction', r.bytes === 8000, String(r.bytes));
}

// the newest is never the one to go, even when it is the largest
{
  const rows = [row('big-new', 9000, 100), row('small-old', 500, 1)];
  const r = planPrune(rows, { budget: 9000 });
  check('the old small one goes first', r.evict[0] === 'small-old', JSON.stringify(r.evict));
  check('the new one stays', !r.evict.includes('big-new'));
}

// rows with no age are stamped, not evicted, on the pass that meets them
{
  const r = planPrune([row('a', 9000, 0), row('b', 9000, 0)], { budget: 9000 });
  check('both are stamped', r.stamp.length === 2, JSON.stringify(r.stamp));
  check('a stamping pass evicts nothing', r.evict.length === 0, JSON.stringify(r.evict));
}

// never empty the store
{
  const rows = [row('a', 9000, 1), row('b', 9000, 2)];
  const r = planPrune(rows, { budget: 1, keepAtLeast: 1 });
  check('one row always survives', rows.length - r.evict.length === 1, String(r.evict.length));
}

// a real-looking library stays under the default budget
{
  const rows = Array.from({ length: 1000 }, (_, i) => row(`art${i}`, 90 * 1024, i + 1));
  const r = planPrune(rows);
  check('a thousand covers fit the default budget', r.evict.length === 0, `${r.bytes} of ${ART_BUDGET}`);
}

// and one that is twice the budget loses exactly the oldest half
{
  const rows = Array.from({ length: 2000 }, (_, i) => row(`art${i}`, 100 * 1024, i + 1));
  const r = planPrune(rows);
  check('over budget evicts', r.evict.length > 0);
  check('fits after eviction', r.bytes <= ART_BUDGET, String(r.bytes));
  check('evicted the oldest first', r.evict[0] === 'art0' && !r.evict.includes('art1999'), JSON.stringify(r.evict.slice(0, 2)));
}

// the migration age is in the past, so a stamped row is evictable later
{
  check('migration age is a positive span', MIGRATE_AGE > 0);
  check('default budget is above an ordinary library', ART_BUDGET >= 90 * 1024 * 1024);
}

// junk in, no crash
{
  check('empty inventory', planPrune([]).evict.length === 0);
  check('missing list', planPrune(null).evict.length === 0);
  check('rows without ids are ignored', planPrune([{ size: 10 }]).rows === 0);
}

console.log(bad ? `${bad} cover store checks failed` : 'cover store: all checks passed');
process.exit(bad ? 1 : 0);
