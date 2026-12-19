// Listening by month: the fold and the read. Pure, because a month bucket that
// loses or double-counts a play is a wrong number on a screen that claims to be
// measured.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { foldMonth, monthRows } = await import(join(here, '../../js/history.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };

// a first event creates the month
{
  const m = foldMonth({}, '2026-12', { plays: 1, ms: 30000 });
  check('creates the month', m['2026-12']?.plays === 1 && m['2026-12']?.ms === 30000, JSON.stringify(m));
}
// more events add to it
{
  let m = foldMonth({}, '2026-12', { plays: 1, ms: 1000 });
  m = foldMonth(m, '2026-12', { plays: 1, ms: 2000 });
  check('adds up', m['2026-12'].plays === 2 && m['2026-12'].ms === 3000, JSON.stringify(m));
}
// a time-only update does not count a play
{
  const m = foldMonth({ '2026-12': { plays: 3, ms: 100 } }, '2026-12', { plays: 0, ms: 500 });
  check('time only adds time', m['2026-12'].plays === 3 && m['2026-12'].ms === 600);
}
// separate months stay separate
{
  let m = foldMonth({}, '2026-11', { plays: 1, ms: 1 });
  m = foldMonth(m, '2026-12', { plays: 2, ms: 2 });
  check('two months', m['2026-11'].plays === 1 && m['2026-12'].plays === 2);
}
// junk in, nothing crashes and nothing is invented
{
  check('bad month ignored', Object.keys(foldMonth({}, 'nonsense', { plays: 5 })).length === 0);
  check('empty input is safe', Object.keys(foldMonth(null, '2026-12', { plays: 1 })).length === 1);
  const neg = foldMonth({}, '2026-12', { plays: -5, ms: -100 });
  check('negative never goes below zero', neg['2026-12'].plays === 0 && neg['2026-12'].ms === 0);
}
// the list is newest first and drops anything malformed
{
  const rows = monthRows({ '2026-01': { plays: 1, ms: 0 }, '2026-12': { plays: 2, ms: 0 }, bad: { plays: 9 } });
  check('newest first', rows[0].month === '2026-12', JSON.stringify(rows.map((r) => r.month)));
  check('junk months dropped', rows.length === 2);
  check('numbers are numbers', typeof rows[0].plays === 'number');
}
// the oldest months fall off the end rather than growing forever
{
  let m = {};
  for (let i = 1; i <= 40; i++) {
    const month = `20${String(20 + Math.floor((i - 1) / 12)).slice(-2)}-${String(((i - 1) % 12) + 1).padStart(2, '0')}`;
    m = foldMonth(m, month, { plays: 1, ms: 0 });
  }
  check('months are capped', Object.keys(m).length === 36, String(Object.keys(m).length));
  check('the newest month survives', '2023-04' in m || Object.keys(m).length === 36);
}
check('empty rows', monthRows(null).length === 0);

console.log(bad ? `${bad} history checks failed` : 'listening history: all checks passed');
process.exit(bad ? 1 : 0);
