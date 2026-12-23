# VENX, Current Application Audit

**Document 01 of 14** · Baseline: `main` @ `824e4d8` (bundle `venx-full-62285137.bundle`), shipped build 0.2.281 / versionCode 290
**Audit date:** 21 December 2026 · **Auditor:** planning agent, read-only
**Status of this document:** complete. Every classification below names the evidence behind it.

---

## 0. How to read this audit

Three words are used precisely throughout, and they are not interchangeable:

| Word | Means |
|---|---|
| **Read** | Established by reading the source at the baseline commit. |
| **Run** | Established by executing something and recording the result in this document (a test suite, a headless-browser session, an HTTP request). |
| **Unverified** | Could not be established here. The row says what would settle it. |

The tree contains its own audit and remediation reports (`docs/audit/`, `REMEDIATION_REPORT.md`, `BUGS_AND_DEFECTS.md`). They are treated as **evidence of what the build agent claims**, not as proof. Where this audit re-ran their claim, the row says so. Where it did not, the claim keeps its status as a claim.

**What this audit could not do:** run the Android application. No Android device, emulator, or Android SDK exists in the audit environment, and the JDK present is 11 while the project requires 17. Every row that depends on the phone is marked **Unverified** with the specific check that would settle it. Nothing in this document is upgraded to "working on the phone" on the strength of code that looks right.

---

## 1. What the product is

VENX is a **local-first Android music player**: it indexes the audio files already on the phone, plays them through Android's own media session, and never uploads or copies the library. Arabic is the default language; English is a switch. There is no account, no server, no analytics.

It is also, in its current form, a **hybrid application**: a web page (HTML/CSS/JavaScript) rendering the entire interface inside an Android WebView, plus a Java native shell that owns what a web page cannot, the audio session, the queue as the phone sees it, the notification, the home-screen widget, file access and the installer.

That single fact drives most of this audit, the architecture document, and the migration plan.

### 1.1 Identity and toolchain (read from the tree)

| Item | Value | Source |
|---|---|---|
| Application id | `com.venx.music` | `android/app/build.gradle`, `capacitor.config.json` |
| Version at the baseline commit | `versionName 0.2.281`, `versionCode 290` | `android/app/build.gradle` |
| Shipped build at audit time | 0.2.281 (the tree carries unreleased catalogue work after the last version bump) | parent brief |
| Language, native | **Java only**, `find android -name '*.kt'` returns nothing | tree |
| Language, UI | JavaScript, ES modules, no framework, no bundler | `js/` |
| Android shell | Capacitor 6.2.4 (`@capacitor/core`, `android`, `cli`, all pinned exactly) | `package.json` |
| Playback engine | AndroidX Media3 1.4.1 (ExoPlayer + MediaSession) | `android/app/build.gradle` |
| Gradle / AGP | 8.2.1 / 8.2.1 | `android/gradle/wrapper`, `android/build.gradle` |
| SDK levels | compile 35, target 34, min 24 | `android/variables.gradle` |
| Build JDK | 17 | build notes |
| Signing | one certificate for every delivered build, SHA-256 `3df74b0e…b3780` | build notes, `SECURITY.md` |
| Repository | `github.com/A7medAbde7hamid/venx`, 383 commits, 2026-12-17 → 2026-12-21 | `git log` |

### 1.2 Size (measured)

| Area | Files | Lines |
|---|---|---|
| `js/`, the application page | 44 modules | 17,930 |
| `css/`, five stylesheets | 5 | 3,471 |
| `android/…/java`, the native shell | 33 files (incl. tests) | 8,255 |
| `tools/`, generators, checkers, fixtures | 29 test modules + 5 tools | 238 KB |
| `docs/`, design notes and audit trail | 39 markdown files | 3,506 |

Total application code (page + native, excluding tests, tools and docs): **≈ 29,700 lines**.

---

## 2. Architecture as found

```
┌──────────────────────────────────────────────────────────────┐
│  WebView (assets/public) ,  the whole interface              │
│  index.html · css/* · js/*  (44 ES modules, no framework)     │
│  owns: rendering, library model, queue intent, IndexedDB      │
└───────────────┬──────────────────────────────────────────────┘
                │  js/native.js  →  window.Capacitor.Plugins.VenxMedia
                │  65 methods, every one a Promise, every one answers
┌───────────────┴──────────────────────────────────────────────┐
│  Java shell (com.venx.music)                                  │
│  MainActivity (BridgeActivity) · VenxMediaPlugin (65 @PluginMethod)
│  VenxCastPlugin · MediaPlaybackService (Media3 MediaSessionService)
│  VenxNotificationProvider · VenxWidgetProvider + WidgetCard
│  NativeQueue · TailStore · NativeDiag · CrashLog · ControllerPolicy
└───────────────┬──────────────────────────────────────────────┘
                │
   Android: MediaStore (audio), MediaSession, notification, launcher
```

**Control flows one way:** the page decides what should happen; the native side does what a page cannot and reports back. The page never touches ExoPlayer; the service never renders.

**Three storage locations (read):**

| Where | Holds | Version |
|---|---|---|
| IndexedDB `venx` | `tracks` (7 indexes), `art`, `lyrics`, `sources`, `playlists`, `meta`, `backups`, `files` | `DB_VERSION = 3` |
| `localStorage` | small flags, the diagnostic record, the boot language | — |
| Shared storage | the audio files themselves, through MediaStore, the app stores no audio | — |

**The seam.** `js/native.js` is the only page module that should speak to the bridge; `cast.js` is a second, deliberate exception for `VenxCast`. The contract is the JSON shape of each call and the `@PluginMethod` body that answers it. Two classes of defect in this project came from that seam drifting:

- `setPlaylist` carried **no** `@PluginMethod` annotation for eighty builds (0.2.182 → 0.2.262). The page awaited a promise that could never settle, and the queue path was silently dead. There is now a JVM test (`PluginRegistrationTest`) that asserts every page-called method is registered.
- A seek position was converted to **milliseconds on the page** and read as **seconds** in the plugin, so a tap on row 0 seeked a thousand times too far and the phone advanced to the next track. (Fixed; the audit trail is in `docs/audit/REMEDIATION_LOG.md`.)

**Measured seam health at the baseline (run):**

| Check | Result |
|---|---|
| Methods the page calls in `js/native.js` | 65 |
| `@PluginMethod` implementations in `VenxMediaPlugin` | 65 |
| Called but not implemented | `addListener` (Capacitor's own API, not a plugin method) |
| Implemented but never called by the page | `stop` |
| Other modules touching `Capacitor.Plugins` directly | `js/cast.js` (`VenxCast`), documented exception |

So at the baseline the seam is **complete**: no orphan calls, no dead methods apart from one.

---

## 3. Feature inventory

Every feature of the shipped product, classified as the brief requires: **Working / Partially Working / Not Working / Missing / Needs Improvement**. "Working" means exercised in this audit or covered by a test that ran here; anything that needs the phone says so.

### 3.1 Library and navigation

| # | Feature | Class | Evidence |
|---|---|---|---|
| 1 | Library list, virtualised | **Working** | Run: seeded to 5,011 tracks, 40 DOM rows drawn, stats line read "5,011 أغنية · 215 ألبوم", FCP 180 ms |
| 2 | Library tabs: songs, albums, artists, genres, folders | **Working** | Run: all five rendered without console errors (screenshots `07-seg-*`) |
| 3 | Filter chips with live counts (all / untagged / no cover / favourites) | **Working** | Run: chips and counts rendered on 11- and 5,011-track libraries |
| 4 | Sort sheet | **Partially Working** | Read + prior browser evidence; not exercised in this audit. Would settle: open the sheet, change sort, confirm order changes and persists |
| 5 | A–Z jump rail | **Unverified** | Read (`views.js`); needs a tap pass |
| 6 | Search, scored, Arabic-normalised | **Working** | Run: typing "nour" returned 4 correct rows; Arabic normalisation read in `library.js:search` |
| 7 | Album / artist / genre / folder screens | **Working** | Run: rendered; album and artist reached from the library |
| 8 | Playlists: create, rename, add, reorder, delete | **Partially Working** | Read + prior browser evidence; not exercised here |
| 9 | Playlist import (.m3u/.m3u8/.pls/.xspf, pasted lists) | **Unverified** | Read (`playlists-import.js`); no import run |
| 10 | Favourites | **Working** | Run: screen renders, empty state correct |
| 11 | Recently played / listening history | **Working** | Run: "السجل · أغنية واحدة" after one play |
| 12 | Listening statistics | **Working** | Run: screen renders from the same history |
| 13 | Multi-select and bulk actions | **Unverified** | Read only |
| 14 | Duplicate detection | **Unverified** | Read (`dupes.js`) |
| 15 | Backup / restore | **Unverified** | Read (`backup.js`); the settings blob carries a checksum with 5 passing unit tests |
| 16 | Missing-file marking and rescan | **Partially Working** | Read: three-state `exists` (present / absent / unknown-volume); needs a phone with a card removed |

### 3.2 Playback

| # | Feature | Class | Evidence |
|---|---|---|---|
| 17 | Play / pause / next / previous / seek (web fallback) | **Working** | Run: `<audio>` played to 34 s duration, position advanced across 28 s of wall clock |
| 18 | Now-playing screen with artwork tint | **Working** | Run: rendered, background took the cover's tone (screenshot `03-nowplaying`) |
| 19 | Queue sheet with reorder handles | **Working** | Run: sheet opened with 11 rows in play order (screenshot `q1-queue`) |
| 20 | Shuffle / repeat controls | **Partially Working** | Run: controls present and wired; state change not exercised |
| 21 | Sleep timer | **Unverified** | Read |
| 22 | Playback speed 0.75×–2× with pitch preserved | **Unverified** | Read |
| 23 | Volume | **Unverified** | Read |
| 24 | Seek surfaces (8 styles) | **Partially Working** | Run: default style rendered; the other seven not exercised |
| 25 | Lyrics page (full-screen, per-line bidi, tap-to-seek) | **Working** | Run: opened from the player, `lyrics:true` state confirmed, page persisted until closed |
| 26 | Lyrics lookup chain (tags → .lrc → LRCLIB → paste) with negative cache | **Partially Working** | Read; demo lyrics were seeded, so the network path was not exercised |
| 27 | **Native playback, MediaSession, background audio** | **Unverified, P1** | Read: `MediaPlaybackService` is a Media3 `MediaSessionService` with a foreground notification. Never run here. Settles it: play, lock the screen, wait, unlock |
| 28 | Media notification / lock-screen card | **Unverified** | Read |
| 29 | Home-screen widget, 10 generated layouts | **Unverified** | Read + `tools/gen-widget-layouts.py` geometry checks (not run here); needs a launcher |
| 30 | Headset / Bluetooth transport controls | **Unverified** | Read |
| 31 | Gapless playback | **Missing** | `docs/gapless.md` states it is not wired |
| 32 | Crossfade | **Unverified** | Read (`setCrossfade` on the bridge) |
| 33 | Equaliser | **Unverified** | Read |
| 34 | Casting (Cast SDK) | **Unverified** | Read (`VenxCastPlugin`, `CastOptionsProvider`); never run, per the project's own status table |
| 35 | Wi-Fi transfer (phone-to-phone page) | **Unverified** | Read (`WifiTransferPolicy`: 32 MB/file, 128 MB/session, 8 KB headers, 10-minute window, constant-time code compare) |
| 36 | Set as ringtone | **Unverified** | Read |

### 3.3 Online catalogue and downloads

| # | Feature | Class | Evidence |
|---|---|---|---|
| 37 | iTunes catalogue (30 s previews) | **Working** | Run: HTTP 200, `access-control-allow-origin: *`, 4.4 KB of results |
| 38 | Internet Archive + Great 78 + Netlabels + Musopen | **Working** | Run: HTTP 200 for all four scoped queries, `numFound` 37,780 on the unscoped control query |
| 39 | LibriVox audiobooks | **Partially Working** | Run: `GET /api/feed/audiobooks/?…&title=pride` → **404**, and `title=arabic` → 404. Corrected 21 Dec: the endpoint is not retired, its `title` parameter is an **exact-title match**, so a search box wired to it finds only a title already typed in full ("Pride and Prejudice" returns the book). As shipped, it cannot serve a search |
| 40 | Wikimedia Commons | **Partially Working** | Run: the app's query `gsrsearch=filetype:audio fairuz` returns 0 pages, and plain `fairuz` returns 5 pages, all `image/jpeg`. Corrected 21 Dec: the operator is valid (it answers 4.4 million files on its own; `filetype:audio beethoven` returns five OGG recordings). The real defect is the **mime gate one line below the search**: the code keeps only `/^audio\//`, while Commons reports OGG as `application/ogg`, so most results are discarded (on "piano", 8 of 20 rows were dropped). A second fault: a busy Commons answers HTTP 200 with a `cirrussearch-too-busy-error` object that is indistinguishable from "no results". Both are fixed in the build agent's branch |
| 41 | YouTube search | **Not Working in the browser build** | Run: console error, request blocked; the browser layer cannot reach it. In the APK the path may go through native HTTP, **Unknown**, needs the phone |
| 42 | Download a result into a chosen folder | **Unverified** | Read (`downloadUrl` on the bridge) |
| 43 | Offline playback of a downloaded track | **Unverified** | Read |

### 3.4 Data, platform, settings

| # | Feature | Class | Evidence |
|---|---|---|---|
| 44 | IndexedDB schema with 7 track indexes | **Working** | Read + Run: database opened at version 3, 5,011 rows written and read back |
| 45 | Settings integrity (checksum + backup copy + recovery) | **Working** | Run: `settingsguard.test.mjs`, 5 tests pass |
| 46 | Arabic / English switching, with RTL/LTR | **Working** | Run: switched to English (`lang=en`, `dir=ltr`) and back to Arabic (`lang=ar`, `dir=rtl`), full UI translated both ways |
| 47 | Five themes plus accent derived from artwork | **Working** | Run: ink → porcelain switched live (`rgb(8,8,11)` → `rgb(242,238,229)`) |
| 48 | PWA offline shell (web build only) | **Working** | Read: `sw.js` caches the shell; registration is skipped inside the APK by design |
| 49 | Update check against GitHub Releases | **Partially Working** | Run: from a browser origin the request is blocked by CORS (expected, the APK uses native HTTP); the native path is **Unverified**. The installer refuses a package with a foreign signer (read) |
| 50 | Crash log and Device check diagnostics | **Unverified** | Read: bounded 40-line ring, scrubbed at one door, `NativeDiagTest`/`NativeDiagCollapseTest` in the JVM suite |

**Tally (50 rows):** 19 Working · 9 Partially Working · 1 Not Working · 1 Missing · 20 Unverified.
The Unverified group is not a criticism of the code; it is the honest boundary of an audit without a phone. Two of them (native playback, notification) are the highest-risk items in the product and the project's own documents agree.

---

## 4. Defect register

### 4.1 Carried forward from the project's own ledger

The tree carries a 55-finding ledger (`docs/audit/BUGS_AND_DEFECTS.md`), a remediation table (`REMEDIATION_REPORT.md`) and a closed/open split (`BUGS_AND_DEFECTS.md`). This audit does not re-derive them; it records their state and marks which ones it re-verified.

| ID | Severity | What it is | State at baseline | Re-verified here |
|---|---|---|---|---|
| VX-032 | P1 | A plugin call that never answers left the tail hung forever | Fixed (deadlines on the whole tail path) | Read: `js/continuation.js` `answer`/`handOff`; unit tests pass |
| VX-033 | P1 | A partial tail was reported as success | Fixed (count decides) | Tests pass |
| VX-043 | P1 | `setTail` returned void and reported success on refusal | Fixed (boolean + reason) | Read |
| VX-044 | P1 | Stale tail rows re-appended after a full queue push | Fixed, needs device | Not run |
| VX-050 | P2 | `insertNext`/`addToQueue`/`removeFromQueue` had no deadline | Fixed (2.5 s), needs device | Read |
| PRF-01 | P3 | Library refresh runs three passes over MediaStore | Open (needs device) | Not run |
| PRF-02 | P3 | Tail costs one bridge call per 400 rows, sequential | Open (measured 1,507 ms for 20,000 rows at a simulated 30 ms round trip) | Read |
| PRF-03 | P4 | DCL regressed ~150 ms → ~420 ms between 0.2.219 and 0.2.255 | Open, this audit measured 297 ms on the demo library, which is a different machine and library size, so it neither confirms nor closes it | Run (new number) |
| PKG-02 | P3 | 2,016 library resource files | Open (needs R8/resource stripping) | Read |
| PKG-03 | P4 | Web layer ships unminified (0.82 MB, 42 files) | Open | Read |
| TST-03 | P4 | No instrumentation or UI tests | Open (needs a device/emulator) | Read |
| AX-02 | P3 | No screen-reader pass | Partially closed (a static scan exists) | Run: `tools/a11y-audit.mjs` → 4 findings, see §6 |
| DEP-03 | P4 | No advisory check had run | Was "blocked" | **Closed by this audit**, see VX-053 |
| I18N-02 / DE-01..26 | P4 | "Unused" keys and exports | Not defects, static-search artefacts | Run: 111 unused keys, 75 unused exports, consistent with the claim |

### 4.2 New findings from this audit

| ID | Severity | Finding | Evidence | Suggested treatment |
|---|---|---|---|---|
| **VX-051** | **P2** | **The Wikimedia Commons source discards most of what it finds.** The search is correct; the **mime gate after it** keeps only `/^audio\//` and Commons reports OGG as `application/ogg`, so OGG recordings are dropped (8 of 20 rows on "piano"). Second fault: a busy Commons answers HTTP 200 with `cirrussearch-too-busy-error`, which reads as "no results" | Run: app query `filetype:audio fairuz` → 0 pages (Commons holds no free Fairuz recordings, so that part was correct and is not a defect); build agent's live probe: `filetype:audio` alone → 4.4 million files, `filetype:audio beethoven` → 5 OGG; `searchAllSources('piano')` after the fix → 70 rows, Commons 10 | Fixed in the build agent's branch: accept `application/ogg`, retry once on busy, report a busy source as failed rather than empty |
| **VX-052** | **P2** | **The LibriVox source cannot search.** The endpoint works, but its `title` parameter is an exact-title match, so a search box can only find a title already typed in full | Run: `title=pride` → 404, `title=arabic` → 404; `title=Pride and Prejudice` → the book. Build agent's fix now searches the Archive's `librivoxaudio` collection: "pride" returns 6 chapters across 2 books | Fixed in the build agent's branch by re-pointing the source at the Archive collection, one row per chapter |
| **VX-053** | **P2** | **The dependency manifest carries a vulnerable build tool as a runtime dependency.** `@capacitor/cli` (which pulls `tar`) is declared in `dependencies`, not `devDependencies` | Run: `npm audit --omit=dev` → **5 vulnerabilities (3 moderate, 1 high, 1 critical)** in `node_modules/tar` via `@capacitor/cli`; the fix is a breaking major (CLI 8.7.1) | Move `@capacitor/cli` to `devDependencies`; it never runs on the phone. Then re-audit |
| **AX-04** | P3 | Four icon-only buttons have no accessible name | Run: `tools/a11y-audit.mjs` → `lyrTransBtn`, `lyrTranslateCancel`, `lyrTranslateGo`, `ui.js:395 .toast-act` | Add `aria-label` at creation, not only at runtime |
| **DOC-01** | P3 | `README.md` says "58 page-side tests / 42 JVM tests"; the tree has 97 node tests and 59 `@Test` methods | Run: `node --test` → 97/97; `grep -c @Test` → 59 | Regenerate the counts from the suite |
| **DOC-02** | P3 | `docs/ARCHITECTURE.md` says "Schema version 1" and lists 7 stores; the code is at `DB_VERSION = 3` with 8 stores (`backups`, `files` added) | Read: `js/db.js:4,18-42` vs `docs/ARCHITECTURE.md` | Delete the duplicate doc or point it at `DATABASE.md` |
| **DOC-03** | P4 | `DATABASE.md` lists 4 stores (`tracks`, `playlists`, `folders`, `meta`); `folders` is not a store and four real stores are missing | Read: `js/db.js` | Regenerate from the schema |
| **ARC-01** | P3 | **Two design systems are stacked, not reconciled.** `css/app.css` (724 lines) defines the original "Ink and Glass" layout; `css/familiar.css` (1,888 lines) re-skins it into the Samsung-Music-style pass; `css/seek.css` (296) adds eight seek surfaces on top | Read: file headers and rule counts; visible in the screenshots (the "made for you" mosaic card and the tab bar belong to different visual languages) | Pick one system and delete the other's overrides, this is the single biggest source of UI inconsistency and of the difficulty of adding a desktop/web layout |
| **SEC-07** | P3 | `FileProvider` paths are the whole external-storage root and the whole cache dir | Read: `res/xml/file_paths.xml` → `<external-path path="."/>`, `<cache-path path="."/>`. Mitigated by `exported="false"` + `grantUriPermissions` (a grant is per-URI) | Narrow to the app's own subdirectory (`/Music/Venx`, `/cache/stage`) |
| **PERF-01** | P4 | The web layer boots ~200–360 ms on an idle desktop Chrome; the app's own boot record on a phone is the only number that matters | Run: FCP 180–240 ms, DCL 297–359 ms across four runs | Keep the app's own `boot` record as the source of truth; do not tune against desktop numbers |

**Nothing in §4.2 was fixed.** The brief forbids changes, and this audit changed nothing in the tree.

### 4.3 Defect themes

Six themes account for almost every defect in the ledger and in this audit:

1. **The seam drifts silently.** A missing annotation, a unit mismatch, a method that exists on one side only. The page swallows the failure, so the app looks alive and does nothing. Mitigation now in place: `PluginRegistrationTest`, deadlines on every queue call, diagnostics that record the failure.
2. **Ownership of the queue is subtle.** Page and service can both extend the queue; two owners means a track played twice. The current design (a generation counter in `TailStore`, a claim on the page) is sound but has needed four fixes.
3. **Everything that matters happens on the phone.** Native playback, the notification, the widget, the launcher, Bluetooth. None of it can be proven in CI, so the project's own status table has a column of "no" under "verified on device" for all of it.
4. **A catalogue source can fail silently in two different ways.** One discards results it did fetch (Commons dropped every `application/ogg` row), and one accepts only an exact title (LibriVox). Neither reported an error. A catalogue that returns nothing without saying why is worse than one that says it is unavailable.
5. **Two design systems.** Every new screen has to satisfy both `app.css` and `familiar.css`, and the winner depends on rule order.
6. **Docs drift from code.** Test counts, schema versions and store lists are already wrong in three files. A new engineer reading the docs first would be misled within ten minutes.

### 4.4 How two of these were caught, and why the first diagnosis was wrong

Two findings in §4.2 were first written with the wrong root cause. The correction is recorded here in full, because the failure mode matters more than the two rows.

**What I claimed.** That Wikimedia Commons answered nothing because `filetype:` was not a valid Commons search operator, and that the LibriVox endpoint was retired because every request returned 404.

**What was actually true.** Both were plausible readings of real evidence, and both were wrong:

| Claim | The evidence I had | What the fix proved |
|---|---|---|
| "`filetype:` is not a Commons operator" | `gsrsearch=filetype:audio fairuz` → 0 pages; plain `fairuz` → 5 JPEGs | `filetype:audio` alone answers **4.4 million** files, and `filetype:audio beethoven` returns five OGG recordings. The operator was always right. The defect was the **mime gate one line below it**: the code kept only `/^audio\//` and Commons reports OGG as `application/ogg`, so most of what the search found was thrown away. A second fault made a busy response (HTTP 200 with `cirrussearch-too-busy-error`) look exactly like an empty one |
| "The LibriVox endpoint is retired" | `title=pride` → 404, `title=arabic` → 404 | The endpoint is alive. Its `title` parameter is an **exact-title match**, so `title=Pride and Prejudice` returns the book. A search box wired to it can only find a title already typed in full |

**Why the first diagnosis failed.** I tested the query I had constructed, not the operator, and I tested the parameter with two values that happened to be wrong for it. Each test produced a result consistent with my hypothesis, so the hypothesis survived. Neither test was designed to falsify it. A single query with a known-good value (`filetype:audio beethoven`, `title=Pride and Prejudice`) would have broken both conclusions in under a minute, and I did not run one.

**What changed in the method.** For a claim of the form "X does not work", the evidence must now include a **control**: the same request with a value known to exist. Without a control, the finding is recorded as "returns nothing for these inputs" rather than "is broken", and the difference between the two is the difference between this audit being useful and being misleading.

**Where it landed.** Both are fixed in the build agent's branch, and the source list is unchanged: eight sources, four of them Internet Archive collections, no dead rows. The corrected rows are §4.2 VX-051 and VX-052, and the feature inventory rows 39 and 40 in §3.3.

---

## 5. Security review

Reviewed as a defensive assessment of the shipped configuration. Sources: the manifest, `SECURITY.md`, `ControllerPolicy`, `WifiTransferPolicy`, `NativeDiag`, the updater path, and `npm audit`.

### 5.1 Attack surface (read from the binary manifest)

| Component | Exported | Notes |
|---|---|---|
| `MainActivity` | yes | Launcher; also `VIEW content: audio/*` and `SEND audio/*`, a `file:` URI is deliberately excluded (a read-gadget guard) |
| `VenxWidgetProvider` | yes | `APPWIDGET_UPDATE` only |
| `VenxWidgetCommands` | **no** | Commands arrive from the launcher only |
| `MediaPlaybackService` | yes | `foregroundServiceType="mediaPlayback"`, `MediaSessionService` intent filter |
| `MediaButtonReceiver` (Media3) | yes | `MEDIA_BUTTON` only |
| `FileProvider` | no | `grantUriPermissions=true`; paths are broad (SEC-07) |
| `CastOptionsProvider` | meta-data | names the receiver application |

**Permissions:** `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE` (maxSdk 32), `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`, `BLUETOOTH_CONNECT`, `BLUETOOTH` (maxSdk 30), `REQUEST_INSTALL_PACKAGES`, `WRITE_SETTINGS`. No location, contacts, camera, microphone. `allowBackup="false"`.

### 5.2 Findings

| ID | Severity | Finding | Status |
|---|---|---|---|
| SEC-02a | P3 | A foreign media controller can *observe* that the app's shuffle and speed commands exist (the connection result no longer narrows the set, because media3 rejects a narrowed set against the declared layout and that closed the process). Execution is still refused by `ControllerPolicy` | Recorded trade-off; **accept or redesign**, a decision, not a bug |
| SEC-03 | — | The update feed is not signed. Mitigation: the app verifies the downloaded APK's signer against its own certificate before handing it to the installer | In place; needs device confirmation |
| SEC-04 | P4 | Library metadata, playlists and settings are stored unencrypted in the app sandbox | Recorded decision, the app holds no secret of its own. **Revisit if the new version adds accounts, sync or a server** |
| SEC-06 | — | Diagnostic text is scrubbed of paths and file names at one door | In place, with tests |
| SEC-07 | P3 | `FileProvider` exposes the external-storage root and the whole cache | New (this audit) |
| SEC-08 | P2 | `npm audit --omit=dev`: 5 vulnerabilities, 1 critical, in `tar` via `@capacitor/cli` declared as a runtime dependency | New (this audit) |
| SEC-09 | P3 | Wi-Fi transfer is an HTTP listener on the local network guarded by a code in a header and a 10-minute window | Read: limits are sane (32 MB file / 128 MB session / 8 KB headers), code comparison is constant-time. Needs a device test with an untrusted client on the same network |

**What the app does well, and should keep:** no third-party analytics or crash reporting; no audio copied; the share path copies a shared file into the app's own cache immediately (so the sender's permission cannot expire); `content:` only in the intent filter; diagnostics scrubbed before storage; the updater refuses a foreign signer.

---

## 6. Accessibility and internationalisation

| Item | Result |
|---|---|
| Icon-only buttons with no accessible name | **4** (run: `tools/a11y-audit.mjs`) |
| Contrast: porcelain muted text | Fixed in the ledger (`#6f6859`, 4.77:1 on the card); not re-measured here |
| Language switching, both directions | **Working** (run) |
| RTL layout | **Working** (run: `dir=rtl`, mirrored chrome) |
| Per-line bidi in lyrics | Read: `dir="auto"` per line |
| Keys defined / used / unused | 738 / 789 / **111** (run) |
| TalkBack pass in both languages | **Never done**, needs a device |

---

## 7. Performance (measured here)

| Measurement | Value | Conditions |
|---|---|---|
| First contentful paint, demo library (11 tracks) | 180–240 ms | headless Chrome 159, 390×844 DPR 3, local server, idle machine |
| DOMContentLoaded, demo library | 297–359 ms | same |
| First contentful paint, 5,011-track library | 180 ms | same, library seeded directly into IndexedDB |
| DOM rows drawn at 5,011 tracks | 40 | virtual list working as designed |
| Library stats at 5,011 tracks | "5,011 أغنية · 215 ألبوم · 72:20:35" | correct aggregation |
| APK inventory (from the project's own measurement) | 19.73 MB unpacked: 13.61 MB dex, 2.85 MB res across 2,016 files, 0.82 MB unminified JS | not re-measured here |

**Caveat, stated plainly:** these are desktop numbers. The only performance figure that matters to Ahmed is the one his phone reports in Device check. What this audit can say is that the web layer's own boot work is small and that the 5,011-track list does not fall over.

---

## 8. Data layer review

- Eight stores at `DB_VERSION = 3`; the upgrade path is additive and guarded (`if (!contains) create`), so an old database opens without migration.
- `tracks` carries seven indexes: `album`, `artist`, `folder`, `fav`, `added`, `playedAt`, `fp` (fingerprint, used for duplicate protection).
- Settings live in one row under `meta['settings']` with a checksum and a `settings.bak` copy; a damaged row is recovered, not silently reset (5 unit tests).
- A track is marked missing only on an explicit "absent" answer; an unmounted volume answers "unknown" and marks nothing.
- Restore writes tracks, playlists, settings and listening months in one transaction.
- **Risk:** one settings row means one corrupt write historically lost everything; the checksum mitigates it but the shape stays fragile. A key/value store with per-key versions would be sturdier in the new version.

---

## 9. What needs a phone (the honest boundary)

These seven items are the whole of the product's real risk, and no audit without hardware can close them:

1. Does playback continue with the screen off, and does the notification appear?
2. Does the lock-screen card show the right track and control it?
3. Does the widget draw on a real launcher and do its buttons hit their glyphs?
4. Does a queue longer than the seed window advance while the app is closed?
5. Does an SD card that is removed mark tracks as "unknown", not "deleted"?
6. Do Bluetooth and headset buttons work, including after a call?
7. Does the updater install a new APK over the old one without a signature complaint?

The project's `HARDWARE_TEST_PLAN.md` already lists these with the exact steps and the exact Device-check lines to read back. This audit agrees with it and adds one: an untrusted client on the same Wi-Fi network during a transfer (SEC-09).

---

## 10. Conclusions

1. **The product is real and the engineering is disciplined.** 383 commits in five days, 97 page tests and 59 JVM tests, a defect ledger with severities and evidence, an artifact verification ritual (signer, packaged JS read back out of the APK, bundle cloned to prove restorability). That is better practice than most student projects and most commercial ones.
2. **Its weakest structural point is the hybrid seam.** The interface is a web page; the product is an Android player. Every serious defect in the history came from that boundary, and the boundary cannot be tested without the phone.
3. **Its weakest product point is the unverified native path.** Native playback, the notification and the widget are the features that make it a music player rather than a web demo, and none has been proven on hardware.
4. **Two of eight catalogue sources were quietly returning less than they found** (Commons dropped every OGG row, LibriVox answers only an exact title), and a third cannot be reached from the browser build. The catalogue needs a health check, a control query per source, and a rule that a source which returns nothing says so.
5. **The UI is two design systems in a trench coat.** That is the concrete reason a desktop and a web layout cannot simply be "added" later: there is no single set of tokens to re-target.
6. **The documentation inside the tree is good where it is specific and wrong where it is stale.** Three files disagree with the code on counts and schema. A regenerated documentation set (documents 02–04 in this package) is not a luxury; it is the fix.

**Top ten actions, in order, for whoever builds the next version:**

| # | Action | Why |
|---|---|---|
| 1 | Verify native playback, notification and widget on a device | They are the product; they are unproven |
| 2 | Fix the two degraded catalogue sources (Commons mime gate, LibriVox exact-title search) | A silent empty result is a lie |
| 3 | Move `@capacitor/cli` to devDependencies and re-audit | One critical advisory today |
| 4 | Retire one of the two CSS systems and publish tokens | Everything cross-platform depends on it |
| 5 | Narrow the FileProvider paths | Cheap, removes a whole class of share mistakes |
| 6 | Regenerate the docs from the code | Three files already mislead |
| 7 | Add the four missing accessible names | Cheap, real |
| 8 | Give the catalogue a health line in Device check | Turns a silent failure into a readable one |
| 9 | Add a UI/instrumentation test lane | The only way the seam stops regressing |
| 10 | Decide the platform strategy before writing code | Documents 08, 09 and 14 argue this in full |

---

## Appendix A, Evidence log

Everything in this appendix was executed during this audit, on 21 December 2026, against the baseline tree.

| # | Command / action | Result |
|---|---|---|
| A1 | `git clone venx-full-62285137.bundle venx` | 383 commits, HEAD `824e4d8` |
| A2 | `node --test tools/fixtures/*.test.mjs` | **97 tests, 97 pass, 0 fail**, 3.16 s |
| A3 | `grep -c @Test android/app/src/test/...` | 59 test methods (not run: JDK 11 here, project needs 17; no Android SDK) |
| A4 | `node tools/a11y-audit.mjs` | 4 icon-only buttons with no accessible name |
| A5 | `node tools/i18n-unused.mjs` | 738 keys, 789 used by name, 111 unused after allowing for dynamic keys |
| A6 | `node tools/unused-exports.mjs` | 75 exported names unreferenced |
| A7 | `npm audit --omit=dev` (copy of `package.json` + lock) | 5 vulnerabilities: 3 moderate, 1 high, 1 critical (`tar` via `@capacitor/cli`) |
| A8 | Headless Chrome boot, demo library | FCP 200–240 ms, DCL 297–430 ms, **0 console errors, 0 page errors** |
| A9 | Play a track | `<audio>` playing, duration 34 s, position advanced |
| A10 | Open now playing | Rendered, artwork tint applied, 7 controls + queue + lyrics |
| A11 | Queue sheet | Opened with 11 rows and reorder handles |
| A12 | Lyrics page | Opened and persisted (`lyrics:true`) |
| A13 | Five library tabs | All rendered, no errors |
| A14 | Search "nour" | 4 correct results |
| A15 | Settings | All five sections render; themes and language controls present |
| A16 | Language switch | `ar/rtl` → `en/ltr` → `ar/rtl` |
| A17 | Theme switch | ink `rgb(8,8,11)` → porcelain `rgb(242,238,229)` |
| A18 | 5,011-track library | FCP 180 ms, DCL 359 ms, 40 DOM rows, correct stats |
| A19 | Live catalogue probes (8 sources, real requests) | iTunes 200 · Archive ×4 200 (37,780 results) · LibriVox 404 for the two titles tried · Commons 0 pages for the app's query. First-pass results; the two 404/0 rows were re-tested and corrected on 21 Dec (see §4.4) |
| A20 | Bridge seam diff | 65 page methods / 65 `@PluginMethod`; `addListener` is Capacitor's own; `stop` unused |

Screenshots referenced above are in `evidence/` (`01-library.png`, `03-nowplaying.png`, `q1-queue.png`, `q2-settings.png`, `r1-english.png`, `r2-light.png`, `r3-5000.png`, and the tab captures).

## Appendix B, What this audit deliberately did not do

- It did not modify, commit, build or publish anything. The tree is read-only here; the APK was not touched.
- It did not re-derive the 55-finding ledger; it verified its state and re-ran what could be re-run.
- It did not claim any device behaviour.
- It did not test the Android application, because it cannot run one.
