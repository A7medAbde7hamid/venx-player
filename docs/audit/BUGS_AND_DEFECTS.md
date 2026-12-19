# Functional defects

## Fixed in 0.2.121
- B1 Accent row overlapped itself at 360px: the base rule fixed every chip at
  28px tall, so names spilled into the next row. Rebuilt as a full-width cover
  row plus a 4-column swatch grid; verified at 360px.
- B2 Seek control showed "undefined": it printed the stored id instead of
  looking up the style label.
- B3 A stored fixed accent beat the cover on an existing install. One-time
  migration to `accentModel: 2` with `accent: 'art'`.
- B4 The mini-player play button drew `--btn-face` (ivory), not the accent.
- B5 Tape duplicated time labels on the track; ring sat behind the play button;
  the waveform playhead floated over the bars as a separate white line.
- B6 "Seven shapes" hardcoded while there are eight; now counted from the
  style table (committed, ships next build).

## Open

- B10 MEDIUM - object URLs are created per playback and never revoked.
  `js/library.js:resolveUrl()` returns `URL.createObjectURL(file)` on every call
  (three paths: session files, directory handles, file handles) and nothing
  calls `revokeObjectURL`. A blob URL pins the underlying file bytes in memory,
  so playing through a session leaves one live URL, and one file's data, behind
  per track. The other four call sites are fine: `js/ui.js` revokes on replace,
  `js/main.js` revokes the backup download after 4 s, `js/views.js` leaks one
  per cover preview but only inside a sheet.
  Fix to design carefully: revoke when the player replaces its source, not when
  the next URL is created, or preloading the next track would revoke the URL
  the current one is still playing. Not attempted yet.
- B7 MEDIUM - no downgrade guard (see D2).
- B8 LOW - artwork store has no ceiling (see D3).
- B9 MEDIUM - CLOSED in 0.2.134, not a defect: the app's module entry does not
  boot in headless Chrome, so the whole UI has no automated end-to-end path.
  The cause was the harness, not the app: `--virtual-time-budget` freezes the
  clock the app's own startup waits on, and a screenshot taken that way is
  blank. Driven with puppeteer in real time, the app boots and draws every
  screen, and it now has end-to-end browser tests (the tag writer, the cover
  store, the transfer page). No app change was needed.

## The LOW list, waiting for a build with a reason

- B11 LOW - FIXED in 0.2.134: a 400 KB per-image cap and a 96 MB total budget,
  evicted least-recently-used first, once per launch on idle. See the log.
  Original note:
- B11 LOW - the artwork store has no size ceiling. `js/ui.js` caps the in-memory
  blob URL cache at 400 entries, but the `art` object store in IndexedDB grows
  with every cover ever fetched and nothing evicts it. Proposed fix: keep a byte
  budget, drop the least recently used covers over it, and re-fetch on demand.
- B12 LOW - FIXED in 0.2.134: the address carries no code, the page asks for it,
  and uploads send it in a header. See the log.
  Original note:
- B12 LOW - the Wi-Fi transfer code rides in the page URL (`wifiPage(code)` puts
  it in the query string and in inline JS), so the address lands in the
  computer's browser history. The code dies with the session, so the exposure is
  small. Proposed fix: pass the code in a header or a form field after the first
  load, or set `Referrer-Policy: no-referrer` on the page and keep the code out
  of the address bar.

Neither is worth a build on its own; both go in with the next change that has a
real reason to exist.

## Found while building the library tools (0.2.132)

- B13 HIGH - three bridge calls in `js/native.js` have no method behind them on
  the Java side: `stageFile` and `prepareTrack` do not exist in
  `VenxMediaPlugin`. Every caller swallows the failure, so nothing crashes, and
  that is exactly the problem: the "last resort" path in `js/player.js` that
  stages a file into cache and plays it through the web view can never run, an
  incoming shared file (`js/main.js`, `takeIncomingFile`) is handed a null path,
  and `js/library.js:resolveUrl()` returns null for a native track in the
  browser path. The fallback reads as a safety net in the code and is not one.
  Not fixed in 0.2.132: the tag editor needed a way to read a file and got its
  own `readFile` method instead, so the writer does not depend on the broken
  pair. Fix is to implement both methods or delete the callers; deleting the
  fallback without replacing it would remove the only recovery path, so this
  needs a build of its own.

  FIXED in 0.2.133, by implementing both rather than deleting them:
  `stageFile` copies a content URI into the app's own cache and returns the
  path (newest four kept, older swept), and `prepareTrack` resolves a media id
  to the same copy. The share flow was the reason to choose implementing over
  deleting: `takeIncomingFile` now copies the shared file the moment the intent
  arrives, because the sender's read permission belongs to that intent and is
  gone if the app pauses first. It also resolves the real display name from the
  content resolver instead of trusting `EXTRA_TITLE`, which most senders never
  set, so a shared FLAC no longer arrives named `shared-audio.mp3`. One guard
  came with it: `resolveUrl(track, {forProbe})` returns nothing for a native
  track, because measuring a length by copying a whole song into cache is a
  waste the media scan already made unnecessary.
