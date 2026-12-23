# Testing

Four layers, each proving something different. A green run in one is never evidence for
another.

## 1. Page-side tests (`node --test tools/fixtures/*.test.mjs`, 58 tests at 0.2.270, 97 at `824e4d8`)

Plain node, no browser. They cover the decisions that can be taken out of the page:
the continuation and the tail hand-off (`continuation.test.mjs`, `handoff.test.mjs`), the
toast queue (`toastqueue.test.mjs`), settings integrity (`settingsguard.test.mjs`), the
translation tables (`i18n*.mjs`), artwork, backup, duplicates, history, loudness, lyrics,
snapshots and the portable export.

`handoff.test.mjs` is **new-module coverage, not regression coverage**: `handOff` did not
exist at 0.2.263, so it cannot run against the old code. What it proves is the rule, not
that the old rule failed.

## 2. JVM tests (`./gradlew testReleaseUnitTest`, 42 tests at 0.2.270, 60 at `824e4d8`)

The pure-Java decisions, run for real on a JVM: `NativeQueue` (which rows survive, where
playback starts, what happens at the last row), `TailStore` (generations, ownership,
authoritative and page-owned marks, the trim), `ControllerPolicy`, `ShadeRow`,
`NativeDiag` scrubbing and `PluginRegistrationTest`, which asserts that every method the
page calls carries `@PluginMethod` - the defect that silently disabled the queue path for
eighty builds.

## 3. Artifact checks

- `tools/check-remoteviews.py --apk <apk>`: every packaged widget layout inflates inside
  RemoteViews, every button sits on the glyph it acts on, and the targets are inside the
  card. It also mutates a layout to prove the check can fail.
- `apksigner verify --print-certs`: the signer is the same certificate as every delivered
  build (`3df74b0e...b3780`), so an update installs over the old one.
- `aapt2 dump badging`: versionCode, versionName and package come from the binary manifest.
- The packaged JS is read out of the APK, not the source tree, when a change must be proven
  to have shipped.

## 4. Harnesses (not part of the gate)

`tools/fixtures/i18n-dom.mjs` and `i18n-screens.mjs` drive the real page in a headless
browser. They fail loudly when no browser driver is present rather than passing silently.

## What none of this proves

Anything that needs his phone: that a tail lands on a real service, that the queue stops
growing duplicates at its end, that the shade shows five live buttons, that a restart
re-attaches the item listener, that the widget redraws on a launcher, and that a
screen-reader pass in both languages finds every control named. Those are listed in the
hardware test plan and marked as needing device verification, never as passed.
