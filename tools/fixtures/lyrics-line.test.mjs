// The by-line search has two jobs that are worth holding still: order the loose
// answers so the one that really contains the line is first, and turn a hit into
// the same record the player already understands. Both are pure.
import { rankResults, recordFromResult } from '../../js/lyrics.js';

let pass = 0, fail = 0;
const ok = (name, cond, got) => { if (cond) pass++; else { fail++; console.log('FAIL', name, got === undefined ? '' : JSON.stringify(got)); } };

const loose = [
  { trackName: 'Alpha', artistName: 'A', plainLyrics: 'nothing here', syncedLyrics: null },
  { trackName: 'Beta', artistName: 'B', syncedLyrics: '[00:01.00] and I will always love you\n[00:05.00] more' },
  { trackName: 'Gamma', artistName: 'C', plainLyrics: 'I will always love you, always' },
  { trackName: '', artistName: 'D', plainLyrics: 'untitled junk' },
  { name: 'Delta', plainLyrics: 'will always love' },
];

const ranked = rankResults(loose, 'I will always love you');
ok('drops rows with no title', ranked.length === 4, ranked.length);
ok('a row that contains the line is marked', ranked[0].lineHit === true, ranked[0]);
ok('the timed one wins among hits', ranked[0].title === 'Beta', ranked.map((r) => r.title));
ok('a plain hit follows', ranked[1].title === 'Gamma' && ranked[1].lineHit, ranked[1].title);
ok('a miss is kept as a maybe', ranked[2].lineHit === false, ranked[2]);
ok('a fragment of the line is not a hit', ranked.find((r) => r.title === 'Delta').lineHit === false, ranked.find((r) => r.title === 'Delta'));
ok('timestamps are stripped before matching', rankResults([{ trackName: 'X', syncedLyrics: '[00:10.00] hello [00:12.00] world' }], 'hello world')[0].lineHit === true);
ok('punctuation and case do not matter', rankResults([{ trackName: 'X', plainLyrics: "Don't stop, believing!" }], 'dont stop believing')[0].lineHit === true);
ok('empty input is an empty list, not a crash', rankResults(null, 'x').length === 0);

const timed = recordFromResult(ranked[0], { id: 'trk1' });
ok('a timed hit becomes a synced record', timed.state === 'synced' && timed.lines.length === 2, timed && timed.state);
ok('it carries how it was found', timed.how === 'by line' && timed.source === 'lrclib', timed);
ok('it is keyed to the track it belongs to', timed.id === 'trk1', timed.id);
const plain = recordFromResult(ranked[1], { id: 'trk1' });
ok('a plain hit becomes a plain record', plain.state === 'plain' && plain.plain.includes('always'), plain && plain.state);
ok('an instrumental hit says so', recordFromResult({ title: 'x', instrumental: true }).state === 'instrumental');
ok('a hit with nothing usable returns null', recordFromResult({ title: 'x' }) === null);
ok('no result is null, not a crash', recordFromResult(null) === null);

console.log(`${pass} checks, ${fail} failed`);
process.exit(fail ? 1 : 0);
