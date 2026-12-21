// PRF-02: what the chunked hand-off costs in round trips, and what it would cost pipelined.
// Measured, not estimated: the same 30ms simulated round trip for both shapes.
import { chunksOf } from '../js/continuation.js';

const ROUND_TRIP_MS = 30;
const rows = (n) => Array.from({ length: n }, (_, i) => i);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function sequential(total, chunk = 400) {
  const batches = chunksOf(rows(total), chunk);
  const t0 = performance.now();
  for (const b of batches) await sleep(ROUND_TRIP_MS);      // one bridge call per batch
  return { calls: batches.length, ms: Math.round(performance.now() - t0) };
}

async function pipelined(total, chunk = 400, window = 4) {
  const batches = chunksOf(rows(total), chunk);
  const t0 = performance.now();
  for (let i = 0; i < batches.length; i += window) {
    await Promise.all(batches.slice(i, i + window).map(() => sleep(ROUND_TRIP_MS)));
  }
  return { calls: batches.length, ms: Math.round(performance.now() - t0) };
}

for (const total of [400, 880, 3000, 20000]) {
  const s = await sequential(total);
  const p = await pipelined(total);
  console.log(`${String(total).padStart(5)} rows: sequential ${s.calls} calls ${s.ms}ms | pipelined ${p.calls} calls ${p.ms}ms`);
}
