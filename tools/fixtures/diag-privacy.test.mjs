import test from 'node:test';
import assert from 'node:assert/strict';

// What a diagnostic may carry. The samples below are made up - contact-like names,
// a phone number and recording-folder shapes - and none of them may survive into a
// log entry, because a log is read off a screenshot or pasted into a report.
globalThis.localStorage = {
  _d: {},
  getItem(k) { return this._d[k] ?? null; },
  setItem(k, v) { this._d[k] = v; },
  removeItem(k) { delete this._d[k]; },
};

const { log, entries, safeText } = await import('../../js/diag.js');

test('a recording file name does not survive', () => {
  const out = safeText('Call with Sample Contact 01000000000.m4a could not be opened');
  assert.ok(!out.includes('Sample Contact'), out);
  assert.ok(!out.includes('01000000000'), out);
  assert.ok(out.includes('[file]'), out);
});

test('a content uri and a storage path become placeholders', () => {
  assert.equal(safeText('content://media/external/audio/media/1234'), '[path]');
  assert.ok(!safeText('/storage/emulated/0/Recordings/Sample Name/x.m4a').includes('Sample Name'));
  assert.ok(safeText('/storage/emulated/0/Music/a.mp3').includes('[path]'));
});

test('an error sentence keeps its meaning', () => {
  const out = safeText('Unsupported format: /storage/emulated/0/Voice/x.m4a');
  assert.ok(out.startsWith('Unsupported format:'), out);
  assert.ok(!out.includes('Voice'), out);
});

test('private fields are dropped from a log entry and counts are kept', () => {
  log('playback', {
    action: 'queue-push', ok: true, sent: 12, got: 1,
    track: 'Sample Song Title', uri: 'content://media/external/audio/media/9',
    message: 'failed on /storage/emulated/0/Recordings/Sample Contact.m4a',
  });
  const [e] = entries('playback');
  assert.equal(e.action, 'queue-push');
  assert.equal(e.sent, 12);
  assert.equal(e.got, 1);
  assert.ok(!('track' in e), 'a track title must not be stored');
  assert.ok(!('uri' in e), 'a uri must not be stored');
  assert.ok(!JSON.stringify(e).includes('Sample'), JSON.stringify(e));
  assert.ok(!JSON.stringify(e).includes('01000000000'));
});
