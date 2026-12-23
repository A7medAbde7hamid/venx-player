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
`build.gradle.kts`) includes only the new modules, and carries its own wrapper at
Gradle 8.14.9 so the phase whose job is reproducibility does not depend on a
downloaded distribution.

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
| `apps:android` | Compose app | manifest under `src/androidMain`, `MainActivity` skeleton |
| `apps:desktop` | Compose app | `Main.kt` window |
| `testing:jvm` | the 60 JVM tests | 60 named slots + a count self-check |

No behaviour from P1 or later is implemented here: the contracts are the
interfaces in `FINAL_ARCHITECTURE.md` §5, written as declarations, not as logic.

**Where the Android manifest lives.** With the Kotlin Multiplatform
`androidTarget()`, the manifest belongs at `apps/android/src/androidMain/AndroidManifest.xml`,
not under `src/main`. The AAR/AGP gate fails before the manifest is read, so the
wrong location is invisible until the version matrix is fixed. It cost a build
cycle to find; it is written down here so it costs none next time.

## 3. Token pipeline (FINAL_ARCHITECTURE.md §11, ADR-07)

`core/design/tokens.json` (version 2.1.0) → `tools/gen_tokens.py` →
`core/design/src/commonMain/kotlin/com/venx/music/design/VenxTokens.kt` and
`web/tokens.css`.

**All three v1 themes are generated: ink, porcelain and amoled.** The generator
prints which themes it emitted and how many of the three D-04 requires, so a
missing theme is visible in the build log rather than in a screenshot.

Determinism is structural: sorted keys, one number formatter, LF endings, no
timestamp, no host detail. Two consecutive runs were compared with
`sha256sum -c` and matched for both outputs, here and on the build machine.

**History.** P0 first shipped with two themes, because `UI_UX_SPEC.md` §2.1 placed
AMOLED's values in the design pack's `tokens.json`, which is not part of the
execution package, and the palette did not exist there either (D-09). The palette
was then derived from Ink, anchored at true black, with the surface ramp solved to
keep Ink's contrast ratios (worst error 0.0054) and the hairline alphas raised
because the same alpha adds less light over black. That work arrived as tokens
2.1.0 with its derivation script and contrast audit; this tree carries the data and
regenerates from it. **The third theme is real, not pending.** The generator never
derives a colour itself: if a theme's values are absent, it emits the themes that
exist and names the rest.

Two findings came with that audit and are **pre-existing, not P0 defects**. Neither
is fixed here and neither blocks P0:

1. State colours used as fills need the dark label (`on-accent`, `#0E0E12`) in
   every theme rather than the theme's text colour: measured against the fills,
   light text gives 1.93 (ok), 1.92 (warn), 3.14 (danger) and 2.49 (info), while
   the dark label gives 8.60, 8.69, 5.29 and 6.67.
2. Porcelain's accent and status colours fail as text on its own light base:
   accent on porcelain `bg` measures 2.09:1, so the accent may mark, fill and
   outline there but must not carry words. This is a component rule for P4 and a
   correction to the contrast baseline, not a token change.

## 4. CI gates (FINAL_ARCHITECTURE.md §13, TESTING_STRATEGY.md §6)

`tools/gates` is a standalone Gradle build with no plugins, so the gates run on a
machine with no Kotlin, Compose or Android toolchain:

```
./gradlew -p tools/gates checkModules checkTokens checkUnits
```

| Gate | Rule enforced |
|---|---|
| `checkModules` | Only the edges in `FINAL_ARCHITECTURE.md` §3; nothing depends on an app module; every included module must appear in the gate's allowed-edge table |
| `checkTokens` | No raw colour, `.dp`, `.sp`, corner radius, duration or `tween` outside `core:design` (INV-5) |
| `checkUnits` | No bare `Long`/`Int` position, duration, offset, elapsed or progress value (INV-2), and `core:model` must declare `Ms` and `Sec` |

Each gate was run deliberately broken and then restored; the failing output is in
the execution report.

## 5. Dependency verification

`gradle/verification-metadata.xml` is committed: 259,932 bytes, 563 components,
generated on the build machine and passing verification on a real `assembleDebug`.

**The command matters.** `--write-verification-metadata sha256 help` produced 562
components, and `assembleDebug` then failed verification on two artifacts that
`help` never resolved. The command that produces a usable file runs the real
tasks:

```
./gradlew --write-verification-metadata sha256 :apps:android:assembleDebug :testing:jvm:test
```

## 6. The version set, and what forced each pin

| Pin | Value | Constraint that forced it |
|---|---|---|
| Gradle | 8.14.9 | AGP 8.13.2 needs 8.13+; the only wrapper that existed was `android/`'s 8.2.1 |
| AGP | 8.13.2 | newest 8.x, and the ceiling for compileSdk 36. AGP 9.x drops the `BaseExtension` that the KMP `androidTarget()` integration needs |
| Kotlin | 2.5.0 | the Compose release below is built against it |
| Compose Multiplatform | 1.11.1 | newest release tested to accept compileSdk 36 with AGP 8.13.2; 1.12.2 and 1.13.0 both demand compileSdk 37 with AGP 9.1.0 |
| compileSdk / targetSdk | 36 / 36 | the platform the build machine had; minSdk 26 |
| activity-compose | 1.10.1 | the `ComponentActivity` + `setContent` pair the Android entry point needs |
| coroutines | 1.10.2 | `Flow` in `core:data`, `StateFlow` in `core:playback` |
| junit | 4.13.2 | the 60 tests being ported are JUnit 4 |

**The boundary between 1.11.1 and 1.12.2 was not bisected.** 1.11.1 is a tested
floor, not a proven maximum: a later Compose release may work, and nothing here
claims it does not.

**RAM.** `gradle.properties` asks for `-Xmx3g`, which is what `assembleDebug`
needed. On a 2 GB machine the daemon is OOM-killed mid-build and it reads exactly
like a compiler error. Lower it to `-Xmx1536m` there and expect the build to be
slower, not broken.

## 7. Results, and who ran them

| Check | Result | Where it ran |
|---|---|---|
| `:apps:android:assembleDebug` | BUILD SUCCESSFUL, APK at `apps/android/build/outputs/apk/debug/android-debug.apk` | build machine with the Android SDK |
| `:testing:jvm:test` | 61 tests, 61 passed, 0 failed, 0 skipped | both machines |
| `gradle/verification-metadata.xml` | 563 components, verification passing | build machine |
| Existing Capacitor app, `assembleRelease` | BUILD SUCCESSFUL, 117 tasks, 0.2.281 / versionCode 290, unaffected | build machine |
| `:apps:desktop:compileKotlinJvm` | BUILD SUCCESSFUL | this machine |
| `checkModules`, `checkTokens`, `checkUnits` | PASSED, and each FAILED when deliberately broken | both machines |
| Token generator, two runs | byte-identical, `sha256sum -c` OK | both machines |

### Defects this phase found and fixed

| Defect | Status |
|---|---|
| `core:data` and `core:playback` used `Flow` / `StateFlow` and declared no coroutines dependency | Tested and Failed, fixed |
| The scaffold assertion counted every `@Test` on the class, itself included (61 against 60) | Tested and Failed, fixed |
| The fixed assertion then used `Regex.matches`, which demands the whole name be `pNN_` and matched nothing; it now uses `containsMatchIn` | Tested and Failed, fixed |
| `apps:desktop` used `material3` without declaring it; `compose.desktop.currentOs` does not include it | Tested and Failed, fixed |
| The Android manifest sat at `src/main` where `androidTarget()` does not read it | Tested and Failed, fixed |
| Compose 1.13.0 could not build at compileSdk 36 with AGP 8.13.2 | Tested and Failed, fixed by 1.11.1 |
| `--write-verification-metadata sha256 help` produced an incomplete file that failed verification | Tested and Failed, fixed by running the real tasks |

## 8. What is still unproven

* **No device run.** Nothing has been installed on the Samsung Galaxy A23 or any
  other phone. The 13 device criteria are untouched, and P0 does not require them
  (`DEVELOPMENT_ROADMAP.md` §3, Risk).
* **The 60 slots are placeholders.** They assert nothing about the app. P1
  replaces each body with the ported test; until then the count is evidence of
  wiring, not of behaviour.
* **Nothing is pushed.** The work exists as commits and a patch series only; the
  repository has not been written to.
* **The desktop leg is a compile, not a run.** `compileKotlinJvm` is green; the
  window has not been opened on a desktop.
