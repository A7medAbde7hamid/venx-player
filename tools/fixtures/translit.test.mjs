import test from 'node:test';
import assert from 'node:assert/strict';

const { hasArabic, latinForms } = await import('../../js/catalog.js');

// The Archive's older records carry transliterated names: "om kalthoum" finds a record and
// "أم كلثوم" finds nothing. The second attempt is a guess in the other script, and these
// tests hold what it is allowed to be: a known name first, a letter-by-letter spelling
// after it, never the query repeated back.

test('Arabic is recognised, Latin is not', () => {
  assert.equal(hasArabic('أم كلثوم'), true);
  assert.equal(hasArabic('amr diab'), false);
  assert.equal(hasArabic(''), false);
});

test('a known name gives the spelling the Archive actually uses', () => {
  const forms = latinForms('أم كلثوم');
  assert.equal(forms[0], 'om kalthoum', 'the known spelling comes first');
  assert.ok(forms.length >= 1);
  assert.equal(latinForms('فيروز')[0], 'fairuz');
});

test('an unknown name falls back to a letter-by-letter spelling', () => {
  const forms = latinForms('نجوم');
  assert.ok(forms.length >= 1);
  assert.ok(forms.every((f) => !/[\u0600-\u06FF]/.test(f)), 'nothing Arabic survives');
  assert.ok(forms.every((f) => f.trim().length > 0));
});

test('the query itself is never returned as a form', () => {
  assert.ok(!latinForms('فيروز').includes('فيروز'));
});

test('an empty query asks for nothing', () => {
  assert.deepEqual(latinForms(''), []);
  assert.deepEqual(latinForms('   '), []);
});
