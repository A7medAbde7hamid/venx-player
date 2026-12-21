import test from 'node:test';
import assert from 'node:assert/strict';

// catalog.js reads the browser at import time (native.available() looks for window),
// so the two globals it touches exist before the module is loaded.
globalThis.window = globalThis;
globalThis.localStorage = { _d: {}, getItem(k) { return this._d[k] ?? null; }, setItem(k, v) { this._d[k] = v; }, removeItem(k) { delete this._d[k]; } };
const { audioMimeOk, parseLength, librivoxChapters } = await import('../../js/catalog.js');

// Commons calls OGG audio application/ogg. A gate that only accepted audio/* looked
// like a working filter and was in fact why the whole source returned nothing.
test('the audio gate accepts what Commons and the Archive actually send', () => {
  for (const m of ['audio/mpeg', 'audio/wav', 'audio/midi', 'audio/flac', 'application/ogg',
    'application/x-ogg', 'application/x-flac', 'AUDIO/MPEG']) {
    assert.ok(audioMimeOk(m), m);
  }
  for (const m of ['image/jpeg', 'video/ogg', 'video/mp4', 'application/pdf', '', null, undefined]) {
    assert.ok(!audioMimeOk(m), String(m));
  }
});

// The Archive reports a chapter's length either in seconds or as mm:ss, and a row
// with a wrong duration shows the wrong time under the title.
test('chapter lengths parse from both shapes the Archive uses', () => {
  assert.equal(parseLength('18:52'), 1132);
  assert.equal(parseLength('1:00:05'), 3605);
  assert.equal(parseLength('1133.07'), 1133);
  assert.equal(parseLength(865), 865);
  assert.equal(parseLength(''), 0);
  assert.equal(parseLength(null), 0);
});

const FILES = [
  { name: 'book_01_austen.mp3', title: 'Chapter 1', length: '18:52' },
  { name: 'book_01_austen_64kb.mp3', title: 'Chapter 1', length: '18:52' },
  { name: 'book_02_austen.mp3', title: 'Chapter 2', length: '900.5' },
  { name: 'book_02_austen_64kb.mp3', title: 'Chapter 2', length: '900.5' },
  { name: 'book_03_austen_64kb.mp3', title: 'Chapter 3', length: '601' },
  { name: 'book.pdf', title: 'not audio' },
  { name: 'book_meta.xml', source: 'metadata' },
];

test('one row per chapter, at the smaller encoding, capped by the limit', () => {
  const rows = librivoxChapters('pride_librivox', 'Pride and Prejudice', 'Jane Austen', FILES, 3);
  assert.equal(rows.length, 3);
  assert.deepEqual(rows.map((r) => r.title), ['Chapter 1', 'Chapter 2', 'Chapter 3']);
  for (const r of rows) {
    assert.ok(r.url.startsWith('https://archive.org/download/pride_librivox/'), r.url);
    assert.ok(r.url.includes('_64kb'), 'the smaller file is the one to stream: ' + r.url);
    assert.equal(r.source, 'librivox');
    assert.equal(r.full, true);
    assert.equal(r.spoken, true);
    assert.equal(r.artist, 'Pride and Prejudice');
    assert.equal(r.album, 'Jane Austen');
    assert.equal(r.license, 'Public domain');
  }
  assert.equal(rows[0].seconds, 1132);
  assert.equal(rows[2].seconds, 601);
});

test('a book published only at full size is still listed, and nothing else is', () => {
  const rows = librivoxChapters('x', 'Book', 'Author', [
    { name: 'a.mp3', title: 'One', length: '10' },
    { name: 'b.mp3', title: 'Two', length: '20' },
    { name: 'c.flac' },
  ], 5);
  assert.deepEqual(rows.map((r) => r.title), ['One', 'Two']);
});

test('a chapter with no title in the metadata is named from its file', () => {
  const rows = librivoxChapters('x', 'Book', '', [{ name: 'the_first_part.mp3', length: '5' }], 1);
  assert.equal(rows[0].title, 'the_first_part');
  assert.equal(rows[0].album, '');
});
