# VENX 2.0: the parity list

**What this is.** Every feature that could reasonably be called parity, with one verdict each: it is **in** the rebuild today, or it is **planned** before the date. Nothing is being dropped. On 30 December Ahmed put the seventeen I had recommended leaving out back in, knowing the date is tight, so the list is 13 in and 43 planned, and section 9 is now about what those seventeen cost rather than whether to do them.

**How to read the two evidence columns.** *Old app* is `docs/STATUS.md`, the browser build: what was implemented and tried in a browser. Almost none of it was ever verified on a phone, and the file says so in its own title. *Rebuild today* is the code on `main` at `b37803e`, which I read rather than remembered: the screens, the state types, the schema, and the wiring in `AppGraph`. Nothing in either column has been seen working on a phone yet. That is the device pass, and it is the gate on every row marked *in*.

**The count.** 56 items. **46 in**, **10 planned**, **none out**. The seventeen that were out were put back in on 30 December, and the date did not move. This line is checked against the table below by `tools/ci/parity-count.py`, so it cannot drift again.

---

## 1. Library

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Song list, smooth at thousands of rows | yes | in | **in** | LazyColumn over a paged query |
| Tabs: songs, albums, artists, folders | yes | in | **in** | four tabs; the old app had five |
| Genre grouping | yes | in | **in** | the genre tag is read from MediaStore, `"<unknown>"` is not a genre, and the tab appears only when a row carries the tag. Inside a genre the rows read artist, then album, then track. Frame 49 |
| Composer grouping | no | in | **in** | the composer tag is read from MediaStore, `"<unknown>"` is not a composer, and the tab appears only when at least one row carries the tag - a tab that opens on an empty screen is a promise the library cannot keep. Frame 45 |
| Search, Arabic-normalised | yes | in | **in** | FTS over folded columns, harakat stripped |
| Sort, six keys | yes | in | **in** | title, artist, album, duration, date added, file name; remembered in the settings file; the order is total so the list does not reshuffle between launches. Frame 31 |
| Filter chips with counts | yes | the favourites chip | **in** | the favourites filter is the one that earns a chip; the rest are still counts |
| A to Z jump rail | yes | in | **in** | a stop per letter down the right edge, built from the same list it jumps into, so a stop cannot land where the letter is not. Arabic letters are their own stops, since the Arabic block leads. Frame 32 |
| Album, artist, folder detail | yes | in | **in** | one screen driven by the grouping |
| Multi-select and bulk actions | yes | in | **in** | a long press on a row starts a selection, a tap then ticks or unticks, and the bar counts what is ticked. Play next, add to queue, favourite and add to playlist apply to the whole selection, and the favourites write is one transaction for the selection rather than one per row, so a half-flagged selection cannot be left behind. Frame 51 |
| Add to queue from a row | yes | in | **in** | a long press on a library row: play next, or add to queue. Two commands, because "next" and "later" are different promises. Frame 30 |
| Missing-file marking and rescan | yes | in | **in** | the last scan's rows are kept in a snapshot file; a row the new scan does not return is shown under "Missing files" as unplayable with the name it had, and a rescan is the way to make it honest again. The snapshot is diffed, not the disk read. Frame 35 |
| Undo for delete and remove | yes | in | **in** | one bar, two screens. The undo lives with the state that owns the thing - the queue's state, the playlist book - so it outlives the screen, and it restores position: a queue row to its index and its slot in the play order, a playlist entry to its index, a deleted playlist to its place in the list. No countdown anywhere. Frames 33, 34 |
| Duplicate detection | yes | in, preview then remove | **in** | the policy is title and artist after folding case, spacing, punctuation and accents, plus lengths within 1.5 s, which is what stops two different songs with one title from being called one. The copy kept is the one with the most plays, then a favourite, then the oldest, and the reason is printed with the group so it can be disagreed with. Every other copy can be taken out of the library one at a time, through the same undoable removal the library uses; no file is ever deleted, and no merge of two files exists. |
| Recently played | yes | nothing kept | **in** | the play-count write path from decision 7, and a "Recently played" sort over it. The rebuild was not keeping the data at all - `playCount` was zero on every row, because nothing wrote it - so this row needed the write path before the screen. Frame 46 |
| Listening statistics | yes | nothing kept | **in** | the same counts as recently played, added up: total plays, the songs played most, and the artists played most, in Settings under Listening. The rules - which rows count, how a tie breaks, what an artist's total is - are in the core and tested there. Frame 47 |

## 2. Playback

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Play, pause, next, previous, seek | yes | in | **in** | Media3 behind the tested queue machine |
| Now-playing screen | yes | in | **in** | |
| Artwork colour as the accent | yes | in | **in** | the cover's own pixels decide it, and the choice sits in Settings beside the theme rather than being the only behaviour: a sleeve gives colours no palette would ship, and some of them cannot carry text. The rule - which pixels count, which colour wins, what range the result is held to - is in the core and tested there; the device test proves the path from a real cover inside an MP3 to the colour the app draws in. Cached per album, because the same sleeve comes back every time the album plays. Frame 49 |
| Queue with remove | yes | in | **in** | |
| Queue reorder | yes | in | **in** | a move through the machine, by an explicit command in the row's menu rather than a drag - the same pattern the playlist screen uses. Frame 29 |
| Shuffle | yes | in | **in** | a command through the machine, not a flag on the player. Permutes once and keeps the playing row playing. Frame 28 |
| Repeat off, all, one | yes | in | **in** | one control that walks the three states and always names the one in force. Frame 28 |
| Background playback, media session, notification, lock screen | code only, never verified | in code, never on a phone | **in** | the device pass decides this one |
| Headset and Bluetooth controls, unplug pauses | never verified | in | **in** | the media button half is proven on a device: HeadsetControlsTest starts a real track, presses pause through the audio manager the way a headset does, reads the session back, then presses play and reads it again. The unplug half is `setHandleAudioBecomingNoisy(true)` in the engine and stays with the device pass, because a test cannot unplug a cable; the row says which half is a reading and which is still a belief. |
| Gapless | missing | no | **planned**, heavy | heavy: pre-preparing the next track and verifying it per format. Half-done gapless is an audible click, which is worse than the honest gap. |
| Sleep timer | never verified | in | **in** | four lengths and Off on the player's pinned line, a countdown you can see and tap to cancel, and the pause goes through the same controller as the transport. Frame 36 |
| Playback speed | never verified | in | **in** | seven rates from 0.5x to 2x on the player's pinned line; the engine takes speed and pitch together and the pitch is asserted, not assumed. Frame 37 |
| Volume slider in the app | never verified | in | **in** | a slider in Settings that moves the phone's own media stream, with the percentage beside it, and the level read back from the phone rather than trusted. Frame 38 |
| Seek styles | yes | one | **in** | six shapes: Bar, Arc, Wave, Blocks and Tape in one band with one drag, and Ring around the play button. Picked in Settings, with the chosen shape drawn as its own preview. Frames 39-42, 44. The old app shipped eight; Ahmed had dial and bigtime removed on 30 December, leaving these six - so this row said seven for a day and was wrong. |
| Equaliser | yes, in the browser | no | **planned**, heavy, unprovable before the device pass | heavy and it cannot be proven before a phone: device audio effects differ per handset. Written before the device pass, proven after, and never called done without the phone. |
| Crossfade | no | no | **planned**, heavy | heavy: it fights gapless, so the two have to be designed together or one quietly undoes the other. |
| Casting | no | no | **planned**, heavy, unprovable before the device pass | heavy and unprovable before a phone: a dependency, a receiver and a device to prove it on. |
| Home-screen widget | yes, four sizes | no | **planned**, heavy | heavy: Glance, its own state, its own update path, its own tests, and it can show a stale track if the process dies. |
| Set as ringtone | no | in | **in** | the row's menu copies the song into the phone's Ringtones collection through MediaStore - marked as a ringtone and not as music, so no player lists it twice - then makes it the default, or sends the person to the one Android screen that grants WRITE_SETTINGS and says so on the library until it is done. Frame 48. Below Android 10 it says the app cannot write a ringtone rather than asking for storage access it does not otherwise want. |

## 3. Lyrics

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Full-screen lyrics, correct direction per line, tap to seek | yes | in | **in** | |
| Lyrics from a file beside the song | yes | in | **in** | .lrc and .txt |
| Lyrics fetched online when a song is added, cached, silent when it fails | yes, in the browser, with the network open | in | **in** | the promise now names this case and the gate enforces it |
| Per-track timing nudge, with the value visible and a reset | an offset in settings | in | **in** | ahead of the old app: per track, not global |
| Paste lyrics by hand | yes | in | **in** | one line of text under the folder line on the lyrics screen, never a button on the empty state: the automatic fetch is still the promise. What is pasted is kept one file per song, read through the same reader a sidecar goes through, so a `[00:12]` line is still a timed line. The person's own words win over a file beside the song and over anything fetched. |

## 4. Playlists and favourites

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Favourites, tracks | yes | in | **in** | a flag in the store, a heart on the player, a chip on the library and the filter behind it. Frames 24, 25 |
| Favourites, albums | no | in | **in** | a heart in the album's own header marks every song in it at once, or takes them all back out; the heart shows which way the next press will go. Frame 43. Deliberately not a separate list of favourite albums: the album view carries the state, and a second screen listing albums a person already keeps would be a screen nobody opens. This row was written as "a second flag and a second list" before the screen existed; that was a description of the gap, not a specification. |
| Playlists: create, rename, add, reorder, delete | yes | in | **in** | rules, store and screen. Reorder by an explicit move in the row's menu; drag is the next thing that screen gets. Note 1. Frames 23, 24 |
| Playlist import, .m3u and .m3u8 | yes, four formats | in, two formats | **in** | the two formats this app has: `.m3u` and `.m3u8`. The file is the person's own, read through the system picker; a line whose file is not on this phone becomes a row with a label and no track rather than being dropped, because an import that quietly shortens a list is worse than one that says what it could not find. |

**Note 1, on duplicates.** The old app silently dropped a track that was already in the playlist: the corpus case `playlist-ops`, step "add t1 again", leaves the list unchanged. That is the composite key at work, and both the behaviour spec F-08b and the traceability matrix call it a defect rather than a behaviour: in 2.0 the track is added again as a new entry, both copies play independently, and a removal takes exactly one of them. The corpus still records the old result and its runner does not yet assert the order, so this divergence is a decision on record, not a bug to be rediscovered in six weeks.

## 5. Settings and appearance

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| A settings screen | yes, five sections | in | **in** | Appearance, Motion, Language, Diagnostics. Frame 26 |
| Themes: Ink, Porcelain, AMOLED | five | in | **in** | four choices, and the choice drives the palette rather than being stored beside it. Frame 26 |
| Arabic and English, with RTL | yes | English only, and the copy is written inside the composables | **planned, in as of 30 December** | the extraction rides along with every screen I touch from now on, the translation lands as one batch once the copy settles, and the right-to-left pass is last |
| Reduce motion | yes | in | **in** | governs the app's only animation, the lyrics list following the sung line. Frame 26 |
| Diagnostics export: crash log, device check | yes | in | **in** | the last crash, the phone and the library shape, and a share sheet; nothing leaves the phone except through the sheet he picks, and every path is scrubbed out of the trace. Frames 26, 27 |

## 6. Data

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Backup and restore | yes | in | **in** | one file, written where the person chooses through the system's save dialog: favourites, playlists and their order, play counts, album colours and the settings. A row is written down as what a person recognises it by - where it lives, title, artist, length - not this phone's media id, because the point of a backup is the next phone. A restore is planned and shown before it writes, and it only adds: a playlist whose name is already here is left alone, a count only moves up, an entry whose file is gone keeps its label. Frame 50 |
| Import the old app's backup file | not applicable | in, playlists and favourites | **in** | the file the old app wrote, `{app:"venx", version:1, tracks, playlists}`, read by a small strict JSON reader in the data module because this project has no JSON library. Only favourites and playlists are taken, in the order they were made; keys are matched by path and then by file name, an entry whose file is gone keeps its name, and a playlist whose name is already here is left alone rather than merged. Settings, play counts, months and covers stay where they are. |
| Storage that cannot be half-written | yes, by checksum | in, by transaction | **in** | replaced, not rebuilt |

## 7. Catalogue

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Catalogue search and download | yes, four sources | an interface and nothing behind it | **planned, blocked** | cannot start until I have read Abdelfattah's reference and can tell you what its terms allow |
| A downloaded track plays offline like any other | yes | no | **planned** | comes with the row above |

## 8. Platform

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Update check against GitHub Releases | yes | no | **planned**, heavy, decision first | heavy, and not only work: it needs somewhere to publish releases and it changes how he installs the app. The distribution decision goes to Main before the first line of it. |
| Wi-Fi transfer between phones | no | no | **planned**, heavy | heavy, and the one I would still argue against: an HTTP server inside a music player. It is in, so it gets built behind the security spec's rules rather than beside them. |

---

## 9. The seventeen that went back in, and what each one costs

I had recommended leaving all seventeen out. He put them in, with the date unchanged, and he knows it is tight because he was told so plainly before he decided. So this section is not an argument to reopen: it is what each one costs, because the cost is what decides the order they land in and which one slips first if something has to.

**The nine that are cheap.** Composer grouping, album favourites, the A to Z rail, the volume slider, set as ringtone, playback speed, listening statistics, recently played, and the six seek styles. None is a design question, each is a day or less, and together they are about a week. They land before the date.

**The eight that are heavy**, each with the thing that makes it heavy:

1. **The widget.** Glance, its own state, its own update path, its own tests, and it can show a stale track if the process dies.
2. **The equaliser.** Device audio effects that differ per handset, and it can break the audio session. It also cannot be proven before the device pass, so it is written first and proven on the phone afterwards, never called done without it.
3. **Casting.** A dependency, a receiver and a phone to prove it on, and a second network path inside an app whose promise is that almost nothing leaves the device.
4. **Gapless.** Pre-preparing the next track and verifying it per format. Half-done gapless is an audible click, which is worse than the honest gap.
5. **Crossfade.** It fights gapless. The two have to be designed together or one quietly undoes the other.
6. **Duplicate detection.** The only item here that can destroy something. It needs a merge policy, a preview and an undo before it is allowed to delete anything.
7. **Wi-Fi transfer.** An HTTP server inside a music player. It is in, so it gets built behind the security spec's rules rather than beside them.
8. **The update check.** Not only work: it needs somewhere to publish releases and it changes how he installs the app, so the distribution decision comes to Main before the first line of it.

**Arabic** stays where it was: in, with the strings coming out of each screen as it is touched, the translation in one batch, and the right-to-left pass last. It is not one of the seventeen and it is still the largest single risk on the page.

## 10. What the date needs

The target is 30 January, a Saturday, and the hard edge is the 31st. That is how he and Main are working to it: everything working on the 30th, the 31st as the last day it can slip to. The last weekend is 30 and 31 January, so anything that needs him to look at the app has to be finished by Friday the 29th.

Three tiers, in this order, which is the order Main gave him:

1. **The twenty-six**, in the order already agreed. Playlists and favourites first, because they are what a person looks for in the first minute, then the settings screen and AMOLED, then queue reorder, shuffle and repeat, then the small parity items, then backup and the old app's import, then the catalogue if the reference arrives and its terms allow it.
2. **The nine cheap ones**, which land before the date.

One item inside tier 1 is deliberately half-finished and is written down so it does not become permanent: the playlist screen reorders an entry by an explicit move in its row menu, not by dragging. The move is reachable with a screen reader and provable in a test; drag is the next thing that screen gets.
3. **The eight heavy ones**, after the twenty-six.

Two constraints ride along with that. The equaliser and casting cannot be verified before the device pass, so they are written before it and proven after it, and neither is called done without a phone. The update check stops at Main for a distribution decision before any of it is built.

**The report is weekly, one line:** what is in, what is left, and whether the date still looks safe. A slip is reported the moment it looks likely, not at the end of January. Arabic has its own checkpoint in mid-January: if the copy is still inside the composables by then, that is the thing to say out loud.

## 11. Decisions on record

1. **All seventeen are in.** Nothing is cut, and the sequencing above is what gives the most at the date rather than a renegotiation. The target is **30 January**, with **31 January** as the hard edge: his words were the 31st, then the 30th, and Main confirmed the 30th as the target with the 31st as the outer limit.
2. **Arabic is in**, with the extraction riding along screen by screen, the translation in one batch, and the right-to-left pass last.
3. **Assume he moves off the browser build.** The old app's import stays, narrowed to playlists and favourites, and only after the new app's own playlists exist.
4. **The device pass is Sunday 17 January**, the day after his last exam, an hour with the phone and a headset. It gates every row marked *in*, and it is the only way the equaliser and casting are ever proven.
5. **The update check waits for a decision** about where releases are published and how he installs the app. It is the one item on the list that is a decision before it is work.
6. **The report is weekly and one line**, with a slip named as soon as it looks likely.
7. **A play counts once**, decided by Main on 30 December: a track counts as played when it has played for thirty seconds or for half its duration, whichever comes first. Once per play-through, so seeking backwards past the threshold does not count it again, and a track skipped before the threshold counts nothing. This is the rule the write path to `play_stat` implements when recently-played and listening statistics are built; the reason it is written here first is that "what counts as a play" is a product decision and not something a write path should decide on its own.
8. **Arabic titles sort before Latin ones**, decided by Main on 30 December after the measurement: a platform collator for Arabic still puts every Latin title before every Arabic one, because script order is part of the collation rules. So the list is two blocks - Arabic first, then everything else - each collated inside itself with the platform's collator, keys built once per track and cached. This is a **decision, not a limitation**: the reader scanning an Arabic library looks at the top of the list first, and transliterating Arabic under its Latin letter would file "بطة" under B where no Arabic reader would look for it. Titles beginning with a digit or a symbol belong to the second block rather than a third of their own, and the tie-break stays the title then the id, so the blocks do not disturb the total order. Do not "fix" this into transliteration later.
9. **The debug APK has no stable signing identity, and needs one before the 17th.** GitHub's hosted runners generate a fresh debug keystore for every job, so every ci-apk build has a different certificate and installing one over another fails with a signature mismatch - which means an uninstall, which takes the app's data with it. Measured on 31 December: build `5969b48` signed with `129a2e08…`, build `98ad3f1` with `2dbe44c3…`, both "CN=Android Debug". **This is not a nice-to-have**: the 17 January device pass wants builds that install over each other without losing the playlists he made while testing. Committing a keystore to the repository is ruled out by his own rule (no secrets, credentials or signing keys in the repo), so the answer is a CI secret he creates; it is on the list of decisions for him, not something a build can settle on its own.
