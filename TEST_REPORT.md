# Test report

Build: 0.2.276 / versionCode 285. Everything below was run in this cycle, on this machine.

## Page-side tests: 69, 0 failures

`node --test tools/fixtures/*.test.mjs`

| Area | File | What it asserts |
|---|---|---|
| Continuation and tail | `continuation.test.mjs`, `handoff.test.mjs` | claim before the call, deadline is a refusal, the count decides, a late answer cannot take ownership back |
| Failure policy | `failpolicy.test.mjs` | one broken file advances, the last row speaks, a run of four stops, a real start resets |
| End rule | `playbackrules.test.mjs` | a transient end is not an end, the last item with no wrap is |
| Toasts | `toastqueue.test.mjs` | an offer is not replaced by a toast or by another offer |
| Settings | `settingsguard.test.mjs` | checksum, recovery, old rows still read |
| Everything else | i18n, artwork, backup, duplicates, history, loudness, lyrics, snapshots, portable | as before this cycle |

New-module tests (`handoff`, `failpolicy`, `playbackrules`, `toastqueue`, `settingsguard`)
cannot run against 0.2.263 because the modules they test did not exist; each file says so at
the top. They prove the rule, not that the old rule failed. The one exception with a
before/after is the TailStore trim, where the old store is run on a plain JVM and records
600 rows still held.

## JVM tests: 50, 0 failures

`./gradlew testReleaseUnitTest`

| Class | Tests | What it proves |
|---|---|---|
| `NativeQueueTest` | 14 | which rows survive, where playback starts (including a dropped row before the tap), the end action per repeat mode |
| `TailStoreTest` | 14 | generations, authoritative and page-owned marks, the trim, a re-hand taking ownership back |
| `EndedRuleTest` | 5 | a transient end is not an end |
| `PluginRegistrationTest` | 1 | every method the page calls carries `@PluginMethod` |
| `NativeDiagTest`, `ControllerPolicyTest`, `ShadeRowTest`, `ExampleUnitTest` | 16 | scrubbing, controller policy, shade rows |

## Artifact checks

- 10 packaged widget layouts inflate inside RemoteViews; every button sits on its glyph; the
  4x1 row is 28dp with a 1dp margin, inside the card.
- `apksigner verify --print-certs`: signer `3df74b0e...b3780`, unchanged since 0.2.235.
- `aapt2 dump badging`: versionCode 285, versionName 0.2.276, `com.venx.music`.
- Packaged JS read out of the APK when a change had to be proven to have shipped.

## Not run, and why

- **Instrumentation and UI tests (TST-03): BLOCKED.** They need a device or an emulator;
  neither exists in this environment. No `androidTest` was added that cannot be run.
- **TalkBack review (AX-02): BLOCKED.** Needs the phone, in both languages. The static
  audit (`tools/a11y-audit.mjs`) runs and finds no unnamed icon-only control in the markup.
- **npm audit (DEP-03): BLOCKED.** No network. `tools/dependency-check.mjs` exits non-zero
  saying NOT CHECKED rather than passing.
- **Anything on a phone:** see `HARDWARE_TEST_PLAN.md`. Nothing there is marked passed.
