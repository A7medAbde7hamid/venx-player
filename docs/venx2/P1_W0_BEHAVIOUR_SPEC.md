# P1 · W0 — BEHAVIOUR SPECIFICATION

**Document 15 · W0 deliverable, in progress**
Started 23 December 2026, after Ahmed's approval of P1 ("كمل", 16:45)
Revision 2 (23 Dec, 17:00): feature ids re-keyed against the matrix, tranche 2 added
Closes P1-C1 (every in-scope feature has a written behaviour) and feeds P1-C2 (the corpus)

---

## 0. A correction to revision 1, and why it is here rather than hidden

Revision 1 of this document numbered its features from memory instead of from `FEATURE_TRACEABILITY_MATRIX.md`. Seven headings were wrong: search was called F-05 (that is the A–Z rail, deferred), missing files were called F-08 (that is playlists), folder exclusion was called F-16 (that is missing files), and the five playlist and backup behaviours were called F-21…F-25 (those are sleep timer, speed, volume, seek surfaces and the lyrics page). The behaviour text was right; the labels were not, and a wrong label in a specification becomes a wrong test.

Revision 2 fixes the ids against the matrix. **Two conventions are now explicit:** a heading keyed `F-nn` is an audited feature and carries its disposition; a heading keyed `FR-nn` is a requirement with **no audited feature** behind it, and it says so. The count in §7 is corrected with it: tranche 1 is **11 features plus two requirement-only behaviours**, not "16 features".

---

## 1. What W0 is, and what it is not

W0 writes down what the product does, in terms a test can fail against. It is the input to the corpus, the tests and the UI port, and it is the phase's first deliverable because **in a rebuild, behaviour that is not written down is behaviour that gets invented**.

**Scope rule, from the approval.** P1 is authorised on the **36 features the matrix puts in v1**. Four of those have a part that needs D-09 (F-02 genre and folder groupings, F-03 the favourites chip, F-07 the folder entry point, and F-10 Favourites, which has no requirement at all). Those parts are marked **pending D-09** and are **not specified as if they were decided**.

**What W0 is not:** a design document (`UI_UX_SPEC.md`), a schema (`DATABASE_SPEC.md`), or a test plan (`TESTING_STRATEGY.md`). It states observable behaviour and the edge cases that decide pass or fail.

---

## 2. The template

| Field | What it must answer |
|---|---|
| **Disposition** | From the matrix: Retained, Redesigned, Improved, Replaced or New, plus the requirement and acceptance ids |
| **Inputs** | What starts this behaviour |
| **Behaviour** | Numbered, observable steps a tester can see |
| **Edge cases** | The ones that decide pass or fail, written as expected outcomes |
| **Persistence** | What survives a restart, and where |
| **Not carried** | What the old app did that we deliberately do not do, and why |
| **Captured?** | Recorded from the old app (corpus ids) or specified from the audit and the code read |

A feature is not specified until every field is filled. A field that says "obvious" is a field that is missing.

---

## 3. Sources of truth, in order

1. **The audit** — what was observed working, partially working, or not working, with its evidence.
2. **The old code, read not copied** — where the audit recorded a feature as unverified, the code says what it was meant to do. Reading is allowed; copying is not (INV-13).
3. **The SRS** — where the new product deliberately differs, the FR is the authority.
4. **The matrix** — the disposition decides which of the two above wins when they disagree.

**The capture rule:** a claim that something "does not work" needs a control case with a value known to exist. A captured case records the input and the observed output, not a theory.

---

## 4. The corpus capture harness

**Harness.** The old **web build** runs in a headless browser. Its media element is replaced by a stub that fires `timeupdate` and `ended` on command — the page binds `ended` at `js/player.js:134` — and a driver script performs the operations and records what happened. No audio, no device, no phone.

| File | Case shape | Recorded |
|---|---|---|
| `queue-sequences.json` | operations: `set`, `next`, `previous`, `jump`, `repeat`, `shuffle`, `ended` | the ordered list of tracks that played, and the state after each step |
| `search-queries.json` | a query and the library it ran against | row count and the first 10 row keys |
| `playlist-ops.json` | add / remove / reorder sequences, including the same track twice | the final entry order |
| `lyrics-timing.json` | an LRC file and 50 sampled timestamps | the highlighted line index at each |
| `library-cases.json` | a fixture library and an operation (scan, sort, filter, remove) | the resulting order and counts |
| `transport-cases.json` | transport operations against a known queue | the state after each: track, position, playing |

**Marking a known defect.** Where the recorded behaviour is one the audit calls a defect, the case carries `"expected": "defect", "finding": "VX-051"`. The new implementation may differ **only** on those cases, and the difference is asserted.

**Running it.** Twice: against the Kotlin core in the JVM, and against the web client's JavaScript in node (`corpus-web`). A divergence fails the build and names the step.

**What the corpus cannot cover:** anything the old web build cannot reach — native playback, notification, Bluetooth, widget, cast, Wi-Fi transfer. Those are device behaviours with device criteria.

---

## 5. Tranche 1 — library and playlists

### F-01 · Library list
**Disposition** Retained · **FR-01, FR-04** · **AC-01, AC-04** · **Corpus** `library-cases` LIB-01…LIB-05

**Inputs.** A folder chosen by the user; a rescan; a sort choice.
**Behaviour.** (1) Every file under the folder with a supported audio extension is indexed once, keyed by its document URI; a second scan adds nothing. (2) Each row shows title, artist and duration; artwork appears when it exists. (3) Rows are built lazily as they scroll into view. (4) A sort change re-orders immediately and is remembered. (5) The header shows the track count and the album count.
**Edge cases.** A file that fails to parse is skipped and counted in the scan summary — never a crash, never a silent drop. A file with no tags takes its title from the filename. An unreadable folder produces one summary line naming it, not one line per file.
**Persistence.** Tracks and metadata; the sort key in `setting`.
**Not carried.** The old fixed 40-row DOM window and its manual scroll maths; lazy composition replaces it.
**Captured?** Yes — order and counts after scan, after re-scan, and after each sort.

### F-02 · Library tabs
**Disposition** Redesigned · **FR-04** · **AC-04** · **Corpus** `library-cases` LIB-06
**Inputs.** A tab change.
**Behaviour.** (1) Five destinations: songs, albums, artists, genres, folders. (2) Each is a projection of the same data, not a separate store. (3) Each keeps its own scroll position within a session. (4) Switching tabs does not re-query the library when nothing changed.
**Edge cases.** An empty library shows the empty state on every tab, not a spinner. A grouping with one item still renders as a list.
**Persistence.** The last tab is remembered.
**Not carried.** Per-tab rendering code paths; one parameterised query serves all five.
**Pending D-09.** The **genre** and **folder** groupings have no requirement. They are specified as destinations only.

### F-03 · Filter chips
**Disposition** Redesigned · **FR-04** · **AC-04**
**Inputs.** Tapping a chip: all, untagged, no cover, favourites.
**Behaviour.** (1) Each chip shows a live count. (2) Selecting a chip filters the current tab. (3) Counts come from the same query as the list. (4) "Untagged" and "no cover" combine; "favourites" does not combine with them in v1.
**Edge cases.** Zero-count chips are shown and disabled, never hidden — a user who expects a chip and cannot find it assumes the feature is broken.
**Persistence.** Session only.
**Pending D-09.** The **favourites** chip needs F-10.

### F-04 · Sort
**Disposition** Improved · **FR-04** · **AC-04** · **Corpus** `library-cases` LIB-07…LIB-09
**Inputs.** A sort key and direction.
**Behaviour.** (1) Six keys: title, artist, album, date added, duration, track order within an album. (2) Every sort has a stable tiebreaker (title, then id) so the order never flickers. (3) Arabic titles sort by the normalised form. (4) The choice survives a restart.
**Edge cases.** Tracks with no artist sort last under "artist", not first. A missing duration sorts as zero.
**Persistence.** `setting.sort`.
**Not carried.** The old sheet's single-direction behaviour; direction is explicit now.

### F-06 · Search
**Disposition** Improved · **FR-05** · **AC-05** · **Corpus** `search-queries` SRCH-01…SRCH-20

**Inputs.** Typed text, debounced 250 ms; a clear action.
**Behaviour.** (1) The query is normalised by the same function that produced the stored columns: harakat stripped, alef forms folded to ا, teh marbuta folded to ه, yeh folded to ي. (2) Matching runs over `track_fts` across title, artist and album, ranked title first, then artist, then album. (3) Results list with the matched field visible. (4) An empty query returns to the library. (5) One-character queries do not search.
**Edge cases.** "مكتبه" finds "مكتبة"; "احمد" finds "أحمد"; "مَكْتَبَة" finds "مكتبة". A query of only harakat returns nothing and does not error. Latin text matches Latin text; the Arabic-to-Latin name forms the old app used are for **catalogue** queries (F-32), not the library.
**Persistence.** None.
**Not carried.** `LIKE` over three columns; ranking comes from the index.
**Captured?** Yes — including the four spelling-variation pairs above, which decide whether this feature is real.

### FR-06 · Track detail *(no audited feature; requirement only)*
**Disposition** Redesigned · **FR-06** · **AC-06**
**Inputs.** Tapping a track.
**Behaviour.** (1) Shows title, artist, album, duration, format, bitrate, file location and play count. (2) Offers play, add to queue, add to playlist, remove from library. (3) The file location is copyable.
**Edge cases.** A track with no album shows "—", not an empty row. A missing file still opens the detail and says it is missing.
**Persistence.** None new.

### F-07 · Grouping screens
**Disposition** Redesigned · **FR-04** · **AC-04**
**Behaviour.** (1) An album, artist or genre opens a list of its tracks with a header (artwork, name, count). (2) Playing from a header sets the queue to that group from the tapped track. (3) Back returns to the previous tab with its scroll intact.
**Edge cases.** A two-disc album orders by disc then track. An artist with one track still renders a header.
**Pending D-09.** The **folder** entry point has no requirement; the genre grouping rule is the same open question as F-02.

### F-16 · Missing files
**Disposition** Retained · **FR-08** · **AC-08** · **Corpus** `library-cases` LIB-10…LIB-12
**Inputs.** A rescan; a playback attempt on a file that has gone.
**Behaviour.** (1) A track whose file no longer exists is marked missing after a rescan. (2) A missing track is skipped when playback reaches it, and the skip is recorded in diagnostics. (3) Missing tracks can be cleared in one action, which removes the rows, not the files. (4) A track on an absent storage volume is marked missing, not deleted.
**Edge cases.** Reconnecting the volume and rescanning clears the flag without re-adding the track. A file that exists but cannot be read is marked missing with a different reason code.
**Persistence.** `track.missing` and the reason.
**Not carried.** The old three-state `exists` field; two states plus a reason carry the same information without an undefined third state.

### F-09 · Playlist import (M3U)
**Disposition** Replaced · **FR-25** · **AC-25** · **Corpus** `playlist-ops` PL-10…PL-12
**Inputs.** An `.m3u`/`.m3u8` file, or the export action.
**Behaviour.** (1) Export writes one path per line, relative to the playlist file where possible. (2) Import matches by path first, then by metadata (title, artist, duration ± 1 s). (3) Unmatched lines are reported, not dropped. (4) Import into an existing playlist appends.
**Edge cases.** A relative path resolving outside the music folders is still imported if the file exists. `#EXTINF` metadata is used for matching when present. A duplicate line creates a second entry.
**Persistence.** The playlist and its entries.
**Not carried.** PLS, XSPF and pasted lists — deferred parsers, each with its own tests.

### F-13 · Multi-select
**Disposition** Retained · **FR-09** · **AC-09**
**Inputs.** Long-press a row; tap further rows; a batch action.
**Behaviour.** (1) Long-press enters selection with that row selected. (2) Taps toggle; a header shows the count. (3) Batch actions: add to queue, add to playlist, remove from library. (4) Each batch action is one transaction: every selected row is affected or none is. (5) Back exits selection.
**Edge cases.** Selecting a missing track and adding it to the queue adds it, and it is skipped on play. Removing 50 tracks and cancelling at the confirmation changes nothing.
**Persistence.** Session state.

### FR-10 · Folder exclusion *(no audited feature; requirement only)*
**Disposition** Retained · **FR-10** · **AC-10**
**Inputs.** Excluding or re-including a folder.
**Behaviour.** (1) Excluding stops future scans from adding files from that folder. (2) Existing tracks stay in the library and stay playable. (3) A rescan does not mark them missing. (4) Re-including resumes scanning.
**Edge cases.** Excluding the only folder does not empty the library. A file moved between an included and an excluded folder appears once.
**Persistence.** `folder.included`.

### F-08a · Playlist create, rename, delete
**Disposition** Retained · **FR-21** · **AC-22**
**Behaviour.** (1) Create asks for a name, trimmed, non-empty. (2) Rename accepts any non-empty name; an exact duplicate is allowed but the UI warns once. (3) Delete asks for confirmation and says the tracks are not deleted.
**Edge cases.** Deleting the playlist whose tracks are currently queued does not stop playback — the queue is a copy, not a reference.
**Persistence.** `playlist`.

### F-08b · Playlist duplicates
**Disposition** Retained · **FR-22** · **AC-23** · **Corpus** `playlist-ops` PL-01…PL-04
**Inputs.** Adding a track already in the playlist.
**Behaviour.** (1) It is added again as a new entry at the chosen position. (2) Removing one entry leaves the other. (3) Both entries play independently.
**Edge cases.** Adding the same track 50 times creates 50 entries with distinct positions.
**Persistence.** `playlist_track` with a surrogate id — the correction of the old schema's composite key.

### F-08c · Playlist reorder
**Disposition** Retained · **FR-23** · **AC-24**
**Inputs.** A drag.
**Behaviour.** (1) The dragged entry moves to the drop position; positions are rewritten densely from 0 in one transaction. (2) Persisted immediately. (3) The playing track is unaffected.
**Edge cases.** Dragging to the same position is a no-op, not a write. A drag interrupted by a scroll cancels without a write.
**Persistence.** `playlist_track.position`.

### F-08d · Playlist entry removal
**Disposition** Retained · **FR-24** · **AC-24**
**Behaviour.** (1) Removes only that entry. (2) The track stays in the library and in other playlists. (3) Positions are re-densified.
**Edge cases.** Removing the last entry leaves an empty playlist, not a deleted one.

### F-15 · Backup and restore
**Disposition** Replaced · **FR-39…FR-42** · **AC-37, AC-38**
**Inputs.** An export action; a restore action; the old app's backup file.
**Behaviour.** (1) Export writes the new app's own format with a version and a count. (2) Restore validates the whole document before writing anything, then commits in one transaction. (3) Merge is the default; replace requires typing the word. (4) Reading the **old app's** backup (`app:'venx'`, `version:1`) produces a report of what it would do and writes nothing — P1's reader; the importer is P3.
**Edge cases.** A backup from a newer version is refused with a clear message, not half-read. A malformed document is rejected with the field that failed.
**Persistence.** Everything the document carries.

---

## 6. Tranche 2 — playback

### F-17 · Play, pause, next, previous, seek
**Disposition** Replaced · **FR-11, FR-12** · **AC-11, AC-12** · **Corpus** `transport-cases` TR-01…TR-12

**Inputs.** Transport taps; notification actions; headset buttons; a seek gesture.
**Behaviour.** (1) Play starts from the current position; pause holds it. (2) Next advances to the next queue item under the current repeat mode. (3) Previous restarts the current track if more than 3 s have played, otherwise goes to the previous item. (4) Seek clamps to `[0, duration]` and works while paused. (5) Every state change is reflected within 100 ms on every screen that carries a player bar.
**Edge cases.** With no track loaded, transport controls are disabled, not hidden. A missing file on next is skipped with a diagnostics event. Seeking while paused moves the position and does not start playback. A seek beyond the end pauses at the end rather than wrapping.
**Persistence.** Position checkpoint every 10 s and on every track change.
**Not carried.** The page-owned transport; the media session owns it now.
**Captured?** Yes — transport sequences and the resulting state after each step.

### F-18 · Now playing screen
**Disposition** Redesigned · **FR-11, FR-27** · **AC-06, AC-27** · **UI** S2
**Inputs.** Expanding the player bar; tapping the artwork.
**Behaviour.** (1) Shows artwork, title, artist, album, the current seek surface and the transport. (2) The artwork's dominant tone becomes the screen accent, falling back to the token accent when there is no artwork. (3) Queue access is one tap away. (4) Collapsing returns to the previous screen with its state intact.
**Edge cases.** A very long title wraps to two lines and then truncates with an ellipsis. No artwork shows the placeholder, never a blank square. A track change while the screen is open animates the artwork without resetting the seek surface mid-drag.
**Persistence.** None beyond the queue itself.

### F-19 · Queue sheet
**Disposition** Retained · **FR-15, FR-16** · **AC-15, AC-16**
**Inputs.** Opening the queue; a drag; a remove action; a jump.
**Behaviour.** (1) Lists the queue in play order with the current item marked. (2) Drag reorders; the change persists immediately. (3) Remove takes out one item. (4) Tapping an item jumps to it and plays.
**Edge cases.** Removing the item that is playing keeps it playing and moves the cursor to the next item. Reordering while playing does not interrupt audio. An empty queue shows an empty state with a "play the library" action.
**Persistence.** `queue_item.position`.

### F-20 · Shuffle and repeat
**Disposition** Retained · **FR-13, FR-14** · **AC-13, AC-14** · **Corpus** `queue-sequences` Q-01…Q-40
**Inputs.** The shuffle toggle; the repeat control.
**Behaviour.** (1) Repeat cycles off → all → one, and the mode is visible. (2) Turning shuffle on builds a permutation of the queue with the **current track first**, then plays it in that order, each track once before any repeats. (3) Turning shuffle off restores library order but keeps the current track playing. (4) The permutation is persisted.
**Edge cases.** Shuffle on a one-track queue is a no-op. With repeat-one, an explicit next advances — the user's intent beats the mode. Adding a track while shuffled appends it to the permutation rather than reshuffling.
**Persistence.** `queue.shuffle`, `queue.repeat_mode`, `queue_item.shuffle_position`.
**Not carried.** The old page-side `Math.random()` shuffle with no stored order; the permutation is now data.

### F-23 · Volume
**Disposition** Retained · **FR —** · **AC** device
**Behaviour.** (1) Playback follows the system volume; there is no in-app slider in v1. (2) Hardware volume keys work while the app is in front and while backgrounded. (3) On desktop and web, `m` mutes and unmutes.
**Edge cases.** Changing volume never changes the queue or the position. A muted device still reports playing.
**Persistence.** None; volume belongs to the system.

### F-24 · Seek surfaces
**Disposition** Redesigned · **FR-27** · **AC-27**
**Inputs.** A tap; a drag; an accessibility action.
**Behaviour.** (1) Three surfaces ship: line, ring, arc. (2) Each seeks on tap and scrubs on drag, with a 1 s precision bubble while dragging. (3) Each is exposed to accessibility services as a slider whose value is the position in seconds. (4) In Arabic, the surfaces mirror with the layout.
**Edge cases.** A drag that ends outside the control still commits. Dragging past either end clamps. Scrubbing while buffering shows the target position and does not fight the engine's position updates.
**Persistence.** None.

### F-27 · Native playback, media session, background
**Disposition** **New in 2.0** · **FR-18** · **AC-18**
**Inputs.** Play; the screen turning off; the app going to the background; an audio-focus change.
**Behaviour.** (1) Playback continues with the screen off and the app backgrounded, through a foreground service with a visible notification. (2) The media session is the single source of transport truth; the UI reads it and sends commands to it. (3) Transient audio-focus loss (a notification sound, a short call) pauses and then resumes if it was playing; permanent loss (another player taking over) pauses and stays paused. (4) Playback stops when the notification is dismissed.
**Edge cases.** A phone call pauses; when it ends, playback resumes only if it was playing before. Unplugging headphones pauses (F-30). A track that fails to open mid-queue is skipped, not fatal.
**Persistence.** Position and queue as in F-17/F-19.
**Not carried.** The WebView audio path — that exists only in the web client now.

### F-28 · Notification and lock screen
**Disposition** Retained · **FR-19** · **AC-19**
**Behaviour.** (1) The notification shows artwork, title, artist and transport controls. (2) On Android 13 and later it carries a seek bar. (3) Tapping it opens the app on the now-playing screen. (4) Lock-screen controls mirror the notification. (5) Dismissing the notification stops playback and the service.
**Edge cases.** With no artwork the notification shows the placeholder, not a blank icon. A long title truncates rather than pushing the controls off the row.
**Persistence.** None beyond playback itself.

### F-30 · Headset and Bluetooth controls
**Disposition** Retained · **FR-20** · **AC-20**
**Behaviour.** (1) Play/pause, next and previous from a wired headset and from Bluetooth work. (2) Unplugging a wired headset pauses. (3) A Bluetooth disconnect pauses. (4) A headset's double-tap produces exactly one action.
**Edge cases.** A rapid double press does not double-advance (the defect the old app hit with a late `ended`). Pressing next while paused advances and stays paused.
**Persistence.** None.

### F-31 · Gapless
**Disposition** **New in 2.0** · **FR-17** · **AC-17**
**Inputs.** Playback reaching the end of a track whose successor is already prepared.
**Behaviour.** (1) The next track is prepared before the current one ends. (2) On end, playback moves to the prepared track with no audible gap — measured as ≤ 50 ms of silence below −60 dBFS. (3) The prepared track is bound to the generation it was prepared for and is promoted only if that generation and the ended track match.
**Edge cases.** Any user transition — skip, seek into another track, queue edit, shuffle toggle — invalidates the prepared track and forces a normal transition. MP3 gapless depends on encoder delay; the measurement is recorded **per format**, and a format that cannot meet 50 ms is recorded as a limitation, not hidden.
**Persistence.** None; gapless is a transition behaviour.
**Not carried.** Nothing — the old app had no gapless at all (the audit's one Missing feature).

---

## 7. What the two tranches already show

1. **Four sub-behaviours are blocked on D-09** (F-02 genre/folder, F-03 favourites chip, F-07 folder entry, F-10 entirely). Written as far as the requirements allow, no further.
2. **F-04 and F-06 depend on one shared function** — the normaliser — and it must be the same code that writes the index. Specified separately they would have produced two normalisers and the "مكتبه" / "مكتبة" failure would have survived.
3. **F-17 and F-31 pull in opposite directions on purpose**: the generation counter that makes stale callbacks inert (F-17) would also discard the track gapless prepared (F-31) unless the prepared handle is bound to the next generation. The spec now says both, in the same place.
4. **F-20's shuffle is data, not a dice roll.** The old app stored a permutation in memory (`player._order`) and lost it on restart; the new one persists it, which is what FR-14 and AC-14 actually require.
5. **F-15 is two behaviours with two owners** — reader in P1, importer in P3 — stated at feature level as well as in the database document.

---

## 8. Status and next tranches

| Tranche | Contents | Status |
|---|---|---|
| 1 | **11 features** — F-01, F-02, F-03, F-04, F-06, F-07, F-09, F-13, F-16, F-08a–d, F-15 — **plus two requirement-only behaviours** (FR-06 track detail, FR-10 folder exclusion) | **Written** |
| 2 | **10 features** — F-17, F-18, F-19, F-20, F-23, F-24, F-27, F-28, F-30, F-31 | **Written** |
| 3 | **6 features** — F-37, F-38, F-39, F-40, F-42, F-43 (catalogue and download) | next |
| 4 | **10 features** — F-25, F-26 (lyrics), F-44…F-51 (language, storage, diagnostics, about, platforms) | then |
| Pending D-09 | F-02 (genre/folder), F-03 (favourites chip), F-07 (folder entry), F-10 | not specified until he answers |

When tranches 3 and 4 are written, P1-C1 is met for the 35 features that have a requirement plus the two requirement-only behaviours, and P1-C2's corpus can be captured against this document instead of intuition.
