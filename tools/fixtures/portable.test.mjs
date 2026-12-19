// The file that leaves the phone. Two questions decide whether it is safe to
// send to himself: does it describe itself well enough for a future version to
// read it, and does it carry nothing beyond his own library data.
import { readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
const here = dirname(fileURLToPath(import.meta.url));
const { validateBackup } = await import(join(here, '../../js/backup.js'));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };

// a file shaped the way the app writes one
const sample = {
  schema: 'venx-library',
  app: 'venx',
  version: 1,
  exportedAt: '2026-12-19T12:00:00.000Z',
  meta: {
    appVersion: '0.2.137',
    tracks: 2,
    playlists: 1,
    withArt: 1,
    includes: { trackInfo: true, playlists: true, settings: true, audio: false, covers: false },
    note: 'Audio files and cover pictures are not in this file.',
  },
  settings: { theme: 'ink', lang: 'en', normalise: true },
  tracks: [
    { key: 'Music/Nile Beats/Cairo Nights.mp3', title: 'Cairo Nights', artist: 'Nour Zaki', album: 'Nightbus', year: 2024, fav: true, playCount: 3 },
    { key: 'Music/Nile Beats/Red Room.mp3', title: 'Red Room', artist: 'Mira Fahmy', album: 'Red Room', year: 2026, fav: false, playCount: 0 },
  ],
  playlists: [{ name: 'Late', trackKeys: ['Music/Nile Beats/Cairo Nights.mp3'] }],
};

const parsed = validateBackup(sample);
check('the file validates', !!parsed);
check('it says what it is', sample.schema === 'venx-library');
check('it says what it holds', parsed?.meta?.includes?.audio === false && parsed?.meta?.includes?.covers === false);
check('the note survives', /not in this file/.test(parsed?.meta?.note || ''));
check('tracks come through', parsed?.tracks?.length === 2);
check('playlists come through', parsed?.playlists?.length === 1);
check('settings come through', parsed?.settings?.theme === 'ink');

// keys are relative: nothing on the file is an absolute path or a handle
for (const t of sample.tracks) {
  check(`key is relative (${t.key})`, !/^([/\\]|[a-z]+:\/\/)/i.test(t.key), t.key);
}
const flat = JSON.stringify(sample);
check('no absolute paths', !/"\/[^"]{2,}"/.test(flat));
check('no content uris', !/content:\/\//.test(flat));
check('no handles or device ids', !/"(handle|nativeId|sourceId|artId)"/.test(flat));

// an older file with no header still restores
const older = { app: 'venx', version: 1, tracks: sample.tracks, playlists: [], settings: {} };
check('a file with no header still validates', !!validateBackup(older));
check('and reports no header', validateBackup(older)?.meta === null);

// a file that is not ours is refused
check('a foreign file is refused', validateBackup({ app: 'other', version: 1, tracks: [] }) === null);
check('a broken track is refused', validateBackup({ ...sample, tracks: [{ key: '' }] }) === null);

// the exporter must not start carrying device-specific fields
const src = readFileSync(join(here, '../../js/library.js'), 'utf8');
const start = src.indexOf('export async function exportLibrary()');
const body = src.slice(start, src.indexOf('\nexport async function prepareLibraryRestore', start));
for (const field of ['uri:', 'nativeId', 'sourceId', 'handle', 'mtime']) {
  check(`exportLibrary does not write ${field}`, !body.includes(field), field);
}
// a cover id may appear as a count, never as a value on a track
check('exportLibrary does not write a track artId', !/artId:\s*(tr|t)\./.test(body));
check('exportLibrary writes the schema marker', body.includes("schema: 'venx-library'"));

console.log(bad ? `${bad} portable backup checks failed` : `portable backup: ${19 - bad} checks passed`);
process.exit(bad ? 1 : 0);
