// Duplicate finding, on tracks built by hand: the rules have to hold without a
// library or a browser, because a wrong "these are the same" is a wrong delete
// waiting to happen.
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { findDuplicates, normName, approxBitrate, rowFacts } = await import(join(here, '../../js/dupes.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };
const T = (id, title, artist, duration, size, path = '') => ({ id, title, artist, duration, size, relPath: path || `${id}.mp3` });

// the same song, twice, from two folders
{
  const r = findDuplicates([
    T('a', 'Red Room', 'Nile Beats', 240, 5_000_000, 'Music/Nile/Red Room.mp3'),
    T('b', 'red room', 'nile beats', 241, 3_000_000, 'Downloads/red room.mp3'),
    T('c', 'Other', 'Someone', 200, 4_000_000),
  ]);
  check('one group', r.groups.length === 1, JSON.stringify(r.groups.map((g) => g.title)));
  check('group has two', r.groups[0]?.rows.length === 2);
  check('largest first', r.groups[0]?.rows[0].id === 'a');
  check('savings are the smaller copy', r.groups[0]?.savings === 3_000_000, String(r.groups[0]?.savings));
  check('checked counts everything', r.checked === 3);
}

// a remaster is the same recording; a live take is not
{
  check('remaster folds in', normName('Red Room (Remastered 2011)') === normName('Red Room'));
  check('official audio folds in', normName('Red Room [Official Audio]') === normName('Red Room'));
  check('live stays apart', normName('Red Room (Live at Wembley)') !== normName('Red Room'));
  check('acoustic stays apart', normName('Red Room (Acoustic)') !== normName('Red Room'));
  const r = findDuplicates([
    T('a', 'Red Room', 'Nile', 240, 5_000_000),
    T('b', 'Red Room (Remastered 2011)', 'Nile', 240, 5_100_000),
    T('c', 'Red Room (Live at Wembley)', 'Nile', 240, 5_200_000),
  ]);
  check('remaster grouped, live separate', r.groups.length === 1 && r.groups[0].rows.length === 2,
    JSON.stringify(r.groups.map((g) => g.rows.map((x) => x.id))));
}

// the same title by two artists is two songs
{
  const r = findDuplicates([
    T('a', 'Yesterday', 'The Beatles', 125, 3_000_000),
    T('b', 'Yesterday', 'Someone Else', 125, 3_000_000),
  ]);
  check('different artists do not group', r.groups.length === 0, JSON.stringify(r.groups.length));
}

// a missing artist falls back to the title alone
{
  const r = findDuplicates([
    T('a', 'Track 7', 'Unknown artist', 200, 3_000_000),
    T('b', 'Track 7', '', 201, 3_000_000),
  ]);
  check('unknown artist still groups', r.groups.length === 1, JSON.stringify(r.groups.length));
}

// a very different length is not a duplicate
{
  const r = findDuplicates([
    T('a', 'Interlude', 'X', 30, 1_000_000),
    T('b', 'Interlude', 'X', 240, 5_000_000),
  ]);
  check('length keeps them apart', r.groups.length === 0, JSON.stringify(r.groups.length));
}

// identical copies are named as such
{
  const r = findDuplicates([
    T('a', 'Same', 'X', 200, 4_000_000, 'a/Same.mp3'),
    T('b', 'Same', 'X', 200, 4_000_000, 'b/Same.mp3'),
  ]);
  check('identical copies flagged', r.groups[0]?.reason === 'sameFile', r.groups[0]?.reason);
}

// three copies: keeping one leaves two to free
{
  const r = findDuplicates([
    T('a', 'Song', 'X', 200, 6_000_000),
    T('b', 'Song', 'X', 200, 4_000_000),
    T('c', 'Song', 'X', 200, 3_000_000),
  ]);
  check('three copies', r.groups[0]?.rows.length === 3);
  check('copies counted', r.copies === 2);
  check('savings sum the two smaller', r.groups[0].savings === 7_000_000, String(r.groups[0].savings));
}

// the numbers shown next to a copy
{
  const f = rowFacts({ size: 5_242_880, duration: 320, relPath: 'Music/A/b.mp3' });
  check('size shown in MB', f.mb === '5.0 MB', f.mb);
  check('length shown', f.length === '5:20', f.length);
  check('bitrate shown', /kbps$/.test(f.bitrate), f.bitrate);
  check('path shown', f.path === 'Music/A/b.mp3');
  check('no bitrate without a length', approxBitrate({ size: 1000, duration: 0 }) === 0);
}

// nothing to do on a clean library
{
  const r = findDuplicates([T('a', 'One', 'X', 100, 1), T('b', 'Two', 'X', 100, 1)]);
  check('clean library has no groups', r.groups.length === 0 && r.copies === 0);
  check('empty input is safe', findDuplicates([]).groups.length === 0);
  check('missing list is safe', findDuplicates(null).groups.length === 0);
}

console.log(bad ? `${bad} duplicate checks failed` : 'duplicate finder: all checks passed');
process.exit(bad ? 1 : 0);
