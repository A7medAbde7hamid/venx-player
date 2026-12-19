// Word timing is the whole difference between a lyric screen and karaoke, so it
// is parsed and counted by pure functions that can be checked against a made-up
// line rather than trusted on a real song.
import { parseLrc, parseWords, sungWords } from '../../js/lyrics.js';

let pass = 0, fail = 0;
const ok = (name, cond, got) => { if (cond) pass++; else { fail++; console.log('FAIL', name, got === undefined ? '' : JSON.stringify(got)); } };

const enhanced = '[00:10.00]<00:10.00>Night <00:10.60>bus <00:11.20>empty <00:11.80>seats\n[00:14.00]<00:14.00>The <00:14.40>city <00:14.80>breathing';
const rec = parseLrc(enhanced);
ok('two lines are read', rec.lines.length === 2, rec.lines.length);
ok('word timing is noticed', rec.wordLevel === true, rec.wordLevel);
ok('the line keeps its readable text', rec.lines[0].text === 'Night bus empty seats', rec.lines[0].text);
ok('each word keeps its own time', rec.lines[0].words.map((w) => w.t).join(',') === '10,10.6,11.2,11.8', rec.lines[0].words.map((w) => w.t));
ok('the words read as the line did', rec.lines[0].words.map((w) => w.text.trim()).join(' ') === 'Night bus empty seats', rec.lines[0].words.map((w) => w.text));

const plainLrc = '[00:10.00]Night bus empty seats\n[00:14.00]The city breathing';
const plain = parseLrc(plainLrc);
ok('a plain file has no word timing', plain.wordLevel === false, plain.wordLevel);
ok('a plain line has no words', !plain.lines[0].words, plain.lines[0]);
ok('a plain line still reads', plain.lines[0].text === 'Night bus empty seats', plain.lines[0].text);

const words = rec.lines[0].words;
ok('nothing is sung before the line starts', sungWords(words, 9.5) === 0, sungWords(words, 9.5));
ok('the first word at its own time', sungWords(words, 10.0) === 1, sungWords(words, 10.0));
ok('halfway through the line', sungWords(words, 11.2) === 3, sungWords(words, 11.2));
ok('the whole line after its last word', sungWords(words, 99) === 4, sungWords(words, 99));
ok('a line with no words sings nothing', sungWords([], 12) === 0 && sungWords(null, 12) === 0, sungWords([], 12));
ok('parseWords on a plain body is empty', parseWords('just words').length === 0);

console.log(`${pass} checks, ${fail} failed`);
process.exit(fail ? 1 : 0);
