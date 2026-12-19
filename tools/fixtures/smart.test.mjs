// Smart playlists are a rule set, not a list, so the rules can be checked
// without a library. A rule that quietly matches everything is worse than no
// playlist at all, which is why "no rules" must return nothing.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { matches, hasRules, evaluate, describe, SMART_DEFAULTS } = await import(join(here, '../../js/smart.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };
const DAY = 86400000;
const now = Date.now();
const T = (o) => ({ title: 'x', artist: 'Nour Zaki', genre: 'Pop', year: 2024, playCount: 0, playedAt: 0, added: now, fav: false, ...o });

// no rules is not "everything"
check('no rules has nothing', hasRules({}) === false);
check('no rules evaluates to nothing', evaluate([T({}), T({})], {}).length === 0);
check('a blank genre is not a rule', hasRules({ genre: '' }) === false);

// the rules that existed
check('genre matches', matches(T({ genre: 'Synth Pop' }), { genre: 'pop' }));
check('year range', matches(T({ year: 2024 }), { yearMin: 2020, yearMax: 2025 }) && !matches(T({ year: 2019 }), { yearMin: 2020 }));
check('min plays', matches(T({ playCount: 5 }), { minPlays: 3 }) && !matches(T({ playCount: 1 }), { minPlays: 3 }));
check('favourites only', matches(T({ fav: true }), { favOnly: true }) && !matches(T({ fav: false }), { favOnly: true }));
check('added within days', matches(T({ added: now - 2 * DAY }), { addedWithinDays: 7 }) && !matches(T({ added: now - 30 * DAY }), { addedWithinDays: 7 }));

// the two new ones
check('artist matches part of a name', matches(T({ artist: 'Nour Zaki & Mira Fahmy' }), { artist: 'mira' }));
check('artist excludes others', !matches(T({ artist: 'Nour Zaki' }), { artist: 'Mira' }));
check('artist is a rule', hasRules({ artist: 'Nour' }) === true);

check('never played counts as not played lately', matches(T({ playedAt: 0 }), { notPlayedDays: 90 }));
check('played yesterday does not', !matches(T({ playedAt: now - DAY }), { notPlayedDays: 90 }));
check('played a year ago does', matches(T({ playedAt: now - 400 * DAY }), { notPlayedDays: 90 }));
check('not-played is a rule', hasRules({ notPlayedDays: 90 }) === true);

// rules combine as an AND
{
  const rules = { artist: 'Nour', favOnly: true };
  check('two rules both apply', matches(T({ artist: 'Nour Zaki', fav: true }), rules) && !matches(T({ artist: 'Nour Zaki', fav: false }), rules));
}

// the words on the card
{
  const words = describe({ artist: 'Nour', notPlayedDays: 90 });
  check('artist is described', words.includes('Nour'), words);
  check('not played is described', words.includes('90'), words);
  check('empty rules say so', describe({}).length > 0 && !describe({}).includes('90'));
}

// defaults are the shape the backup writes
check('defaults include the new fields', 'artist' in SMART_DEFAULTS && 'notPlayedDays' in SMART_DEFAULTS);

console.log(bad ? `${bad} smart playlist checks failed` : 'smart playlists: all checks passed');
process.exit(bad ? 1 : 0);
