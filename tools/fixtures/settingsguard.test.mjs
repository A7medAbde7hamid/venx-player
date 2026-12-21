import test from 'node:test';
import assert from 'node:assert/strict';

const { settingsHash, settingsFromRow } = await import('../../js/settingsguard.js');

// DAT-02: settings are one row. A damaged row used to read as "no preferences", which is
// indistinguishable from a fresh install, so a bad write silently reset the app. The row
// now carries a checksum and there is a copy of the last good one.

test('a good row is read back as it was written', () => {
  const v = { theme: 'porcelain', lang: 'ar', crossfade: 3 };
  const row = { k: 'settings', v, h: settingsHash(v) };
  assert.deepEqual(settingsFromRow(row), v);
});

test('a damaged row is refused instead of being read as a fresh install', () => {
  const v = { theme: 'porcelain', lang: 'ar' };
  const row = { k: 'settings', v: { ...v, theme: 'ink' }, h: settingsHash(v) };
  assert.equal(settingsFromRow(row), null);
});

test('a row written before the checksum existed still works', () => {
  const v = { theme: 'dune', lang: 'en' };
  assert.deepEqual(settingsFromRow({ k: 'settings', v }), v);
});

test('a row with no settings at all is refused', () => {
  assert.equal(settingsFromRow(null), null);
  assert.equal(settingsFromRow({ k: 'settings' }), null);
  assert.equal(settingsFromRow({ k: 'settings', v: 'oops' }), null);
  assert.equal(settingsFromRow({ k: 'settings', v: [] }), null);
});

test('the checksum notices a changed value, not just a missing one', () => {
  assert.notEqual(settingsHash({ a: 1 }), settingsHash({ a: 2 }));
  // It is computed over the serialised object, so it is stable for the same object and
  // sensitive to key order. That is fine here: the hash is always taken from the very
  // object that is written, and reads rebuild the same shape from DEFAULTS.
  assert.equal(settingsHash({ a: 1, b: 2 }), settingsHash({ a: 1, b: 2 }));
  assert.equal(settingsHash({ a: 1 }), settingsHash({ a: 1 }));
});
