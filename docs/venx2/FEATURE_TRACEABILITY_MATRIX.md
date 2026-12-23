# VENX 2.0 — FEATURE TRACEABILITY MATRIX

**Document 14 · added 23 December 2026**
Every one of the 50 audited features, with an explicit disposition. Nothing is dropped silently: a feature that does not ship in v1 says so, says why, and says where it could return.

Source of the 50: `VENX_NEW_VERSION_PLANNING/01-audit/01_CURRENT_APPLICATION_AUDIT.md` §3 (features 1–50, statuses as recorded there on 21 December). Target requirements: `FINAL_SRS.md`. Acceptance: `ACCEPTANCE_CRITERIA.md`.

**Dispositions**

| Term | Means |
|---|---|
| **Retained** | The behaviour survives essentially as it is, implemented new |
| **Redesigned** | The capability survives; the way it looks or works is new by design |
| **Improved** | The capability survives and a known defect or limitation is fixed in the rebuild |
| **Replaced** | The user-visible outcome survives; the mechanism is different and the old mechanism is not rebuilt |
| **Deferred** | Not in v1. Named with the phase it could return in |
| **Removed** | Not planned. Named with the reason |
| **New in 2.0** | Did not exist (or never worked) and is now a real requirement |

---

## 1. Library (1–16)

| # | Feature as audited | Audited status | Disposition | v1 | Target behaviour in 2.0 | Approach | Module | FR / AC | Test |
|---|---|---|---|---|---|---|---|---|---|
| 1 | Library list, virtualised | Working | Retained | yes | A list of the library that stays smooth at 10,000 tracks | `LazyColumn` over a paged SQLDelight query; virtualisation is a property of the list, not hand-written DOM math | `core:data` + UI | FR-01, FR-04 / AC-01, AC-04 | integration + UI |
| 2 | Tabs: songs, albums, artists, genres, folders | Working | Redesigned | yes | Five destinations in one library surface, each a projection of the same data | One `GroupingQuery` parameterised by kind; no per-tab code paths | `core:data` + UI | FR-04 / AC-04; genre and folder grouping decided 23 Dec (D-09) and specified in `P1_W0_BEHAVIOUR_SPEC.md` F-02 | UI |
| 3 | Filter chips with live counts | Working | Redesigned | yes | Filters with counts that update as the library changes | Counts from the same query in one round trip; favourites becomes an indexed flag | `core:data` | FR-04 / AC-04, FR-52 / AC-41 for the favourites chip | UI + integration |
| 4 | Sort sheet | Partially Working | Improved | yes | Six sort keys, each with a stable tiebreaker, persisted | Sort as a menu; the choice lives in `setting` | `core:data` | FR-04 / AC-04 | unit |
| 5 | A–Z jump rail | Unverified | Deferred | no | — | A fast-scroll index is a UI addition with no data work. Candidate for P8 | UI | **D-09** | — |
| 6 | Search, scored, Arabic-normalised | Working | Improved | yes | Search that finds Arabic with or without diacritics, ranked by field | FTS4 over the write-time normalised columns (alef/yeh/teh-marbuta folding plus harakat stripping); ordering by field, title then artist then album | `core:data` | FR-05 / AC-05 | unit + integration |
| 7 | Album, artist, genre, folder screens | Working | Redesigned | yes | Four ways into the same grouping, one implementation | One detail screen driven by the grouping kind | UI + `core:data` | FR-04 / AC-04; the folder and genre entry points specified in W0 F-07 | UI |
| 8 | Playlists: create, rename, add, reorder, delete | Partially Working | Retained | yes | Playlists that can hold the same track twice, reorder without corruption, and delete without touching the library | `playlist` + `playlist_track` with surrogate keys (fixes the old schema's composite key) | `core:data` | FR-21, FR-22 / AC-22, AC-23 | unit |
| 9 | Playlist import (.m3u/.m3u8/.pls/.xspf, pasted lists) | Unverified | Replaced | partly | M3U and M3U8 in v1; the other formats are parsers with their own tests, deferred | One importer with a format registry; PLS/XSPF/pasted are registry entries added later | `core:import` | FR-25 / AC-25 | unit |
| 10 | Favourites | Working | Retained | yes | A flag on the track, filterable and sortable | `fav` column + index; no second store | `core:data` | FR-52 / AC-41 (D-09 decided 23 Dec: Favourites is in v1) | unit + integration |
| 11 | Recently played | Working | Deferred | no | — | `play_stat.last_played_at` exists, so the data is kept; the screen is not in v1 | `core:data` | **D-09** | — |
| 12 | Listening statistics | Working | Deferred | no | — | Same table; no screen in v1 | `core:data` | **D-09** | — |
| 13 | Multi-select and bulk actions | Unverified | Retained | yes | Select several tracks, act once, atomically | Selection in the screen model; batch actions in one repository transaction | UI + `core:data` | FR-09 / AC-09 | UI |
| 14 | Duplicate detection | Unverified | Deferred | no | — | Needs a matching rule and a merge policy; the import reconciliation does the first half. Candidate after P5 | `core:import` | **D-09** | — |
| 15 | Backup / restore | Unverified | Replaced | yes | The new app exports and restores its own backup, and **imports the old app's existing backup file** | New format for 2.0; a reader for `app:'venx', version:1` so nothing in the old app changes | `core:data` + `core:import` | FR-39…FR-42 / AC-37, AC-38 | unit + integration |
| 16 | Missing-file marking and rescan | Partially Working | Retained | yes | Missing files are marked, skipped on play, and clearable in one action | `missing` flag + a rescan that diffs the folder listing against the database | `core:import` | FR-08 / AC-08 | device |

## 2. Playback (17–36)

| # | Feature as audited | Audited status | Disposition | v1 | Target behaviour in 2.0 | Approach | Module | FR / AC | Test |
|---|---|---|---|---|---|---|---|---|---|
| 17 | Play, pause, next, previous, seek | Working | Replaced | yes | The same controls, on a real media session instead of a page fallback | Media3 behind `AudioEngine`; the web `<audio>` path stays for the web client | `core:playback` | FR-11, FR-12 / AC-11, AC-12 | device |
| 18 | Now-playing screen with artwork tint | Working | Redesigned | yes | The new design's player, with the cover's tone as an accent | Artwork tone extracted once at import and cached | UI + `core:import` | FR-06 / AC-06, UI S2 | UI |
| 19 | Queue sheet with reorder handles | Working | Retained | yes | Reorder and remove, persisted immediately, without interrupting playback | The sheet is a view of `QueueState`; one writer | `core:playback` | FR-15, FR-16 / AC-15, AC-16 | unit + device |
| 20 | Shuffle / repeat controls | Partially Working | Redesigned | yes | Three repeat modes; shuffle that plays everything once before repeating | Modes and shuffle order belong to the queue, not the engine; the permutation is **persisted**, where the old app kept it in memory (behaviour retained, mechanism replaced — A-26) | `core:playback` | FR-13, FR-14 / AC-13, AC-14 | unit + device |
| 21 | Sleep timer | Unverified | Deferred | no | — | Cheap, but not in the approved MVP. Candidate P8 | `core:playback` | **D-09** | — |
| 22 | Playback speed 0.75×–2× with pitch preserved | Unverified | Deferred | no | — | Media3 supports it; needs a UI decision and a pitch test | `core:playback` | **D-09** | — |
| 23 | Volume | Unverified | Retained | yes | System volume; no in-app slider in v1 | Nothing to build; the old in-app control was not verified either | — | — | device |
| 24 | Seek surfaces (8 styles) | Partially Working | Redesigned | yes | Three surfaces in v1: line, ring, arc, each with an accessible slider | New components on the token system; the old set is not carried | UI | FR-27 / AC-27 | device |
| 25 | Lyrics page (per-line bidi, tap-to-seek) | Working | Redesigned | yes | Full-screen lyrics, correct bidi per line, tap a line to seek | New screen; paragraph direction detected per line | UI + `core:lyrics` | FR-29, FR-30 / AC-29 | UI |
| 26 | Lyrics lookup chain (tags → .lrc → LRCLIB → paste) | Partially Working | Replaced | partly | Tags and sidecar `.lrc` in v1 | LRCLIB is a network call the privacy promise has to justify; deferred, and it must be opt-in if it returns | `core:lyrics` | FR-29 / AC-29, **D-09** for LRCLIB | unit |
| 27 | Native playback, MediaSession, background audio | Unverified | **New in 2.0** | yes | Background playback that actually works, verified on a phone | Real requirement with a device criterion, not a claim | `core:playback` | FR-18 / AC-18 | device |
| 28 | Media notification / lock-screen card | Unverified | Retained | yes | Notification and lock screen show the track and control it | `MediaSessionService` default surface, styled with tokens | `apps:android` | FR-19 / AC-19 | device |
| 29 | Home-screen widget (10 layouts) | Unverified | Deferred | no | — | A Glance widget is real work with its own state and tests. Candidate P8 or after 2.0 | `apps:android` | **D-09** | — |
| 30 | Headset / Bluetooth transport controls | Unverified | Retained | yes | Play/pause/next from a headset; unplug pauses | MediaSession handles it; verified on the matrix | `apps:android` | FR-20 / AC-20 | device |
| 31 | Gapless playback | **Missing** | **New in 2.0** | yes | Consecutive tracks of a gapless album with no audible gap | Pre-prepare the next track; verified per format | `core:playback` | FR-17 / AC-17 | device |
| 32 | Crossfade | Unverified | Deferred | no | — | Not in the MVP | `core:playback` | **D-09** | — |
| 33 | Equaliser | Unverified | Deferred | no | — | Platform `AudioEffect` plus a UI and a device test | `apps:android` | **D-09** | — |
| 34 | Casting (Cast SDK) | Unverified | Deferred | no | — | A dependency, a receiver and a device test; not in the MVP | `apps:android` | **D-09** | — |
| 35 | Wi-Fi transfer (phone-to-phone page) | Unverified | **Removed** | no | — | An HTTP server inside the player is an attack surface the security spec would have to justify, for a feature that a cable or a cloud folder already covers. Not planned | — | **D-09** (confirmation) | — |
| 36 | Set as ringtone | Unverified | Deferred | no | — | One intent, but it needs a permission path and a device test | `apps:android` | **D-09** | — |

## 3. Catalogue (37–43)

| # | Feature as audited | Audited status | Disposition | v1 | Target behaviour in 2.0 | Approach | Module | FR / AC | Test |
|---|---|---|---|---|---|---|---|---|---|
| 37 | iTunes catalogue (30-second previews) | Working | Retained | yes | Clip-only rows, labelled as clips wherever they appear | Its own source kind, `preview`, so the label cannot be forgotten | `core:catalogue` | FR-32, FR-37 / AC-31, AC-36 | unit |
| 38 | Internet Archive + Great 78 + Netlabels + Musopen | Working | Retained | yes | Four collections, one source implementation, each with a control query | One `ArchiveSource` parameterised by collection | `core:catalogue` | FR-32 / AC-31 | unit + integration |
| 39 | LibriVox audiobooks | Partially Working | Improved | yes | Chapter-level results that a search box can actually find | Via the Archive's `librivoxaudio` collection (the VX-052 correction, re-implemented) | `core:catalogue` | FR-32 / AC-31 | unit |
| 40 | Wikimedia Commons | Partially Working | Improved | yes | OGG files are returned; a busy server is reported as a failure, not as "no results" | Accept `application/ogg`; one retry; busy → `Failed(retryable)` (the VX-051 correction) | `core:catalogue` | FR-32, FR-34b / AC-31, AC-32 | unit |
| 41 | YouTube search | Not Working in the browser build | Deferred | no | — | Whether it exists at all is **D-05**; it is not rebuilt by default | `core:catalogue` | D-05 | — |
| 42 | Download a result into a chosen folder | Unverified | Retained | yes | Download, then play offline; app storage by default, a chosen folder if the platform allows | Temp file, type and size check, then move (SR-17) | `core:catalogue` | FR-35 / AC-34 | device |
| 43 | Offline playback of a downloaded track | Unverified | Retained | yes | A downloaded track is an ordinary local track afterwards | `origin` stays catalogue, `local_uri` set, `missing` cleared | `core:data` | FR-35 / AC-34 | device |

## 4. Data, settings, diagnostics (44–50)

| # | Feature as audited | Audited status | Disposition | v1 | Target behaviour in 2.0 | Approach | Module | FR / AC | Test |
|---|---|---|---|---|---|---|---|---|---|
| 44 | IndexedDB schema with seven track indexes | Working | Replaced | yes (web) | Native storage is relational; the browser keeps IndexedDB with the same logical tables | SQLDelight on native, IndexedDB v4 on web behind one contract suite | `core:data` | FR-49 / AC-40 | integration |
| 45 | Settings integrity (checksum, backup copy, recovery) | Working | Replaced | yes | Settings that cannot be half-written | Atomic transactions in one `setting` table; a checksum guarding a document store is not needed when writes are atomic | `core:data` | — | integration |
| 46 | Arabic / English switching with RTL and LTR | Working | Retained | yes | Switch at runtime; the whole interface re-lays out | One string source, two languages, mirrored layout built per screen | UI | FR-44 / AC-26 | UI |
| 47 | Theme set (five in the old app) plus artwork accent | Working | Redesigned | partly | Three themes in v1 — Ink, Porcelain, AMOLED; artwork accent kept as a token | D-04; Dune and Tide deferred to P8 | `core:design` | FR-26 / AC-26 | UI |
| 48 | PWA offline shell (web build only) | Working | Retained | yes (web) | The web client still works offline as a shell | Kept for the web client only; never in the native app | `web` | FR-49 / AC-40 | manual |
| 49 | Update check against GitHub Releases | Partially Working | **Removed** | no | — | No self-update in 2.0 (SR-19); distribution decides this later, and an installer that fetches code is a decision, not a feature | — | **D-09** (confirmation) | — |
| 50 | Crash log and Device check diagnostics | Unverified | Redesigned | yes | A structured, scrubbed diagnostics bundle a user can export | `core:diag`: ring buffer, codes, counts, no paths or titles | `core:diag` | FR-46 / AC-39 | unit |

---

## 5. What the counts say

| Disposition | Count | Which |
|---|---|---|
| **Retained** | 16 | 1, 8, 10, 13, 16, 19, 20, 23, 28, 30, 37, 38, 42, 43, 46, 48 |
| **Redesigned** | 8 | 2, 3, 7, 18, 24, 25, 47, 50 |
| **Improved** | 4 | 4, 6, 39, 40 |
| **Replaced** | 6 | 9, 15, 17, 26, 44, 45 |
| **Deferred** | 12 | 5, 11, 12, 14, 21, 22, 29, 32, 33, 34, 36, 41 |
| **Removed** | 2 | 35, 49 |
| **New in 2.0** | 2 | 27, 31 |
| **Total** | **50** | |

**In v1: 36 of 50.** Out of v1: 14 — 12 deferred (each with a phase it could return in) and 2 removed (with the reason). One of the 12, YouTube (41), is already decision D-05.

**What this matrix does not cover.** It has one row per *audited* feature, and two of the eight catalogue sources — **Jamendo and Pixabay** — were never audited as features, because without a key they are inert: the app does not query them, so the audit could not observe them. They are therefore carried by requirements rather than by a row here: FR-32 (query when keyed), FR-38 (key entry), AC-31 (the keyed half runs when a key exists, and is recorded as not-run until then). A row for a source nobody has seen working would be a disposition without evidence, which is the thing this matrix exists to prevent.

**Of the 36 in v1, 20 were Unverified in the audit.** They are not verified now; they are requirements with device criteria attached, and they stay Unverified until P5 evidence exists.

---

## 6. The features that need a decision (D-09)

Fifteen features have no requirement in `FINAL_SRS.md` (one of them, YouTube, is already decision D-05). That is a real gap between "what the app does today" and "what 2.0 promises", and it is Ahmed's to settle, not mine.

| Feature | Recommendation | Why |
|---|---|---|
| 5 A–Z jump rail | keep out of v1 | Pure UI addition; cheap later |
| 10 Favourites | **bring into v1** | The old app has it, it is a flag and an index, and users expect it |
| 11 Recently played | keep out of v1 | The data is kept; the screen can come with statistics |
| 12 Listening statistics | keep out of v1 | A screen with no acceptance criteria yet |
| 14 Duplicate detection | keep out of v1 | Needs a merge policy decision first |
| 21 Sleep timer | keep out of v1 | Small, but it needs its own device test |
| 22 Playback speed | keep out of v1 | Needs a pitch-preservation test |
| 26 LRCLIB lyric lookup | keep out of v1 | A network call; if it returns it must be opt-in |
| 29 Home-screen widget | keep out of v1 | Real work: Glance, its own state, its own tests |
| 32 Crossfade | keep out of v1 | Conflicts with the gapless design if done carelessly |
| 33 Equaliser | keep out of v1 | Platform effects plus a UI |
| 34 Casting | keep out of v1 | A dependency, a receiver, a device test |
| 35 Wi-Fi transfer | **confirm removal** | An embedded HTTP server in a player is an attack surface for a solved problem |
| 36 Set as ringtone | keep out of v1 | One intent, one permission path, one device test |
| 49 Update check | **confirm removal** | Self-update is excluded by SR-19 |

If he approves this list, the SRS stays at 51 requirements and the matrix's dispositions become the record of what was deliberately left out. If he wants any of them in v1, each becomes an FR with its own acceptance criterion and its own estimate — added openly, not slipped in.

---

## 7. How this matrix is kept honest

1. **Every row has a disposition.** A feature with no row is a defect in this document.
2. **Every "Retained" or "Improved" row names the FR and AC that carry it.** If an FR does not exist, the row says `D-09` rather than pretending.
3. **Nothing is marked working.** The audit's status column is reproduced as it was recorded, including the 20 Unverified.
4. **The counts in §5 are checked against the table** by `tools/check_consistency.py`, which fails if the matrix does not contain 50 numbered features.
5. **When a deferred feature returns, its row changes** — and the change is dated, because a matrix that silently grows is a matrix nobody trusts.
