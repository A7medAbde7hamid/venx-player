# Remediation log

Nothing is pushed or deployed.

## 0.2.121 (shipped before the audit)
- `js/main.js` - one-time accent migration (`accentModel: 2`, `accent: 'art'`).
- `js/views.js` - accent row rebuilt; seek label looked up in the style table.
- `js/i18n.js` - `accentArt`, `accentTheme`, `accentFixed`.
- `css/familiar.css` - accent grid, cover row, mini-player button and theme tile
  take the accent.
- `js/seekstyles.js`, `js/seek.js`, `css/seek.css` - eight distinct styles.

## After 0.2.121, committed, not yet built
- `js/i18n.js`, `js/views.js` - "Seven shapes" replaced by a count from the
  style table (`seekHint` takes `{n}`).

## 0.2.122
- `js/db.js` - `SCHEMA_VERSION`, `recordSchemaVersion()`, `newerLibraryVersion()`.
- `js/main.js` - refuse to run on a library written by a newer build, and record
  the schema version on every clean boot. Nothing is deleted or migrated.
- `js/views.js` - Wi-Fi transfer warns once when the network is not private
  (open Wi-Fi or a VPN), then starts on the next press; never blocks.
- `js/native.js` - `wifiPrivacy()` bridge.
- `android/.../VenxMediaPlugin.java` - `wifiPrivacy` plugin method.
- `AndroidManifest.xml` - `ACCESS_WIFI_STATE` (normal permission, no prompt);
  the VIEW filter now accepts `content:` audio only, not `file:`.
- `js/i18n.js` - three new keys; also removed seven English Wi-Fi strings that
  sat inside the Arabic table and were overriding the Arabic wording on the
  transfer sheet (pre-existing bug, invisible until the i18n test ran).
- `css/familiar.css` - `.wifi-warn`.
- `tools/verify/accent-migration.mjs` - new test.

## 0.2.123
Ahmed removed two seek styles ("امسحهم مش عايزهم").
- `js/seekstyles.js` - `dial` and `bigtime` removed from `STYLES` and their
  markup and paint cases deleted; header comment corrected.
- `js/seek.js` - header comment: six styles.
- `css/seek.css` - the dead `.sk-dial*` and `.sk-bigtime*` rules removed.
- `js/i18n.js` - dead style labels removed (seekRuler, seekLens, seekGrip,
  seekSplit, seekBubble, seekGhost, seekDial, seekEdge, seekPlayring, seekSide).
- Saved styles fall back to `bar` automatically: `seekUI.mount()` already ran
  `isStyle(s.seek) ? s.seek : 'bar'`, so an install saved on dial or bigtime
  opens on bar, and the stored value is rewritten to bar on mount so what is
  saved matches what is on screen. Verified by driving the app: seeding dial and
  bigtime both land on `seek-host is-bar`, the settings label resolves to Bar,
  and no page errors fire.

## 0.2.124
Ahmed: the sung line should take the theme accent, and the lyrics background
should be glass.
- `css/familiar.css` - the lyrics page is now a frosted pane: the cover stays
  behind it (`blur(70px) saturate(1.55) brightness(.62)`), a `::before` layer
  does the frost (`backdrop-filter: blur(34px) saturate(1.35) brightness(.94)`)
  over a scrim, and a `::after` vignette lets the edges fall away. The sung line
  takes the accent lifted 26% toward white; every other line keeps its dim
  white. The close button, the language chip and the -0.2/+0.2 chips sit on
  their own small panes so they stay readable on any cover.
- Measured contrast of the sung line against the glass behind it: 7.59:1 on a
  dark cover, 4.49:1 on a forced-white cover.
- `css/familiar.css` - the offset chips are transport, so they are forced
  left-to-right: in Arabic the minus was rendering after its number.
- Fallbacks: `@supports not (backdrop-filter)` and
  `(prefers-reduced-transparency: reduce)` both return the opaque panel. The
  media query is recognised by the engine but cannot be emulated in this
  Chrome, so that branch is written and not rendered.

## 0.2.125
H1 and H2, both approved by Ahmed on 2026-12-19 12:29.
- `android/app/src/main/res/xml/data_extraction_rules.xml` (new) - cloud backup
  and device transfer exclude `root/app_webview`, the `database` domain,
  `file/downloads` and the caches.
- `android/app/src/main/res/xml/backup_rules.xml` (new) - the same rules for
  API 30 and below.
- `AndroidManifest.xml` - `fullBackupContent` and `dataExtractionRules` added;
  `allowBackup` stays true so settings still restore.
- `js/db.js` - `onlineLookups: true` default and `lookupsEnabled()`.
- `js/meta.js`, `js/lyrics.js`, `js/translate.js` - every remote lookup asks the
  gate first; with it off no request is made and no negative cache is written.
- `js/views.js`, `js/main.js`, `js/i18n.js`, `index.html` - the Settings row,
  its toggle, the toast, the cloud icon and the four strings in both languages.

## 0.2.126 – 0.2.130 (backfilled)
These five builds were shipped to Ahmed before this log caught up, so the
entries are short and name only what changed. All of them are playback-feel
work he reported from his own phone.
- 0.2.126 – superseded before delivery; widget layout experiment, no shipped
  change of its own.
- 0.2.127 – `js/player.js`, `js/library.js`, `js/views.js`: the screen switches
  on the tap instead of waiting for the bridge, an honest `loading` state, and
  a bounded object-URL cache (`MAX_RESOLVED`) replacing the leak recorded as
  B10. `VenxWidgetProvider.java` and the two widget layouts rebuilt as a short
  wide card.
- 0.2.128 – widget control order (previous, play, next) at both sizes; the
  `/v1/hello` handshake; `docs/protocol/pairing-v1.md`.
- 0.2.129 – `css/familiar.css`, `js/views.js`: the transport row is five light
  icons at one weight with no filled disc, and the loading ring sits at icon
  weight.
- 0.2.130 – `css/familiar.css`: the mini player's play button is a light icon
  instead of an accent-filled disc, its progress bar is inset inside the card
  and stops clear of the button, and the cover is rounded and inset. Measured:
  with a red cover the accent resolves to `204 45 30` and the mini player's
  progress fill computes to `rgb(204, 45, 30)`.

## 0.2.131 - playback continuity
The audio-depth stage starts here. Gapless was already the mechanism on the
phone (one ExoPlayer, the whole queue handed to it, `pauseAtEndOfMediaItems`
false); what was missing was any evidence for it, and a fade that survived the
screen going off.

- `android/app/src/main/java/com/venx/music/MediaPlaybackService.java` - the
  join is now counted instead of assumed: `transitions`, `rebufferJoins` (a
  join that had to refill the buffer) and `audioUnderruns` (the audio track ran
  dry, from an `AnalyticsListener`). The fade moved here: `crossfadeMs` is a
  static the page sets, `baseVolume` is the level the page asked for, and a
  50 ms ramp applies `baseVolume * fadeGain` from the player's own clock. The
  ramp only runs while sound is coming out and a fade is on, so a fade that is
  off costs nothing. A page timer cannot do this job: Android throttles the
  WebView the moment the screen goes off, which is exactly when a fade matters.
- `android/app/src/main/java/com/venx/music/VenxMediaPlugin.java` - `setVolume`
  now sets the base level through the service, new `setCrossfade`, and the three
  join counters plus `crossfadeMs` added to `diagnostics`.
- `js/player.js` - `fadeCurve()` is the one pure definition of the curve (the
  service draws the same one). The page sends the un-faded level on the phone
  and applies the fade itself in a browser tab, from a 50 ms loop that only runs
  while a fade is on. The next track's source is warmed in a tab, where opening
  a file is the slow part of a join.
- `js/native.js` - `setCrossfade`.
- `js/diag-lines.js`, `js/i18n.js` - Device check says how many joins happened,
  how many refilled the buffer and how many dropped audio, and what the fade is
  set to. The old "transition: N ms" line is gone: a wall-clock delta across a
  gapless join measures the wrong thing.
- `tools/fixtures/fade.test.mjs` (new) - 12 checks on the curve: off is off, the
  middle of a track is untouched, the two windows take the lower of the two, a
  track shorter than the fade eases from its first second, and a missing
  duration still fades in.

Measured in a desktop Chrome tab (local demo files, 40 s and 38 s tracks): the
join between two tracks is 49 ms from `ended` to `playing`. With a 4 s fade on
the page's own level ran 0.53 -> 0.43 -> 0.30 -> 0.18 -> 0.05 -> 0 over the last
3.6 s, and returned to 1.00 the moment the fade was switched off.
`tools/fixtures/i18n.test.mjs` 482/482, `tools/fixtures/backup.test.mjs` 9/9.

Not verified: nothing on a phone. There is no device and no emulator, so the
service-side fade, the counters and the gapless claim itself are unmeasured on
hardware. The mechanism has one known limit worth saying out loud: ExoPlayer
reuses one audio track across items only while the format matches, so a queue
that changes sample rate or channel count between files still pays a rebuild at
that join, a few tens of milliseconds.

## 0.2.132 - library tools: editing that reaches the file, and duplicates
Two things were missing to make the library his: a change that survives, and a
way to see the same recording twice. Editing existed, but it only ever wrote
into the app's own index.

- `js/tags-write.js` (new) - the writer. MP3 (ID3v2.3), FLAC (Vorbis comments
  plus a PICTURE block) and WAV (RIFF INFO). Frames and comment keys the edit
  does not touch are copied through, so editing a title cannot drop a lyrics
  frame or a ReplayGain key. The audio bytes are never rewritten. M4A and OGG
  are refused with a reason rather than half-written: `canWrite()` answers
  before the screen offers the option.
- `js/library.js` - `canWriteTrack`, `writeTrackTags`. In a browser the file is
  written through `createWritable()`, which writes beside the file and swaps it
  in on close; on the phone the new file is built in cache, the original is
  copied aside, the write is done, and the tags are read back from the file with
  Android's own reader before success is reported. A file that no longer reads
  as audio gets the copy put back.
- `android/.../VenxMediaPlugin.java` - `readFile` (the page needs the old bytes
  to build the new file; capped at 24 MB) and `writeTags` (temp file, backup,
  write, verify, restore-on-corruption, media rescan). Writing a file the app
  did not create needs the owner's approval on Android 11+: the refusal is
  caught and `MediaStore.createWriteRequest` is launched, then the write is
  retried once.
- `js/views.js`, `js/i18n.js`, `css/familiar.css` - the edit sheet says what the
  format can hold before he commits ("This file is MP3 (ID3v2.3): title, artist,
  album and the cover are written into the file itself"), with a toggle, and a
  result sheet that names each file that refused and why.
- `js/dupes.js` (new) - the finder. Same title and artist, with remaster and
  "official audio" noise folded in, live and acoustic kept apart, an artist-less
  file falling back to the title, and a length difference over five seconds
  keeping two recordings apart. Copies are listed by size, rough bitrate,
  length, album and path. It removes nothing.
- `js/views.js` - the duplicates screen now reads from the finder and shows the
  bitrate next to each copy; the existing action still only hides a copy from
  the library, with Undo.
- `js/ui.js` - a sheet opened after a scrolled one started partway down, because
  the sheet body kept the last scroll position. Found in a screenshot of the
  duplicates screen: the first line of the safety note was missing. Fixed by
  resetting the body's scroll on open.
- `css/familiar.css` - `.dup-remove` had no horizontal padding, so its label
  touched the border.

Measured, in headless Chrome, with ffprobe as an independent reader:
- the writer: MP3, FLAC and WAV each written from `demo/audio/red01.mp3`, and
  ffprobe reports the new title, artist and album, the same duration to within
  50 ms, the audio still decoding, and the cover still attached. A second edit
  keeps the first edit's other fields. `tools/fixtures/tags-write.test.mjs`.
- the browser write path, end to end: a real `FileSystemFileHandle` (in the
  browser's own storage), the app's own `writeTrackTags()`, then the resulting
  file handed to ffprobe, which reports `title=Red Room (browser edit)`,
  `artist=Ahmed Test`, `album=Written From Chrome` and the cover still attached.
  The edited file is `venx-0.2.132-browser-tag-write.mp3`.
- `tools/fixtures/dupes.test.mjs` - 21 checks: remaster folds in, live stays
  apart, two artists do not merge, an unknown artist still groups, a 30 s
  "Interlude" is not a duplicate of a 240 s one, identical copies are named as
  such, and three copies report the two smaller sizes as savings.
- `tools/fixtures/i18n.test.mjs` 505/505, `backup.test.mjs` 9/9.

Not verified: nothing on a phone. The Android read/write path, the consent
dialog, the read-back verification and the restore-on-corruption branch are all
written and compiled, and none of them has run on hardware. That is the honest
state of this build: the writer is proven against a real decoder, the phone half
is not proven at all.

## 0.2.133 - the sheet's first field, and the dead bridge calls
Two things from the last report, both real.

- `js/ui.js` - the edit sheet's first field could open clipped. The sheet body
  keeps one scroll position between sheets, and resetting it once on open was
  not enough: the browser can re-apply a restored position after the first
  assignment, so the reset is now done again inside the opening animation
  frame. Verified the way it failed: open a sheet, scroll it 220px, close it,
  open the edit sheet, and the body reports `scrollTop 0` with the Title field
  28px below the body's top, at 412x900 and at 360x640.
- `android/.../VenxMediaPlugin.java` - B13 closed by implementing the missing
  pair instead of deleting the callers. `stageFile` copies a content URI into
  the app cache and returns the path, sweeping all but the newest four;
  `prepareTrack` resolves a media id through `ContentUris` and stages the same
  way. `takeIncomingFile` now copies a shared file at the moment the intent
  arrives and resolves its real name through `OpenableColumns`, because the
  sender's read grant belongs to that intent and `EXTRA_TITLE` is usually
  absent.
- `js/main.js` - the share flow uses the copy the phone already made, and picks
  the fallback extension from the mime type rather than always naming it `.mp3`.
- `js/library.js` - the duration probe no longer resolves native tracks: the
  scan already knows their length, and the only way to read one is to copy the
  whole song into cache.

Not verified: the staging, the sweep, the share copy and the consent-free read
have not run on a phone. They compile, and the code is a file copy with a
cleanup rule, but that is all that can be said from here.

## 0.2.134 - the two remaining LOW items, and the audit closed
- `js/artstore.js` (new) - the cover store's ceiling. `planPrune()` is pure: it
  takes an inventory of covers with a last-used time and returns what to stamp
  and what to evict. Two numbers: 400 KB per cover (`MAX_ART_BYTES`, anything
  larger is redrawn at 640px as JPEG) and a 96 MB total budget (`ART_BUDGET`,
  which is about a thousand albums at 90 KB each). Eviction is
  least-recently-used first, runs once per launch on idle, and only when the
  store is over budget. A cover that is evicted loses its track's pointer, so
  the existing backfill can build it again from the file: nothing is deleted
  that cannot come back.
- `js/db.js` - `cursor()`, so a store of covers can be measured one row at a
  time instead of loaded whole.
- `js/library.js` - `putArt()` is the single door for every cover write (five
  call sites, plus the cover job). It enforces the per-image cap and stamps the
  last-used time the eviction order depends on.
- `android/.../VenxMediaPlugin.java` - the Wi-Fi transfer address no longer
  carries the code (`/?c=CODE` became `/`), the page itself is served without
  one because it holds no data, and every request that moves a file proves the
  code through an `X-Venx-Code` header. `?c=` is still accepted so anything
  written against the old address keeps working. The page is now a form: it
  asks for the code, keeps it in the tab's session storage, and asks again with
  a plain message when the phone rejects it.
- `js/views.js`, `js/i18n.js` - the sheet still shows the address and the code,
  and the hint now says the code is typed on the computer.
- `docs/protocol/pairing-v1.md` - the two endpoints updated to the header.

Measured:
- the cover cap, in a browser: a 19,817,100-byte 2400x2400 PNG stored as a
  225,741-byte JPEG, under the 400 KB cap.
- the eviction, in a browser: 40 seeded covers of 119,209 bytes each, a budget
  of 20 of them, and exactly 20 were evicted - the oldest, `art_test_0` to
  `art_test_19`, leaving `art_test_20` to `art_test_39` and the store at
  2,384,180 bytes against a 2,384,180-byte budget. The library still drew its 11
  rows with zero broken images.
- the transfer page, extracted from the Java source and driven in a browser
  against a stub server: on load it asks for the code and the address holds
  none; a wrong code gets a 403 and the page asks again; the right code uploads
  with the header and nothing in the address. `tools/fixtures/wifi-page.test.mjs`
  (static, 12 checks) plus the browser run.
- `tools/fixtures/artstore.test.mjs` 13 checks. i18n 505/505.

The audit is closed with this build: every CRITICAL, HIGH and MEDIUM item is
fixed or has a written reason it is not, and both LOW items are fixed rather
than carried.

## 0.2.135 - backup and restore stage: copies that make themselves
The file backup already worked. What was missing is the part that matters on a
phone: nobody remembers to press the button.

- `js/db.js` - the database moves to v2 with a `backups` store. The upgrade path
  only adds the store, so an existing install keeps everything.
- `js/snapshots.js` (new) - a copy of the library's own data is written into the
  app once a day, on idle, and the newest five are kept. `dueForSnapshot()` and
  `planSnapshots()` are pure and tested: a clock that jumps backwards must not
  block copies for a week, and a library with nothing in it is not worth one.
- `js/library.js` - `exportLibrary()` now carries a header saying what made the
  file and what is in it; `prepareLibraryRestore()` counts what a restore would
  actually change (updated / unchanged / missing) instead of reporting every
  matched row as a change.
- `js/backup.js` - the validator carries that header through and ignores it when
  an older file has none.
- `js/views.js`, `js/main.js`, `js/i18n.js`, `css/familiar.css` - the Backups
  sheet: how many copies and how much space, each copy with its date, size,
  track and playlist counts, a restore per copy, and a "make a copy now". The
  Settings row sits above the file backup and restore, which are unchanged.

Measured in a browser:
- eight snapshots written an hour apart, five kept, newest first, and the header
  round-trips (`appVersion`, tracks, playlists, covers).
- an automatic pass a second later skipped because a copy was fresh, leaving the
  count at five.
- a restore after changing a track: 11 matched, 1 to update, 10 already the
  same, 0 missing, 11 applied, and the changed fields came back to the copy's
  values.
- `tools/fixtures/snapshots.test.mjs` 17 checks; i18n 517/517; the existing
  backup tests still pass 9/9.

Not done yet in this stage: covers are not carried in a backup, because they are
rebuilt from the files by the existing backfill; a restore does not yet verify
against the database afterwards beyond the counts it reports; and no copy has
been restored on a phone.

## 0.2.136 - a restore proves itself
- `js/library.js` - `verifyRestore(plan)` reads the tracks back out of the
  database after a restore and compares them, field by field, with what the copy
  said: title, artist, album, favourite and play count. It returns how many
  matched, the first twenty that did not (with both values), and a verdict of
  `match`, `partial`, `none` or `empty`. `applyLibraryRestore` now carries that
  check in its result, so no path can report a restore without having looked.
- `js/views.js`, `js/main.js`, `js/i18n.js` - both restore paths (a copy kept in
  the app, and a file) report the check: "Restored and checked: 11 tracks match
  the copy", or "Restored, but 1 did not come back the way the copy has them".

Measured in a browser: a clean restore reports `match`, 11 of 11. Then a track
row was changed directly in the database behind the restore's back, and
`verifyRestore` reported `partial`, 10 of 11, naming the field and both values
(`title`: wanted "Red Room", found "Corrupted Row"). i18n 519/519.

Still open in this stage: covers are rebuilt rather than carried, and none of it
has run on a phone.

## 0.2.137 - a copy that leaves the phone
- `js/library.js` - the exported file now says what it is (`schema:
  "venx-library"`, `app`, `version`, `exportedAt`) and what it holds
  (`meta.includes`: track info, playlists, settings true; audio and covers
  false, with a one-line note in the file itself). A restore that matches
  nothing is no longer silent: `prepareLibraryRestore` returns
  `guidance: 'addFolderFirst'` with the number of tracks the file wanted, which
  is the normal state of a fresh install before the music folder is added back.
- `js/backup.js` - the validator carries the header through, including the
  includes flags, and still accepts a file written before the header existed.
- `js/main.js`, `js/views.js`, `js/i18n.js` - both restore paths show the
  fresh-install message instead of "0 tracks", and both say afterwards that
  settings and playlists were applied and the tracks will match once the folder
  is back. The backup hint no longer promises covers, which a backup never
  carried.
- `tools/fixtures/portable.test.mjs` (new) - 19 checks: the file validates, the
  header round-trips, keys are relative, no absolute path, no `content://`, no
  handle or device id, an older file with no header still restores, a foreign
  file is refused, and the exporter is scanned so it cannot start writing a
  URI, a native id, a source id, a handle or an mtime into a track.

Measured in a browser, end to end:
- the exported file for the demo library is 2,777 bytes and contains zero
  absolute paths, zero `content://` or `file://` URIs, and no `handle`,
  `nativeId`, `sourceId` or `artId` field.
- a fresh install (library emptied) importing that file: 11 tracks wanted, 0
  matched, `addFolderFirst`, settings still carried, 0 applied.
- the same file after the music folder is added back: 11 wanted, 11 matched, 11
  applied, and the restore check reports `match`.

## 0.2.138 - smart playlists and listening stats
- `js/smart.js` - the rule set gains `album`, `playedWithinDays` and `sort`
  (plays, recent, added, title), and four presets: Recently played, Most played,
  Not played in a while, Recently added. A preset fills the form and nothing
  else, so the result is an ordinary rule set he can open and change. `evaluate`
  sorts as well as filters, because "most played" that lists alphabetically is
  not what the name says.
- `js/views.js` - the sheet gets presets, an album field, "played in the last"
  and an order picker; the playlist menu gets "Edit the rules", which reopens
  the same sheet filled in; and a smart playlist's own screen now says which
  rules made it, with the edit link beside them. It still fills itself: the list
  is computed from the rules every time it is read.
- `js/history.js` (new) - listening by month, one small bucket per month (plays
  and measured milliseconds), written from the same place the per-track
  counters are written, so the two readings cannot disagree. 36 months kept.
  `foldMonth` and `monthRows` are pure and tested.
- `js/library.js` - `listeningStats` gains `topAlbums`; `exportLibrary` carries
  the month history; a restore merges it by taking the larger of the two values
  per month, so a copy can never lower a month that happened after it was made.
- `js/backup.js` - the new rule fields travel (`artist`, `album`, `sort`,
  `playedWithinDays`), and `months` is validated rather than trusted.
- `js/db.js` - the restore transaction writes the merged month history.
- `js/views.js` - the Listening screen gains Most played albums and By month,
  with a note under the months saying where the history starts.

Data gaps found and stated rather than estimated:
- There is no per-month history before this build. The app kept a total per
  track and the last time it was played, which cannot be turned into a month
  view; the screen says so under the months instead of drawing a line over a
  gap.
- A play is counted only after roughly half the track was heard (at least 5 s,
  at most 30 s), so a skipped track is heard but not counted. That is by
  design, and it is why the play count and the measured time can disagree.
- A play count does survive a rescan: the importer matches an existing file by
  fingerprint and only updates the source and path, leaving the counters alone.
  Checked by reading the import path, not assumed.

Measured in a browser:
- a preset built "Most played" in one tap (`minPlays 2`, `sort plays`), the
  saved rules read back as "Played at least 2 · most plays first", and changing a
  play count changed the playlist's contents without re-saving anything (0 to 1
  tracks).
- the Listening screen: Most played albums rendered, two month rows from two
  recorded months (2026-12: 2 plays / 2 m, 2026-11: 3 plays / 5 m), and the gap
  note present.
- a smart playlist's own screen shows "2020-2026 · Not played in 90 days · last
  played first" with an Edit the rules link.
- `tools/fixtures/smart.test.mjs` and `tools/fixtures/history.test.mjs` added;
  i18n 546/546.

## 0.2.139 - the Play button on every list header
Ahmed: "زرار ال Play مش شغال". He was right, and it was not the new build.

- Cause: commit ce444c6 ("Listening is measured, not inferred", an earlier build)
  removed `recordPlay` from the `play-list` handler and took the `setQueue` call
  with it, leaving `case 'play-list': { const list = ...; break; }`. The button
  was still drawn on every list header - playlist, smart playlist, album,
  artist, folder, favourites - and did nothing at all, with no error, because
  nothing threw. It has been dead since that commit.
- `js/main.js` - the handler starts the queue again. It also says what happened
  when it cannot: an empty list gets "There is nothing here to play yet.", and a
  failure gets "Could not start playing: <reason>" instead of silence. The
  track-row tap got the same treatment, because it starts playback the same way.

Measured surface by surface in the running app, each one clicked and then read
back (playing, current track, position, mini player):

| Surface | Before | After |
| --- | --- | --- |
| Playlist header Play | dead, no error | playing, "Red Room", 1.3 s |
| Smart playlist header Play | dead | playing, "After the Last Metro", 1.3 s |
| Tapping a track row | worked | playing, 1.3 s |
| Mini player play control | worked | playing, 2.8 s |
| Now-playing transport | worked | playing, 5.9 s |
| Album screen Play | dead | playing, "Cairo Nights", 1.4 s |
| Artist screen Play | dead | playing, "Cairo Nights", 1.3 s |

The before/after on the same playlist, same harness, same tap: before, `playing`
false, no current track, no toast and no console error; after, `playing` true on
"Red Room". An empty smart playlist now shows "There is nothing here to play
yet." on the tap instead of nothing.

One test correction worth recording: the first run reported the album and artist
screens as broken, but the now-playing screen is a full-screen overlay and the
tap was landing on it. Closing the overlay first made both pass. The harness was
wrong, not the app.

## 0.2.140 - the silent failure sweep
The Play button cost several builds because a handler could die without a word.
This is the deliberate pass over that class.

- `js/ui.js` - `reportFailure(what, err)` is the one voice for a failure while he
  is waiting: it logs to diag and shows a message, rate-limited so one failure
  firing twice does not shout twice. `openSheet` now wraps every listener a
  sheet adds, so a sheet handler that throws is caught and reported instead of
  becoming an unhandled rejection. The wrapper removes itself straight after the
  sheet's mount work, so the element goes back to the browser's own
  addEventListener.
- `js/main.js` - the `data-act` dispatcher wraps `handleAction` and reports with
  the label he actually tapped ("Shuffle did not work: ..."), not an internal id.
  The window-level error and rejection handlers now speak as well as log. Four
  handlers that used to end in silence say what happened instead: Play on an
  empty list, Queue on an empty list, Queue on a track that is gone, and opening
  a folder that is gone. A shared file that arrives and cannot be read is
  reported (it used to be swallowed as "nothing shared"), and the recap's copy
  button reports a failed copy instead of showing the success message it did not
  earn.

Handler classes and what they do now:

| Where a handler lives | Before | Now |
| --- | --- | --- |
| Delegated `data-act` buttons | a throw vanished | message naming the tapped label |
| Sheet handlers (`openSheet` onMount) | a throw vanished | message with the error |
| Track row tap | a throw vanished | message |
| Window `error` / `unhandledrejection` | logged only | logged and shown |
| Precondition early returns | silence | a sentence saying what is missing |

Measured in a browser: a sheet handler throwing synchronously and one throwing
after an await both show "Something did not work: sync in sheet" / "... async in
sheet"; a handler that throws inside the dispatcher shows "Shuffle did not work:
Cannot read properties of null (reading 'slice')"; Queue on an empty list shows
"There is nothing here to add yet." The smoke run (playback plus five sheets) and
all seven playback surfaces still pass with no console errors.

One honest limit: the browser-level `unhandledrejection` listener cannot be
exercised in this harness. Headless Chrome here does not fire the event even on a
blank page (measured: zero fires), while the same rejection reaches the protocol
as an uncaught exception. So that net is installed and reasoned about, not
observed. Everything that could be proven structurally - the dispatcher, the
sheet wrapper, the preconditions - was.

## 0.2.141 - failure messages in his words
- `js/ui.js` - `reportFailure(label, err)` now shows a plain sentence about the
  action ("Shuffle did not work.") and nothing else. `reportProblem(sentence,
  err)` does the same for a sentence that is already complete ("That shared file
  could not be read."). Both keep the technical message in the diagnostics and
  both attach a Details action to the bubble; `openFailureDetails()` opens what
  went wrong, the technical line, and a copy action. The internals no longer
  reach the bubble.
- `js/main.js` - the play handlers and the share/copy failures use the new
  shapes.
- `js/i18n.js` - `actionFailed` and `somethingFailed` lose the `{reason}`
  placeholder, and the details sheet's four strings are added.

Measured in a browser: a throwing handler now shows "Shuffle did not work." with
a Details action; tapping it opens "What went wrong" with the plain sentence, the
internal detail ("internal detail here"), Cancel and Copy the details.

## 0.2.142 - lyrics by a line, and the switch now covers the phone too
- `js/lyrics.js` - `searchByLine(line)` asks lrclib for the words, then
  `rankResults()` marks each answer: a row whose words really contain the line
  comes first, a timed row beats a plain one, and a row that does not contain the
  line is kept but marked as a maybe. Matching ignores case, punctuation and
  apostrophes. `recordFromResult(result, track)` turns a hit into the same
  record the player already uses, keyed to the track.
- `js/lyrics.js` - the online-lookups switch was only checked on the browser
  request path. On the phone, `fetchText` went straight to the bridge, so a
  track title could leave the phone after he had turned lookups off. The check
  now runs before both paths.
- `js/lyrics-ui.js` - "Find by a line" on the lyrics sheet: a search box, then
  one plain sentence per outcome (too short, lookups off, unreachable, nothing
  found) and one row per result with its artist, album, timed-or-plain and
  whether it contains the line. Tapping a row saves it and reopens the lyrics.
  The source line reads "Source: lrclib - found by a line".
- `css/familiar.css` - the search box, the sentence, and the result rows.
- `js/i18n.js` - the new strings in both languages (578 each side).

Measured in a browser: a line search returns 3 rows in the right order with the
right marks; picking the timed one opens the lyrics sheet with 2 timed rows and
the by-line source; a search that matches nothing says "Nothing found for that
line. Try a shorter line, or different words."; with lookups off it says so and
makes no request at all. On a simulated phone bridge, lookups on sends the
request and lookups off sends nothing.

## 0.2.143 (work in progress, not shipped)
- `js/lyrics-ui.js` - a Translate chip on the lyrics sheet. It translates the
  synced or plain lines to the other language (Arabic words go to English, the
  rest to Arabic), shows each translation under its line in a quieter weight,
  and says plainly when the translator cannot be reached ("The translation
  could not be fetched...") or when the switch is off ("Online lookups are off,
  so translation is off too...").
- `css/lyrics.css`, `js/i18n.js` - the translated line style and the strings.

Measured in a browser: translating shows the translation under every line and
the requests carry only lyric lines; an unreachable translator shows the
sentence and leaves the lyrics alone. KNOWN DEFECT, not shipped: the "Show
original" toggle does not put the translation away again - the second tap does
nothing. Fix the toggle before this goes into an APK.

## 0.2.143 - translation, and the switch now really covers the phone
- `js/lyrics-ui.js` - Translate chip on the lyrics sheet, with the translation
  under each line and "Show original" to put it away (the earlier toggle defect
  is fixed: a second tap now clears it).
- `js/ui.js` - `#sheetBody` is replaced with a fresh element on every open.
  It was the same node each time, so every sheet's listeners piled up: after
  opening a sheet twice, one tap ran two handlers, and the translate toggle
  turned the translation off and straight back on. This affected every sheet.
- `css/app.css` - the toast is click-through, so its Details action could not be
  tapped at all. `.toast .toast-act` now takes pointer events. This shipped dead
  in 0.2.141 and is fixed here.
- `js/catalog.js`, `js/library.js`, `js/coverjob.js` - the catalog search, the
  cover search and the cover job did not check the online-lookups switch on
  either path, so with lookups off the cover job would have sent artist and album
  names for the whole library. All three now check first; the cover job refuses
  with "lookups off".
- `js/views.js` - the lookup sheet says "Online lookups are off, so nothing can
  be looked up..." and offers no Go button, instead of claiming nothing was found.
- `js/i18n.js` - the new strings (584 each side).

Measured in a browser: translation appears under every line and the toggle puts
it away; an unreachable translator says so; the Details action opens by a real
tap; with lookups off, catalog search, cover search, cover job and metadata
lookup make zero requests through either path (simulated phone bridge and
browser fetch both counted).

## 0.2.144 - new music fills in its own details
- `js/main.js` - every import path (folder, files, drop, phone scan, shared file,
  playlist) now goes through `withAutoFill`, which records the track ids that
  existed before and hands the new ones to `runAutoFill`. Nothing to remember at
  the call site, so no path can forget. The run shows one toast with Undo and
  starts the cover job for the same new tracks.
- `js/meta.js` - `autoFill(tracks)`: switch first, then only tracks that really
  lack something, one lookup each, and only the blank fields are written. A
  track is not retried for seven days. A file called "03" has no title to match,
  so the artist or the folder decides, and the title comes from the answer.
- `js/library.js` - `applyTagFills` records where each filled value came from
  (`autoFilled: {source, at, fields}`), `undoTags` puts that mark back with the
  values, and "Unknown artist" is now treated as a placeholder, not a value.
- `js/views.js` - the track's own menu says the details were filled in
  automatically from the iTunes catalogue and offers "Undo the filled details".
- `js/coverjob.js` - `startCoverJob({ ids })` can be limited to the new tracks.
- `js/i18n.js` - the new strings (588 each side).

Measured in a browser: a track called "03" with "Unknown artist" filled in its
title, artist, album and year on its own, showed the toast with Undo, and the
menu said where the values came from; Undo by tap put every field back; with the
switch off the same track made no request and stayed untouched.

## 0.2.145 - a share that arrives while the app is open
- `js/main.js` - the incoming-file import ran once at boot. A file shared into
  an already-running app arrives as a new intent, so nothing imported it and the
  share was silently dropped until the next cold start. The import is now also
  reachable from the phone (`window.__venxShared`) and runs again when the app
  comes back to the front.
- `android/.../MainActivity.java` - the new-intent push calls the share hook as
  well as opening the player.
- The story image was checked by tap: the track's own menu, then "Share as a
  story image", produced a 1080x1920 PNG through the share bridge.

Measured in a browser with a simulated phone bridge: a file handed over while
the app was open added one track and said so; the story image renders with the
cover, title, artist and the app's name.

## 0.2.146 (in progress) - casting, the dependency first
- `android/app/build.gradle` - added
  `com.google.android.gms:play-services-cast-framework:21.5.0`, with the default
  media receiver (`CC1AD845`) so no receiver app has to be registered.
- Measured cost in the debug APK: 16,828,352 -> 20,104,787 bytes, +3,276,435
  bytes (+3.13 MB, +19.5%). The build compiles and links with it.
- Still to do: the options provider and its manifest entry, the cast plugin
  (state, device chooser, load, stop), a read route on the Wi-Fi server that
  serves the staged track with range support so a TV can play and seek it, and
  the button itself with a plain sentence when no device is on the network.

## 0.2.146 - casting
- `CastOptionsProvider.java` - the default media receiver (CC1AD845), so no
  receiver app has to be registered or kept in sync.
- `VenxCastPlugin.java` - state (with a Play Services check), the system device
  chooser, loading a track on the connected device, and stopping. It also runs a
  small HTTP server for the duration of a cast: one file, one random address,
  GET and HEAD, byte ranges answered with 206 and Content-Range so the TV can
  seek, everything else 404, and the socket closes when casting stops.
- `js/cast.js` - the app's side: the state, the chooser, sending a track, and one
  plain sentence per state (no Play Services, no device on the network,
  connecting, sent, failed).
- `js/views.js` - "Play on a TV" in the now-playing menu, only where the phone
  side exists, which stages the track and hands its path to the server.
- `js/i18n.js` - the cast strings (596 each side).

Measured cost: 0.2.145 was 16,828,352 bytes; 0.2.146 is 18,848,053 bytes, so
+2,019,701 bytes (+12.0%). An earlier incremental build read 20.1 MB; the number
above is the one from a full rebuild and is the one to trust.

Observed in a browser with a simulated phone bridge: no Play Services gives the
plain sentence and no call; no device on the network gives its sentence and
opens the chooser; connected sends the staged path with the right content type
and title and says "Playing on the TV"; the menu row is reached by tapping.
Compiled and reasoned about, never observed: the Cast session itself, the chooser
against real devices, and a TV actually playing and seeking the served file.

## 0.2.147 - the now-playing frame no longer moves
- `css/familiar.css` - the cause of the moving screen was a fixed cover inside a
  percentage padding that also animated with play state: `#np .np-art` was
  `width:min(84vw,368px)` (346px at 412 wide) while `#np .np-art-wrap` had
  `padding:0 11%` playing and `0 24%` paused. A fixed child inside a padding
  that grows has nowhere to go but out of the frame, so the cover overflowed
  both sides and pushed the times and the transport past the screen edge.
  The wrapper is now the full width of the body and the cover is 100% of what is
  left inside its padding, capped: pausing still makes the cover smaller, but it
  can never leave the margins. `#np .np-body` also hides horizontal overflow, so
  no future width mistake can turn the screen into something that slides.

Measured at 412x900 and at 320x700, playing, paused, scrolled to 300px, and
after two real touch swipes:
  412: cover 66..346, times 54..358, controls 35..377, body overflow-x 0
  320: cover 55..265, times 42..278, controls 26..294, body overflow-x 0
  paused at 412: cover 112..300 (the effect, smaller, still centred)
  after the swipes the same numbers, and the document did not scroll.
Before the fix, at 412: the artwork wrapper was 425px wide inside a 360px body
and the cover ended exactly at x=412, the screen edge.

## 0.2.148 - one loudness for the whole library
- `js/loudness.js` - a track is measured once (RMS in dBFS), the measurement is
  kept with the track, and a gain is applied on the real output: the phone's
  loudness enhancer for a boost, the player's own volume for a cut, the element's
  volume in the browser. The gain is clamped to -12 / +8 dB so a crushed master
  is not pulled to nothing and a quiet one is not pushed into distortion.
- `js/player.js`, `js/main.js` - the gain is applied on every track change, next
  to the equaliser, so a new track cannot start at the previous track's gain.
- `VenxMediaPlugin.java` - `measureLoudness` decodes the file with MediaCodec
  (first two minutes) and returns its RMS; `setLoudness` uses a LoudnessEnhancer
  attached to the player's audio session for a boost and the player's volume for
  a cut, and reports which path it took.
- `js/views.js`, `js/i18n.js` - a "Same loudness for every track" switch, and the
  equaliser now says plainly in a browser tab that it shapes the phone's audio
  rather than leaving sliders that move and do nothing.

Measured in a browser on the real decode-and-output path, three synthetic
masters twenty decibels apart:
  loud master measured -3.9 dBFS, gain -10.1 dB, element volume 0.313,
  effective -14.0 dBFS, which is the target exactly;
  quiet master -23.9 dBFS, gain +8 dB (the cap), and the browser cannot boost
  past its own volume, so it stays at -23.9 and the call reports boostCapped;
  very quiet -37 dBFS, same cap.
  With the switch off the output is untouched.
On the phone a boost goes through the loudness enhancer, which has the headroom
the browser element does not. That path is compiled and reasoned about, not
observed.

## 0.2.149 - karaoke: the words follow the voice
- `js/lyrics.js` - `parseLrc` used to detect word-level timing and then throw it
  away, which is why the lyric screen could only ever light up a whole line. The
  word times are kept now (`parseWords`), and `sungWords(words, time)` says how
  many of a line's words have been reached.
- `js/lyrics-page.js` - a line with word times renders one span per word; the
  line that is playing lights its words one by one and resets when the next line
  starts. A line with only line timing lights as a whole.
- `index.html`, `css/lyrics.css` - one small line under the header that says which
  of the two it is doing ("a time for every word" or "a time for each line, not
  for each word"), so a line-timed lyric never pretends to be karaoke.

Measured in a browser with a made-up word-timed lyric: 0 words lit before the
line, 1 at its first word, 3 at the third, 4 after the last; on the next line it
starts again from 2. The same screen with a line-timed lyric renders no word
spans, says so, and lights the whole line. 14 pure checks on the parsing and the
counting.

## 0.2.150 - a big library starts and searches quickly
Measured with four thousand tracks and the CPU throttled four times, which is
the closest thing to a phone this harness has.

Before: first row on screen 1680 ms, of which loadLibrary was 539 ms with a
single 481 ms blocked main thread, and one keystroke in search cost up to 123 ms.
After: first row 651-760 ms, loadLibrary 84-119 ms, longest blocked task 118 ms,
one keystroke 24 ms worst.

- `js/library.js` - the search index rebuild moved off the boot path. A library
  imported before Arabic normalisation existed had every track re-normalised and
  written back while the first screen waited; the stale tracks are now noted and
  built in the background in slices of 250. Search still works meanwhile, because
  it normalises a track on the fly when it has no index.
- `js/library.js` - `search()` normalised the title and artist again inside the
  loop, two regex passes per track per keystroke. Those are computed once and
  kept on the track in memory now.
- `js/views.js` - the search field redraws on a 70 ms timer instead of on every
  key, so a fast thumb does not queue eight redraws of a four thousand track
  search.
- `js/main.js` - boot steps are timed (library, render, restoreQueue, total) and
  logged once, so "it feels slow" is a number on Device check rather than an
  impression.

Unchanged and still fast: scrolling the library is 60 fps (median, p95 and worst
frame 17 ms) because the list is virtualised, opening a 2500 track playlist is
40-56 ms, and a first search on a cold index is 35 ms.

## 0.2.151 - the app updates itself
- `js/updates.js` - asks one static `version.json` over HTTPS what the newest
  build is and compares its `versionCode` with the one generated into the app at
  build time. A newer build downloads, is checked against the announced size and
  SHA-256, and only then goes to the phone's installer. One sentence per failure
  and nothing else happens.
- `js/updates-ui.js` - a sheet that only appears when there really is a newer
  build ("Venx 0.2.151 is out. You have 0.2.150."), with Not now and Download and
  install; and a Settings row that says what it knows and can check again.
- `js/native.js`, `VenxMediaPlugin.java` - `saveUpdate` writes the verified file
  into the app cache, `installApk` opens it through a FileProvider with the
  package-archive type. Nothing is installed by the app: the system prompt is his
  to answer.
- `AndroidManifest.xml` - `REQUEST_INSTALL_PACKAGES`.
- `scripts-copy.sh` - generates `js/version.js` from `build.gradle`, so the web
  layer can never report a version other than the APK it ships in. The stale
  "Venx 0.2.102" label in Settings now shows the real one.
- `tools/make-update-json.sh` - writes `version.json` (code, name, apk, size,
  sha256, notes) beside an APK, so publishing a build is one command.
- `js/main.js` - the check is scheduled after boot, on an idle callback, never
  during it.

Measured in a browser against local version files: an older file says nothing at
all (no sheet, no toast); a newer one shows the sheet with the right words; the
tap downloads, verifies, and calls saveUpdate then installApk with the cache
path; a file whose hash does not match reports "The download did not match its
checksum. Nothing was installed." and calls neither; a wrong size reports its own
sentence; an unreachable page is silent.

## 0.2.152 - the update check goes through the phone, not the WebView
- `VenxMediaPlugin.java` - `updateFetch` reads the version file on the phone's own
  HTTP stack, and `updateDownload` streams the APK into the app cache while
  computing its SHA-256. A WebView fetch of a GitHub release asset is refused by
  CORS: measured against the real published URL, the browser path returns
  nothing at all, which would have been a check that silently never worked on the
  phone.
- `js/updates.js` - the check and the download use those two methods when the app
  is running on the phone, and keep the fetch path for a browser tab. The size and
  hash comparisons are unchanged, so a file that arrives wrong is still refused
  before the installer sees it.

Measured with the published release in place: the app at 0.2.151 reads the real
version file and says nothing (same version); a 0.2.152 version file makes it
offer the update; accepting it calls the native download and then the installer
with the cache path; a download whose hash does not match reports "The download
did not match its checksum. Nothing was installed." and never calls the
installer.

## 0.2.153 - the update offer stops nagging
- `js/updates.js`, `js/updates-ui.js` - "Not now" is remembered for that build
  for a week. The automatic check skips a build he has already declined; a manual
  check always asks, because that is him asking.

Also the build that proves the chain: 0.2.152 was the first build that could see
a release at all (0.2.151 asked with a WebView fetch, which a GitHub release asset
refuses for lack of a CORS header), so 0.2.153 is what a device on 0.2.152 should
find by itself.

### The chain, proven against the published files
- Published 0.2.153 (versionCode 162) through tools/publish-release.sh; the
  script fetched both public URLs back with no credentials and both matched the
  files on disk (APK 18,864,829 bytes, sha256 e891799b...).
- A browser harness standing in for a phone on 0.2.152 (versionCode 161) read the
  live version file (byte-identical copy, sha256 3b9fff82... checked with curl)
  and reported: installed 161, published 162, newer true, and offered "Venx
  0.2.153 is out. You have 0.2.152."
- Accepting it asked for the real release asset
  .../releases/latest/download/Venx-0.2.153.apk, compared the announced size and
  hash with what came back, and called the installer with the cache path.
- "Not now" was remembered, and the next automatic check stayed silent.
- Not observed, because only a phone can show it: the app's HTTP stack making
  those two requests on Android, and the system installer prompt.

## In the tree after 0.2.154 - the widget takes its colour from the cover

Not shipped yet: the card's shape is waiting on which of the three directions he
picks, but the colour has to work whichever one it is, so that part is built.

- ArtPalette.java is the app's own colorsFromUrl ported to plain Java: the same 24
  hue buckets counted by area, the same chroma and lightness floors, the same
  saturation lift and lightness clamp, the same brass fallback for a cover that
  reads as black or white. Checked against the app on the same cover: both return
  primary 204,45,30 and second 117,65,24, identical.
- The widget's state is now written down instead of held in memory: title, artist,
  playing, the palette, and the cover as a PNG in the app's files directory. A
  process that starts fresh reads them back, so the card draws the right words,
  the right picture and the right colour without the app being opened.
- The card's fill is an ImageView behind the content, because a launcher widget
  cannot be handed a new drawable: RemoteViews can only recolour a view that is
  already there. The colour is the app's own dark tint - the cover's hue taken
  down to lightness 0.055 - and the play button takes the cover's colour, the way
  the now-playing screen does.

Not observed, because there is no device or emulator here: how a launcher renders
a colour filter on the card fill, and whether the palette survives a real process
kill. What settles it: the card's colour after a track change with the app closed,
and again after the app has been killed.

## 0.2.155 (versionCode 164) - the widget, direction B, at four sizes

He chose the palette-is-the-card direction. The field is the cover's dominant
colour as a flat fill (a launcher cannot take a gradient, so the mock and the
build agree), the cover sits inside as a rounded square, and the words and glyphs
take white or near-black by the palette's own luminance.

Four sizes, one family - same 20dp radius, same padding, same type scale:
- 4x2 (250x120dp): cover 56dp square, title and artist beside it, five controls
  along the bottom.
- 4x1 (250x64dp): the wide card - cover 44dp, words, three controls in the same row.
- 2x2 (110x120dp): tall card again, three controls, cover 56dp.
- 2x1 (110x64dp): wide card, play only, and the cover is hidden because at 110dp
  it would leave the title about ten dp - the fault he photographed.

Controls are dropped rather than squeezed: five at 220dp and wider (tall) or 260dp
(wide), three at 100dp (tall) or 170dp (wide), one below that.

Two arrangements, not one: the tall card puts the controls on their own row, the
wide card keeps everything on one line. A 64dp card has no room for a second row,
and faking it with a squeezed row is what made the old card look like two designs.

The card's fill is an ImageView behind the content, recoloured with a filter,
because RemoteViews cannot be handed a new drawable. The palette and the rest of
the state are read back from disk, so a fresh process draws the same card.

Not observed, because there is no device or emulator here: how a launcher renders
the colour filter and the dropped controls at each size, and whether the palette
survives a real process kill. What settles it: the four sizes on his home screen,
and the card's colour after a track change with the app killed.

## 0.2.156 (versionCode 165) - the widget at the new set of sizes

His verdict on 0.2.155: 4x2 and 2x2 good; 4x1 must carry the 4x2 composition
rather than collapse to one line; 2x1 is too small, so 3x1 replaces it.

One composition at three densities, chosen by the height the launcher gives:
- 96dp and up (4x2, 2x2): padding 9, cover 56dp, control row 34dp.
- 72dp to 95dp (4x1 on a launcher with room): padding 3, cover 34dp, control row 32dp.
- 64dp to 71dp (4x1 with only one row of height, 3x1): padding 4, cover 24dp,
  control row 30dp, artist line dropped because there is nowhere honest to put it.

Controls by width, dropped rather than squeezed: five at 220dp and wider, three at
100dp (tall) or 150dp (short), one below that. So 4x2 and 4x1 carry five, 2x2 and
3x1 carry three.

The measurement that matters: five controls plus two rows inside 64dp leaves the
control row 30dp tall and costs the artist line. That is the honest cost of the
composition he asked for at that height; the build reads the real height and uses
the roomier arrangement when the launcher gives it.

Not observed, because there is no device or emulator here: how a launcher reports
the height for a 1-cell card, and how the three densities look on his home screen.

## 0.2.157 (versionCode 166) - the short cards take the cover at the side

His instruction, and the scope he fixed: 4x1 and 3x1 only. The cover is pinned to
the side and runs the card's full height, flush to the edge, so the card's rounded
corner on that side is the cover's corner; and the controls are one group with
even, close 6dp gaps, centred in the space the cover leaves, instead of spread
across the whole width. 4x2 and 2x2 are untouched, exactly as they were in 0.2.156.

The short card: cover 64dp wide, full height (26% of a 4x1 card, 36% of a 3x1),
words in the space beside it, controls 30dp tall with 28dp buttons and 6dp gaps.
The cover is drawn with centerCrop, so a wide or square cover fills the column
instead of leaving bars.

The taller 1-cell variant from 0.2.156 is gone: with the cover pinned to the side
the card reads correctly at 64dp, so there is no reason to keep a second short
layout. Two arrangements now, tall and short.

Not observed, because there is no device or emulator here: how the launcher crops
the cover column, and whether the rounded corner really follows the cover on the
card's left edge (the card clips its children, so it should). What settles it: the
two short sizes on his home screen.

## 0.2.158 (versionCode 167) - the short cards give the cover its corners back

His correction: the cover keeps its own rounded corners at 4x1 and 3x1 rather than
being clipped square into the card's edge.

The cover column stays 64dp wide and full height; the cover itself is inset 4dp so
its 16dp radius is visible against the card, which keeps its own 20dp radius on top.
The words start 72dp from the card's edge so they clear the inset column. The tight
centred control group, the column width and the untouched 4x2 and 2x2 all stand.

Not observed: how the launcher draws the rounded bitmap against the card's own
corner at these sizes. What settles it: the two short sizes on his screen.

## 0.2.159 (versionCode 168) - failures stop being silent

The baseline's main finding was that the app swallows failure: 269 catches in the
JavaScript and 59 in the Java. Most of the native ones are cleanup paths where
swallowing is right. The ones on the playback and widget paths were not.

NativeDiag records the failures that used to vanish, newest first, last 40 events,
no file and no growth: a cover that would not encode or decode into the metadata, a
resume position that would not save, a sleep timer that was ignored, audio-device
settings that were not written, a tag restore that failed, a widget refresh that
threw, a playback snapshot that threw, a route change that threw. Device check now
carries a "Failures" line when any of them has happened, so the next dead control
says so instead of waiting to be photographed.

Not observed, because there is no device or emulator here: the native recording
itself. The string and the line are in place and the app compiles; what settles it
is a Device check after one of those failures has actually happened.

## 0.2.160 and 0.2.161 - review pass 1 and 2 answers

Fixed:
- The widget's controls no longer all announce as "Venx": shuffle, previous,
  next, repeat and the cover have their own descriptions, and play says play or
  pause depending on what it will do (0.2.160).
- The artwork cache is a bounded map (24 entries, least recently used out), not a
  static HashMap that grows for the life of the process (0.2.160).
- `allowBackup` is false. The library database was being sent to cloud backup and
  restored with paths that no longer exist (0.2.160).
- The installer permission is checked before the handoff: when the phone has not
  allowed installing from this app, the app says so and opens that setting instead
  of blaming the installer (0.2.161).
- A version file without a SHA-256 is no longer installable: the check is
  mandatory and a missing hash is treated as an invalid release (0.2.161).
- A queue edit that never reached the player now says so instead of leaving the
  screen and the phone disagreeing (0.2.161).
- The web-asset copy is part of the build now (a Gradle task before preBuild), not
  a step someone remembers to run by hand.

Already closed before the review, verified in the current tree:
- `stageFile` and `prepareTrack` exist as plugin methods.
- The Wi-Fi handler reads headers and body from one buffered stream, caps
  Content-Length through WifiTransferPolicy.length, and sanitises the name through
  WifiTransferPolicy.safeName; a short read throws from copyExactly, so a
  truncated upload answers 400 and the partial file is deleted.
- The transfer page does not print the code; it asks the user to type the code
  shown on the phone.
- Downloads go through MediaStore with RELATIVE_PATH and IS_PENDING, not the raw
  file API, which is what the missing WRITE_EXTERNAL_STORAGE requires.

Open, next: storage-full handling (QuotaExceededError) on the writes that matter,
the JS side of a truncated upload counting as success, and a release-signed build
(the keystore is not present in this environment, so every APK so far is a debug
build).

## 0.2.162 (versionCode 171) - an edit no longer deletes the tags it never named

Reported and reproduced: editing a FLAC or WAV wrote the four fields the editor
sends and took everything else with it. FLAC stripped every managed Vorbis key
(title, artist, album, album artist, genre, track number, date) and put back only
what it was given; WAV replaced the whole LIST/INFO chunk, so comment, date,
software, track number and genre went too. Both reported success, and verification
only looked at the fields the edit had just written.

- FLAC now removes only the keys the patch actually carries, the way the MP3 writer
  always did. A field the edit does not mention keeps what the file already said.
- WAV now merges the new INFO entries into the existing chunk instead of replacing
  it.
- The write result carries what was removed as well as what was written
  (`describeRemoved`), so a confirmation can tell the truth in both directions.
  Clearing a field the patch does name is still a removal, and it is the only case
  where anything is removed.

Verified, not reasoned: tools/fixtures/tags-write.test.mjs builds real FLAC and WAV
files with ffmpeg carrying album artist, genre, track number and comment, patches
only the title, and reads the result back with ffprobe. Album artist, genre, track
number and comment all survive, the title changes, and clearing genre removes only
genre and reports it. 18 new checks; the whole suite is green.

## 0.2.163 (versionCode 172) - the settings screen speaks Arabic, and the markup is repaired

The bug behind most of the mixed-language screen was in the markup, not the
dictionary: index.html carried `<spandata-i18n="newPlaylist">` with the attribute
glued to the tag name, and eleven elements carried the attribute twice
(`data-i18n="library"data-i18n="library"`). The browser parsed neither, so those
strings never went through the dictionary at all and stayed English in Arabic.

- The markup is repaired, and applyStatic now resolves a key written in capitals to
  its camelCase entry, so a mismatch of case can no longer leave a string in the
  wrong language.
- Settings now takes its words from the dictionary: the six accent names, the source
  kinds, "name untagged albums" and its count, "add a folder", "pick files", the
  equaliser row, playback speed, sleep timer, clear library, the About tagline and
  the privacy note, plus the sheet rows for speed, sleep and equaliser and the
  On/Off/End of track values.
- The About note no longer says the lyrics lookup is the only network call, because
  it is not: cover and catalog lookup, the update check and the Wi-Fi transfer are
  all network calls. It now says what actually happens.

Verified by rendering: switching the app to Arabic and collecting every Latin-only
text node in Settings. "New playlist" and "Your library never leaves this device"
were English before this build and are Arabic after it.

Not resolved: my render still shows "Remove", "Open", "11 tracks", "Demo library"
and "Hide Calls" in Latin, and "Hide Calls" does not exist anywhere in the current
tree or its git history, so I cannot tell whether those nodes are a stale cached
bundle in the harness or a render path I have not found. The reviewer's exact DOM
path, or the APK it rendered, would settle it.

## 0.2.164 and 0.2.165 - the five Latin strings, and why they looked like one bug

The reviewer traced them from the packaged 0.2.158 assets. Four different causes:

1. "Hide Calls" was never a string in the tree. views.js asks for `t('hideCalls')`,
   the dictionary had only `hideCallsHint`, so t() humanised the key into two words.
   A dictionary entry fixes it; grepping the English text never could have found it.
2. "11 tracks" came from fmtCount in ui.js, which built `${n} ${one}s` and never
   asked the dictionary. Counts now go through countLabel in i18n.js, which knows
   Arabic's four forms: one, two, three to ten, and eleven and above.
3. "Remove" and "Open" were t('remove') and t('open') with no entries behind them,
   so they fell back to their humanised keys. Entries added.
4. "Demo library" is the demo loader's label and only exists because the harness
   loads the demo; it is not a shipped string.

A related fault found on the way: twenty English lines were sitting inside the
Arabic map, so those strings would have rendered English in Arabic no matter what
the screen asked for. They were duplicates of entries that already exist in the
English map and were removed.

Verified by rendering the packaged assets of 0.2.165, not the working tree, with
the app switched to Arabic: the settings rows read إخفاء المكالمات, إزالة, فتح,
مقفول and 11 أغنية, and the only Latin left in the whole screen is "Venx", the
"English" language chip, the version line, and the demo-only source label.

## 0.2.166 (versionCode 175) - the guard that would have caught all of it

The i18n test compared key counts. It could not see a key that did not exist (t()
humanises it into plausible English) or a value that was never translated. That is
how "Hide Calls", "Remove", "Open", "Close", "Queue", "Arabic", "End of track" and
two shared-import messages sat in the Arabic app looking like real words.

The test now scans every t('...') and tf('...') literal in js/ and fails when a key
has no entry in either language, and it already failed on Latin-only text in an
Arabic value. Six real keys were missing and are now written: Arabic, Close, Queue,
End of track, and the two sentences for a file that arrives from another app. A
prefix the smart-playlist screen builds at runtime is whitelisted so it does not
count as a missing key.

651 Arabic entries, 652 English entries, 0 wrong, and every suite green.

## 0.2.167 and 0.2.168 - the widget's last two buttons, the English blocks, and a test that sees markup

Widget (0.2.167):
- Shuffle and repeat no longer open the app when the service is not up. The
  isAlive() gate is gone from command(): a tap connects a controller, which starts
  the session, the same way the media buttons already did.
- The transport buttons now broadcast ACTION_MEDIA_BUTTON to media3's own
  MediaButtonReceiver instead of posting a foreground-service intent at our
  service. media3 only calls startForeground when playback begins, so a tap that
  changed nothing within five seconds risked
  ForegroundServiceDidNotStartInTimeException on Android 12+.
- setPlaylist now calls ensureService() the way load() does, so a queue edit made
  after a process kill lands instead of racing a 250 ms retry.

Language (0.2.168):
- Six more hardcoded English strings, found by rendering rather than by grepping
  keys: the library kicker, the search kicker, the whole Search empty state, the
  favourites kicker and empty state, and the five catalog chips (Arabic pop, Rap,
  Classic, Quran, Piano).
- New test, tools/fixtures/i18n-dom.mjs: it renders the app, switches it to Arabic
  through its own settings, walks the DOM on four screens and fails on Latin-only
  text that is not on the allowed list. Track, artist and album names are skipped
  because they are the user's own data. This is the rule the key-based test could
  never express, and it is what caught all six.

Open, next: shuffle and repeat have two owners (session and JS); normalisation
fights the volume slider; duration probing never asks the platform.

## 0.2.169 (versionCode 178) - one owner for the modes, one gain for the volume

R-24, shuffle and repeat: the session owns the modes and the app now reads them
back. The ticker reports shuffle and repeat whenever either changes, the page
mirrors them into player.shuffle and player.repeat, and the buttons redraw from
that. Before this, a shuffle tapped on the widget changed what the phone did while
the app's own button still showed off.

R-26, the volume path: normalisation no longer writes the player's volume. A cut is
a gain the service multiplies into baseVolume * fadeGain * normGain, so the slider,
the fade and the normalisation stop overwriting each other; a boost goes through the
enhancer and no longer resets the volume to full. Slider at 20% on a quiet track
stays at 20%.

R-28, the staging on every track change: normaliseTrack now checks for a stored
measurement before staging the file, so a track that has already been measured does
not copy its audio into the cache again on every change.

R-07, the widget's screen-reader labels: they are set by id in Java now, because the
layout's own attributes were shifted one button along - shuffle announced "Venx",
play announced "Shuffle", next announced "Previous track".

The DOM language test now fails when no browser driver is available instead of
printing "skipped" and exiting 0, so a machine without a browser cannot produce a
green run that proves nothing.

Not done, and known: 32 toast() calls still pass English sentences straight in
(the four playback failures, the shuffle and repeat confirmations, the permission
prompt), and there is no values-ar/ resource, so every Android-side string is
English in the Arabic app.

## 0.2.170 (versionCode 179) - the widget he approved, and the play path timed

Widget, against his correction that the tall card was wrong rather than close:
- The cover is the row's own height now (68dp in a 4x2) instead of a pinned 56dp,
  which is what left the empty band above and below it. It keeps its own 16dp
  corners and its 4dp inset on the short card.
- The five controls are one centred group with even 6dp gaps, play the largest,
  instead of five buttons weighted edge to edge.
- The field is a gradient again. It is generated as a bitmap at the card's own
  proportions - the cover's colour to its second colour, with the 20dp corners cut
  into the bitmap - because a launcher can be handed a bitmap and cannot be handed
  a gradient filter. That was the piece I wrongly called impossible this morning.
- 2x2 has its own layout: same centred controls and gradient, but the cover stays a
  fixed 52dp, because a cover the row's height would be 68dp of a 110dp card and
  leave the words 14dp. It is one of the four compositions, not a fifth design.

Play path, instrumented rather than guessed:
- The page now stamps the moment the finger lands and passes it with the load, the
  service records when it came up, and Device check reports "Play: N ms to the
  service, M ms to sound" - the split that says whether the wait is before the
  service exists or inside it.
- One real wait removed on the way: the load was awaiting artwork for up to 400 ms
  in front of the sound. It now waits at most 150 ms and lets the cover arrive late.

Not measured: the numbers themselves. There is no device here, so what I can say is
that the instrument exists and where it reports; the values are his to read from
Device check after one track.

## 0.2.171 (versionCode 180) - the widget is one bitmap, not a translation

Four rounds of RemoteViews lost the cover size, the gradient, the spacing and a
control, because a launcher widget can only compose stock views at fixed dp. The
card is now drawn once, in WidgetCard.java, on a Canvas at the launcher's own dp:

- the field is the palette gradient with the 20dp corners cut into it;
- the cover is the card's full height on the left, inset 4dp, with its own 16dp
  corners - 112dp in a 4x2, 56dp in a 4x1 or 3x1, 48dp in a 2x2;
- the words sit beside it, vertically centred in the space above the controls;
- the controls divide the area right of the cover into equal slices, five where the
  card is wide and three where it is not, and each glyph is drawn in its slice.

The layout is one ImageView plus a row of invisible buttons over the same slices, so
a tap lands on the glyph it looks like it lands on, and the whole card still opens
the app. The bitmap is regenerated on every refresh from the saved state, so a
killed process still draws the right card.

This also fixes the three faults from his screenshot: the cover is sized from the
card rather than a row, the cover no longer runs past the card's left edge (the
inset is in the drawing), and 3x1 shows three controls rather than one.

Not verified: how a launcher draws a match_parent ImageView with a bitmap - whether
it stretches it (fitXY is set, so it should fill exactly) - and whether the invisible
buttons land where the glyphs are on his grid. Both need his phone.

## 0.2.172 (versionCode 181) - widget bitmap to the approved numbers, plus D-01, D-02, D-05

Widget (one bitmap drawn by WidgetCard, so the phone shows the drawing and not an
approximation of it):
- 4x2: cover 68dp square, inset 8dp, 16dp corners; words centred on the cover's own
  centre; five controls in one centred group with 6dp gaps.
- 4x1: cover 48dp (the row's height), words beside it, five smaller glyphs at the
  right. 3x1: cover 40dp, three glyphs. 2x2: cover 44dp at the top, one line of
  title under it, three glyphs at the bottom.
- The card bitmap is capped at 512px on its longest side: over RemoteViews' bitmap
  ceiling the update throws and the widget silently stops following playback (D-02).
- The words stop where the control group begins, so they cannot run under a glyph.

D-01 and D-05 were already in 0.2.169, which the reviewer's list predates: the
ticker reports the session's shuffle and repeat whenever either changes and the page
mirrors them, and the widget's descriptions are set by id in Java.

Honest limit: at 4x1 and 3x1 the title truncates (about eight characters at 4x1,
four at 3x1) because a cover plus five controls leaves that much room. That is a
composition trade, not a bug, and it is visible in the sheet.
