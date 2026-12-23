# VENX 2.0 — ACCEPTANCE CRITERIA

**Document 9**
Version 2.0-rev1 · 22 December 2026
Owns: the 41 criteria (AC-01 … AC-41), their method, their evidence, and the release gate. Requirements are `FINAL_SRS.md`; procedures are `TESTING_STRATEGY.md`.

---

## 1. How to read this document

A criterion is met when its **evidence** exists and is attached. Not when the code looks right, and not when a related test passes.

| Method | Means |
|---|---|
| **Automated** | A test or script produces the evidence on every run |
| **Device** | Requires a physical Android phone; the evidence is a screenshot or recording plus the diagnostics bundle |
| **Manual** | A person follows the steps and records the result |

**13 criteria are Device.** They are the ones this project has never been able to check, and they are the reason P5 exists as its own phase.

---

## 2. The criteria

### Library

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-01** | Scanning a folder of 10 known files adds exactly 10 tracks, and scanning again adds none | Automated | Test output with counts | P2 | FR-01 |
| **AC-02** | All **eight** metadata fields FR-02 names (title, artist, album, album artist, track number, disc number, year, duration) display correctly for the fixture, including a file with no tags (title from filename) and one with Arabic tags | Automated | Fixture assertion + screenshot | P2 | FR-02 |
| **AC-03** | Two files sharing one cover store one artwork record, and a file with no cover shows the placeholder | Automated | Artwork count assertion + screenshot | P2 | FR-03 |
| **AC-04** | Sorting by each of the five fields, ascending and descending, produces the expected order and survives a restart | Automated | Order assertion + restart check | P4 | FR-04 |
| **AC-05** | 100 searches at 10,000 tracks report p95 ≤ 150 ms, and an Arabic query matches with and without diacritics | Automated | Timing log | P2 | FR-05, NFR-03 |
| **AC-06** | Track detail shows all eight fields, and the storage view shows library, artwork and download sizes with a working clear-cache | Manual | Screenshot before/after | P4 | FR-06, FR-45 |
| **AC-07** | Removing a track from the library deletes no file on disk, and the confirmation says so | Automated | File exists after removal | P4 | FR-07, FR-43 |
| **AC-08** | A file deleted outside the app is marked missing after rescan, is skipped during playback, and can be cleared in one action | Device | Screenshot + diagnostics | P2 | FR-08 |
| **AC-09** | Selecting 3 tracks and choosing "add to playlist" adds exactly 3 entries | Manual | Screenshot | P4 | FR-09 |
| **AC-10** | Excluding a folder stops new files in it being added and keeps its existing tracks | Automated | Count before/after | P4 | FR-10 |
| **AC-41** | Marking a track as a favourite from the player, from a library row and from a queue row sets one flag; the favourites filter lists it with a live count; unmarking removes it from that list without stopping playback; the flag survives a restart and is present in the exported backup | Automated | Integration test + restart check + backup round trip | P4 | FR-52 |

### Playback

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-11** | Play, pause, next, previous and stop each produce audible and visible state changes, and the player bar is present on every screen that carries one in `UI_UX_SPEC.md` §4 (S1–S9, D1–D3, W1–W3), with the exception of D4, the command palette | Device | Screen recording + a screenshot per screen | P4 | FR-11 |
| **AC-12** | Seeking to 1:00, 2:30 and 0:05 lands within one second of the requested position, while playing and while paused | Device | Recording + diagnostics timing | P4 | FR-12 |
| **AC-13** | Repeat off stops at the end; repeat all wraps to the first; repeat one replays the same track; the mode survives a restart | Device | Recording of three runs | P4 | FR-13 |
| **AC-14** | Shuffle over a 40-track queue plays 40 distinct tracks before repeating any | Device | Played-sequence log | P4 | FR-14 |
| **AC-15** | After killing the app and restarting the device, the queue is intact at the same index and position, paused | Device | Recording + database dump | P2 | FR-15 |
| **AC-16** | Reordering two queue items persists immediately, and removing an item keeps the current track playing | Automated | Order assertion | P4 | FR-16 |
| **AC-17** | Over 10 consecutive transitions of a gapless album, the silent interval between tracks is **≤ 50 ms** (samples below −60 dBFS in the recording) and no click artefact appears in the same window; fail if any single transition exceeds 50 ms | Device | Audio recording + the measured interval table | P4 | FR-17 |
| **AC-18** | Playback continues for 10 minutes with the screen off and the app backgrounded, then the position has advanced correctly | Device | Recording + position check | P4 | FR-18 |
| **AC-19** | The notification and lock screen show the track and offer play, pause, next, previous; each control works | Device | Screenshots + recording | P4 | FR-19 |
| **AC-20** | Bluetooth play/pause and next/previous work, and unplugging a wired headset pauses | Device | Recording | P4 | FR-20 |
| **AC-21** | After a cold start the player shows the last track at the last position, paused, and play resumes from there | Device | Recording | P4 | FR-15 |

### Playlists

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-22** | Create, rename and delete a playlist; deleting states that tracks are not deleted and the library count is unchanged | Automated | Assertion + screenshot | P2 | FR-21 |
| **AC-23** | The same track added twice appears twice; removing the second leaves the first | Automated | Entry list assertion | P2 | FR-22 |
| **AC-24** | Dragging an entry reorders it and the order persists; removing an entry leaves the track in the library | Automated | Order + count assertion | P4 | FR-23, FR-24 |
| **AC-25** | An exported M3U imports back to the same 25 entries in the same order | Automated | Round-trip assertion | P3 | FR-25 |

### Appearance, language, accessibility

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-26** | Three themes render in both languages, each following the system setting and the manual override. **Pass = zero contrast failures** (body ≥ 4.5:1, large text ≥ 3:1, computed per token pair by a script over `tokens.json`) **and zero clipping failures** (no text node's rendered bounds exceed its parent by more than 1 dp, asserted on every screen in the inventory in `UI_UX_SPEC.md` §4, in both languages) | Manual + automated | Contrast table, layout-assertion output, 12 screenshots (3 themes × 2 languages × 2 screens) | P4 | FR-26, FR-44, NFR-08 |
| **AC-27** | Each of the three seek surfaces seeks accurately by tap and by drag, and each exposes a slider to accessibility services | Device | Recording + accessibility dump | P4 | FR-27 |
| **AC-28** | At 1.3× system font scale on the reference device, every screen in the inventory in `UI_UX_SPEC.md` §4, in both languages, shows **zero** text nodes exceeding their parent's bounds by more than 1 dp and **zero** overlapping text pairs detected by the layout assertion | Device | Assertion output + 4 screenshots at 1.3× | P4 | FR-28 |

### Lyrics

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-29** | A timed LRC highlights the correct line within 200 ms at 20 sampled timestamps; a plain lyric file shows without highlighting | Automated | Timing assertion | P4 | FR-29, FR-30 |
| **AC-30** | A ±5 s offset in 100 ms steps changes the highlight accordingly and persists across a restart | Automated | Assertion | P4 | FR-31 |

### Catalogue

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-31** | A search returns rows from each enabled source, labelled by source, and every source's control query returns its expected rows. The **six keyless sources run in CI**; the **two keyed sources run when a key is present** and until then are recorded as *not run*, never as passed. With no key, Jamendo and Pixabay are absent from the results, not shown as failing | Automated (6) + automated-with-key (2) | Per-source count log; the keyed half carries a dated run or an explicit not-run note | P2 | FR-32, FR-34a, FR-38 |
| **AC-32** | With one source forced to fail, its row shows a failure with a reason and the other sources still return results; health persists | Automated | Forced-failure test | P2 | FR-34b, FR-38 |
| **AC-33** | For every source that **declares** preview capability in its `CatalogueSource`, 3 sampled rows start a preview within 2 s and play for at least 10 s; for every source that does not declare it, no preview control is rendered on 3 sampled rows. The declaration, not the reviewer's expectation, decides which case applies | Manual | Screenshots + a 3-row timing log per source | P4 | FR-33 |
| **AC-34** | A downloaded track plays with the network disabled, and a failed download leaves no file | Automated | Offline playback test | P4 | FR-35 |
| **AC-35** | A catalogue track can be added to the queue and to a playlist without being downloaded | Automated | Assertion | P4 | FR-36 |
| **AC-36** | Attribution and licence appear on every catalogue row, iTunes rows are labelled as clips, and the about screen lists the eight sources plus the iTunes and YouTube surfaces | Manual | Screenshots | P4 | FR-37, FR-47 |

### Data

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-37** | A real backup file from the current app (its existing export feature, not a new one) imports with a dry-run report, then commits. Every entry lands in **exactly one** bucket — `restored` (path and duration matched), `merged` (metadata matched within tolerance), `unmatched`, `rejected` (failed validation) — and the report asserts `restored + merged + unmatched + rejected = entries_total` | Automated | Reconciliation report file | P3 | FR-39, FR-40 |
| **AC-38** | Export, restore (merge and replace), and cross-platform import each round-trip with identical counts | Automated | Count comparison | P3 | FR-41, FR-42, FR-50 |
| **AC-39** | An exported diagnostics bundle contains no file path, track title, artist name or device identifier, and contains versions, counts, codes and timings | Automated | Fixture test with planted secrets | P5 | FR-46 |

### Platforms

| ID | Criterion | Method | Evidence | Phase | Req |
|---|---|---|---|---|---|
| **AC-40** | The desktop client opens a 10,000-track folder to interactive in **≤ 5 s**, searches at **p95 ≤ 150 ms** (NFR-03), starts playback in **≤ 400 ms** (NFR-04) and shows the queue; the web client plays a chosen file at three breakpoints; each shortcut fires once: space, ←/→ seek ±5 s, ↑/↓ volume, `/` focus search, `n`/`p` next and previous, `m` mute | Manual | Screen recording + timing log + one screenshot per shortcut | P6 | FR-48…FR-51 |

---

## 3. Coverage

| Group | Criteria | Count |
|---|---|---|
| Library | AC-01…AC-10, AC-41 | 11 |
| Playback | AC-11…AC-21 | 11 |
| Playlists | AC-22…AC-25 | 4 |
| Appearance, language, accessibility | AC-26…AC-28 | 3 |
| Lyrics | AC-29, AC-30 | 2 |
| Catalogue | AC-31…AC-36 | 6 |
| Data | AC-37…AC-39 | 3 |
| Platforms | AC-40 | 1 |
| **Total** | | **41** |

53 requirements map onto 41 criteria because several criteria cover a group (AC-26 alone covers three themes, both languages and the contrast requirement). The mapping is in `FINAL_SRS.md` §8.

---

## 4. Device-dependent criteria

Thirteen: **AC-08, AC-11, AC-12, AC-13, AC-14, AC-15, AC-17, AC-18, AC-19, AC-20, AC-21, AC-27, AC-28.**

Every one of these is currently **Unverified** in the strongest sense: not "probably works", but "never observed". The audit's 20 Unverified features are almost exactly this set. No document in this package may describe any of them as working until its evidence exists.

---

## 5. What the criteria do not cover

| Not covered | Why |
|---|---|
| iOS | Not a 2.0 platform |
| Android Auto, Chromecast, wearables | Out of scope |
| Devices outside the matrix | Practical limit; their behaviour stays Unverified |
| Accessibility beyond names, contrast, targets, focus and screen-reader basics | A full audit is a separate piece of work |
| Security penetration testing | The controls in `SECURITY_SPEC.md` are tested individually; no external test is planned for 2.0 |

---

## 6. The release gate

Every criterion below is evaluated against a build of **`com.venx.player`** (Venx Player) installed **beside** the current app. The current app stays installed and untouched throughout; uninstalling it is not part of any test and not a release step.

A build is releasable only when **all** of the following are true:

1. **All 41 criteria have evidence attached**, and the 13 Device criteria have device evidence from the matrix.
2. **Every NFR in `FINAL_SRS.md` §4 that has a measurement procedure has been measured**, and each result is recorded — including the ones that miss, which become known limitations rather than silence.
3. **Security controls SR-01…SR-19 each have a passing test or a documented exception** (`SECURITY_SPEC.md` §10).
4. **No open S1 or S2 defect** (`TESTING_STRATEGY.md` §9).
5. **The parity corpus passes** with no difference outside a recorded `expected-defect`.
6. **The CI gates pass**: modules, tokens, units, SQL, provenance, unit tests, corpus, source control queries, node tests, advisories.
7. **The documents are updated**: any decision taken during P0–P5 is in `DECISIONS_LOG.md`; any number changed is in `canon.json`; the package still passes `tools/check_consistency.py`.
8. **The known-limitations list is written and accepted by Ahmed**, including at minimum: no encryption at rest, no app lock, no sync, the deferred design items, and any NFR that missed.

**A gate signed without evidence is the failure mode this whole package exists to prevent.** The first pack's estimates were plausible and wrong; evidence is the only thing that makes the second set different.

---

## 7. Sign-off

| Milestone | Signed by | Evidence location |
|---|---|---|
| M5 (MVP) | Ahmed, on the device, with the criteria table | Attached to this document at release |
| M6 (three platforms) | Ahmed | Attached |

The signature is not a formality: it means the evidence was looked at, which is the one thing a document cannot do for itself.
