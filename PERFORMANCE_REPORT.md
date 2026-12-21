# Performance report

Measured on this machine, in this run, on the build named. Where a number is not
available, the row says so rather than borrowing one from elsewhere.

## PRF-02 - the chunked hand-off

`tools/measure-prf.mjs` runs the real `chunksOf` and simulates one bridge round trip at 30ms,
sequentially (the shipped shape) and pipelined with a window of four:

| rows | sequential | pipelined |
|---|---|---|
| 400 | 1 call, 30ms | 1 call, 30ms |
| 880 | 3 calls, 91ms | 3 calls, 30ms |
| 3000 | 8 calls, 242ms | 8 calls, 60ms |
| 20000 | 50 calls, 1507ms | 50 calls, 392ms |

**Status: measured, not changed.** The batches are appended in the order they arrive, and
the cursor accounting that keeps the queue correct depends on that order; a pipelined
hand-off would need the service to order arrivals by sequence, which is a change to the
ownership rules rather than a performance tweak. The cost is real and now written down:
1.5s of bridge time for a 20,000-row queue, behind the sound, not in front of it.

## PRF-03 - boot

Headless Chrome on this machine, the app served locally, one cold load, no stored library:

- DOMInteractive 158ms
- first contentful paint 176ms
- DOMContentLoaded 261ms

The earlier figure of 411-439ms was taken at 0.2.250/0.2.255 on a different machine state.
**Status: measured, no regression shown.** One run; it is a number to compare against, not a
guarantee.

## PRF-01 - the refresh path

Not measured. It needs a library on a real phone and the same run twice; this environment
has neither. **Status: not measured, open.**

## What the queue path costs now

Every bridge call in the queue path has a deadline, and the deadlines are the only place
that adds latency: a call that answers in time pays nothing, a call that does not is cut at
2.5s (the seed at 150ms) instead of hanging for the session.
