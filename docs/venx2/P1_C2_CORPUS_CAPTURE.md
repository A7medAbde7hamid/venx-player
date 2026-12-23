# P1 · C2 — THE PARITY CORPUS, CAPTURED

**Document 16 · P1-C2 deliverable**
Captured 23 December 2026 against `venx` main `824e4d8` (383 commits), the old web build, in a headless browser
Six corpus files, 101 cases at 23 December (a snapshot - the corpus grows in P2), reproducible: two consecutive runs are byte-identical apart from the capture timestamp
Closes P1-C2 for the behaviour the old web build can reach. Device behaviour is not in this corpus and cannot be.

---

## 1. What this is

`P1_W0_BEHAVIOUR_SPEC.md` says what the product must do. This document and the six files beside it record what the old application **actually does** on the same inputs, so that "the new one behaves like the old one" stops being an opinion.

The corpus is data, not a test suite: each case records the input and the observed output. The runner that compares it against the new Kotlin core is P1-C3 work. Nothing in this document is a claim that the new implementation exists.

**Surface, stated once and not again:** every case here was captured on the **web build**, with the media element replaced by a stub. The old application's real target is Android with Media3 behind a bridge, and on that path several of these behaviours differ (see §4, CAP-01). A corpus case that names a defect on the web path is not evidence about the phone.

---

## 2. The harness

| Part | What it is |
|---|---|
| `serve.mjs` | Serves the old build and the driver modules over localhost, because ES modules do not load from `file://` |
| `cdp.mjs` | Drives headless Chrome over the DevTools protocol with node's own `WebSocket`. No dependencies, no Playwright |
| `driver/stub-audio.mjs` | Replaces `document.getElementById('audio')` with an element that fires `timeupdate` and `ended` on command, and seeds `Math.random` so a shuffled order can be replayed |
| `driver/run.mjs` | Imports the app's own modules from the running page, performs each case's operations, records the state after every step |
| `capture.mjs` | Runs the whole thing and writes the six files |

**Why the page and not node.** The modules import cleanly in node (checked: `player.js`, `library.js`, `lyrics.js`, `playlists-import.js`, `playbackrules.js` all load), but the queue and transport cases need the app's event bus, settings and database wired the way the page wires them. The four DOM-free corpora can run in node for the comparison runner; the queue and transport ones need the page.

**Determinism.** Every case is seeded or fixed. Two runs produced identical files apart from the timestamp. The browser profile is created fresh for each run, because the app persists volume, rate and settings: the first capture inherited `volume 0.35, rate 1.5` from a previous run, which is exactly the kind of drift a corpus must not have.

**One harness defect, found and fixed while extending the corpus.** The first version of the queue runner applied `repeat` only on the unshuffled branch, so every shuffle case ran with repeat off and `q-shuffle-repeat-all` was silently testing something else. It was caught because the case's recorded play order did not match the case's name. The fix applies the mode on both branches, and each step of a shuffle case now gets its own derived seed, because a wrap reshuffles and an unseeded wrap makes the case unrepeatable.

**Two harness steps that are deliberate and must be read as such:**
1. A simulated end ages the load clock by 5 s first (`player._trackStartAt`). Without it, the "ended within 1.2 s of a load is not an end" guard would decide every ended case. The case that tests that guard asks for `ageMs: 0` explicitly.
2. Shuffle cases fix the seed and record it. A shuffled order recorded without its seed is not reproducible.

---

## 3. The six corpora

| File | Cases | What a case records |
|---|---|---|
| `queue-sequences.json` | 35 | The ordered list of tracks that played and the state after each step: index, current, playing, queue, shuffle order, order position, and both the element's position and the app's own `_pos` |
| `transport-cases.json` | 1 sequence, 14 steps | Playing, position, duration, volume, mute, rate and current track after each transport operation |
| `search-queries.json` | 25 | Row count and the first ten row keys for 25 queries against a 20-track library built to exercise Arabic variants, case, multi-token and prefix scoring |
| `library-cases.json` | 20 | Resulting order and counts for six sort keys in both directions, plus folders, albums, artists, favourites, recently added, recently played and duplicate groups |
| `playlist-ops.json` | 10 | The entry order after add, duplicate add, reorder, remove and delete; and the matching verdict for nine import texts (m3u, m3u8, pls, xspf, pasted labels, typos, a missing track, an Arabic variant, duplicates) |
| `lyrics-timing.json` | 10 | Parsed lines and times for ten LRC inputs, the highlighted line index at 51 sampled timestamps, the effect of an offset, and word-level counts |

Two captures are worth reading before anything else, because they settle arguments the documents have been having:

- **Shuffle.** With seed 7 on eight rows, the order is `2,6,1,4,3,5,7,0`: the tapped row first, the rest covering every row once. Seven `next` presses play all eight and stop. This is the behaviour the new core must reproduce, and it is now a recorded sequence rather than a description.
- **De-duplication on add.** Adding `t1` a second time leaves the playlist unchanged. The W0 spec's rule matches what the old app does.

---

## 4. Findings the capture produced

Each of these is observed, not theorised. Each needs a disposition: carried deliberately, or changed with a reason. None of them is in the audit ledger (`REMEDIATION_REPORT.md`), so none of them has a VX id, and none is given one here.

### CAP-01 — the web build never advances when a track ends

**Observed:** `q-ended-mid-queue`. A queue of eight, playing row 2. The element reports `timeupdate` at its duration and then `ended`. The app stays on row 2, `playing: true`, and nothing else plays. Same result for `q-repeat-one-ended` (repeat-one does not replay) and `q-ended-twice`.

**Why:** `onEnded` asks `endIsReal({ pos: player._pos, dur: player._dur, … })`. On the web path `player._pos` is never advanced: it is written only by the native progress callback (`player.js:170`), by a seek (`:1063`) and zeroed on load. The recorded state shows the gap directly: the element at `182`, the app's own position at `0`. So every real end on the web path fails the "did it reach the end" test and is discarded as a transient.

**Reach:** the web target only. On Android the position comes from the service, so the guard has a real number to test.

**Why it matters for 2.0:** F-44 and F-48 put the product on the web. A web build that cannot advance on its own is not parity, it is a player that stops at the end of every song. This is the single most load-bearing finding of the capture.

### CAP-02 — an hour-format LRC timestamp is silently misread

**Observed:** `ly-hours-format`. `[1:02:03]Hour format` parses to **62.03 s**, not 3723 s. The parser's pattern is minutes:seconds with an optional fraction, so the third group is read as a fraction of a second: `.03`.

**Effect:** a lyric file that uses `h:mm:ss` puts its lines in the wrong place, without an error. The new parser must either support the format or reject the line; silently misplacing it is the one option that must not survive.

### CAP-03 — `next` always starts playback, even from a pause

**Observed:** `tr-sequence`, last step. Paused at 0 s, `next` pressed: the next track loads and `playing: true`.

**This may be intended.** A skip is a request to hear the next track. It is recorded so the new core matches it deliberately rather than by accident, and so a reviewer who thinks a skip should stay paused can say so.

### CAP-04 — at the end of the queue, the app still says it is playing

**Observed:** `q-ended-last-no-duration`, and the same shape in any case where the queue ends. The element is paused by the end itself; the app's `pause()` then calls `element.pause()` on an already-paused element, which fires no `pause` event, so `player.playing` stays `true`.

**Effect:** a transport button that shows "pause" when nothing is playing. Cosmetic, on the web path, at the end of a queue. It is recorded because the new implementation should not reproduce it and the corpus needs the case to assert the difference.

### CAP-05 — duplicate LRC timestamps keep the first line, silently

**Observed:** `ly-duplicate-stamp`. Two lines at `[00:10.00]` produce one line: the first. The second is dropped by a 0.01 s de-duplication.

**Note:** this is reasonable, but it is a decision, and W0 does not state it. It is now stated.

### CAP-06 — the playlist matcher's floor is unforgiving of transpositions

**Observed:** `pl-fuzzy`. `Adele - Helloo` matches at 86 % (`fuzzy 86%`); `Beatles - Come Togehter` scores below the 72 % floor and is reported **missing**, although the track is in the library and a person would match it instantly.

**Effect:** an imported playlist from another player, with the usual typos in its labels, silently loses rows. The new product may keep this (a wrong match is worse than a miss) but it must say so, and the report of what did not match has to be visible to the user.

### CAP-07 — search has no cross-track OR

**Observed:** `sq-24`. The query `boxer water` returns 0 rows, although `The Boxer` and `Bridge Over Troubled Water` are both in the library. Every token must appear in the same track's haystack.

**Effect:** this is ordinary AND behaviour and is probably right. Recorded because a user typing two words that belong to two different songs gets an empty screen, and the new search surface should say "no results" rather than look broken.

### CAP-08 — a sort with equal keys is stable, and case-insensitive

**Observed:** `lb-sort-title-asc`. `Zebra` and `zebra` sort together, in library order; `1` and `2` sort before `apple`; `Écoute` sorts with the Es. The collator is `sensitivity: base, numeric: true`.

**Effect:** none for correctness, but the new core must use the same collation or the corpus will diverge on every accented or numeric title. This is the case that will catch a naive `String.compareTo`.

### CAP-09 — removing the row that is playing leaves the index one row past it

**Observed:** `q-remove-current`. Queue of eight, playing row 2. Remove row 2: the queue becomes seven rows without that track, the track keeps playing, and `index` is 2, which is now the *next* track. Pressing next plays row 4 and row 3 is skipped. Removing a row **before** the current one (`q-remove-before-current`) adjusts the index correctly.

**Effect:** a user who clears the track they are hearing from the queue loses the next track as well, one press later.

**Recommendation: change.** Either stop the removed track, or keep it playing and hold the index on the row that followed it, so next plays that row.

### CAP-10 — repeat-all with shuffle replays the track that just finished

**Observed:** `q-shuffle-repeat-all`. Order `2,6,1,4,3,5,7,0`. After the eighth row, repeat-all rebuilds the order and plays `t0` again before any other row, because the rebuild puts the current row first and the current row is the one that just ended.

**Effect:** at the end of every shuffled pass, one track plays twice in a row.

**Recommendation: change.** The rebuilt order should not begin with the row that just played.

### CAP-11 — a track shorter than 1.2 seconds cannot advance the queue

**Observed:** `q-short-track-ended`. Row 2 is one second long; it ends 0.8 s after it loaded. The app ignores the end and stays on that row: `played=t2`, nothing follows. The guard at `player.js:1025` discards any end that arrives within 1200 ms of a load, and on the web path nothing else moves the queue.

**Effect:** a one-second sting, a voice note or a broken file stops playback dead on the web. On Android the engine's own item change covers the same moment, so it shows only where the page owns the transition.

**Decided (A-26, rule 9):** the end rule never reads a clock. A real end advances whatever the track's length, and only the same track reporting twice may be suppressed.

### CAP-12 — a row added while shuffled never plays

**Observed:** `q-insert-under-shuffle`. Shuffle on, order `2,6,1,4,3,5,7,0`. A row is inserted after the current one; the queue becomes `…t2,t20,t3…` but the permutation is untouched, so two presses of next play `t5` then `t1` and `t20` is never reached until a new permutation is built.

**Decided (A-26, rule 6):** an inserted row joins the permutation at the position after the current row, so it plays in its turn.

---

## 5. What the corpus cannot cover

Per `P1_W0_BEHAVIOUR_SPEC.md` §4, and unchanged: native playback, the notification and its buttons, Bluetooth and audio focus, the widget, cast, Wi-Fi transfer, background continuation, and anything that needs a phone. Those are device behaviours with device criteria, and the reference device is the Samsung Galaxy A23. A corpus that claimed them would be lying in JSON.

---

## 6. Status

| | |
|---|---|
| **P1-C2** | Met for the web-reachable behaviour: six corpora, 101 cases at 23 December, reproducible, harness committed beside them |
| **Not met, and not claimed** | The device half. It needs the A23 |
| **Next** | P1-C3: the comparison runner against the new core, and the contract tests. The eight findings above become the first assertions it makes |
| **Decided 23 Dec** | CAP-01, CAP-02, CAP-04, CAP-09, CAP-10, CAP-11 and CAP-12 change; CAP-03, CAP-05, CAP-06, CAP-07 and CAP-08 are carried and recorded as carried with the case that shows each. Recorded as A-17 to A-20 and A-26 in `DECISIONS_LOG.md`, with no VX id invented for any of them |

---

## 7. Re-running it

```
node capture.mjs          # writes out/*.json
bash check_stable.sh      # runs it twice and diffs, ignoring the timestamp
```

Requires `google-chrome` and node 22 or later. No packages, no network, no phone.
