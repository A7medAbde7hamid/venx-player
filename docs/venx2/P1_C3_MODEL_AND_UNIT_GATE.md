# P1 · C3 — IMPLEMENTATION BRIEF: `core:model` AND THE UNIT GATE

**Document 17 · P1-C3 assignment**
Written 23 December 2026 by the planning agent for the toolchain agent. The planning agent specifies and verifies; the toolchain agent implements and proves; the repo agent commits.
Criterion being met: `P1_EXECUTION_PLAN.md` **P1-C3** — "`core:model` compiles with unit-typed positions; `checkUnits` fails on a bare `Long`."

**Authority order.** `P1_EXECUTION_PLAN.md` and `P1_W0_BEHAVIOUR_SPEC.md` govern. This document is a **derived elaboration** of them, written so an implementer has acceptance criteria it can act on without reverse-engineering them from the plan. Where this brief and either of those documents disagree, **the plan and the behaviour spec win**, and this brief is the thing that gets corrected. If you find such a conflict while implementing, report it as a document bug rather than choosing silently.

This brief is written to be followed without further questions. Where it says **must**, a deviation fails the acceptance check in §7. Where it leaves a choice, it says so and gives the default.

---

## 1. Scope

**In scope.** The `core:model` module: the domain types the parity corpus needs, the unit types, the pure Arabic normaliser, and the gate that keeps bare numbers out.

**Out of scope, and must not appear in this module:** any queue algorithm, any shuffle implementation, any database access, any IO, any coroutine, any Android or platform type. `core:model` depends on nothing (FINAL_ARCHITECTURE §3), and the queue machine is P1-C5's job in `core:playback`.

**Why the corpus decides the contents.** Every type below exists because a recorded corpus case needs to be expressible in it. That is the test of the module: if the 101 captured cases can be deserialised into these types and read back, the model covers the behaviour the new implementation has to reproduce. A type nobody's case needs is not in this brief.

---

## 2. What the corpus demands, field by field

Taken from the recorded files in `VENX_2.0_CORPUS.zip` (`queue-sequences.json`, `transport-cases.json`, `search-queries.json`, `library-cases.json`, `playlist-ops.json`, `lyrics-timing.json`).

| Recorded field | Where | What it is | Model type |
|---|---|---|---|
| `id` (`t0` … `t20`), track `key` | all | Stable track identity | `TrackId` |
| `index` | queue, transport | Row in the queue that is playing | `QueueIndex` |
| `queue[]` | queue | The queue, in order, as track ids | `List<TrackId>` |
| `order[]`, `orderPos` | queue | The shuffle permutation and where in it we are | `PlaybackOrder`, `OrderPosition` |
| `shuffle`, `repeat` | queue | Modes | `Boolean`, `RepeatMode` |
| `playing`, `loading` | queue, transport | Transport state | `Boolean` |
| `position`, `appPosition` | queue, transport | Playhead, in seconds in the file, milliseconds in the model | `PositionMs` |
| `duration`, `appDuration` | queue, transport | Track length | `DurationMs` |
| `volume`, `muted`, `rate` | transport | Level, mute, speed | `Volume`, `Boolean`, `PlaybackRate` |
| `query`, `count`, `first10` | search | Query and ranked result | `SearchQuery`, `List<TrackId>` |
| `order` (library) | library | A sorted list | `List<TrackId>` |
| `rows[].name/parent/count` | library | Folder groups | `FolderGroup` |
| `rows[].key/album/artist/tracks/duration` | library | Album groups | `AlbumGroup` |
| `groups[][]` | library | Duplicate groups | `List<List<TrackId>>` |
| `steps[].ids` | playlist | Entry order, duplicates collapsed | `PlaylistEntry` list |
| `items[].label/track/how` | playlist | Import match verdict | `ImportMatch`, `MatchKind` |
| `parsed.times[]`, `lines[]` | lyrics | Parsed LRC lines | `LyricLine` |
| `timing.index[]` | lyrics | Highlighted line at a timestamp | `Int` (`-1` for none) |
| `offset` | lyrics | Record offset | `OffsetMs` |
| `sung`, `words[]` | lyrics | Word-level timing | `LyricWord`, `Int` |

**Units in the files are seconds.** The capture recorded seconds because that is what the old app's DOM element reported. The model holds **milliseconds**, and the corpus reader converts at the boundary, in one place, named `CorpusSeconds.toMs`. That conversion existing exactly once is the point: the old application's worst defect was a milliseconds/seconds mismatch between the page and the native layer, and the new model makes the conversion a single line rather than a habit.

---

## 3. The types

All ids and unit types are `@JvmInline value class` over a primitive. Value classes give compile-time separation with no allocation, and they make the old defect a build error rather than a runtime surprise.

```kotlin
package com.venx.player.model          // module core:model; the package does not repeat "core"

@JvmInline value class TrackId(val raw: String) {
    init { require(raw.isNotBlank()) { "TrackId must not be blank" } }
}

/** A row in the queue. Not a track: the same track may occupy two rows. */
@JvmInline value class QueueIndex(val value: Int) {
    init { require(value >= 0) { "QueueIndex must not be negative" } }
}

/** A position in the playback order, which is the shuffle permutation when shuffle is on. */
@JvmInline value class OrderPosition(val value: Int) {
    init { require(value >= 0) }
}

@JvmInline value class PositionMs(val value: Long)
@JvmInline value class DurationMs(val value: Long) {
    init { require(value >= 0) { "DurationMs must not be negative" } }
}
@JvmInline value class OffsetMs(val value: Long)
@JvmInline value class PlaybackRate(val value: Float) {
    init { require(value > 0f) }
}
@JvmInline value class Volume(val value: Float) {
    init { require(value in 0f..1f) }
}
```

`PositionMs` and `DurationMs` are **separate types on purpose**, even though both are a `Long`. A function that takes `PositionMs` will not accept a `DurationMs`, so the class of bug where a length is passed where an offset belongs cannot compile. If a signature genuinely needs both, it takes both, named.

```kotlin
enum class RepeatMode { OFF, ALL, ONE }

/** The order the queue plays in: the queue itself, or a permutation of it. */
data class PlaybackOrder(val rows: List<QueueIndex>) {
    init {
        require(rows.toSet().size == rows.size) { "a playback order cannot repeat a row" }
    }
    fun positionOf(row: QueueIndex): OrderPosition? =
        rows.indexOf(row).takeIf { it >= 0 }?.let(::OrderPosition)
}

/** What a restore brings back: the queue, and where playback had got to.
 *  The position is not a property of the queue, so it is not a QueueState field;
 *  the snapshot still has to carry it, because the queue row stores position_ms. */
data class PlaybackSession(val state: QueueState, val position: PositionMs)

data class QueueState(
    val queue: List<TrackId>,
    val index: QueueIndex,
    val order: PlaybackOrder,
    val orderPosition: OrderPosition,
    val shuffle: Boolean,
    val repeat: RepeatMode,
    val playing: Boolean,
    val loading: Boolean,
) {
    val current: TrackId? get() = queue.getOrNull(index.value)
    val hasNext: Boolean get() = queue.isNotEmpty() && (index.value < queue.lastIndex || repeat == RepeatMode.ALL)
}
```

**`QueueState` is a value, not a machine.** It says what is true now; it does not decide what happens next. `hasNext` is the one derived property the corpus asserts (a real end needs it), and it is a property of the state, not a rule about advancing.

```kotlin
data class Track(
    val id: TrackId,
    val title: String,
    val artist: String?,
    val album: String?,
    val albumArtist: String?,
    val folder: String?,
    val relPath: String,
    val duration: DurationMs,
    val trackNo: Int?,
    val discNo: Int?,
    val addedAtMs: Long,          // epoch milliseconds; note the suffix, see §5
    val playCount: Int,
    val playedAtMs: Long?,        // null when never played
    val favourite: Boolean,
)

data class FolderGroup(val name: String, val parent: String?, val folder: String, val tracks: List<TrackId>)
data class AlbumGroup(val key: String, val album: String, val artist: String?, val tracks: List<TrackId>, val duration: DurationMs)
data class ArtistGroup(val artist: String, val tracks: List<TrackId>, val albumCount: Int)

enum class MatchKind { PATH, EXACT, FUZZY, MISSING }
data class ImportMatch(val label: String, val track: TrackId?, val kind: MatchKind, val score: Int? = null)
data class PlaylistEntry(val track: TrackId)     // a list of these is the playlist; order is the list
data class DuplicateGroup(val tracks: List<TrackId>)

data class LyricWord(val at: PositionMs, val text: String)
data class LyricLine(val at: PositionMs, val text: String, val words: List<LyricWord> = emptyList())
data class LyricsRecord(
    val lines: List<LyricLine>,
    val offset: OffsetMs = OffsetMs(0),
    val wordLevel: Boolean = false,
)
```

**`PlaylistEntry` is a wrapper, not a `TrackId`, because a playlist may legitimately hold the same track twice** (W0 §5, and the old app's `addToPlaylist` refuses a second copy while an imported list may contain one). Two entries are two rows.

---

## 4. The normaliser

`A-11` puts the Arabic normaliser in `core:model`, as a pure function shared with the web client, because the search corpus cannot run without it.

```kotlin
object ArabicNormaliser {
    /** The exact fold the old app performed, and the one the corpus asserts. */
    fun normalise(input: String): String
}
```

Rules, in this order, all of which the corpus pins:

| Step | Rule | Corpus case |
|---|---|---|
| 1 | lowercase | `sq-05` (`HELLO` = `hello`) |
| 2 | remove diacritics U+064B–U+065F, U+0670, U+06D6–U+06ED | `sq-09` (`مُحَمَّد` matches `محمد`) |
| 3 | remove tatweel U+0640 | `sq-09` (`محـــمد`) |
| 4 | fold alef forms U+0622, U+0623, U+0625, U+0671 → U+0627 | `sq-07`, `sq-08` (`احمد` = `أحمد`) |
| 5 | fold alef maqsura U+0649 → U+064A | W0 F-05 |
| 6 | fold teh marbuta U+0629 → U+0647 | `sq-10`, `sq-11` (`ليله` = `ليلة`) |
| 7 | fold waw-with-hamza U+0624 → U+0648; yeh-with-hamza U+0626 → U+064A | W0 F-05 |

**One addition the old app does not have, and it needs a decision, not a silent change:** the old normaliser keeps punctuation and spaces as they are, so `Hello, Goodbye` normalises with the comma in it. The corpus records that behaviour (`sq-04`: `hello` finds `Hello` before `Hello, Goodbye`), so the new function must reproduce it to pass. **Recommendation: reproduce it in this phase, and raise the punctuation question separately**, because changing it changes search results and that is a product decision.

**The normaliser must be a pure function with no regex compiled per call.** It is called on every track at import and on every keystroke. A pre-built `Regex` or a character loop is fine; `String.replace(Regex(...))` inside the function body is not, because it compiles on every call.

---

## 5. The unit gate: `checkUnits`

**Rule.** A declaration in `core:*` or `apps:*` that holds a **time quantity** must do so in a type, not in a bare `Long`, `Int`, `Float` or `Double`.

**What counts as a time quantity** is decided by the name, which is the only signal a source scan has. The vocabulary, case-insensitive, is:

```
position, pos, seek, playhead, progress,
duration, length, elapsed, remaining,
time, timestamp, offset, delay, latency, interval, timeout,
start, end, from, to
```

**A declaration is a violation when** all three hold:
1. Its type is a bare numeric (`Long`, `Int`, `Float`, `Double`, `UInt`, `ULong`) — not a value class, not a `*Ms`/`*Sec`-suffixed type.
2. Its name matches the vocabulary, with or without a prefix (`currentPosition`, `seekPos`, `t` does **not** match: a single letter is not a name).
3. It is not in the allowlist below.

**Allowlist — these pass, and the gate must not flag them:**

| Form | Why it passes |
|---|---|
| `val positionMs: Long` | The unit is in the name. This is the documented escape hatch, and it is deliberately ugly so nobody reaches for it |
| `val addedAtMs: Long` | Epoch timestamps carry their unit in the name (`DATABASE_SPEC.md` INV-D9) |
| `val position: PositionMs` | It is a type |
| `val count: Long`, `val size: Int`, `val index: QueueIndex` | Not a time quantity |
| A numeric literal, or a local `val` whose type is inferred from a unit type | Nothing to check |
| Anything under `build/`, `src/test/resources`, or a generated directory | Not source |

**Failure output.** The task must print one line per violation as `<file>:<line>: <name>: <type> — a time quantity needs a unit type (see P1-C3 §5)`, then a summary `checkUnits: N violation(s)`, and exit non-zero. A gate that fails without saying where is a gate people disable.

**Where it lives.** P0 already created `checkUnits` as Groovy in `tools/gates`. **Keep the task name and the path.** This brief changes what the task checks, not where it lives. If the existing implementation scans only for `Long`, it must be widened to the four numeric types and to the allowlist above.

**What the gate cannot catch, stated so nobody claims it does:** a value that is a time but is named `x` or `value`, and a correct type that holds the wrong unit (`PositionMs(seconds)`). The first is a review problem; the second is prevented by there being no `Sec` type in this module at all. **Do not add a `Sec` type.** If a signature seems to need one, the conversion belongs at the boundary, not in the model.

---

## 6. The planted failure

The criterion says the gate **fails on a bare `Long`**. A gate nobody has seen fail is a gate nobody can trust, so the proof is automated: a task that plants violations, runs the check, and asserts it caught them.

**Task:** `verifyCheckUnits`, in `tools/gates`, wired to `check` so it cannot be skipped.

It must, in order:

1. Write a temporary source file into a scratch source set (`build/unit-probe/`), containing exactly these five declarations:

```kotlin
// must be caught
val position: Long = 0
fun seek(to: Long) {}
class Probe(val duration: Int)
// must not be caught
val positionMs: Long = 0
val positionTyped: PositionMs = PositionMs(0)
```

2. Run the same scan `checkUnits` uses, against the scratch set **and** the real source, and capture the reported violations.
3. Assert **exactly three** violations, at the three marked lines, and **zero** at the two unmarked ones.
4. Delete the scratch file, whether the assertions passed or not (a `finally`).
5. Fail the build with a clear message if the count is wrong, or if any violation is reported at an unmarked line — a gate that flags correct code is as broken as one that misses bad code.

**Expected output on success:** `verifyCheckUnits: 3 planted violation(s) caught, 2 control(s) left alone`.

**Why a scratch source set and not a committed bad file:** a committed file that fails the gate would fail `checkUnits` itself, and an `@Ignore`d one proves nothing. The probe has to be created, checked, and removed inside one task.

---

## 7. Acceptance: what someone else runs

From a clean clone of `venx-player`, with the Android SDK and JDK the toolchain agent already has:

| # | Command | Passes when |
|---|---|---|
| 1 | `./gradlew :core:model:compileKotlinJvm` | `BUILD SUCCESSFUL`, no warnings about unchecked casts. In a KMP module the compile task is per target |
| 2 | `./gradlew checkModules` | green — `core:model` still depends on nothing |
| 3 | `./gradlew checkUnits` | green on the real tree, and **its own failure is proven by #4** |
| 4 | `./gradlew verifyCheckUnits` | prints `3 planted violation(s) caught, 2 control(s) left alone`, exit 0 |
| 5 | `./gradlew :core:model:jvmTest` | green, including the three test classes below. A KMP module has no `test` task; `jvmTest` is the one that runs them |
| 6 | `./gradlew checkProvenance` | green — no old package name, no Capacitor import |

**The tests that must exist and pass in `core:model`:**

1. `UnitTypesTest` — `PositionMs` and `DurationMs` are not interchangeable: the test asserts, through a generic helper, that a function taking `PositionMs` rejects a `DurationMs`. Written with two overloads and a compile-time-visible difference, not with a comment.
2. `ArabicNormaliserTest` — one case per row of §4's table, with the exact corpus strings: `أحمد`/`احمد`, `ليلة`/`ليله`, `مُحَمَّد`, `محـــمد`, `HELLO`/`hello`.
3. `CorpusModelTest` — **the one that ties C2 to C3**: reads all six corpus files from `docs/venx2/corpus/out/`, deserialises every case into the types in §3, and asserts **101 cases** are read with no unknown field silently dropped. A field in the corpus that the model cannot hold is a compile or test failure, which is exactly what this criterion is for.

Test 3 needs a JSON reader. Use `kotlinx.serialization` **only in the test source set** if it is already in the version catalogue; otherwise a 40-line hand-written reader is acceptable and preferable to a new production dependency in a module that must depend on nothing.

---

## 8. What this does not cover

- The queue machine, shuffle generation, repeat semantics: P1-C5, `core:playback`, against the same corpus.
- The schema and its invariants: P1-C4.
- The corpus runner that compares the new core's output to the recorded output: P1-C5.
- The web client's use of the normaliser: P7. The function is written here; the web side calls it there.

---

## 9. Two things the implementer must not decide alone

1. **Adding a `Sec` type, or any second time unit, to `core:model`.** The absence of one is what makes the old defect impossible. If a signature needs seconds, the conversion belongs at the boundary and the boundary should be named.
2. **Changing the normaliser's punctuation behaviour.** The corpus pins the current behaviour. Changing it changes search results, which is a product decision, and it needs a requirement before it needs code.

Anything else in this brief that turns out to be impossible as written should come back as a question with the compiler's own words, not as a silent deviation.
