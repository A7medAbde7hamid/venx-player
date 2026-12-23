# VENX 2.0 — P0 Foundations: what was built

Status of every item is one of **Implemented**, **Tested and Passed**,
**Tested and Failed**, **Not Tested**, **Blocked**. A file existing is not a
pass; only a run is.

Phase source: `DEVELOPMENT_ROADMAP.md` §3 (P0, 15 h), `AGENT_EXECUTION_GUIDE.md` §6,
`FINAL_ARCHITECTURE.md` §3, §11, §13.

## 1. What this build is, and what it is not

The P0 build is **additive**. It lives beside the existing Capacitor application
and never includes, rewrites or deletes anything under `android/`, `js/`, `css/`,
`www/`, `index.html`, `sw.js` or `package.json`. The old app keeps its own Gradle
build and wrapper at `android/`; the new root build (`settings.gradle.kts`,
`build.gradle.kts`) includes only the new modules.

## 2. Module skeleton (FINAL_ARCHITECTURE.md §3)

| Module | Owns | P0 content |
|---|---|---|
| `core:model` | pure types | `Ms`, `Sec`, `VenxResult`, `ErrorCode`, ids |
| `core:data` | repositories | `TrackRepository` contract only |
| `core:playback` | queue | `Queue` contract only |
| `core:catalogue` | sources | `CatalogueSource` contract only |
| `core:import` | scan/probe | module marker |
| `core:lyrics` | LRC | module marker |
| `core:diag` | diagnostics | module marker |
| `core:design` | tokens | generated `VenxTokens.kt`, `VenxTheme` |
| `apps:android` | Compose app | manifest, `MainActivity` skeleton |
| `apps:desktop` | Compose app | `Main.kt` window |
| `testing:jvm` | the 60 JVM tests | 60 named slots + a count self-check |

No behaviour from P1 or later is implemented here: the contracts are the
interfaces in `FINAL_ARCHITECTURE.md` §5, written as declarations, not as logic.

## 3. Token pipeline (FINAL_ARCHITECTURE.md §11, ADR-07)

`core/design/tokens.json` → `tools/gen_tokens.py` →
`core/design/src/commonMain/kotlin/com/venx/music/design/VenxTokens.kt` and
`web/tokens.css`.

Determinism is structural: sorted keys, one number formatter, LF endings, no
timestamp, no host detail. Two consecutive runs were compared with
`sha256sum -c` and matched.

**AMOLED is not generated.** `UI_UX_SPEC.md` §2.1 says AMOLED is defined in the
design pack's `tokens.json` (`VENX_NEW_VERSION_PLANNING/design/tokens.json`),
which is not part of the execution package. Its colours are therefore not in the
repository and were not invented; the generator prints the gap and the Kotlin API
carries `unavailableThemes`. Open question **D-09**.

## 4. CI gates (FINAL_ARCHITECTURE.md §13, TESTING_STRATEGY.md §6)

`tools/gates` is a standalone Gradle build with no plugins, so the gates run on a
machine with no Kotlin, Compose or Android toolchain:

```
gradle -p tools/gates checkModules checkTokens checkUnits
```

| Gate | Rule enforced |
|---|---|
| `checkModules` | Only the edges in `FINAL_ARCHITECTURE.md` §3; nothing depends on an app module; every included module must appear in the gate's allowed-edge table |
| `checkTokens` | No raw colour, `.dp`, `.sp`, corner radius, duration or `tween` outside `core:design` (INV-5) |
| `checkUnits` | No bare `Long`/`Int` position, duration, offset, elapsed or progress value (INV-2), and `core:model` must declare `Ms` and `Sec` |

Each gate was run deliberately broken and then restored; the failing output is in
the execution report.

## 5. Dependency verification

`gradle/verification-metadata.xml` is **not** in this commit. Verification
metadata is a set of checksums produced by resolving the real dependency graph
(`gradle --write-verification-metadata sha256 help`), and no checksum here could
be produced without resolving that graph. Inventing them would be the failure
mode this package exists to prevent. This item is **Blocked**, not done.

## 6. What could not be run here

* `apps:android` — the environment used for P0 has no Android SDK, and the
  Android Gradle Plugin refuses to configure without one. The module is written
  and wired; `assembleDebug` has not been run.
* The Kotlin modules have not been compiled: the root build configures
  `apps:android`, so no root task can run in an SDK-less environment.
* Device criteria: no device. P0 does not require one (roadmap §3, Risk).
