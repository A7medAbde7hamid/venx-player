// The two numbers that decide whether normalisation helps or hurts: what a
// track measures, and how much gain that earns. Both are pure, so both can be
// checked against tones whose level is known exactly.
import { gainFor, rmsDbFromPcm16, TARGET_DB } from '../../js/loudness.js';

let pass = 0, fail = 0;
const ok = (name, cond, got) => { if (cond) pass++; else { fail++; console.log('FAIL', name, got === undefined ? '' : JSON.stringify(got)); } };

// a sine at a known peak: RMS is peak/sqrt(2)
const tone = (peak, n = 4800, rate = 48000) => {
  const arr = new Int16Array(n);
  for (let i = 0; i < n; i++) arr[i] = Math.round(Math.sin((2 * Math.PI * 440 * i) / rate) * peak);
  return [arr];
};
const full = rmsDbFromPcm16(tone(32767), 48000);
const half = rmsDbFromPcm16(tone(16384), 48000);
const tenth = rmsDbFromPcm16(tone(3277), 48000);
ok('a full-scale sine measures -3 dBFS', Math.abs(full - (-3.0)) < 0.15, full);
ok('half scale is 6 dB quieter', Math.abs((half - full) - (-6.0)) < 0.15, half);
ok('a tenth of full scale is 20 dB quieter', Math.abs((tenth - full) - (-20.0)) < 0.15, tenth);
ok('silence has no level', rmsDbFromPcm16([new Int16Array(100)], 48000) === null);
ok('empty input is not a crash', rmsDbFromPcm16([], 48000) === null);

// the gain that brings a measurement to the target, clamped both ways
ok('a track at the target gets no gain', gainFor(TARGET_DB) === 0, gainFor(TARGET_DB));
ok('a quiet track is lifted', gainFor(-24) === 8, gainFor(-24));
ok('a very quiet track is not lifted past the cap', gainFor(-40) === 8, gainFor(-40));
ok('a loud track is pulled down', gainFor(-3) === -11, gainFor(-3));
ok('a crushed track is not pulled down past the cap', gainFor(0) === -12, gainFor(0));
ok('a nonsense measurement changes nothing', gainFor(NaN) === 0 && gainFor(null) === 0, gainFor(NaN));
ok('the gain is rounded to a tenth', gainFor(-13.04) === -1, gainFor(-13.04));

console.log(`${pass} checks, ${fail} failed`);
process.exit(fail ? 1 : 0);
