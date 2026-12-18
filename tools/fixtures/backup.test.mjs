// Fixture tests for backup validation and key resolution. Plain Node, no browser.
import assert from 'node:assert/strict';
import { validateBackup, uniqueTrackKeys, MAX_BACKUP_BYTES } from '../../js/backup.js';

let passed = 0;
const test = (name, fn) => { fn(); passed++; console.log('ok ' + name); };

const base = () => ({
  app: 'venx', version: 1,
  tracks: [{ key: 'Music/a.mp3', title: 'A', artist: 'X', album: 'Y', fav: true, playCount: 2, loudDb: -9.5 }],
  playlists: [{ name: 'Morning', trackKeys: ['Music/a.mp3'] }],
  settings: { theme: 'ink', lang: 'ar', normalise: true },
});

test('accepts a well formed backup', () => {
  const out = validateBackup(base());
  assert.equal(out.tracks.length, 1);
  assert.equal(out.playlists[0].name, 'Morning');
  assert.deepEqual(out.settings, { theme: 'ink', lang: 'ar', normalise: true });
});

test('rejects a file that is not a Venx backup', () => {
  assert.equal(validateBackup({ app: 'other', version: 1, tracks: [] }), null);
  assert.equal(validateBackup(null), null);
  assert.equal(validateBackup('text'), null);
  assert.equal(validateBackup({ app: 'venx', version: 2, tracks: [] }), null);
});

test('rejects a duplicate track key instead of guessing', () => {
  const data = base();
  data.tracks.push({ key: 'Music/a.mp3', title: 'Other' });
  assert.equal(validateBackup(data), null);
});

test('rejects wrong field types', () => {
  for (const patch of [{ fav: 'yes' }, { playCount: -1 }, { playCount: 1.5 }, { title: { x: 1 } },
    { loudDb: 400 }, { year: '19x9' }, { key: '' }, { key: 42 }]) {
    const data = base();
    Object.assign(data.tracks[0], patch);
    assert.equal(validateBackup(data), null, JSON.stringify(patch));
  }
});

test('drops unknown settings and keeps known ones', () => {
  const data = base();
  data.settings = { theme: 'nonsense', lang: 'ar', crossfade: 9, injected: '<script>' };
  assert.deepEqual(validateBackup(data).settings, { lang: 'ar' });
});

test('rejects oversized or malformed playlists', () => {
  const data = base();
  data.playlists = [{ name: '', trackKeys: [] }];
  assert.equal(validateBackup(data), null);
  data.playlists = [{ name: 'x', trackKeys: ['ok', 7] }];
  assert.equal(validateBackup(data), null);
  data.playlists = [{ name: 'x', trackKeys: [], smart: { yearMin: 2010, yearMax: 2000 } }];
  assert.equal(validateBackup(data), null);
});

test('keeps valid smart rules', () => {
  const data = base();
  data.playlists = [{ name: 'Recent', trackKeys: [], smart: { favOnly: true, addedWithinDays: 30 } }];
  assert.deepEqual(validateBackup(data).playlists[0].smart, { favOnly: true, addedWithinDays: 30 });
});

test('caps the file size constant at a readable limit', () => {
  assert.equal(MAX_BACKUP_BYTES, 8 * 1024 * 1024);
});

test('ambiguous keys resolve to nothing rather than the wrong track', () => {
  const index = uniqueTrackKeys([{ relPath: 'a.mp3', id: 1 }, { relPath: 'a.mp3', id: 2 }, { name: 'b.mp3', id: 3 }]);
  assert.equal(index.get('a.mp3'), null);
  assert.equal(index.get('b.mp3').id, 3);
});

console.log(passed + ' backup checks passed');
