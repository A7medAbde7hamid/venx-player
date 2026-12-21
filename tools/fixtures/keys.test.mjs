import test from 'node:test';
import assert from 'node:assert/strict';

// Every string the new surfaces use has to exist in both languages: a missing key is a
// blank button, and that has taken a whole screen down before.
globalThis.localStorage = { _d: {}, getItem(k) { return this._d[k] ?? null; }, setItem(k, v) { this._d[k] = v; }, removeItem(k) { delete this._d[k]; } };
const { __STR: STR } = await import('../../js/i18n.js');

const USED = ['missingBadge', 'missingRescan', 'clearQueue', 'queueCleared', 'missingRowBody',
  'missingRowAsk', 'diagLibraryCount', 'queueTailFailed', 'lyrOffline'];

test('every new string exists in both languages', () => {
  for (const key of USED) {
    assert.ok(STR.en[key], 'english: ' + key);
    assert.ok(STR.ar[key], 'arabic: ' + key);
    assert.notEqual(STR.en[key], STR.ar[key], 'not a copy of the English: ' + key);
  }
});
