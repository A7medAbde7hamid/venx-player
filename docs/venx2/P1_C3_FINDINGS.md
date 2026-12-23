# P1-C3 — two findings handed to P1-C5

**Document 18 · P1-C3 findings, handed to P1-C5**

Both came out of `CorpusModelTest` while making it read every recorded field.
Neither is fixed here: the first is a question for the queue machine and the
second is a deliberate difference from the old application. They are recorded
with the case that shows them so the decision is made with the evidence in view.

## 1. A recorded order can outlive the queue it described

Case `q-remove-before-current`, step `remove(0)`: the queue holds **7** rows and
the recorded `order` still names **8** (`[0,1,2,3,4,5,6,7]`).

Case `q-remove-current`, step `remove(2)`: same shape, queue 7, order 8.

Case `q-clear`, step `clear`: the queue is **empty** and the order is still the
old 8-row permutation.

So in the old application the playback order was not re-derived when the queue
shrank. The model can hold this state — `PlaybackOrder` requires unique rows, not
rows inside the queue — and `CorpusModelTest` therefore does **not** assert
`order ⊆ queue`. What the new queue machine does about it is P1-C5's decision:
keep the order and repair lazily, or rebuild it on every mutation. Recording it
here is what stops that decision being made by accident.

**Status at 6ddc064.** The queue machine cannot reach this state yet: `QueueTransition` has twelve members at `6ddc064` and none of them removes or clears a row, so the play order can only be replaced, never shrunk. The finding is live the moment a removal transition lands, and the specification (`P1_QUEUE_STATE_MACHINE.md`, Document 19) has no removal rule to decide it with: its rules cover restore, next, previous, controller policy, order ownership, insert, repeat, top-up, track end, shuffle and the queue sheet, and nothing else. The same holds for the second finding below - with no removal transition, neither has been decided in code, so both are decisions waiting for the transition rather than for a test.

## 2. `q-remove-current` reports the removed track as still current

Step `remove(2)` of `q-remove-current` records:

```
index   2
queue   [t0, t1, t3, t4, t5, t6, t7]
current t2          <- the track that was just removed
playing true
```

`QueueState` derives `current` from `queue[index]`, which here is `t3`, so the
model **cannot** express the recorded state. That is deliberate: the removed
track is not playing, and a state type that can say it is would let the defect
back in. `CorpusModelTest` asserts the divergence is exactly this one case, so a
second divergence appearing anywhere in the corpus fails the test rather than
passing unnoticed.

The parity rule for the rebuild is product parity, not code parity, so C5 should
advance to the row that now occupies the index rather than reproduce this.

## 3. Word-level lyrics timing is not exercised

The corpus records one timestamp per line and no per-word times: the `words`
block carries a time, a `sung` index and the words of the line, so
`LyricWord.at` is proved to hold a line time and nothing more. Per-word timing
is real behaviour in the old app and is P4 work; until then `LyricWord` is
touched by the corpus rather than proved by it, and this note is what says so
instead of a test that looks like coverage.
