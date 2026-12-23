# VENX 2.0 — FINAL SRS (Software Requirements Specification)

**Document 5 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: requirements FR-01…FR-52, NFR-01…NFR-14, use cases, traceability. Cites `MASTER_PLAN.md` §4 for timing and `DATABASE_SPEC.md` for data.

---

## 1. Scope

VENX 2.0 is the same product as VENX 0.2.281 — a local-first music player for a phone, in Arabic by default, with no account and no server — rebuilt on a native interface with a shared core, and extended to a desktop client and a re-skinned web client.

**Actors:** one person, on one device, with a music library. There are no roles, no administrators and no sharing in 2.0.

**Built new:** every requirement below is implemented in a new codebase. The current application is a reference for behaviour, not a source of code (INV-13, S-04).

**Identity:** the application is **Venx Player**, `com.venx.player` (D-10, decided by Ahmed 23 Dec 16:37). It installs beside the current app, which keeps `com.venx.music` and stays installed as the rollback path and the behaviour reference until he removes it. No requirement in this document implies an in-place upgrade of the current app.

**In scope:** the library, playback, playlists, appearance, lyrics, the eight-source catalogue, import from the current app, backup and restore, diagnostics, localisation, three platforms.

**Out of scope for 2.0 (stated so nobody assumes it):** accounts, sync, cloud storage, streaming subscriptions, social features, recommendations by listening history, podcast support, video, equaliser, Android Auto, Chromecast, wearables, iOS.

**Assumptions (documented, not hidden):**

| # | Assumption | If wrong |
|---|---|---|
| A1 | The user has audio files on the device or an SD card | The library is empty and only the catalogue is usable |
| A2 | The reference device runs a current Android with a media-capable SQLite build | FTS5 is not in the framework SQLite, so the schema uses FTS4, which it does ship (settled 23 Dec). The old fallback, a `LIKE` search, is no longer the alternative |
| A3 | The six keyless sources stay public, and the two keyed ones (Jamendo, Pixabay) keep accepting a free key the user registers himself | A source that starts charging, or drops key access, removes one of the eight |
| A4 | One developer at about 15 hours a week | Timing in `MASTER_PLAN.md` §4 changes, not the design |
| A5 | Arabic and English are the only languages in 2.0 | Each new language is a full key set and an RTL/LTR check |

---

## 2. Definitions

| Term | Meaning here |
|---|---|
| **Track** | One audio file with metadata, or one catalogue item |
| **Queue** | The ordered list of what plays next, persisted across restarts |
| **Source** | One of the eight catalogue providers |
| **Origin** | `local` (on device) or `catalogue` (from a source) |
| **Parity** | The new build behaves the same as the old one on the same input |
| **Evidence** | A recorded artefact (log, screenshot, test output) attached to an acceptance criterion |

Priority: **M** = Must for the MVP (P0–P5), **S** = Should (P6–P7), **C** = Could (P8 or later).

---

## 3. Functional requirements

### 3.1 Library (FR-01 … FR-10)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-01 | The app scans one or more user-chosen folders for audio files, recursively, without copying them | M | P4 | AC-01 |
| FR-02 | For each file it reads title, artist, album, album artist, track and disc number, year and duration, falling back to the filename when a tag is missing | M | P2 | AC-02 |
| FR-03 | It extracts embedded artwork, stores it once per distinct image, and shows a placeholder when there is none | M | P2 | AC-03 |
| FR-04 | The library can be sorted by title, artist, album, date added and duration, ascending and descending, and the choice persists | M | P4 | AC-04 |
| FR-05 | The library can be searched by text over title, artist and album, including Arabic with and without diacritics | M | P2 | AC-05 |
| FR-06 | A track detail view shows title, artist, album, duration, format, bitrate, file location and play count | M | P4 | AC-06 |
| FR-07 | A track can be removed from the library without deleting the file from storage, and the confirmation says so in those words | M | P4 | AC-07 |
| FR-08 | Files that no longer exist are marked missing after a rescan, shown as missing, and can be cleared in one action | M | P2 | AC-08 |
| FR-09 | Multiple tracks can be selected for batch actions (add to queue, add to playlist, remove from library) | S | P4 | AC-09 |
| FR-10 | A folder can be excluded from future scans without deleting its tracks | S | P4 | AC-10 |

### 3.2 Playback (FR-11 … FR-20)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-11 | Play, pause, next, previous and stop work from the UI, and the state is visible on every screen | M | P4 | AC-11 |
| FR-12 | Seeking within a track is accurate to within one second and works while paused | M | P4 | AC-12 |
| FR-13 | Repeat has three modes: off, all, one; the mode is visible and persists | M | P4 | AC-13 |
| FR-14 | Shuffle plays every track in the queue once before repeating any, and the shuffled order survives a restart | M | P4 | AC-14 |
| FR-15 | The queue survives process death and a device restart, including the current index and the position within the track | M | P2 | AC-15 |
| FR-16 | Queue items can be reordered and removed; the change is persisted immediately | M | P4 | AC-16 |
| FR-17 | Consecutive tracks of a gapless album play without an audible gap (**Missing today**) | S | P4 | AC-17 |
| FR-18 | Playback continues with the screen off and the app in the background | M | P4 | AC-18 |
| FR-19 | The notification and lock screen show the current track and offer play, pause, next and previous | M | P4 | AC-19 |
| FR-20 | Bluetooth and wired headset play/pause and next/previous work, and unplugging pauses | M | P4 | AC-20 |

Resume behaviour (part of FR-15): after a cold start the player returns to the last track at the last position, paused, with the queue intact.

### 3.3 Playlists (FR-21 … FR-25)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-21 | A playlist can be created, renamed and deleted; deletion asks for confirmation and states that tracks are not deleted | M | P2 | AC-22 |
| FR-22 | The same track can appear more than once in one playlist, and each entry is independent | M | P2 | AC-23 |
| FR-23 | Playlist entries can be reordered by drag, and the order persists | M | P4 | AC-24 |
| FR-24 | An entry can be removed without affecting the track in the library | M | P4 | AC-24 |
| FR-25 | A playlist can be exported to and imported from M3U, matching entries by path then by metadata | S | P3 | AC-25 |

### 3.4 Appearance (FR-26 … FR-28)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-26 | Three themes ship in v1 — Ink, Porcelain, AMOLED — following the system light/dark setting, with a manual override | M | P4 | AC-26 |
| FR-27 | Three seek surfaces ship in v1 — line, ring, arc — each seekable by tap and by drag, each with an accessible alternative | M | P4 | AC-27 |
| FR-28 | The interface respects the system font scale up to 1.3× without clipping or overlapping text | M | P4 | AC-28 |

Dune and Tide (themes) and five further seek surfaces are **deferred to P8** by decision D-04. They are not deleted: FR-26 and FR-27 keep them in the requirement record as deferred, and `DECISIONS_LOG.md` §4 records why.

### 3.5 Lyrics (FR-29 … FR-31)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-29 | Lyrics load from an embedded tag or a sidecar `.lrc` file next to the audio file | S | P2 | AC-29 |
| FR-30 | Timed lyrics highlight the current line within 200 ms of the audio reaching it, and scrolling is manual and automatic by preference | S | P4 | AC-29 |
| FR-31 | A per-track offset of ±5 s in 100 ms steps can be set and persists | C | P4 | AC-30 |

### 3.6 Catalogue (FR-32 … FR-38)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-32 | A search is sent to all enabled sources in parallel with a per-source timeout, and results appear as each source answers. A keyed source is queried only when its key is set; with no key it is absent from the results, not shown as failing | M | P2 | AC-31 |
| FR-33 | A catalogue track can be previewed before download, where the source permits it | S | P4 | AC-33 |
| FR-34a | Results are grouped and labelled by source, and each row shows the source's name and licence where the source provides one | M | P4 | AC-31 |
| FR-34b | A source that fails is shown as failed with its reason, never as an empty result; each source's health is visible and stored | M | P2 | AC-32 |
| FR-35 | A catalogue track can be downloaded to the device and played offline afterwards | M | P4 | AC-34 |
| FR-36 | A catalogue track can be added to the queue or a playlist without downloading it first | S | P4 | AC-35 |
| FR-37 | Every catalogue item shows its attribution and licence before download | M | P4 | AC-36 |
| FR-38 | A source can be disabled and re-enabled; a keyed source's key can be entered, replaced and removed; disabling does not delete downloaded tracks | S | P4 | AC-32 |

The eight sources are Internet Archive (`audio_music`, `etree`, `opensource_audio`), Great 78 Project, Netlabels, Musopen, Wikimedia Commons, LibriVox (via the Archive's `librivoxaudio`), **Jamendo** and **Pixabay Music** — the last two keyed, with keys the user registers himself. Four of the eight sit inside the Internet Archive.

Two surfaces sit outside the eight: **iTunes**, clip-only (30-second previews) and labelled as such, and **YouTube**, browser/WebView only, the audit's one Not Working feature, whose inclusion in 2.0 is decision **D-05**.

### 3.7 Data, import and backup (FR-39 … FR-43)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-39 | The app imports the backup file the current application already produces (playlists, favourites, settings, statistics, queue snapshot) — reading it, never modifying the old app | M | P3 | AC-37 |
| FR-40 | The import produces a reconciliation report (imported, matched, unmatched, skipped) and runs as a dry run first | M | P3 | AC-37 |
| FR-41 | Library metadata can be exported to a single file chosen by the user | S | P3 | AC-38 |
| FR-42 | An exported file can be restored, merging by default, with an explicit replace option behind a typed confirmation | S | P3 | AC-38 |
| FR-43 | All library data can be cleared from the app, with a confirmation that states the audio files are untouched | M | P4 | AC-07 |

### 3.8 Settings, language and diagnostics (FR-44 … FR-47)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-44 | The language can be switched between Arabic and English at runtime, the whole interface follows, and Arabic lays out right-to-left | M | P4 | AC-26 |
| FR-45 | A storage view shows library size, artwork cache size and download size, with a clear-cache action | S | P4 | AC-06 |
| FR-46 | A diagnostics bundle can be exported on request, scrubbed of paths, titles and identifiers, containing versions, counts, error codes and timings | M | P5 | AC-39 |
| FR-47 | An about screen shows version, build, the licence of every bundled library and the eight sources with their attribution | M | P5 | AC-36 |

### 3.9 Platforms (FR-48 … FR-51)

| ID | Requirement | Priority | Phase | AC |
|---|---|---|---|---|
| FR-48 | A desktop client opens a folder, indexes it and plays from the shared core | S | P6 | AC-40 |
| FR-49 | The web client plays files chosen by the user and keeps its library in browser storage | S | P7 | AC-40 |
| FR-50 | A library exported on one platform imports on another, with the same reconciliation report | S | P6 | AC-38 |
| FR-51 | Keyboard shortcuts work on desktop and web: space, arrows, volume, search focus | C | P6 | AC-40 |

**FR-48…FR-51 were Must in the first pack.** They are Should now: a Must that is not in the MVP is not a Must, and the MVP is the phone (`DECISIONS_LOG.md` §4, C-08).

### 3.10 Favourites (FR-52 … FR-52)

| ID | Requirement | Class | Phase | AC |
|---|---|---|---|---|
| FR-52 | A track can be marked and unmarked as a favourite from the player, from a library row and from a queue row; the flag is one column on the track, it survives a restart, it can be filtered on with a live count, and it is carried in the backup file | M | P4 | AC-41 |

Favourites entered v1 on 23 December when D-09 was decided (`DECISIONS_LOG.md` §2.1). One flag, one query, no second store: the old app kept a boolean on the track and nothing else, and the rebuild keeps that shape because a separate favourites list is a second source of truth for the same fact.

---

## 4. Non-functional requirements

| ID | Requirement | Target | Method | Phase |
|---|---|---|---|---|
| **NFR-01** | Cold start to an interactive library | ≤ 2.0 s | Instrumented start, 3 runs, median, 10,000-track library | P5 |
| **NFR-02** | Scan 10,000 files | ≤ 60 s first scan, ≤ 8 s incremental | Timed scan on a real device with real files | P5 |
| **NFR-03** | Search response | ≤ 150 ms at 10,000 tracks | Timed query, p95 of 100 queries | P2 |
| **NFR-04** | Tap to audible sound, local file | ≤ 400 ms | Audio captured with a loopback timer | P5 |
| **NFR-05** | Memory in use with 10,000 tracks | ≤ 250 MB | Android profiler, steady state | P5 |
| **NFR-06** | Install size | grows ≤ 6 MB over the current build | Compare APK sizes; the current size is recorded at P0 as a baseline | P5 |
| **NFR-07** | Battery during background playback | ≤ 3% per hour | Device battery stats over a 60-minute run | P5 |
| **NFR-08** | Accessibility | every control named; body-text contrast ≥ 4.5:1; touch targets ≥ 48 dp | Automated scan + manual pass, both languages | P4 |
| **NFR-09** | Localisation | 100% key parity, zero hardcoded strings, no unused keys, RTL correct | Key diff + screenshot pass | P4 |
| **NFR-10** | Stability | zero crashes across the 60-minute scripted smoke run | Scripted run, 3 repetitions | P5 |
| **NFR-11** | Data durability | no loss when the process is killed during import | Kill test at 5 random points | P3 |
| **NFR-12** | Privacy | zero network requests in 10 minutes idle | Proxy capture | P4 |
| **NFR-13** | Compatibility | supports at least the minimum Android version of the current build | Manifest comparison at P0; device test at P5 | P0, P5 |
| **NFR-14** | Maintainability | `checkModules`, `checkTokens`, `checkUnits` pass; no SQL outside `core:data`; every public API documented | CI | P0 onward |

**None of NFR-01…NFR-07, NFR-10 and NFR-13 has been measured.** They are targets with a stated method, and their evidence belongs in `ACCEPTANCE_CRITERIA.md`. Reporting them as met before the method above has run would be an invented result.

---

## 5. Use cases

### UC-1 — First run and scan
1. The user installs and opens the app; the empty library explains what will happen.
2. The app asks for the audio permission and, if granted, offers the folder picker.
3. The user picks a folder; the scan runs with a progress count and can be cancelled.
4. On completion the library shows tracks sorted by artist, with counts.
5. **Alternate:** permission denied → the app offers the folder picker as the only path, and says why.
6. **Error:** a file cannot be read → it is counted as skipped and listed in the scan summary, not silently dropped.

### UC-2 — Play an album
1. The user opens an album and taps a track.
2. The queue is set to the album from that track.
3. Playback starts; the notification appears; the player bar shows the track.
4. **Alternate:** the file is missing → the app skips to the next playable track and marks the missing one.

### UC-3 — Resume after a restart
1. The user was playing track 4 of a 40-track queue at 1:32.
2. The device restarts and the app is opened.
3. The queue is intact at index 4, the position is 1:32, playback is paused.
4. Pressing play continues from 1:32.

### UC-4 — Find and download from the catalogue
1. The user searches "fairuz".
2. Rows appear per source as each answers, each labelled with its source.
3. One source fails; its row shows "unavailable — timed out", not an empty result.
4. The user previews a result, then downloads it.
5. The download completes and the track plays offline; its attribution is visible on the row and in the track's detail.

### UC-5 — Build a playlist with a repeated track
1. The user creates "Morning", adds 12 tracks, then adds one of them a second time.
2. The playlist shows 13 entries; removing the second does not remove the first.

### UC-6 — Move from the old app
1. In the old app, the user exports to a file.
2. In the new app, they choose that file.
3. A dry-run report appears: 812 matched, 7 unmatched, 3 playlists, 1 setting skipped.
4. The user confirms; the import commits in one transaction; the report is kept in diagnostics.

### UC-7 — Report a problem
1. Playback stuttered twice.
2. The user exports diagnostics.
3. The bundle contains versions, counts, error codes and timings, and no file path, track title or device id.
4. It is small enough to send in a message.

### UC-8 — Change language and theme
1. The user switches to English and to AMOLED.
2. The whole interface re-lays out left-to-right, and the theme applies without a restart.
3. The choice survives a restart.

### UC-9 — Timed lyrics
1. The user opens a track with a `.lrc` sidecar.
2. The current line highlights as the track plays and follows automatically.
3. The user scrolls manually; auto-follow pauses for 5 seconds, then resumes.

### UC-10 — Desktop library
1. The user opens the desktop app and picks a music folder.
2. The same 10,000-track library indexes; playback works; the queue and playlists behave as on the phone.
3. An export from the phone imports here with the same reconciliation report.

---

## 6. Interface requirements

| Surface | Requirement | Owner |
|---|---|---|
| Screens, components, states | Every screen has empty, loading, error and populated states, in both languages, in all three themes | `UI_UX_SPEC.md` |
| Platform differences | Only the six differences in `FINAL_ARCHITECTURE.md` §12 are permitted | `FINAL_ARCHITECTURE.md` |
| Data shapes | The 13 tables and their constraints | `DATABASE_SPEC.md` |
| Errors | Every failure has a code and a user-facing sentence in both languages | `FINAL_ARCHITECTURE.md` §8 |

---

## 7. Constraints

1. No server, no account, no telemetry (ADR-06, SR-15).
2. The audio files are never copied or moved by the app.
3. The current application is not modified by this package; corrections go through the build agent.
4. The old application's data is exported, never read directly (INV-8).
5. Kotlin only in the new native code; the web client stays JavaScript (ADR-03).
6. Everything in the app is offline-capable except catalogue search and download.
7. No code from the current application is copied, translated or depended on at runtime (INV-13).

---

## 8. Traceability

Every Must requirement maps to at least one acceptance criterion, and every criterion to a phase.

| Requirement group | Criteria | Phase |
|---|---|---|
| FR-01…FR-10 (library) | AC-01…AC-10 | P2, P4 |
| FR-11…FR-20 (playback) | AC-11…AC-21 | P2, P4 |
| FR-21…FR-25 (playlists) | AC-22…AC-25 | P2, P3 |
| FR-26…FR-28 (appearance) | AC-26…AC-28 | P4 |
| FR-29…FR-31 (lyrics) | AC-29, AC-30 | P2, P4 |
| FR-32…FR-38 (catalogue) | AC-31…AC-36 | P2, P4 |
| FR-52 (favourites) | AC-41 | P4 |
| FR-39…FR-43 (data) | AC-37, AC-38 | P3 |
| FR-44…FR-47 (settings, diagnostics) | AC-26, AC-36, AC-39 | P4, P5 |
| FR-48…FR-51 (platforms) | AC-40 | P6, P7 |
| NFR-01…NFR-14 | AC-05, AC-17…AC-20, AC-26, AC-28, AC-39 and the measured rows in `TESTING_STRATEGY.md` §6 | P2–P8 |

**Coverage check:** 40 criteria cover 51 requirements because several criteria cover a group (AC-26 covers three themes, both languages and the font scale). The full matrix, with the method and the evidence field for each criterion, is `ACCEPTANCE_CRITERIA.md`.

---

## 9. Requirements that changed in this revision

| Requirement | Change | Record |
|---|---|---|
| FR-26, FR-27 | Reduced to three themes and three seek surfaces in v1; the rest deferred | D-04, `DECISIONS_LOG.md` §4 |
| FR-34a and FR-34b | Split from one requirement into two | `DECISIONS_LOG.md` §4, C-10 |
| FR-48…FR-50 | Must → Should | C-08 |
| FR-17 | Stated as Missing today, not as a feature | Audit |

No requirement was deleted. A deletion would need an entry in `DECISIONS_LOG.md` §4 with its reason.

---

## 10. Open questions in this specification

| Question | Owner | Effect |
|---|---|---|
| Does FR-17 (gapless) belong in the MVP or in P8? | Ahmed, at review | Adds risk to P4; it is the only Missing feature |
| Should statistics survive a library clear (FR-43)? | Ahmed | Data behaviour, not architecture |
| Is YouTube kept (FR-32's eighth source)? | Ahmed, D-05 | Licensing exposure vs. one more source |
