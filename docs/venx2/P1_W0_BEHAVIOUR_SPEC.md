# P1 · W0 — BEHAVIOUR SPECIFICATION

**Document 15 · W0 deliverable, in progress**
Started 23 December 2026, after Ahmed's approval of P1 ("كمل", 16:45)
Closes P1-C1 (every in-scope feature has a written behaviour) and feeds P1-C2 (the corpus)

---

## 1. What W0 is, and what it is not

W0 writes down what the product does, in terms a test can fail against. It is the input to the corpus, the tests and the UI port, and it is the phase's first deliverable because **in a rebuild, behaviour that is not written down is behaviour that gets invented**.

**Scope rule, from the approval.** P1 is authorised on the **36 features the matrix puts in v1**. Three of those have a part that needs D-09 (F-02, F-03, F-07 — grouping and favourites) and one (F-10 Favourites) has no requirement at all. Those parts are marked **pending D-09** below and are **not specified as if they were decided**. W0 therefore writes the behaviour of **35 features, with four pending sub-behaviours**, and says so rather than filling the gap with a plausible guess.

**What W0 is not:** a design document (that is `UI_UX_SPEC.md`), a schema (that is `DATABASE_SPEC.md`), or a test plan (that is `TESTING_STRATEGY.md`). It states observable behaviour and the edge cases that decide pass or fail.

---

## 2. The template

Every feature below carries the same seven fields:

| Field | What it must answer |
|---|---|
| **Disposition** | Retained, Redesigned, Improved, Replaced or New, from the matrix, plus the requirement and acceptance ids |
| **Inputs** | What the user or the system does that starts this behaviour |
| **Behaviour** | Numbered, observable steps: what happens, in order, that a tester can see |
| **Edge cases** | The ones that decide pass or fail, written as expected outcomes |
| **Persistence** | What survives a restart, and where |
| **Not carried** | What the old app did that we deliberately do not do, and why |
| **Captured?** | Whether the behaviour is recorded from the old app (corpus ids) or specified from the audit and the code read |

A feature is not "specified" until every field is filled. A field that says "obvious" is a field that is missing.

---

## 3. Sources of truth, in order

1. **The audit** (`01_CURRENT_APPLICATION_AUDIT.md`) — what was observed working, partially working, or not working, with the evidence for each.
2. **The old code, read not copied** — where the audit recorded a feature as unverified, the code says what it was meant to do. Reading is allowed (behaviour reference); copying is not (INV-13).
3. **The SRS** — where the new product deliberately differs from the old one, the FR is the authority, not the old app.
4. **The matrix** — the disposition decides which of the two above wins when they disagree.

**The capture rule** (from the audit's correction, `FINAL_ARCHITECTURE.md` §7.3): a claim that something "does not work" needs a control case with a value known to exist. The same rule applies to behaviour: a captured case records the input and the observed output, not a theory about why.

---

## 4. The corpus capture harness

The corpus is the instrument that makes a rebuild verifiable rather than merely different. It is specified here because P1-C2 depends on it and because "captured from the old app" was not a method.

**Harness.** The old **web build** runs in a headless browser. Its media element is replaced by a stub that fires `timeupdate` and `ended` on command — the page binds `ended` at `js/player.js:134` — and a driver script performs the operations and records what happened. No audio, no device, no phone.

**What each case records:**

| File | Case shape | Recorded |
|---|---|---|
| `queue-sequences.json` | a list of operations (`set`, `next`, `previous`, `jump`, `repeat`, `shuffle`, `ended`) | the ordered list of tracks that played, and the state after each step |
| `search-queries.json` | a query string, and the library it ran against | row count and the first 10 row keys, per source for catalogue queries |
| `playlist-ops.json` | add / remove / reorder sequences, including the same track twice | the final entry order |
| `lyrics-timing.json` | an LRC file and 50 sampled timestamps | the highlighted line index at each |
| `library-cases.json` | a fixture library and an operation (scan, sort, filter, delete) | the resulting list order and counts |

**Marking a known defect.** Where the recorded behaviour is one the audit calls a defect, the case carries `"expected": "defect", "finding": "VX-051"`. The new implementation is then allowed to differ **only** on those cases, and the difference is asserted, not tolerated.

**Running it.** Twice: against `core:playback` and `core:data` in the JVM, and against the web client's JavaScript in node (`corpus-web`). A divergence fails the build and names the step.

**What the corpus cannot cover:** anything the old web build cannot reach — native playback, notification, Bluetooth, widget, cast, Wi-Fi transfer. Those are device behaviours with device criteria, not corpus cases. Saying so is part of the method.

---

## 5. Tranche 1 — library and playlists

### F-01 · Library list
**Disposition** Retained · **FR-01, FR-04** · **AC-01, AC-04** · **Corpus** `library-cases` LIB-01…LIB-05

**Inputs.** A folder chosen by the user; a rescan request; a sort choice.
**Behaviour.** (1) Every file under the folder with a supported audio extension is indexed once, keyed by its document URI, and the scan is idempotent: a second scan adds nothing. (2) Each row shows title, artist and duration; artwork appears when it exists. (3) The list builds rows lazily as they scroll into view. (4) A sort change re-orders immediately and is remembered. (5) The header shows the track count and the album count.
**Edge cases.** A file that fails to parse is skipped and counted in the scan summary; it is never a crash and never a silent drop. A file with no tags takes its title from the filename. A folder the app cannot read produces one summary line naming the folder, not one per file.
**Persistence.** Tracks and their metadata; the sort key in `setting`.
**Not carried.** The old app's fixed 40-row DOM window and its manual scroll maths; lazy composition replaces it.
**Captured?** Yes — order and counts after scan, after re-scan, and after each sort.

### F-02 · Library tabs
**Disposition** Redesigned · **FR-04** · **AC-04** · **Corpus** `library-cases` LIB-06
**Inputs.** A tab change.
**Behaviour.** (1) Five destinations exist: songs, albums, artists, genres, folders. (2) Each shows a projection of the same data, not a separate store. (3) Each keeps its own scroll position within a session. (4) Switching tabs never re-queries the whole library when the data has not changed.
**Edge cases.** An empty library shows the empty state on every tab, not a spinner. A tab whose grouping yields one item still renders as a list.
**Persistence.** The last tab is remembered.
**Not carried.** The old app's per-tab rendering code paths; one parameterised query serves all five.
**Pending D-09.** The **genre** and **folder** groupings have no requirement. They are specified as destinations only; their grouping rules wait for the decision.

### F-03 · Filter chips
**Disposition** Redesigned · **FR-04** · **AC-04**
**Inputs.** Tapping a chip: all, untagged, no cover, favourites.
**Behaviour.** (1) Each chip shows a live count. (2) Selecting a chip filters the current tab. (3) Counts come from the same query as the list, in one round trip. (4) Chips are combinable only where the semantics are clear: "untagged" and "no cover" combine; "favourites" does not combine with them in v1.
**Edge cases.** Zero-count chips are shown, disabled, not hidden — a user who expects a chip and cannot find it assumes the feature is broken.
**Persistence.** Chip state is per session, not persisted.
**Pending D-09.** The **favourites** chip needs F-10, which has no requirement.

### F-04 · Sort
**Disposition** Improved · **FR-04** · **AC-04** · **Corpus** `library-cases` LIB-07…LIB-09
**Inputs.** A sort key and direction.
**Behaviour.** (1) Six keys: title, artist, album, date added, duration, track order within an album. (2) Every sort has a stable tiebreaker (title, then id) so the order never flickers. (3) Arabic titles sort by the normalised form, not the raw string. (4) The choice survives a restart.
**Edge cases.** Tracks with no artist sort last under "artist", not first. A missing duration sorts as zero.
**Persistence.** `setting.sort`.
**Not carried.** The old sheet's single-direction behaviour; direction is now explicit.

### F-05 · Search
**Disposition** Improved · **FR-05** · **AC-05** · **Corpus** `search-queries` SRCH-01…SRCH-20

**Inputs.** Typed text, 250 ms debounce; a clear action.
**Behaviour.** (1) The query is normalised by the same function that produced the stored columns: harakat stripped, alef forms folded to ا, teh marbuta folded to ه, yeh folded to ي. (2) Matching runs over `track_fts` across title, artist and album, ranked title first, then artist, then album. (3) Results appear as a list with the matched field visible. (4) An empty query returns to the library. (5) One-character queries do not search.
**Edge cases.** "مكتبه" finds "مكتبة"; "احمد" finds "أحمد"; "مَكْتَبَة" finds "مكتبة". A query with only harakat returns nothing and does not error. Latin text matches Latin text; the Arabic-to-Latin name forms the old app used are for **catalogue** queries (F-32), not the library.
**Persistence.** None; search is stateless.
**Not carried.** `LIKE`-over-three-columns; ranking now comes from the index.
**Captured?** Yes — including the four spelling-variation pairs above, which are the ones that decide whether this feature is real.

### F-06 · Track detail
**Disposition** Redesigned · **FR-06** · **AC-06**
**Inputs.** Tapping a track.
**Behaviour.** (1) Shows title, artist, album, duration, format, bitrate, file location and play count. (2) Offers play, add to queue, add to playlist, remove from library. (3) The file location is shown in a copyable form.
**Edge cases.** A track with no album shows "—", not an empty row. A missing file still opens the detail and says it is missing.
**Persistence.** Nothing new.

### F-07 · Grouping screens
**Disposition** Redesigned · **FR-04** · **AC-04**
**Behaviour.** (1) An album, artist or genre opens a list of its tracks with a header (artwork, name, count). (2) Playing from a header sets the queue to that group from the tapped track. (3) Back returns to the previous tab with its scroll intact.
**Edge cases.** An album with two discs orders by disc, then track. An artist with one track still renders a header.
**Pending D-09.** The **folder** entry point has no requirement, and the genre grouping rule is the same open question as F-02.

### F-08 · Missing files
**Disposition** Retained · **FR-08** · **AC-08** · **Corpus** `library-cases` LIB-10…LIB-12
**Inputs.** A rescan; a playback attempt on a file that has gone.
**Behaviour.** (1) A track whose file no longer exists is marked missing after a rescan. (2) A missing track is skipped when playback reaches it, and the skip is recorded in diagnostics. (3) Missing tracks can be cleared in one action, which removes the rows, not the files. (4) A track whose storage volume is absent is marked missing, not deleted.
**Edge cases.** Reconnecting the volume and rescanning clears the flag without re-adding the track. A file that exists but cannot be read is marked missing with a different reason code.
**Persistence.** `track.missing` and the reason.
**Not carried.** The old three-state `exists` field; two states plus a reason code carry the same information without a third undefined state.

### F-09 · Playlist import (M3U)
**Disposition** Replaced · **FR-25** · **AC-25** · **Corpus** `playlist-ops` PL-10…PL-12
**Inputs.** An `.m3u`/`.m3u8` file, or the export action.
**Behaviour.** (1) Export writes one path per line, relative to the playlist file where possible. (2) Import matches each line by path first, then by metadata (title, artist, duration ± 1 s). (3) Unmatched lines are reported, not silently dropped. (4) Import into an existing playlist appends.
**Edge cases.** A relative path that resolves outside the music folders is still imported if the file exists. A line with `#EXTINF` metadata uses it for matching. A duplicate line creates a second entry.
**Persistence.** The playlist and its entries.
**Not carried.** PLS, XSPF and pasted lists — each is a parser with its own tests; deferred, with the reason recorded.

### F-13 · Multi-select
**Disposition** Retained · **FR-09** · **AC-09**
**Inputs.** Long-press a row; tap further rows; a batch action.
**Behaviour.** (1) Long-press enters selection with that row selected. (2) Taps toggle selection; a header shows the count. (3) Batch actions: add to queue, add to playlist, remove from library. (4) Each batch action is one transaction: either every selected row is affected or none is. (5) Back exits selection.
**Edge cases.** Selecting a missing track and choosing "add to queue" adds it and it is skipped on play. Removing 50 tracks and cancelling at the confirmation changes nothing.
**Persistence.** Selection is session state.

### F-16 · Folder exclusion
**Disposition** Retained · **FR-10** · **AC-10**
**Inputs.** Excluding or re-including a folder.
**Behaviour.** (1) Excluding stops future scans from adding files from that folder. (2) Existing tracks from it stay in the library and stay playable. (3) A rescan does not mark them missing. (4) Re-including resumes scanning.
**Edge cases.** Excluding the only folder does not empty the library. A file moved between an included and an excluded folder appears once, not twice.
**Persistence.** `folder.included`.

### F-21 · Playlist create, rename, delete
**Disposition** Retained · **FR-21** · **AC-22**
**Behaviour.** (1) Create asks for a name, trimmed, non-empty. (2) Rename accepts any non-empty name; an exact duplicate name is allowed but the UI warns once. (3) Delete asks for confirmation and says the tracks are not deleted.
**Edge cases.** Deleting the playlist that is currently playing the queue does not stop playback (the queue is a copy, not a reference).
**Persistence.** `playlist`.

### F-22 · Playlist duplicates
**Disposition** Retained · **FR-22** · **AC-23** · **Corpus** `playlist-ops` PL-01…PL-04
**Inputs.** Adding a track already in the playlist.
**Behaviour.** (1) The track is added again as a new entry at the chosen position. (2) Removing one entry leaves the other. (3) Both entries play independently.
**Edge cases.** Adding the same track 50 times creates 50 entries with distinct positions.
**Persistence.** `playlist_track` with a surrogate id — the correction of the old schema's composite key.

### F-23 · Playlist reorder
**Disposition** Retained · **FR-23** · **AC-24**
**Inputs.** A drag.
**Behaviour.** (1) The dragged entry moves to the drop position; positions are rewritten densely from 0 in one transaction. (2) The change is persisted immediately. (3) The playing track is unaffected.
**Edge cases.** Dragging to the same position is a no-op, not a write. A drag interrupted by a scroll cancels without a write.
**Persistence.** `playlist_track.position`.

### F-24 · Playlist entry removal
**Disposition** Retained · **FR-24** · **AC-24**
**Behaviour.** (1) Removing an entry removes only that entry. (2) The track stays in the library and in other playlists. (3) Positions are re-densified.
**Edge cases.** Removing the last entry leaves an empty playlist, not a deleted one.

### F-25 · Backup and restore
**Disposition** Replaced · **FR-39…FR-42** · **AC-37, AC-38**
**Inputs.** An export action; a restore action; the old app's backup file.
**Behaviour.** (1) Export writes the new app's own format with a version and a count. (2) Restore validates the whole document before writing anything, then commits in one transaction. (3) Merge is the default; replace requires typing the word. (4) Reading the **old app's** backup (`app:'venx'`, `version:1`) produces a report of what it would do and writes nothing — that is P1's reader; the importer is P3.
**Edge cases.** A backup from a newer version is refused with a clear message, not half-read. A malformed document is rejected with the field that failed.
**Persistence.** Everything the document carries.

---

## 6. What tranche 1 already shows

1. **Three sub-behaviours are blocked on D-09** (F-02 genre and folder groupings, F-03 favourites chip, F-07 folder entry). They are written as far as the requirements allow and no further.
2. **F-04 and F-05 depend on one shared function** — the normaliser — and it must be the same code that writes the index. Specifying them separately would have produced two normalisers; this is the kind of defect W0 exists to catch before code.
3. **F-09's "not carried" list is a scope decision**, not an omission: PLS, XSPF and pasted lists are deferred parsers, and the matrix already records that.
4. **F-25 is two behaviours with two owners** (reader in P1, importer in P3), which the spec now makes explicit at the feature level as well as in the database document.

---

## 7. Status and next tranches

| Tranche | Features | Status |
|---|---|---|
| 1 | F-01…F-09, F-13, F-16, F-21…F-25 (16) | **Written** |
| 2 | Playback: F-17, F-19, F-20, F-23, F-24, F-27, F-28, F-30, F-31 | next |
| 3 | Catalogue: F-37, F-38, F-39, F-40, F-42, F-43 | then |
| 4 | Lyrics, settings, diagnostics, platforms: F-25, F-26, F-29, F-44…F-51 | then |
| Pending D-09 | F-02 (part), F-03 (part), F-07 (part), F-10 | not specified until he answers |

When tranches 2–4 are written, P1-C1 is met for the 35 features that have a requirement, and P1-C2's corpus can be captured against this document rather than against intuition.
