# P1 · W0 — BEHAVIOUR SPECIFICATION

**Document 15 · W0 deliverable, in progress**
Started 23 December 2026, after Ahmed's approval of P1 ("كمل", 16:45)
Revision 2 (23 Dec, 17:00): feature ids re-keyed against the matrix, tranche 2 added
Revision 3 (23 Dec, 17:10): tranche 3 added — catalogue sources and the seven catalogue behaviours that have no audited feature
Revision 4 (23 Dec, 17:20): tranche 4 added — lyrics, settings, diagnostics and platforms. **P1-C1 met for the authorised scope: 35 features + 15 requirement-only behaviours**
Closes P1-C1 (every in-scope feature has a written behaviour) and feeds P1-C2 (the corpus)

---

## 0. A correction to revision 1, and why it is here rather than hidden

Revision 1 of this document numbered its features from memory instead of from `FEATURE_TRACEABILITY_MATRIX.md`. Seven headings were wrong: search was called F-05 (that is the A–Z rail, deferred), missing files were called F-08 (that is playlists), folder exclusion was called F-16 (that is missing files), and the five playlist and backup behaviours were called F-21…F-25 (those are sleep timer, speed, volume, seek surfaces and the lyrics page). The behaviour text was right; the labels were not, and a wrong label in a specification becomes a wrong test.

Revision 2 fixes the ids against the matrix. **Two conventions are now explicit:** a heading keyed `F-nn` is an audited feature and carries its disposition; a heading keyed `FR-nn` is a requirement with **no audited feature** behind it, and it says so. The count in §7 is corrected with it: tranche 1 is **11 features plus two requirement-only behaviours**, not "16 features".

---

## 1. What W0 is, and what it is not

W0 writes down what the product does, in terms a test can fail against. It is the input to the corpus, the tests and the UI port, and it is the phase's first deliverable because **in a rebuild, behaviour that is not written down is behaviour that gets invented**.

**Scope rule.** P1 is authorised on the **36 features the matrix puts in v1**. Four of them had a part waiting on D-09: F-02's genre and folder groupings, F-03's favourites chip, F-07's folder entry point and F-10 Favourites. **D-09 was decided on 23 December** (main, on Ahmed's instruction — `DECISIONS_LOG.md` §2.1) and all four are now specified below, with FR-52 and AC-41 added for Favourites. Nothing in this document is pending a decision.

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
**Decided 23 Dec (D-09).** Both groupings are in v1 and both are projections of the same data, not separate screens built twice.
**Genre.** The key is the track's genre tag, trimmed and otherwise unmodified; a track with no genre sits in one bucket shown last, labelled in the user's language. Two spellings of one genre are two groups: the old app did not normalise genre names, and nothing in the corpus licenses inventing a merge rule. The genre screen lists its tracks sorted by artist.
**Folder.** The key is the track's folder path; the screen shows the folder's own name, and when two folders share that name the parent component is shown beside it. A full path never appears on screen. The folder screen lists its tracks sorted by title.
**Captured.** `library-cases` `lb-folders` records both, including the two folders named "Second" disambiguated by their parents.

### F-03 · Filter chips
**Disposition** Redesigned · **FR-04** · **AC-04**
**Inputs.** Tapping a chip: all, untagged, no cover, favourites.
**Behaviour.** (1) Each chip shows a live count. (2) Selecting a chip filters the current tab. (3) Counts come from the same query as the list. (4) "Untagged" and "no cover" combine; "favourites" does not combine with them in v1.
**Edge cases.** Zero-count chips are shown and disabled, never hidden — a user who expects a chip and cannot find it assumes the feature is broken.
**Persistence.** Session only.
**Decided 23 Dec (D-09).** The favourites chip filters the surface it sits on to tracks whose favourite flag is set, and its count is the number of flagged tracks **in that surface's own scope**, not in the library. With nothing marked it shows 0 and stays in place rather than disappearing, so the row of chips does not move between sessions.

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
**Behaviour.** (1) The query is normalised by the same function that produced the stored columns: harakat stripped, alef forms folded to ا, teh marbuta folded to ه, yeh folded to ي. (2) Matching runs over `track_fts` across title, artist and album. **The rank is a preference over which field matched**: a row whose title matched comes before a row whose artist matched, which comes before a row whose album matched. It is not an ordering over row values, and `ORDER BY title, artist, album` is not an implementation of it — that would sort by the title string, not prefer a title match, and a track whose album matched but whose title sorts early would come first. The repository computes the rank per row from the column the match came from. (3) Results list with the matched field visible. (4) An empty query returns to the library. (5) One-character queries do not search.
**Edge cases.** "مكتبه" finds "مكتبة"; "احمد" finds "أحمد"; "مَكْتَبَة" finds "مكتبة". A query of only harakat returns nothing and does not error. Latin text matches Latin text; the Arabic-to-Latin name forms the old app used are for **catalogue** queries (F-32), not the library.
**Persistence.** None.
**Not carried.** `LIKE` over three columns. The index supplies the matching; the field rank is computed by the repository and no engine score is used, because FTS4 has none.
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
**Decided 23 Dec (D-09).** The folder entry point opens the folder grouping: folders sorted by name, each row showing its name, its parent when the name is ambiguous, and its track count; tapping one opens its tracks sorted by title. The genre entry point opens the genre grouping with the same shape, sorted by name, tracks sorted by artist. Both are the same detail screen driven by the grouping kind — one implementation, as the matrix requires.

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

### F-10 · Favourites
**Disposition** Retained · **FR-52** · **AC-41** · **Corpus** `library-cases` `lb-favourites`
**Inputs.** The favourite control on the player, on a library row and on a queue row; the favourites chip.
**Behaviour.** (1) The control toggles one boolean on one track. (2) The flag is a column on the track, not a second store, and there is no favourites playlist behind it. (3) The favourites list is the flagged tracks in library order — not most-recently-marked first, because there is no marked-at column and none is being added. (4) The chip's count is the number of flagged tracks in the surface it filters. (5) The flag survives a restart and is carried in the backup file.
**Edge cases.** Marking from the queue marks the track, not the row: one track in two rows is one favourite. Unmarking from the favourites list removes the row from that list and does not stop playback if it is the row that is playing. A track removed from the library takes its flag with it, and restoring it from the backup restores the flag.
**Persistence.** The track's favourite column; exported in the backup and reconciled on import.
**Not carried.** A favourites playlist (the old app had none either) and a "recently favourited" sort, which would need a timestamp the schema does not carry.
**Captured?** `lb-favourites` records the list order for a fixture with two flagged tracks.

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

## 7. Tranche 3 — catalogue

The catalogue is the part of the product where "one feature" hides seven behaviours. The audit audited six *sources* and one *download*; the fan-out, the preview, the per-source rows, the health, the add-without-download, the attribution and the keys were never features, they were plumbing. They are specified here under their requirement ids, because that is what they are.

### FR-32 · Search fan-out *(no audited feature; requirement only)*
**Disposition** Retained in substance, rebuilt · **FR-32** · **AC-31**

**Inputs.** A query of two characters or more; the enabled sources; the keys present.
**Behaviour.** (1) The query goes to every enabled source in parallel, each with a 6 s timeout. (2) Results appear per source as each answers; a slow source never blocks a fast one. (3) A source with no key is **not queried and does not appear** — it is absent, not failing. (4) A new search supersedes the previous one: late results from the old query are discarded by a search generation counter. (5) Local library results are never blocked by the catalogue. (6) Cancelling the search cancels outstanding requests.
**Edge cases.** A source that times out is reported as `Failed(retryable)`, never as an empty list. A query that returns nothing from any source shows the empty state plus the list of sources that answered. A query typed while offline marks every source unreachable and leaves the library search working.
**Persistence.** None for the query; source health as below.

### FR-34a · Per-source rows and de-duplication *(no audited feature; requirement only)*
**Disposition** Retained · **FR-34a** · **AC-31**
**Behaviour.** (1) Each row shows title, artist, duration, a source badge and the licence where the source provides one. (2) Rows are grouped by source in a fixed order. (3) Across sources, a light de-duplication keeps one row per (title, artist, duration rounded to 3 s), preferring a full file over a clip and then the earlier source in the order. (4) The surviving row names the source it came from.
**Edge cases.** Two genuinely different recordings with the same title and length within 3 s collapse to one; the loser's source is listed in the row's detail so nothing is hidden. A clip and a full file of the same track are **not** duplicates — the clip is dropped, the full file kept.
**Not carried.** The old app's unordered merge, which let a clip shadow a full file depending on which request finished first.

### FR-34b · Source health and honest failure *(no audited feature; requirement only)*
**Disposition** New in substance · **FR-34b** · **AC-32**
**Behaviour.** (1) Each source has a state — ok, degraded, failing — with a reason code and a timestamp. (2) A failing source shows a failure row with its reason and a retry action, never an empty result. (3) Three consecutive failures mark a source failing until a manual retry succeeds. (4) Health is stored and survives a restart. (5) The Sources screen shows all eight with their state.
**Edge cases.** A busy response counts as a failure with `BUSY`, not as success with no rows — the correction the audit made to VX-051. A source disabled by the user shows "disabled", which is not a failure.
**Persistence.** `catalogue_health`.

### FR-33 · Preview *(no audited feature; requirement only)*
**Disposition** Retained · **FR-33** · **AC-33**
**Behaviour.** (1) For a source that declares preview capability, a play control previews the item inline. (2) Previewing pauses library playback, remembers the track and position, and restores them **paused** when the preview stops or ends. (3) A preview never enters the library, the queue or the play history. (4) A source that does not declare previews renders no control at all.
**Edge cases.** Two previews in a row stop the first. A preview interrupted by a call pauses and does not auto-resume. Leaving the screen stops the preview.
**Persistence.** None.

### FR-36 · Add without download *(no audited feature; requirement only)*
**Disposition** Retained · **FR-36** · **AC-35**
**Behaviour.** (1) A catalogue track can be added to the queue or a playlist without downloading. (2) Playing it streams from the source. (3) Offline, a not-downloaded catalogue track shows "needs a download" and is skipped rather than failing silently. (4) Downloading later replaces the streamed entry in place, keeping its queue position.
**Edge cases.** A queue of five streamed tracks where the network drops mid-track: the current track fails with a retryable error and the queue pauses; it does not skip to the next without saying so.
**Persistence.** The queue item and its origin.

### FR-37 · Attribution *(no audited feature; requirement only)*
**Disposition** Retained · **FR-37** · **AC-36**
**Behaviour.** (1) Every catalogue row shows its source and, where the source provides one, its licence and author. (2) Track detail for a downloaded catalogue track keeps the attribution. (3) The about screen lists all eight sources with their licences and links.
**Edge cases.** A source that provides no licence says "licence not stated by the source", not "unknown" and not blank.
**Persistence.** Attribution is stored with the downloaded track.

### FR-38 · Disable a source, and keys *(no audited feature; requirement only)*
**Disposition** Retained · **FR-38** · **AC-32**
**Behaviour.** (1) A source can be disabled; it is not queried, it does not appear in results, and its downloaded tracks remain playable. (2) A keyed source with no key shows "needs key" with an entry field, and is not queried. (3) A key is validated with one test request before it is saved; a rejected key is not stored. (4) Removing a key disables the source.
**Edge cases.** A key that stops working turns the source to failing with `AUTH`, and the Sources screen asks for it again rather than silently dropping the source.
**Persistence.** Source enabled flag in `source`; the key wrapped by the platform keystore (A-12).

### F-37 · iTunes catalogue (30-second previews)
**Disposition** Retained · **FR-32, FR-37** · **AC-31, AC-36**
**Inputs.** A search; a preview tap.
**Behaviour.** (1) Rows come from the iTunes search API and are marked `kind: preview`. (2) Each row is labelled **clip** wherever it appears, including in the queue. (3) A clip plays for its own length (typically 30 s) and ends. (4) Clips are **not downloadable and not addable to the library** — preview only.
**Edge cases.** A clip that reports no length is treated as 30 s. A clip that fails to load is a failure on that row, not on the source.
**Not carried.** The old app's ambiguity where a clip could be added like a full track; the label and the restriction now make it impossible.

### F-38 · Internet Archive, Great 78, Netlabels, Musopen
**Disposition** Retained · **FR-32** · **AC-31**
**Behaviour.** (1) One implementation, parameterised by collection — four sources, one code path. (2) Each has its own control query that must return rows. (3) Rows carry the collection's licence where the metadata provides one. (4) Playing streams the file; downloading is offered (F-42).
**Edge cases.** A collection that returns metadata with no playable file yields a row marked unplayable rather than a row that fails on tap. `numFound` of zero from a control query is a failing source, not an empty one.

### F-39 · LibriVox
**Disposition** Improved · **FR-32** · **AC-31**
**Behaviour.** (1) Queries go to the Archive's `librivoxaudio` collection, not the retired-style endpoint — the VX-052 correction. (2) Each row is a **chapter**, with its book as the album and the author as the artist. (3) Playing and downloading behave as F-38.
**Edge cases.** A book with 40 chapters yields 40 rows, ordered by chapter number. A chapter with no duration is shown without one rather than as 0:00.
**Not carried.** The exact-title parameter that made search find only titles already typed in full.

### F-40 · Wikimedia Commons
**Disposition** Improved · **FR-32, FR-34b** · **AC-31, AC-32**
**Behaviour.** (1) The search accepts Commons' own results, including OGG reported as `application/ogg` — the VX-051 correction. (2) One retry on a busy response; a second busy is `Failed(BUSY, retryable)`. (3) Rows show the file's licence from the Commons metadata.
**Edge cases.** A busy response that arrives as HTTP 200 with a `cirrussearch-too-busy-error` body is a failure, not an empty result. A file whose mime is an image despite the query is dropped before it becomes a row.
**Not carried.** The `/^audio\//` mime gate that dropped 8 of 20 rows on the query "piano".

### F-42 · Download
**Disposition** Retained · **FR-35** · **AC-34**
**Inputs.** A download action; a cancel; a retry.
**Behaviour.** (1) The file downloads to a temporary location with progress and a cancel action. (2) The size cap is enforced during the transfer. (3) On completion the bytes are **sniffed** — the file must parse as a supported container — and only then moved into the library's storage (SR-17). (4) The track becomes a local track with `origin: catalogue`, `local_uri` set and its attribution kept. (5) A failed or cancelled download leaves no file.
**Edge cases.** An HTML error page labelled `audio/mpeg` is rejected at the sniff and reported as a failed download. Re-downloading a track replaces the file atomically. A download that completes while offline-only mode is on still lands and is playable.
**Persistence.** `download` rows and the resulting track.
**Not carried.** Downloading into an arbitrary folder chosen per file; v1 downloads into app storage, with the option of a chosen folder where the platform allows it.

### F-43 · Offline playback of a downloaded track
**Disposition** Retained · **FR-35** · **AC-34**
**Behaviour.** (1) A downloaded track plays with the network off, indistinguishably from a local track. (2) If its file is deleted outside the app, it is marked missing like any local track. (3) Its attribution stays visible.
**Edge cases.** A track downloaded on one device is not expected on another — there is no sync in 2.0.
**Persistence.** As F-42.

---

## 8. Tranche 4 — lyrics, settings, diagnostics, platforms

### F-25 · Lyrics page
**Disposition** Redesigned · **FR-29, FR-30** · **AC-29**
**Inputs.** Opening lyrics from the player; tapping a line; scrolling.
**Behaviour.** (1) Full-screen lyrics over the artwork, with the current line highlighted within 200 ms of the audio reaching it. (2) Each line is laid out with its own direction, so an English title inside an Arabic song does not reorder the line around it. (3) Tapping a line seeks to its timestamp. (4) Manual scrolling pauses auto-follow for 5 s, then resumes. (5) A plain (untimed) lyric shows without highlighting and without a seek target.
**Edge cases.** A file with timestamps out of order is sorted before display, not rejected. No lyrics shows an empty state naming the two places the app looked.
**Persistence.** None; the offset (FR-31) is per track.

### F-26 · Lyrics lookup chain
**Disposition** Replaced (partial) · **FR-29** · **AC-29**
**Behaviour.** (1) The chain is: embedded tag → sidecar `.lrc` beside the file → nothing. (2) Encodings tried in order: UTF-8, UTF-16 with BOM, Latin-1. (3) Timestamps `[mm:ss.xx]` and `[mm:ss.xxx]` both parse, and a line may carry several timestamps. (4) A malformed line is skipped; the rest of the file still loads. (5) A track with no lyrics is not re-checked on every open within a session.
**Edge cases.** A sidecar with a different extension (`.LRC`, `.lrc.txt`) is not picked up — the rule is exact. A file with only metadata tags and no timed lines renders as plain.
**Not carried / deferred.** The network lookup (LRCLIB) and the paste-a-lyric path are **deferred pending D-09**: a network call the privacy promise has to justify, and it must be opt-in if it ever returns.

### F-46 · Language and direction
**Disposition** Retained · **FR-44** · **AC-26**
**Inputs.** A language switch.
**Behaviour.** (1) Arabic and English, switchable at runtime without a restart. (2) The whole interface follows, including the direction of the layout, the seek surfaces and the navigation gestures. (3) Numbers, durations and positions stay left-to-right inside their own fields. (4) The choice persists. (5) Arabic body text uses the taller line height from the tokens.
**Edge cases.** A Latin artist name inside an Arabic sentence keeps its own direction and does not reorder the sentence. A screen with no Arabic translation falls back to English and is counted in the key-parity check, which must be zero.

### F-47 · Themes
**Disposition** Redesigned (partial) · **FR-26** · **AC-26**
**Behaviour.** (1) Three themes ship: Ink, Porcelain, AMOLED. (2) The default follows the system light/dark setting; a manual choice overrides it and persists. (3) Switching applies without a restart. (4) The artwork's dominant tone is an **accent token**, not a theme — it tints controls and never creates a fourth theme.
**Edge cases.** AMOLED's true-black background still meets contrast for body text. A device in high-contrast mode is not fought: the app keeps its token contrast and does not invert.
**Pending D-09.** None — D-04 decided three themes. Dune and Tide remain deferred to P8.

### F-44 · Web storage
**Disposition** Replaced · **FR-49** · **AC-40**
**Behaviour.** (1) The web client keeps its library in IndexedDB with the same logical tables as the native schema. (2) An upgrade from version 3 to 4 preserves existing data. (3) Quota exhaustion produces a clear error and a way to free space, never a silent partial write. (4) A failed transaction leaves the previous state intact.
**Edge cases.** Two tabs open: the second tab's writes do not silently overwrite the first's; the app detects a newer version and reloads rather than corrupting.
**Not carried.** The old per-store ad-hoc migrations; versioned upgrade functions with a test each.

### F-45 · Settings integrity
**Disposition** Replaced · **FR —** · **AC** covered by integration tests
**Behaviour.** (1) Settings live in one table with atomic writes. (2) A row that fails validation is ignored and its default used; the app never crashes on a bad setting. (3) An unknown key written by a newer version is preserved, not deleted.
**Edge cases.** A partially written settings row cannot exist, because writes are transactional — which is why the old checksum-and-backup-copy trick is not rebuilt.
**Not carried.** The checksum plus shadow copy plus recovery path; atomicity replaces all three.

### F-48 · Web offline shell
**Disposition** Retained (web only) · **FR-49** · **AC-40**
**Behaviour.** (1) The web client loads its shell from cache when offline. (2) A new build replaces the cache on the next load and does not serve a stale shell indefinitely. (3) The native apps have no service worker at all.
**Edge cases.** A half-downloaded new cache keeps serving the old shell until the new one is complete.
**Not carried.** Nothing; this is the one part of the old web build that was already right.

### F-50 · Diagnostics
**Disposition** Redesigned · **FR-46** · **AC-39**
**Inputs.** An export action; a failure occurring.
**Behaviour.** (1) A bounded ring buffer records structured events: area, code, counts, durations, versions. (2) It never records a file path, a track title, an artist, a device identifier or a catalogue key. (3) Export writes a single small file the user can send. (4) The bundle includes the app version, the build, the Android version and API level, the device class (not its id), the library size and the last N failures.
**Edge cases.** A failure during a scan records the count of skipped files and the reason codes, not their names. Exporting with an empty buffer produces a valid file that says so.
**Persistence.** The ring buffer survives a restart and is bounded so it cannot grow without limit.

### FR-45 · Storage view *(no audited feature; requirement only)*
**Behaviour.** (1) Shows library size, artwork cache size and download size. (2) Offers a clear-cache action for artwork only. (3) Numbers refresh when the screen opens, not on a timer.
**Edge cases.** A clear-cache action during playback does not disturb the playing track's artwork in memory.

### FR-47 · About *(no audited feature; requirement only)*
**Behaviour.** (1) Shows the app name (Venx Player), version, build number and application id. (2) Lists the licences of every bundled library. (3) Lists the eight sources with their attribution and links.
**Edge cases.** The old app's identity is never shown here; this screen describes the new app only.

### FR-48 · Desktop client *(no audited feature; requirement only)*
**Behaviour.** (1) Opens a folder, indexes it and plays from the shared core. (2) Three-pane layout, lyrics dock, queue and downloads drawer, command palette (UI D1–D4). (3) Audio backend per D-02. (4) A 10,000-track library opens and searches within the NFR thresholds.
**Edge cases.** A file the OS reports as present but unreadable is marked missing with a reason, as on the phone.

### FR-49 · Web client *(no audited feature; requirement only)*
**Behaviour.** (1) Plays files the user chooses, keeps its library in IndexedDB, and works at three breakpoints. (2) The queue behaves per F-17…F-20 through its own implementation, validated by `corpus-web`. (3) The offline shell behaves as F-48 (web).
**Edge cases.** A file whose format the browser cannot decode is marked unplayable with a clear message, not a silent skip.

### FR-50 · Cross-platform import *(no audited feature; requirement only)*
**Behaviour.** (1) An export from the phone imports on the desktop and on the web with the same reconciliation report and the same four buckets. (2) Artwork and downloads are not carried; metadata and playlists are.
**Edge cases.** An export that references tracks absent on the new platform reports them as unmatched rather than creating phantom rows.

### FR-51 · Keyboard shortcuts *(no audited feature; requirement only)*
**Behaviour.** (1) Space toggles play; ←/→ seek ±5 s; ↑/↓ volume; `/` focuses search; `n`/`p` next and previous; `m` mute. (2) Shortcuts work on desktop and in the web client, and are listed in a shortcuts sheet. (3) A shortcut never fires while a text field has focus, except `/` and Escape.
**Edge cases.** Holding ← seeks repeatedly at the OS key-repeat rate without queueing dozens of seeks.

---

## 9. What the four tranches show

1. **D-09 was decided on 23 December** and its four sub-behaviours are written; the LRCLIB lookup in F-26 stays out of v1 by that decision.
2. **F-04 and F-06 depend on one shared function** — the normaliser — and it must be the same code that writes the index. Specified separately they would have produced two normalisers and the "مكتبه" / "مكتبة" failure would have survived.
3. **F-17 and F-31 pull in opposite directions on purpose**: the generation counter that makes stale callbacks inert would also discard the track gapless prepared, unless the prepared handle is bound to the next generation. The spec says both, in one place.
4. **F-20's shuffle is data, not a dice roll.** The old app kept a permutation in memory (`player._order`) and lost it on restart; the new one persists it, which is what FR-14 and AC-14 require.
5. **The catalogue is seven behaviours wearing one name.** Fan-out, preview, rows, health, add-without-download, attribution and keys had no audited feature because the audit audited sources, not plumbing. Three of them carry the audit's own corrections (busy-as-empty, the mime gate, the exact-title parameter).
6. **De-duplication across sources is now a rule, not an accident** — full file beats clip, then fixed source order, and the losing source stays visible.
7. **The artwork accent is a token, not a fourth theme.** The old app treated it as a theme variant, which is how its five variants became a combinatorial contrast problem.
8. **The old settings checksum is deliberately not rebuilt.** Transactional writes remove the failure it guarded against; keeping it would be copying a workaround for a bug the new schema cannot have.
9. **Desktop and web behaviours are specified even though they ship in P6 and P7**, because the specification belongs to the product, not to a phase.

---

## 10. Status

| Tranche | Contents | Status |
|---|---|---|
| 1 | **11 features** — F-01, F-02, F-03, F-04, F-06, F-07, F-09, F-13, F-16, F-08a–d, F-15 — plus FR-06 and FR-10 | **Written** |
| 2 | **10 features** — F-17, F-18, F-19, F-20, F-23, F-24, F-27, F-28, F-30, F-31 | **Written** |
| 3 | **6 features** — F-37, F-38, F-39, F-40, F-42, F-43 — plus FR-32, FR-33, FR-34a, FR-34b, FR-36, FR-37, FR-38 | **Written** |
| 4 | **8 features** — F-25, F-26, F-44, F-45, F-46, F-47, F-48, F-50 — plus FR-45, FR-47, FR-48, FR-49, FR-50, FR-51 | **Written** |
| 5 | **1 feature** — F-10 Favourites — plus the F-02 groupings, the F-03 favourites chip and the F-07 folder entry | **Written after D-09 was decided, 23 Dec** |
| **Total** | **36 features + 15 requirement-only behaviours** | **P1-C1 met in full** |
| Still deferred by decision | F-26's network lookup (LRCLIB) | out of v1 by D-09; opt-in if it returns |

**What this closes.** P1-C1 asked that every in-scope feature have a written behaviour. With D-09 decided, that is true for all **36 features** and the 15 behaviours that have no audited feature behind them. The only behaviour still outside v1 is the LRCLIB lookup in F-26, and that is a decision, not a gap.

---

## 11. Queue and playback decisions taken on 23 December

These come from the build side's queue and playback review (70 behaviours, each labelled by source) and are recorded as A-21 to A-26. Each is one sentence a tester can fail.

| # | Rule | Source |
|---|---|---|
| 1 | **A launch restores the session**: the queue, the current row, its position, the shuffle order and the repeat mode come back as they were, and playback stays paused until asked | A-21 |
| 2 | **Next on the last row with repeat off pauses the track at its end.** No rewind: the position stays where the track ended, and play starts that track again from 0:00 | A-22 |
| 3 | **Previous above 3 s restarts the current row; at 3 s or less it plays the previous row; on the first row it restarts and never wraps; shuffled, it walks the permutation backwards** | A-23 |
| 4 | **Play, pause, next, previous and seek accept any connected controller. Shuffle, speed and repeat accept only the app itself and its own notification**, identified by uid or by the platform's notification-controller flag, never by package name; a refusal is a permission error, counted | A-24, A-27, SR-22 |
| 5 | **The app decides the order, the engine plays it.** The engine receives the queue already in play order and its own shuffle is off | A-25 |
| 6 | **A track added while shuffle is on joins the permutation** at the position after the current row, so it plays in its turn | A-26 |
| 7 | **The repeat control has three states in every surface**, including the widget and the notification | A-26 |
| 8 | **The queue is topped up when five or fewer rows are ahead.** One number, in one place | A-26 |
| 9 | **The end rule never reads a clock.** A real end advances whatever the track's length; only the track's identity decides whether an end has already been acted on | A-26, and the 1.2 s guard that stalls anything shorter |
| 10 | **One permutation per selection.** Shuffling permutes once; the queue is not permuted again on the way in | A-26 |
| 11 | **The queue sheet lists the play order** with the current row marked, not the array order | A-26 |

**Captured, and now contradicted by a decision.** Two corpus cases record the legacy behaviour that rules 6 and 9 change: `q-insert-next` (an inserted row that plays) and the short-track stall that the corpus does not yet carry. The corpus is evidence of what the old app did, not a target: where a decision above differs, the decision wins and the case is marked as a recorded difference.

**Next in P1:** P1-C2 — capture the corpus against this document. The harness is specified in §4 and the cases are named per feature above. After that, P1-C3…P1-C5 (contracts, schema, queue machine) are the first code, built against what is written here.
