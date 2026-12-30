# VENX 2.0: the parity list

**What this is.** Every feature that could reasonably be called parity, with one verdict each: it is **in** the rebuild today, it is **planned** before 31 January, or it is **not worth doing**. The last group is the one you asked me to argue, so each of those carries its reason, and section 4 pulls out the ones I think are wrong to include even though they look like parity.

**How to read the two evidence columns.** *Old app* is `docs/STATUS.md`, the browser build: what was implemented and tried in a browser. Almost none of it was ever verified on a phone, and the file says so in its own title. *Rebuild today* is the code on `main` at `b37803e`, which I read rather than remembered: the screens, the state types, the schema, and the wiring in `AppGraph`. Nothing in either column has been seen working on a phone yet. That is the device pass, and it is the gate on every row marked *in*.

**The count.** 56 items. **13 in**, **26 planned**, **17 not worth doing**.

---

## 1. Library

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Song list, smooth at thousands of rows | yes | in | **in** | LazyColumn over a paged query |
| Tabs: songs, albums, artists, folders | yes | in | **in** | four tabs; the old app had five |
| Genre grouping | yes | no | **planned** | small: one more projection of the same query |
| Composer grouping | no | no | **not worth doing** | Samsung Music has it; the tag is empty on almost every file he owns |
| Search, Arabic-normalised | yes | in | **in** | FTS over folded columns, harakat stripped |
| Sort, six keys | yes | no | **planned** | small |
| Filter chips with counts | yes | counts only | **planned** | lands with favourites, which is the only filter that earns a chip |
| A to Z jump rail | yes | no | **not worth doing** | search finds a song faster, and a rail that misbehaves on a filtered list is worse than none |
| Album, artist, folder detail | yes | in | **in** | one screen driven by the grouping |
| Multi-select and bulk actions | yes | no | **planned** | medium: selection in the screen model, one transaction per action |
| Add to queue from a row | yes | no | **planned** | small |
| Missing-file marking and rescan | yes | flag in the schema, no UI | **planned** | small |
| Undo for delete and remove | yes | no | **planned** | small, and it is the safety net under every destructive action |
| Duplicate detection | yes | no | **not worth doing** | it needs a merge policy, and the wrong policy deletes a file he cannot get back |
| Recently played | yes | data kept, no screen | **not worth doing** | a second screen for a small gain |
| Listening statistics | yes | data kept, no screen | **not worth doing** | no acceptance criterion, and nobody has asked for it |

## 2. Playback

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Play, pause, next, previous, seek | yes | in | **in** | Media3 behind the tested queue machine |
| Now-playing screen | yes | in | **in** | |
| Artwork colour as the accent | yes | no, the accent is fixed gold | **planned** | small: extract once at import, cache it |
| Queue with remove | yes | in | **in** | |
| Queue reorder | yes | no | **planned** | medium: the machine has no move, and the machine is the tested core |
| Shuffle | yes | model and engine only, no control | **planned** | medium: a command through the machine, not a flag on the player |
| Repeat off, all, one | yes | model and engine only, no control | **planned** | small, same path as shuffle |
| Background playback, media session, notification, lock screen | code only, never verified | in code, never on a phone | **in** | the device pass decides this one |
| Headset and Bluetooth controls, unplug pauses | never verified | no | **planned** | MediaSession handles it; it needs a phone and a headset to prove |
| Gapless | missing | no | **not worth doing** | it needs per-format verification, and a half-done gapless is an audible click between tracks |
| Sleep timer | never verified | no | **planned** | small, and it is a real nightly-listening feature |
| Playback speed | never verified | no | **not worth doing** | needs a pitch test; few people change it |
| Volume slider in the app | never verified | system volume | **not worth doing** | the system control is the right one |
| Seven seek styles | yes | one | **not worth doing** | one seek bar that works beats seven that need a device test each |
| Equaliser | yes, in the browser | no | **not worth doing** | device audio effects vary per phone, and it is the classic feature that makes a player sound worse |
| Crossfade | no | no | **not worth doing** | it fights gapless and it is a taste, not a need |
| Casting | no | no | **not worth doing** | a dependency, a receiver, and a device test, for a feature he has never asked for |
| Home-screen widget | yes, four sizes | no | **not worth doing before 31 January** | Glance, its own state, its own tests; it is the largest single item on this page |
| Set as ringtone | no | no | **not worth doing** | one intent and a permission path for something the system already does |

## 3. Lyrics

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Full-screen lyrics, correct direction per line, tap to seek | yes | in | **in** | |
| Lyrics from a file beside the song | yes | in | **in** | .lrc and .txt |
| Lyrics fetched online when a song is added, cached, silent when it fails | yes, in the browser, with the network open | in | **in** | the promise now names this case and the gate enforces it |
| Per-track timing nudge, with the value visible and a reset | an offset in settings | in | **in** | ahead of the old app: per track, not global |
| Paste lyrics by hand | yes | no | **planned** | small, and it is the fallback for the Arabic and French tracks the service does not have |

## 4. Playlists and favourites

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Favourites, tracks | yes | a flag in the model, no column, no UI | **planned** | medium: a column, a toggle, a filter, a chip |
| Favourites, albums | no | no | **not worth doing** | a second flag and a second screen for a weaker version of the same thing |
| Playlists: create, rename, add, reorder, delete | yes | the rules and the store are in; no screen yet | **planned** | the largest planned item, and the one he will look for first. Note 1 |
| Playlist import, .m3u and .m3u8 | yes, four formats | no | **planned** | two formats, not four |

**Note 1, on duplicates.** The old app silently dropped a track that was already in the playlist: the corpus case `playlist-ops`, step "add t1 again", leaves the list unchanged. That is the composite key at work, and both the behaviour spec F-08b and the traceability matrix call it a defect rather than a behaviour: in 2.0 the track is added again as a new entry, both copies play independently, and a removal takes exactly one of them. The corpus still records the old result and its runner does not yet assert the order, so this divergence is a decision on record, not a bug to be rediscovered in six weeks.

## 5. Settings and appearance

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| A settings screen | yes, five sections | none at all | **planned** | medium |
| Themes: Ink, Porcelain, AMOLED | five | two, following the system | **planned** | AMOLED only, small |
| Arabic and English, with RTL | yes | English only, and the copy is written inside the composables | **planned, in as of 30 December** | the extraction rides along with every screen I touch from now on, the translation lands as one batch once the copy settles, and the right-to-left pass is last |
| Reduce motion | yes | no | **planned** | small |
| Diagnostics export: crash log, device check | yes | a skeleton in `core:diag` | **planned** | small, and it is what makes a bug report from him worth having |

## 6. Data

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Backup and restore | yes | no | **planned** | medium |
| Import the old app's backup file | not applicable | no | **planned, narrowed 30 December** | playlists and favourites only, not the whole old format, and only after the new app's own playlists exist |
| Storage that cannot be half-written | yes, by checksum | in, by transaction | **in** | replaced, not rebuilt |

## 7. Catalogue

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Catalogue search and download | yes, four sources | an interface and nothing behind it | **planned, blocked** | cannot start until I have read Abdelfattah's reference and can tell you what its terms allow |
| A downloaded track plays offline like any other | yes | no | **planned** | comes with the row above |

## 8. Platform

| Item | Old app | Rebuild today | Verdict | Note |
|---|---|---|---|---|
| Update check against GitHub Releases | yes | no | **not worth doing** | an installer that fetches code is a decision, not a feature, and SR-19 excludes it |
| Wi-Fi transfer between phones | no | no | **not worth doing** | an HTTP server inside a music player is an attack surface for a problem a cable already solves |

---

## 9. The ones I think are wrong to include

These are the rows where someone reading a Samsung Music feature list would say "but it has that". I would leave all of them out, and here is why, in the order I would defend them:

1. **The widget.** It is on this list because the old app had four sizes. It is the biggest piece of work here (its own state, its own update path, its own tests, and it can show a stale track if the process dies), and a music player without a widget is not broken. If it comes back, it comes back after 31 January.
2. **The equaliser.** The old app had one in the browser, where the audio graph is the browser's. On Android it is a device effect: it behaves differently on every phone, it can break the audio session, and the people who touch it once usually leave it flat. High risk, low payoff, and the payoff is a taste.
3. **Casting.** A dependency, a receiver app, and a device test for something he has never asked for. It also invites a second network path into an app whose promise is that almost nothing leaves the device.
4. **Gapless.** The old app never had it. Doing it properly means per-format verification and pre-preparing the next track; doing it badly means an audible gap plus a click, which is worse than the honest gap a player has today.
5. **Listening statistics and recently played.** The data is already kept. Both are screens with no acceptance criterion and no user. They are cheap to add later precisely because the data is there.
6. **Duplicate detection.** The one feature on this list that can destroy something. It needs a merge policy, a preview, and an undo, and it is not worth any of that before the deadline.
7. **Playback speed, the volume slider, seven seek styles, composer grouping, album favourites, the A to Z rail.** Each is small, and that is the trap: together they are a week, and none of them is why he opens the app.
8. **Wi-Fi transfer and the update check.** Both were in the old app and both should stay dead. One is an attack surface; the other is an auto-updater, which is a decision about distribution rather than a feature.

The one expensive item I do not think we can cut is **Arabic**. The old app had it, he is Arabic-speaking, and a music player that is English-only will read as a downgrade no matter how good the rest is. It is also the item with the most hidden work, because the copy currently lives inside the composables and has to be extracted before a single word can be translated.

## 10. What 31 January actually needs

The deadline is a Sunday. The last weekend before it is 30 and 31 January, so anything that needs him to look at the app has to be finished by Friday the 29th.

The order I would build in, which is also the order I would cut from the bottom:

1. **Playlists, then favourites.** The two things a person looks for in the first minute.
2. **A settings screen and AMOLED.** Arabic is not a phase of its own: the strings come out of each screen as I touch it, starting now, so the extraction rides along with work already happening. The translation goes in as one batch once the copy settles, and the right-to-left pass is the last thing before the device pass.
3. **Queue reorder, shuffle, repeat.** The queue machine gains a move and two commands.
4. **The small parity items:** sort, genres, add to queue, undo, missing files, paste lyrics, sleep timer, reduce motion, diagnostics export.
5. **Backup, then the old app's backup import.** The import only matters if he actually moves off the browser build, which is your call, not mine.
6. **The catalogue,** if the reference arrives and its terms allow it.

If the catalogue reference does not arrive, the list still holds: everything above it is independent of it. The one checkpoint that matters for Arabic is mid-January: if the copy is still inside the composables by then, that is the signal to say so, not the 29th.

## 11. Decided on 30 December

1. **Arabic is in**, and not offered to him as a choice. The extraction starts now, screen by screen, so it rides along with work already happening instead of becoming a project in the last week. The translation lands as one batch; the right-to-left pass is last.
2. **All seventeen stay out.** No additions. Two of them matter more than their size and are already on the planned list: undo, because every destructive action needs a way back, and the diagnostics export, because it is the difference between a report that the sound cuts out and a crash log with a code in it. Duplicate detection stays dead, for the reason given above.
3. **Assume he moves off the browser build.** The old app's import stays on the list, narrowed to playlists and favourites, and only after the new app's own playlists exist. If he has nothing worth carrying, it drops out and the time goes to the tail of item 4.
4. **The device pass is Sunday 17 January**, the day after his last exam, an hour with the phone and a headset. It is a target until he agrees to it, and it gates every row marked *in*.

The order above holds. Playlists, favourites and a settings screen are what make the first minute feel finished, and they come before anything in the tail of item 4.
