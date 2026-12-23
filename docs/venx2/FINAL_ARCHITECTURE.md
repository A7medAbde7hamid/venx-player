# VENX 2.0 — FINAL ARCHITECTURE

**Document 2 of 12**
Version 2.0-rev1 · 22 December 2026
Reads against: `MASTER_PLAN.md` (scope, phase model), `DATABASE_SPEC.md` (schema), `SECURITY_SPEC.md` (exposure)
Target application: **Venx Player**, `com.venx.player` (decided by Ahmed, 23 Dec 16:37) — a separate install beside the current `com.venx.music`, which stays installed as the rollback path and the behaviour reference

---

## 1. What this document decides

The module boundaries, the interfaces between them, the threading rules, the error model, and the nine architecture decisions (ADR-01…ADR-09) that the rest of the package assumes. It does not restate requirements (that is `FINAL_SRS.md`) or the schema (that is `DATABASE_SPEC.md`).

**Status of every claim here:** the *current* application's facts are Verified against commit `824e4d8` (tree, build files, test runs). The *target* architecture is a design. Nothing in it has been built, and this document does not pretend otherwise.

---

## 2. What changed from the first architecture document, and why

| Area | First pack | Now | Why |
|---|---|---|---|
| Android UI | Compose, described as "migrating the pages" | Compose, built new screen by screen against the design pack, with the WebView nowhere in the native apps | The first version had no rollback: the pack did not say what happens if screen 7 of 12 is ported and the build ships |
| Shared core | "KMP core" in one line | Six named modules with allowed dependency edges | "A shared core" is not an architecture; a dependency graph is |
| Queue | Described twice, in the page and in the service | One owner (`core:playback`), one class, one generation counter | Two owners is the defect that was fixed four times |
| Storage | SQLDelight "or" Room | SQLDelight on Android and Desktop, IndexedDB on Web, one repository contract with one shared test suite | "Or" is not a decision |
| Catalogue | One `Source` interface | `CatalogueSource` + per-source health + a required control request in tests | Two sources failed silently for months; the architecture now makes silence impossible |
| Errors | Not specified | One `VenxResult` type; empty is never success; every failure carries a code | The audit's worst defects were "it looked like it worked" |
| Desktop audio | Not decided | Deferred to D-02, with the interface fixed now so the decision is swappable | It is a licensing decision, not an engineering one |

---

## 3. The module graph

```
                    ┌──────────────────────────────────────────┐
                    │  apps (one per platform, thin)           │
                    │  android/   desktop/   web/              │
                    └───────────────┬──────────────────────────┘
                                    │ depends on
                    ┌───────────────▼──────────────────────────┐
                    │  core:design   tokens, theme, components │
                    │  core:diag     structured diagnostics    │
                    └───────────────┬──────────────────────────┘
                                    │
      ┌─────────────────────────────▼──────────────────────────────┐
      │  core:playback   queue, transport, session state           │
      ├────────────────────────────────────────────────────────────┤
      │  core:catalogue  eight sources, health, control requests   │
      ├────────────────────────────────────────────────────────────┤
      │  core:import     scan, probe, artwork, reconciliation      │
      ├────────────────────────────────────────────────────────────┤
      │  core:lyrics     parse, timing, offset                     │
      ├────────────────────────────────────────────────────────────┤
      │  core:data       repositories, SQLDelight, migrations      │
      ├────────────────────────────────────────────────────────────┤
      │  core:model      pure data types, no dependencies          │
      └────────────────────────────────────────────────────────────┘
```

**Allowed edges only.** `core:model` depends on nothing. `core:data` depends on `core:model`. `core:playback`, `core:catalogue`, `core:import`, `core:lyrics` depend on `core:model` and `core:data`. `core:design` and `core:diag` depend on `core:model` only. `apps:*` depend on everything and are depended on by nothing. A reverse edge is a build failure, checked by a Gradle task in P0, not by a convention in a document.

| Module | Owns | Must not contain |
|---|---|---|
| `core:model` | `Track`, `QueueState`, `PlaybackSession`, `PlaybackOrder`, `SearchQuery`, `VenxResult`, the group types (`AlbumGroup`, `ArtistGroup`, `FolderGroup`, `DuplicateGroup`), playlist and import types, lyric types, ids and unit types. The `Album`/`Artist`/`Source` aggregates arrive with the library module in P2; the groups above are what the corpus and the library list need today | Android types, coroutines, IO |
| `core:data` | Repositories, SQLDelight queries, migrations, transactions, backup/export | Business rules, playback, UI |
| `core:playback` | `Queue`, transport state, repeat/shuffle, session handoff, position mapping | Platform audio APIs (they sit behind `AudioEngine`) |
| `core:catalogue` | The eight sources, the *policy* for per-source health, timeouts, result mapping | Network client choice, SQL, credentials or key storage. Health **state** is persisted through `core:data` (`CatalogueHealthRepository`); this module decides *when* a source is ok, degraded or failing, and never touches a query (INV-4) |
| `core:import` | Folder scan, metadata read, artwork extraction, duplicate reconciliation | Playback, UI |
| `core:lyrics` | LRC parse, offset, current-line calculation | Rendering |
| `core:diag` | Ring buffer of structured events, scrubbing, export | Anything that needs the UI |
| `core:design` | Tokens, type scale, spacing, elevation, component contracts | Business logic |
| `apps:android` | `MediaSessionService`, `AudioEngine` on Media3, notification, permissions | Queue logic, storage queries |
| `apps:desktop` | Window, `AudioEngine` on the chosen desktop backend (D-02), file access | Queue logic, storage queries |
| `apps:web` | The existing JavaScript client, re-skinned | A second copy of the queue rule |

---

## 4. The seams being removed, and the evidence for it

The current application is a Capacitor WebView: 33 Java files (8,255 lines) behind 44 JavaScript modules (17,930 lines), joined by **65 page-to-native calls**. That boundary produced the defects that hurt most:

- **The queue was dead for 80 builds.** A page-side method was called without the annotation that registers it with the bridge, so the call returned nothing and the page treated nothing as "no result". Verified in the audit's history, not inferred.
- **The wrong song played.** One side passed seconds and the other read milliseconds. Verified in the code path and reproduced in a harness.
- **Errors vanished.** A busy response from a source was rendered as an empty result set. A failed call and an empty library looked identical to the user.

None of these is a coding mistake in the ordinary sense. Each is what a boundary with no type system does to a team over time. The architectural answer is to remove the boundary on the platforms where it is not needed, which is every platform except the browser.

**What is kept:** the web client keeps its JavaScript and its bridge, because it is the only way to run in a browser. It gets the token re-skin (P7) and the corrected source behaviour, not a rewrite (ADR-03).

---

## 5. Interfaces

These are the contracts the phases are built against. Signatures are Kotlin; the web client implements the same shapes in JavaScript through a typed adapter.

### 5.1 Data

```kotlin
interface TrackRepository {
    suspend fun byId(id: TrackId): Track?
    fun observeAll(sort: TrackSort): Flow<List<Track>>
    fun search(query: String, limit: Int): Flow<List<Track>>
    suspend fun upsertAll(tracks: List<Track>): ImportReport
    suspend fun countByFolder(folderId: FolderId): Int
    suspend fun deleteMissing(keep: Set<TrackId>): Int
}

interface PlaylistRepository {
    suspend fun create(name: String): PlaylistId
    suspend fun addTrack(playlistId: PlaylistId, trackId: TrackId, at: Int?): Unit
    suspend fun reorder(playlistId: PlaylistId, from: Int, to: Int): Unit
    fun observe(playlistId: PlaylistId): Flow<Playlist?>
    suspend fun removeTrack(entryId: PlaylistEntryId): Unit   // entry id, not track id: a playlist may hold the same track twice
}
```

`removeTrack` takes the **entry** id. That single line is the schema correction from C-05 made visible in the interface: the first draft keyed playlists on `(playlist_id, track_id)` and could not represent the same song twice.

**Search is normalised at write time, not at query time.** SQLite's `remove_diacritics 2` strips harakat; it does **not** fold the alef forms (أ إ آ ا), teh marbuta (ة/ه) or yeh (ي/ى). Searching a normalised query against unnormalised text therefore misses, which is the failure the Arabic requirement cannot afford. So `core:data` writes three normalised columns (`title_norm`, `artist_norm`, `album_norm`) through a pure function in `core:model` — the same function the web client uses — and FTS5 indexes those columns. `setting.norm_version` records the normaliser version; a version change forces a reindex migration rather than a silent mix of two normalisations.

### 5.2 Playback

```kotlin
interface Queue {
    val state: StateFlow<QueueState>          // read-only to every consumer
    fun set(tracks: List<Track>, startAt: QueueIndex, origin: QueueOrigin)
    fun next(): Track?
    fun previous(): Track?
    fun jumpTo(index: QueueIndex): Track?
    fun onTrackEnded(generation: Long, trackId: TrackId)
    fun restore(saved: PlaybackSession)
    suspend fun snapshot(): PlaybackSession    // what the persister writes
}

// Where the contract's own types live, so nobody has to guess: QueueOrigin,
// QueueTransition and EngineEvent are declared in core:playback, which is the module
// that produces them; Prepared is core:playback too. None of them belongs in
// core:model, which holds what is true rather than what happened. A row index is a
// QueueIndex everywhere, never an Int: the same rule that keeps a position in
// PositionMs keeps a row out of a bare number.

// The controller policy (SR-22) is decided here too, in core:playback: the platform
// adapter reports the caller's uid and whether the platform says it is the app's own
// media notification, and the machine answers allow or refuse. The caller's identity
// is an input to that decision, not a field of QueueState, and the rejection count is a
// property of what the machine refused.

// Implemented once, in core:playback. No other module can obtain it.
internal interface QueueWriter {
    fun apply(transition: QueueTransition): QueueState
}

interface QueueStore {                        // implemented in core:data
    suspend fun save(session: PlaybackSession)
    suspend fun load(): PlaybackSession?
    suspend fun clear()
}

// What a restore brings back: the queue and where playback had got to. The
// position is not a property of the queue, so it is not a field of QueueState —
// but the snapshot has to carry it, because the `queue` row stores `position_ms`
// and a snapshot without it cannot be written or read back whole. Two values in
// one named type, so nobody passes the pair around as an anonymous tuple and
// swaps the order later.
data class PlaybackSession(val state: QueueState, val position: PositionMs)

interface AudioEngine {
    val events: Flow<EngineEvent>          // prepared, ended, failed, position
    suspend fun prepare(track: Track): VenxResult<Prepared>
    suspend fun play(); suspend fun pause(); suspend fun seekTo(position: PositionMs)
    fun release()
}
```

**The generation counter is the rule.** Every `onTrackEnded` carries the generation it was dispatched for. A stale generation is ignored. This is what stops the double-advance that the audit traced to two owners and a late callback.

**The counter alone does not stop a second writer.** It makes stale callbacks harmless; it does not stop another component from calling `set` or `jumpTo`. So the writer is enforced structurally: `Queue` holds a private `MutableStateFlow` and exposes only `state`; the mutator lives behind `internal interface QueueWriter`, which is not visible outside `core:playback`. Three checks keep it that way:

1. `checkQueueWriters` (CI) fails if any module outside `core:playback` references `QueueWriter`.
2. A debug-only `writerId` in `QueueState` asserts on every transition that the writer is the one registered at construction.
3. A contract test drives 500 random transitions through the public `Queue` and asserts that `state` only ever changes through the returned `QueueState` — a second writer would show up as a state the test did not cause.

**Persistence has an owner too.** `QueuePersister` in `core:playback` subscribes to `state`, debounces 500 ms, and writes through `QueueStore`: on track change, on reorder, on repeat or shuffle change, and as a position checkpoint every 10 seconds. It is a subscriber, never a caller — nothing in the UI writes queue state to the database.

### 5.3 Catalogue

```kotlin
interface CatalogueSource {
    val id: SourceId
    val displayName: String
    suspend fun search(query: String, limit: Int): VenxResult<List<CatalogueHit>>
    suspend fun health(): SourceHealth          // ok / degraded(reason) / failing(reason)
    fun controlQuery(): String                  // a query this source must be able to answer
}

sealed interface VenxResult<out T> {
    data class Ok<T>(val value: T) : VenxResult<T>
    data class Failed(val code: ErrorCode, val detail: String?, val retryable: Boolean) : VenxResult<Nothing>
    data object Empty : VenxResult<Nothing>     // only when the source answered and had nothing
}
```

`controlQuery()` is not decoration. It is the architectural fix for the two misdiagnosed defects in §7: every source ships with a query known to produce rows, and the test suite asserts that query returns them. A source that stops answering fails a test instead of quietly returning nothing.

### 5.4 Diagnostics

```kotlin
interface Diag {
    fun event(area: DiagArea, code: String, fields: Map<String, String> = emptyMap())
    fun export(scrub: ScrubPolicy): DiagBundle    // no file paths, no titles, no device ids
}
```

---

## 6. Threading model

| Rule | Statement | Why |
|---|---|---|
| **T1** | UI reads state, never triggers IO directly | Prevents the page-side pattern where a click awaited a disk scan |
| **T2** | All repository calls are `suspend` and run on `Dispatchers.IO` | One place to reason about blocking |
| **T3** | `Queue` state is mutated only on the main dispatcher | One writer; the generation counter assumes serialisation |
| **T4** | `AudioEngine` events are collected on main and translated into `Queue` calls | Platform callbacks are not trusted to arrive in order |
| **T5** | Import runs as a foreground service on Android with a progress channel | A scan of 10,000 files outlives a screen |
| **T6** | No `runBlocking` in production code | The audit found two; both were on the startup path |

---

## 7. The catalogue layer, and the two corrected root causes

This section exists because the first audit got two of these wrong, and the correction is more useful than the original claim.

### 7.1 VX-051, corrected

**What I first wrote:** Wikimedia Commons rejects the `filetype:audio` search parameter, so the Commons source cannot work.

**What is true:** `filetype:audio` is a valid Commons parameter and it works. The defect was in the app's own response handling:

1. The mime filter kept only entries matching `/^audio\//`. Commons reports OGG files as `application/ogg`, so those entries were dropped.
2. On the query `"piano"`, 20 rows came back from Commons and 8 were discarded by that filter.
3. Separately, a busy response from the API was mapped to an empty list rather than an error, so a temporary overload looked like "no results".

**Fix:** accept `application/ogg` alongside `audio/*`; retry once on a busy response; report busy as `Failed(retryable = true)`, never as `Empty`.

### 7.2 VX-052, corrected

**What I first wrote:** the LibriVox endpoint is retired.

**What is true:** the endpoint is alive. Its `title` parameter is an **exact match**, so partial titles return nothing, which reads as a dead source. The correct route is the Internet Archive's `librivoxaudio` collection, one row per chapter.

**Fix:** re-point the source at `librivoxaudio`. On the query `"pride"` the corrected path returns 6 chapters across 2 books; `searchAllSources("piano")` returns 70 rows including 10 from Commons.

### 7.3 The rule this produced

> A "does not work" claim needs a **control request** with a value known to exist, run against the same endpoint the app uses. Without a control, the finding is "returns nothing for these inputs", which is a symptom, not a diagnosis.

This rule is now enforced in two places: `CatalogueSource.controlQuery()` in the interface, and the source-parity tests in `TESTING_STRATEGY.md`. Both of the corrected diagnoses above are preserved in the audit's section 4.4 and are not softened anywhere in this package.

### 7.4 The eight sources

| # | Source | Status | Evidence |
|---|---|---|---|
| 1 | Internet Archive (`audio_music`, `etree`, `opensource_audio`) | wired | `searchArchive` |
| 2 | Great 78 Project | wired | `searchArchive(source: 'archive78')` |
| 3 | Netlabels | wired | `searchArchive(source: 'netlabels')` |
| 4 | Musopen | wired | `searchArchive(source: 'musopen')` |
| 5 | Wikimedia Commons | wired | `searchCommons` |
| 6 | LibriVox (via the Archive's `librivoxaudio`) | wired, after the VX-052 correction | `searchLibrivox` |
| 7 | **Jamendo** | **keyed** — inactive until Ahmed registers his own key | `searchJamendo`, `client_id` |
| 8 | **Pixabay Music** | **keyed** — inactive until Ahmed registers his own key | `searchPixabay`, `key` |

Two surfaces sit outside the eight and are not counted in it:

| Surface | Status | Note |
|---|---|---|
| iTunes | clip-only, wired | 30-second previews; its rows carry `kind: 'preview'` and must be labelled as clips |
| YouTube | browser/WebView only | the audit's one **Not Working** feature; inclusion in 2.0 is **D-05** |

Four of the eight sit inside the Internet Archive.

**Keyed sources are conditional by design.** `searchAllSources` builds seven unconditional jobs and adds Jamendo and Pixabay only when a key is present. A source with no key is not queried, cannot fail and never appears as a row. That is why a keyed source must never be rendered as "no results": it is either absent from the list or it answered.

**This list was wrong in rev-1**, and the correction matters: rev-1 substituted iTunes and YouTube for Jamendo and Pixabay, which is exactly the kind of quiet substitution that makes a document untrustworthy. The eight above are the set Ahmed was told. Recorded as A-10, superseded as S-03, in `DECISIONS_LOG.md`.

### 7.5 Per-source health

Each source reports `ok`, `degraded(reason)` or `failing(reason)`. The UI shows a source as unavailable rather than pretending it returned nothing (FR-34b). Health is stored in `catalogue_health` so it survives a restart, and a failing source never blocks the other seven: searches fan out with a per-source timeout, and the result list is assembled from whatever answered.

---

## 8. Error model

One type, `VenxResult`. Rules:

1. **Empty is never an error and an error is never empty.** The distinction is in the type, so a caller cannot forget it.
2. **Every failure carries a code** from a closed enum (`NETWORK`, `BUSY`, `PARSE`, `PERMISSION`, `NOT_FOUND`, `IO`, `UNSUPPORTED_FORMAT`, `CANCELLED`).
3. **Retry is explicit**: `retryable = true` is a promise that a second attempt is worth making, and the retry policy is one attempt for network and busy, none for parse or permission.
4. **User-visible text comes from the code**, in both languages, not from the platform's exception string. The audit found raw exception text reaching the UI in three places.
5. **Diagnostics records every non-`Ok`** with the code and a scrubbed detail, so a support question can be answered from the record.

---

## 9. Storage boundary

`core:data` exposes repositories only. No module outside it may hold a SQL statement, a query builder or a driver. On Android and Desktop the implementation is SQLDelight over SQLite; on Web it is IndexedDB through the same repository interfaces, with one shared contract test suite that runs against both. The schema, constraints and migration procedure are in `DATABASE_SPEC.md` and are not repeated here.

**Migration boundary:** the old application exports (JSON + a manifest with counts and hashes); the new application imports and reconciles. The new application never reads the old database file directly. This is why P3 exists as its own phase and why the old app must ship one last update with the exporter.

---

## 10. Playback architecture

```
UI ──intent──▶ Queue (single owner, main dispatcher)
                 │  state: StateFlow<QueueState>
                 ├──▶ AudioEngine.prepare/play/seek
                 │        └── events ──▶ Queue.onTrackEnded(generation, trackId)
                 └──▶ MediaSessionService (Android) / window transport (Desktop)
                          └── notification, lock screen, Bluetooth, headset keys
```

Rules:

- The service never owns the queue. It owns the *session* and forwards commands to `Queue`.
- `QueueState` is persisted to `queue` / `queue_item` by `QueuePersister` (§5.2) on every change that matters (track change, reorder, repeat/shuffle), so a restart resumes where it stopped (FR-15).
- **The shuffle order is persisted, not just the shuffle flag.** `queue_item.shuffle_position` holds the permutation, so a restart mid-shuffle resumes the same order instead of reshuffling — which is what FR-14 and AC-14 actually require.
- `QueueState` is exactly: `items` (track id + library position + shuffle position), `cursor`, `positionMs`, `repeatMode`, `shuffleEnabled`, `origin`. A field that is not in that list is not part of the queue, and a field that is not persisted is a defect.
- **Restore is a gate, not a race.** The queue is in `Restoring` from construction until `QueueStore.load()` returns. In that state every command except `restore` is refused with `VenxResult.Failed(IO, "queue restoring")`, and the engine is not prepared. This is the answer to "restore at startup against `set()` on a tap": the tap cannot arrive before the restore finishes, because the UI is not drawn until the queue leaves `Restoring`. The states are `Restoring → Idle → Playing → Idle`, and a transition that skips a state is a bug.
- **Gapless is bound to the next generation, not to the current one.** `prepare(next)` returns a handle carrying the generation it was prepared for; `onTrackEnded(generation, trackId)` promotes it only when both the generation and the ended track match. Any user transition (skip, seek into another track, queue edit, shuffle toggle) invalidates the prepared handle. Without that, the generation check that makes stale callbacks inert would also discard the track that gapless had lined up.
- **Resume reconciliation.** If the cursor's track no longer exists at restore (deleted, missing, or its folder excluded), the queue drops that item, keeps the cursor at the same index (which is now the next track), records a diagnostics event, and starts paused. If the queue becomes empty, it starts `Idle`. UC-3 in the SRS carries this as its alternate path.
- Repeat and shuffle are properties of the queue, computed once, not of the engine.
- Gapless is a **Missing** feature today. It is designed as `AudioEngine.prepare(next)` before `ended` fires, which Media3 supports; it is not implemented and is not claimed (FR-17, and the audit's Missing row).
- Position is stored and passed in **milliseconds everywhere**, with the unit in the field name (`positionMs`, `durationMs`). The seconds/milliseconds defect cannot recur if the unit is in the name.

---

## 11. Design token pipeline

One source file, `tokens.json`, generates:

- Kotlin: `core:design/VenxTokens.kt` (colors, type scale, spacing, radii, durations)
- CSS: `web/tokens.css` (the same values as custom properties)
- Documentation: the token table in `UI_UX_SPEC.md`

A build task fails if a component uses a raw color or a raw spacing value. The current application has 3,471 lines of CSS across five files with two stacked layers; the token pipeline is what stops the new one growing the same way. Component and screen specifications are in `UI_UX_SPEC.md`.

---

## 12. Platform matrix

| Concern | Android | Desktop | Web |
|---|---|---|---|
| UI | Compose Multiplatform | Compose Multiplatform | Existing JS, re-skinned |
| Storage | SQLDelight / SQLite | SQLDelight / SQLite | IndexedDB (version 3 → 4 in P7) |
| Audio | Media3 (`ExoPlayer` + `MediaSessionService`) | Backend per **D-02** (JavaFX Media / libmpv / VLCJ) | `<audio>` element |
| Queue rule | `core:playback` | `core:playback` | `queue.js` — a **second implementation of the same rule**, owned by the same specification and validated by the same parity corpus in CI (`corpus-web`). There is exactly one queue implementation per platform and no second copy inside any of them (INV-15) |
| Background play | Foreground service, notification | Window stays open | Tab must stay open |
| File access | `MediaStore` + SAF, `READ_MEDIA_AUDIO` | Filesystem paths | File picker + drag-drop |
| Lyrics | Shared parser | Shared parser | Shared rules, JS implementation |
| Catalogue | Shared | Shared | Shared rules, JS implementation |
| Diag | Shared + platform events | Shared + platform events | Shared + console events |

**What is deliberately different per platform** is listed above and nothing else. A difference not in this table is a bug in the implementation.

---

## 13. Build and CI

| Gate | What it checks | Phase |
|---|---|---|
| `checkModules` | No reverse dependency edge in §3 | P0 |
| `checkTokens` | No raw color or spacing outside `core:design` | P0 |
| `checkUnits` | No bare `Long` position without an `Ms`/`Sec` suffix type | P1 |
| JVM tests (60 old tests read as specification, re-expressed as new tests) | Data, queue, lyrics, catalogue mapping | P1 onward |
| Node tests (97) | The web client keeps its behaviour | P7 |
| Parity corpus | Old app and new core produce the same queue decisions on recorded inputs | P2 onward |
| Device matrix | The 13 device-dependent acceptance criteria | P5 |

---

## 14. Architecture decisions (ADR-01 … ADR-09)

| ADR | Decision | Alternative rejected | Consequence |
|---|---|---|---|
| **ADR-01** | Compose Multiplatform for Android and Desktop UI | Keep the WebView; or native views per platform | One UI codebase for two platforms; a real port cost in P4 |
| **ADR-02** | Kotlin Multiplatform shared core, **written new** from the contracts — no code carried from the old application | Three implementations; translating the old Java (withdrawn by Ahmed's 23 Dec directive, S-04) | One rule, one test; the web still needs a JS implementation of the same contract |
| **ADR-03** | Web stays JavaScript | Compose/Wasm now | The web client keeps its 97 tests; it will look like the native app, not behave identically in every edge |
| **ADR-04** | SQLDelight on native, IndexedDB on web | Room; one store everywhere | Compile-checked SQL on native; two storage implementations behind one contract suite |
| **ADR-05** | Media3 for Android playback | Custom audio output | Background, notification, lock screen, Bluetooth for free; Media3's own bugs are inherited |
| **ADR-06** | No server in 2.0 | Hosted catalogue proxy | Privacy promise holds; no cross-device sync (D-06) |
| **ADR-07** | Generated design tokens | Hand-maintained styles | Drift becomes impossible; the generator is a build dependency |
| **ADR-08** | Single queue owner with a generation counter | Page-owned queue; service-owned queue | One writer; late callbacks are ignored by construction |
| **ADR-09** | Diagnostics as a subsystem | A debug screen | Device questions become answerable from a record; adds a small always-on cost |

---

## 15. Rejected alternatives, with reasons

| Alternative | Why rejected |
|---|---|
| Rewrite everything in one go, no phases | No rollback point; the audit's defect history is exactly what unphased rewrites produce |
| Keep the WebView and "fix the bridge" | The bridge is the defect source; 65 hand-written calls with no type checking |
| Flutter | Would replace both native layers with a third platform, and the existing Java service work would be discarded |
| React Native | Same objection as Flutter, plus the web client would still be separate |
| A hosted backend for catalogue search | A server, an account model, a privacy obligation and an outage mode for a feature that works without one |
| Room instead of SQLDelight | Android-only; the desktop client is the point of the shared core |
| One database engine everywhere (SQLite in the browser via WASM) | Adds a multi-megabyte download to a page that currently loads in a browser tab |
| Translating the existing Java and JavaScript into Kotlin | Ahmed's directive of 23 December makes 2.0 a greenfield rebuild. A translation would carry the defect class the audit documented (the bridge, the two owners of the queue, the seconds/milliseconds mix) into a codebase whose whole purpose is to be free of it, and would bind the new app to decisions nobody would make again |

---

## 16. Invariants

These hold at every phase boundary. A phase that breaks one does not pass its gate.

| # | Invariant |
|---|---|
| **INV-1** | One queue owner. `Queue` is the only writer of queue state |
| **INV-2** | Milliseconds everywhere; the unit is in the field name |
| **INV-3** | Empty ≠ failed ≠ not-asked. `VenxResult` distinguishes all three |
| **INV-4** | No module outside `core:data` holds a query |
| **INV-5** | No raw color, spacing or duration outside `core:design` |
| **INV-6** | Every user-visible string exists in both languages, and no key is unused (the audit found 111 unused keys) |
| **INV-7** | Every interactive control has a name (the audit found 4 unnamed) |
| **INV-8** | The old app's data is never read directly by the new app |
| **INV-9** | Every source ships a control query and passes it in CI |
| **INV-10** | The web client's 97 node tests pass at every phase that touches it |
| **INV-11** | No feature is marked done without an acceptance criterion and its evidence |
| **INV-12** | Diagnostics never records a file path, a track title or a device identifier |
| **INV-13** | No code from the current application exists in the new tree — not copied, not translated, not imported. The old repository is read for behaviour only |
| **INV-14** | One queue writer per process. `QueueWriter` is reachable only inside `core:playback`; persistence is a subscriber, never a caller |
| **INV-15** | One queue implementation per platform. The web's `queue.js` is the second implementation of the same specification and passes the same corpus in CI |

---

## 17. What is Unverified in this architecture

| Claim | Why unverified | What settles it |
|---|---|---|
| Compose UI performance on a mid-range phone | No device in the audit environment | The device matrix in `TESTING_STRATEGY.md`, at P5 |
| Media3 gapless behaviour across formats | Not implemented | FR-17 test on a real device with a gapless album |
| SQLDelight query performance at 10,000 tracks | No benchmark run | The 10,000-track fixture in P6 |
| Desktop audio coverage for FLAC/OGG | Depends on D-02 | A format matrix run on each candidate backend |
| Notification, widget, Bluetooth, cast, Wi-Fi transfer | Device-dependent (audit rows marked Unverified) | P5 device matrix, 13 criteria |

**Nothing above may be reported as working until its row in `ACCEPTANCE_CRITERIA.md` has evidence attached.**

---

## 18. Deferred

| Item | Deferred to | Why |
|---|---|---|
| Desktop audio backend | D-02, before P6 | Licensing |
| Cross-device sync | After 2.0 (D-06) | Needs a server and an account model |
| Compose for web | Not scheduled | Target is Beta; the JS client is the lower-risk route |
| Gapless | P4 (design) / P5 (verify) | Missing today; designed, not built |
| Themes Dune and Tide; five further seek surfaces | P8 (D-04) | Each is a contrast audit and a component |
