// The tag writer, checked against a real file and a real decoder. ffprobe is an
// independent reader: what it says the file contains is what every other player
// will see, so "the change survived" is measured, not claimed.
import { readFileSync, writeFileSync, mkdtempSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';
import { tmpdir } from 'node:os';

const here = dirname(fileURLToPath(import.meta.url));
const root = join(here, '../..');
const { writeTags, canWrite } = await import(join(root, 'js/tags-write.js'));
const { parseTags } = await import(join(root, 'js/tags.js'));

const dir = mkdtempSync(join(tmpdir(), 'venx-tags-'));
const src = join(root, 'demo/audio/red01.mp3');
const probe = (file) => JSON.parse(execFileSync('ffprobe', [
  '-v', 'error', '-show_entries', 'format=duration:format_tags=title,artist,album,album_artist,genre,track,comment',
  '-show_entries', 'stream=codec_name:stream_disposition=attached_pic',
  '-of', 'json', file,
], { encoding: 'utf8' }));

let bad = 0;
const check = (label, ok, extra = '') => { if (!ok) { bad++; console.log(`FAIL ${label}${extra ? ': ' + extra : ''}`); } };

// a tiny JPEG to write as cover art
const cover = new Uint8Array(readFileSync(join(root, 'icons/icon-192.png'))).slice(0, 0);
const jpeg = execFileSync('ffmpeg', ['-v', 'error', '-f', 'lavfi', '-i', 'color=c=#c22d1e:s=64x64', '-frames:v', '1', '-f', 'image2pipe', '-vcodec', 'mjpeg', '-'], { maxBuffer: 1 << 22 });
const coverArt = { mime: 'image/jpeg', data: new Uint8Array(jpeg) };

const patch = { title: 'Red Room (edited)', artist: 'Ahmed Test', album: 'Tag Test', year: '2026', track: '3' };

// ---------- MP3 ----------
{
  const before = probe(src);
  const out = writeTags(readFileSync(src), 'mp3', { ...patch, cover: coverArt });
  const file = join(dir, 'out.mp3');
  writeFileSync(file, out.bytes);
  const after = probe(file);
  check('mp3 title', after.format?.tags?.title === patch.title, JSON.stringify(after.format?.tags));
  check('mp3 artist', after.format?.tags?.artist === patch.artist);
  check('mp3 album', after.format?.tags?.album === patch.album);
  check('mp3 duration kept', Math.abs(Number(after.format.duration) - Number(before.format.duration)) < 0.05,
    `${before.format.duration} -> ${after.format.duration}`);
  check('mp3 cover present', after.streams.some((s) => s.disposition?.attached_pic === 1));
  check('mp3 audio still decodes', after.streams.some((s) => s.codec_name === 'mp3'));
  // the app's own reader must agree with ffprobe
  const own = parseTags(readFileSync(file).buffer.slice(0), null, 'out.mp3');
  check('mp3 own reader', own.title === patch.title && own.artist === patch.artist && own.album === patch.album, JSON.stringify(own.title));
  // a second edit on the already-edited file must keep the first edit's siblings
  const out2 = writeTags(out.bytes, 'mp3', { title: 'Red Room again' });
  const file2 = join(dir, 'out2.mp3');
  writeFileSync(file2, out2.bytes);
  const again = probe(file2);
  check('mp3 second edit keeps artist', again.format?.tags?.artist === patch.artist, JSON.stringify(again.format?.tags));
  check('mp3 second edit sets title', again.format?.tags?.title === 'Red Room again');
  check('mp3 no frame loss', out2.keptFrames >= out.keptFrames - 1, `${out.keptFrames} -> ${out2.keptFrames}`);
}

// ---------- FLAC ----------
{
  const flac = join(dir, 'base.flac');
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', src, '-c:a', 'flac', flac]);
  const before = probe(flac);
  const out = writeTags(readFileSync(flac), 'flac', { ...patch, cover: coverArt });
  const file = join(dir, 'out.flac');
  writeFileSync(file, out.bytes);
  const after = probe(file);
  // FLAC comments come back upper-cased from ffprobe, which is the format's own
  // convention; the values are what matters
  const t = Object.fromEntries(Object.entries(after.format?.tags || {}).map(([k, v]) => [k.toLowerCase(), v]));
  check('flac title', t.title === patch.title, JSON.stringify(after.format?.tags));
  check('flac artist', t.artist === patch.artist);
  check('flac album', t.album === patch.album);
  check('flac duration kept', Math.abs(Number(after.format.duration) - Number(before.format.duration)) < 0.05,
    `${before.format.duration} -> ${after.format.duration}`);
  check('flac cover present', after.streams.some((s) => s.disposition?.attached_pic === 1));
  check('flac still decodes as flac', after.streams.some((s) => s.codec_name === 'flac'));
  const own = parseTags(readFileSync(file).buffer.slice(0), null, 'out.flac');
  check('flac own reader', own.title === patch.title && own.artist === patch.artist, own.title);
}

// ---------- WAV ----------
{
  const wav = join(dir, 'base.wav');
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', src, '-c:a', 'pcm_s16le', wav]);
  const before = probe(wav);
  const out = writeTags(readFileSync(wav), 'wav', patch);
  const file = join(dir, 'out.wav');
  writeFileSync(file, out.bytes);
  const after = probe(file);
  check('wav title', after.format?.tags?.title === patch.title, JSON.stringify(after.format?.tags));
  check('wav artist', after.format?.tags?.artist === patch.artist);
  check('wav duration kept', Math.abs(Number(after.format.duration) - Number(before.format.duration)) < 0.05);
  const own = parseTags(readFileSync(file).buffer.slice(0), null, 'out.wav');
  check('wav own reader', own.title === patch.title && own.artist === patch.artist, own.title);
}


// ---------- an edit must not delete the tags it never mentioned ----------
// This is the bug that shipped: FLAC dropped every managed key it was not sent,
// WAV replaced the whole INFO chunk with three fields. Both reported success.
{
  const extra = ['-metadata', 'album_artist=The Album Artist', '-metadata', 'genre=Jazz',
    '-metadata', 'track=5', '-metadata', 'comment=keep me'];

  const flacIn = join(dir, 'extra.flac');
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', src, '-c:a', 'flac', ...extra, flacIn]);
  const flacOut = writeTags(readFileSync(flacIn), 'flac', { title: 'Only The Title' });
  const flacFile = join(dir, 'extra-out.flac');
  writeFileSync(flacFile, flacOut.bytes);
  const f = probe(flacFile).format?.tags || {};
  check('flac edit keeps album artist', (f.album_artist || '').includes('The Album Artist'), JSON.stringify(f));
  check('flac edit keeps genre', (f.genre || '').toLowerCase().includes('jazz'), JSON.stringify(f));
  check('flac edit keeps track number', String(f.track || '').startsWith('5'), JSON.stringify(f));
  check('flac edit keeps comment', (f.comment || '').includes('keep me'), JSON.stringify(f));
  // our writer emits upper-case Vorbis keys, ffmpeg writes lower-case ones, so a
  // file that was edited has both spellings in play
  check('flac edit sets the title', (f.title || f.TITLE) === 'Only The Title', JSON.stringify(f));
  check('flac reports nothing removed', (flacOut.removed || []).length === 0, JSON.stringify(flacOut.removed));

  const wavIn = join(dir, 'extra.wav');
  execFileSync('ffmpeg', ['-v', 'error', '-y', '-i', src, '-c:a', 'pcm_s16le', ...extra, wavIn]);
  const wavOut = writeTags(readFileSync(wavIn), 'wav', { title: 'Only The Title' });
  const wavFile = join(dir, 'extra-out.wav');
  writeFileSync(wavFile, wavOut.bytes);
  const w = probe(wavFile).format?.tags || {};
  check('wav edit keeps genre', (w.genre || '').toLowerCase().includes('jazz'), JSON.stringify(w));
  check('wav edit keeps comment', (w.comment || '').includes('keep me'), JSON.stringify(w));
  check('wav edit keeps track number', String(w.track || '').startsWith('5'), JSON.stringify(w));
  check('wav edit sets the title', (w.title || w.TITLE) === 'Only The Title', JSON.stringify(w));

  // clearing a field the patch does name is a removal, and must be reported
  const cleared = writeTags(readFileSync(flacIn), 'flac', { title: 'Only The Title', genre: '' });
  const clearedFile = join(dir, 'cleared.flac');
  writeFileSync(clearedFile, cleared.bytes);
  const c = probe(clearedFile).format?.tags || {};
  check('flac clearing genre removes only genre', !c.genre && (c.album_artist || '').includes('The Album Artist'), JSON.stringify(c));
  check('flac reports the removal', (cleared.removed || []).includes('GENRE'), JSON.stringify(cleared.removed));
}

// ---------- refused formats say why ----------
{
  for (const ext of ['m4a', 'ogg', 'opus', 'wma']) {
    const cap = canWrite(ext);
    check(`${ext} refused`, cap.ok === false && !!cap.note, JSON.stringify(cap));
  }
  let threw = null;
  try { writeTags(new Uint8Array(10), 'm4a', patch); } catch (e) { threw = e; }
  check('m4a throws with a reason', threw && threw.code === 'm4aReadOnly', String(threw && threw.code));
  const wavCap = canWrite('wav');
  check('wav says cover is not possible', wavCap.cover === false && wavCap.note === 'coverNotInWav');
}

console.log(bad ? `${bad} tag writer checks failed` : 'tag writer: all checks passed');
process.exit(bad ? 1 : 0);
