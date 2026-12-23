# VENX 2.0 — TESTING STRATEGY

**Document 8 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: test layers, fixtures, the parity corpus, the device matrix, CI gates, measurement procedures, and what each layer cannot prove. Thresholds live in `ACCEPTANCE_CRITERIA.md`; requirements live in `FINAL_SRS.md`.

---

## 1. What testing here can and cannot prove

The current application has 97 node tests and 60 JVM test methods. The node suite was run for this revision and 97 of 97 pass. The JVM suite was counted from the tree, not run: 9 files under `android/app/src/test`, 59 project methods plus the Capacitor template's `assertEquals(4, 2 + 2)`, which is one of the 60. This environment has no JDK, so its green state is the application's own claim and is marked that way in canon. That is a real asset and it is also the reason to be careful: **passing tests have coexisted with a queue that was dead for 80 builds**, because nothing tested the seam between the page and the native layer, and nothing ran on a device.

This strategy is built around that lesson:

| Layer | Proves | Cannot prove |
|---|---|---|
| **Unit (JVM)** | Rules: queue order, shuffle, repeat, position maths, lyric timing, catalogue mapping | That the platform honours the rules |
| **Integration (database)** | Constraints, cascades, migrations, import transactions | That the UI calls the repository correctly |
| **Parity corpus** | The new core makes the same decisions as the old app on the same inputs | That either is *right*; parity preserves behaviour, including bad behaviour |
| **Device matrix** | Real playback, notification, Bluetooth, background, battery, permissions | Nothing beyond the devices tested |
| **Manual passes** | RTL, focus order, screen reader, visual parity | Repeatability |

**No layer alone is a release gate.** The gate requires the layers together, and it requires the evidence to be attached to the criterion.

---

## 2. Layer 1 — Unit tests (JVM)

| Area | What is asserted | Count target |
|---|---|---|
| Queue | set/next/previous/jump, repeat off/all/one, shuffle covers all before repeating, stale generation ignored | ~40 |
| Position | ms conversion, seek clamp, resume position | ~15 |
| Lyrics | LRC parse, offset, current-line at a timestamp | ~12 |
| Catalogue | response mapping per source, `VenxResult` mapping, timeout, busy → retryable failure | ~30 |
| Import | matching rules, duplicate handling, unmatched reporting | ~20 |
| Data | repository contracts (shared with the web implementation) | ~25 |

**Not all 60 are evidence.** Twelve of them test `NativeQueue`, a pure-Java class that the built app never calls: its decision table was superseded by the media stack's own repeat modes, and the tests describe an intention rather than shipped behaviour. Those twelve are read as a *proposal*, not a specification, and each rule they contain is checked against the corpus before it is carried. The other 47 describe behaviour the app had. The **60 existing JVM tests are read as a specification**, not ported: their assertions describe behaviour the old app had, and each one is re-expressed as a new test against new code. Nothing from the old test files is copied (INV-13). The P0 harness keeps the slots; the porting premise is gone.

**Two different sixties.** The 60 above are the old application's `@Test` methods. P0's harness also has 60 slots in `testing/jvm`, and those assert nothing yet (P0_FOUNDATIONS.md §8): their green state proves the harness runs. Neither number is evidence about the other, and a gate that says "60 tests green" has to say which 60 it means.

---

## 3. Layer 2 — Integration tests (database)

Run against a real SQLite file, not a mock:

- Every constraint in `DATABASE_SPEC.md` §4 has a test that attempts the invalid state and expects a refusal (INV-D2, INV-D5, INV-D6, INV-D7, INV-D8).
- Position density (INV-D3) is property-tested over 1,000 random reorder sequences, asserting a dense 0…n−1 result after each.
- Migrations run against a checked-in database file from the previous version. **There is no version 2 yet, so this check currently proves that the task runs and nothing more.** The first real proof of migration arrives with the first `.sqm`, and until then nothing may be reported as migration coverage.
- The import runs as one transaction: a kill at five different points leaves the database unchanged (NFR-11).
- `track_fts` agrees with `track` in content, not in count (INV-D6): the index's integrity check accepts a clean index and refuses one desynced behind the triggers' back, and the refusal is the engine's corruption error rather than any exception; twenty invented tokens each resolve to their own track and only their own through the production query; and two real Arabic phrases sharing a word return both tracks while a word that appears nowhere returns nothing. A row count is deliberately not the check, because two rows can swap content and the count stays right, and the integrity check already catches the desync a count would. The production query joins the index to `track`, so a stale index row is hidden from the user rather than surfaced.

---

## 4. Layer 3 — The parity corpus

**This is the layer that would have caught the queue defect.**

The corpus is a set of recorded inputs and the old application's decisions for them:

| Corpus file | Inputs | Recorded decision |
|---|---|---|
| `queue-sequences.json` | 40 recorded sequences of play/next/previous/jump/repeat/shuffle operations | The ordered list of tracks that actually played. **No seed**: the old app's shuffle is `Math.random()` inside `buildShuffleOrder` (`js/player.js`), so determinism is *recorded*, not assumed |
| `search-queries.json` | 60 queries, including Arabic with and without diacritics, partial titles, and the two that were misdiagnosed | Row counts per source, and the control query result |
| `playlist-ops.json` | 25 sequences of add/remove/reorder, including the same track twice | Final entry order |
| `lyrics-timing.json` | 10 LRC files with known timings | The line index at 50 sampled timestamps |
| `import-fixtures/` | 3 export files from the old app, including one malformed | The reconciliation the old app's data implies |

**How the corpus is captured:** from the old application's own behaviour, recorded as data — inputs and observed outputs, never code.

The harness, concretely, because "captured from the old app" was not a method: the old **web build** is loaded in a headless browser, its media element is replaced with a stub that fires `timeupdate` and `ended` on command (the page binds `ended` at `js/player.js:134`), and a script drives the queue operations and records the resulting play order. **No audio, no device, no phone** — which is the only reason the corpus can exist before P5.

**Why it is still trustworthy:** the recorded order is the old app's own decision, produced by its own code path; the stub only replaces the clock and the decoder, not the queue logic. Where a recorded decision is a known defect (the audit's VX findings), the entry is marked `expected-defect` with the finding id, and the new core is allowed to differ **only** there.

**The contract for the web's second implementation.** The corpus runs twice: against `core:playback` in the JVM, and against the web client's `queue.js` in node (`corpus-web`). On top of that, a shared property test drives 1,000 random operation sequences through a deterministic generator implemented identically in Kotlin and JavaScript, and compares the **state after every step**, not just the final order. A divergence fails the build and names the step. Where the old behaviour is a known defect, the corpus entry is marked `expected-defect` with the audit's finding id, and the new core is allowed to differ **only** there, with the difference recorded in the corpus file.

**How it is used:** P2 and onward, every build runs the corpus against the new core and compares. A difference is a red build, not a review comment.

**Why parity and not correctness:** the old app is the only specification of behaviour that exists in practice. Where it was wrong, the audit already says so, and those entries are excluded deliberately rather than silently.

---

## 5. Layer 4 — The device matrix

| Device class | Android | Why it is in the matrix |
|---|---|---|
| Reference phone — **Samsung Galaxy A23** (named by Ahmed, 23 Dec) | The version Ahmed uses | NFR-01…NFR-07 are measured here; it is the reference device, not the only supported one |
| Old supported phone | The oldest version the app supports | Permission flow, storage, low memory |
| Recent phone | One version above the reference | Notification and media session behaviour |

**13 acceptance criteria require a physical device** (marked in `ACCEPTANCE_CRITERIA.md`): background playback, notification, lock screen, Bluetooth and headset, gapless, seek accuracy, resume after process death, system font scale, touch gestures on the seek surfaces, and the library and playlist operations that depend on real storage.

**The build under test is `com.venx.player`**, installed beside the current app on the reference device. Both stay installed for the whole programme: the old app is the rollback path and the behaviour reference, and uninstalling it is not a test step.

**No emulator substitutes for these.** An emulator has no Bluetooth, no real media session behaviour and no realistic battery. Where an emulator is used, it is for layout and permission-denied paths only.

**Manual script:** each device criterion has a numbered script (setup, steps, expected result, how to capture evidence: screenshot or screen recording plus the diagnostics bundle).

---

## 6. CI gates

| Gate | Command | Fails when |
|---|---|---|
| Modules | `checkModules` | A reverse dependency edge exists |
| Tokens | `checkTokens` | A raw colour, spacing or duration is used outside `core:design` |
| Units | `checkUnits` | A position value has no `Ms`/`Sec` suffix type |
| SQL | `checkSql` | A statement is built by string concatenation |
| Provenance | `checkProvenance` | A file in the new tree carries an old package name, a Capacitor import or a copied licence header (INV-13) |
| Unit tests | `./gradlew test` | Any test fails |
| Parity corpus | `./gradlew parityTest` | Any difference outside a recorded `expected-defect` |
| Source control queries | `./gradlew sourceControlTest` | Any source fails its own control query. The two keyed sources run with a key from the environment; with no key they are excluded and the exclusion is printed, never counted as a pass |
| Web queue parity | `npm run corpus-web` | The web's `queue.js` diverges from the corpus or the property test at any step |
| Queue single writer | `checkQueueWriters` | A module outside `core:playback` references the queue mutator (INV-14) |
| Search index integrity | `./gradlew ftsIntegrityTest` | the index's integrity check fails, or any of the 20 token probes returns the wrong row, or the real-text probe returns the wrong set (INV-D6). The index is FTS4: AOSP's framework SQLite does not ship FTS5 and extension loading is disabled |
| Node tests | `npm test` | Any of the 97 fails (web phases) |
| Advisories | `npm audit --audit-level=high` | A high or critical advisory exists |

---

## 7. Measuring the NFRs

Each measurement has a procedure, because a number without one is an opinion.

| NFR | Procedure |
|---|---|
| NFR-01 cold start | Instrumented start to first frame with the library populated; 3 cold runs, take the median |
| NFR-02 scan | 10,000 real files on device storage; time the first scan and then an incremental scan after 10 files change |
| NFR-03 search | 100 queries over the 10,000-track library; report p95 |
| NFR-04 tap to sound | Loopback recording: the tap tone and the audio output on the same track; measure the gap |
| NFR-05 memory | Steady state after 10 minutes of playback, Android profiler |
| NFR-06 size | Compare the release APK against the current build's APK recorded at P0 |
| NFR-07 battery | 60 minutes of background playback, screen off, report the battery delta |
| NFR-12 privacy | Proxy capture for 10 idle minutes; expect zero requests |
| NFR-14 maintainability | The CI gates above |

**A measurement that has not been run is reported as "not measured".** That rule exists because the first pack reported device behaviour that had never been observed.

---

## 8. Fixtures

| Fixture | Contents | Used by |
|---|---|---|
| `library-small` | 10 files, mixed tags, one with no artwork, one with Arabic tags | Unit, integration, UI |
| `library-10k` | 10,000 generated files with plausible durations and 800 artists | NFR-02, NFR-03, NFR-05 |
| `library-messy` | Duplicate titles, missing years, one file with a 4-hour duration, one 3-second file | Import, sorting |
| `hostile-paths` | 40 crafted filenames (traversal, absolute, control characters, RTL override) | SR-07 |
| `hostile-responses` | 5 MB JSON, deeply nested JSON, HTML instead of JSON, truncated body | SR-16 |
| `hostile-media` | Oversized declared tag size, truncated container, malformed UTF-16 in ID3, a 200 MB "MP3", an LRC with 10,000 timestamp lines, an HTML file named `.mp3` | SR-21, SR-17 |
| `export-old` | 3 exports from the current app, one malformed | P3 |
| `lyrics-set` | 10 LRC files, 2 with broken timestamps | FR-29…FR-31 |
| `db-previous` | A database file from the prior schema version. **Does not exist yet**: version 1 is the initial schema, so there is no prior version to check in. It arrives with the first `.sqm` | Migrations |

Fixtures contain no real user files. The user's own library is used only for the one P3 acceptance run, on his device, with his consent.

---

## 9. Defect severity

| Severity | Definition | Handling |
|---|---|---|
| **S1** | Data loss, wrong track played, crash on launch | Blocks the phase gate |
| **S2** | A feature does not work as specified | Blocks the phase gate |
| **S3** | Works with a workaround | Fixed before release or recorded as a known limitation |
| **S4** | Cosmetic | Backlog |

Every S1 and S2 gets a test that reproduces it before it is fixed. A defect found on a device that cannot be reproduced in a test is recorded with the device, the steps and the diagnostics bundle.

---

## 10. What is not covered

| Not covered | Why | Consequence |
|---|---|---|
| iOS | Not a 2.0 platform | None for 2.0 |
| Android Auto, Chromecast, wearables | Out of scope | None for 2.0 |
| Devices outside the matrix | Practical limit | Behaviour on untested devices is Unverified |
| Long-term library growth beyond 10,000 tracks | No data to size it | NFR thresholds are stated at 10,000 and no further |
| Simultaneous multi-window use | Not a product feature | Untested |
| Localisation beyond Arabic and English | Not in 2.0 | None |

---

## 11. Test ownership and reporting

- Every phase reports: tests added, tests passing, corpus differences, device results, and anything that could not be run.
- A phase does not pass its gate on "looks good". It passes on attached evidence, and `ACCEPTANCE_CRITERIA.md` §6 lists what the gate requires.
- The build agent's own fixes (VX-051, VX-052, VX-053, SEC-07, AX-04, DOC-01…03) are verified by their own tests in the current application, not by this package.
