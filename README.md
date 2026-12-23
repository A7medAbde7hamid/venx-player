# Venx

A local-first music player for Android. The library is the phone's own audio: nothing is
uploaded, nothing is copied, and the app works with no network. Arabic is the default
language; English is a switch.

- **Web layer:** plain ES modules in `js/`, no framework, no bundler. `index.html` boots
  `js/main.js`, which opens IndexedDB and renders into `#view`.
- **Native shell:** a Capacitor 6 Android app in `android/`. The player is ExoPlayer
  (Media3) inside a `MediaSessionService`, so sound continues with the screen off and the
  notification, lock screen and Bluetooth controls are the phone's own.
- **The bridge:** `VenxMediaPlugin` is the single native plugin the page talks to
  (`js/native.js` is the page-side wrapper). Every method answers: a throw is recorded and
  rejected, never left to close the process.

## What is in this repository

Two things live here, and they are not the same thing.

- **The legacy application** is the Capacitor app at the root: `index.html`, `js/`, `css/`,
  `sw.js`, `manifest.webmanifest`, and `android/` with its own Gradle build and wrapper.
  It is kept as the behaviour reference for the rebuild and as the rollback path. Do not
  modify it - not to fix a bug, not to port a file, not to change a version. It ships as
  `com.venx.music`.
- **The greenfield implementation** is everything under `apps/`, `core/` and `testing/`,
  with its own root build (`settings.gradle.kts`, `build.gradle.kts`, `gradle/`). It ships
  as `com.venx.player`, beside the legacy app rather than over it.

`docs/venx2/` holds the working documents - P0, P1 W0, the corpus capture plan and the
corpus archive - together with the planning set they cite: `FINAL_ARCHITECTURE.md`,
`TESTING_STRATEGY.md`, `DECISIONS_LOG.md`, `DEVELOPMENT_ROADMAP.md`, `UI_UX_SPEC.md`,
`FEATURE_TRACEABILITY_MATRIX.md`, `DATABASE_SPEC.md`, `AGENT_EXECUTION_GUIDE.md`,
`MASTER_PLAN.md`, `FINAL_SRS.md`, `ACCEPTANCE_CRITERIA.md`, `SECURITY_SPEC.md`,
`RISK_REGISTER.md`, `P1_EXECUTION_PLAN.md`, `REVISION_REPORT.md`, and `canon.json`, the
machine-readable source the documents are checked against. A citation in the code, in the
gate script or in a document should resolve to a file in this directory; when one does
not, that is a gap to fix rather than a convention to live with.

## Working on this repository

`main` is the owner's branch: only he pushes to it. Every change goes on a branch and
comes in as a pull request. This is a convention, not an enforced rule - GitHub does not
enforce branch protection or rulesets on a private repository on a free personal account,
so nothing here will stop a push to `main`. Treat it as a promise between the people
working here rather than a gate.

Commits written by an agent are authored and committed as `VENX Build Agent
<agent@venx.local>`, never as the owner, so the history shows which commits a machine
wrote.

## Build

```
bash scripts-copy.sh                 # js/ -> www/, version from build.gradle
cd android && ./gradlew assembleRelease
```

The build copies the web assets itself (`syncWebAssets`), so a stale `www/` cannot ship.
See `BUILD_AND_RELEASE.md` for signing, the version rule and the checks that must pass.

### Building the greenfield modules

Two facts that cost time if you find them the hard way:

- The manifest the Android build reads is `apps/android/src/androidMain/AndroidManifest.xml`.
  The Kotlin Multiplatform Android target takes it from the `androidMain` source set, so a
  manifest placed at `apps/android/src/main/` is not read at all. The one that used to sit
  there has been deleted for exactly that reason.
- `:apps:desktop:jvmJar` produces a library jar with no `Main-Class` attribute, so setting
  `mainClass` under `compose.desktop.application` does not by itself give a runnable
  desktop artifact. Packaging the desktop app is a P1 question, not a P0 defect; it is
  written down here rather than fixed.

## Test

```
node --test tools/fixtures/*.test.mjs     # 97 page-side tests
cd android && ./gradlew testReleaseUnitTest   # 60 JVM tests
python3 tools/check-remoteviews.py --apk <apk>
```

See `TESTING.md` for what each layer can and cannot prove, and `docs/` for the older
design notes.

## Layout

| Path | What lives there |
|---|---|
| `js/` | the page: player, library, views, i18n, database |
| `css/` | themes and layout |
| `android/app/src/main/java/com/venx/music/` | the plugin, the service, the widget, the diagnostics |
| `android/app/src/test/` | JVM tests for the pure-Java decisions |
| `tools/` | generators, checkers and the test fixtures |
| `docs/` | architecture and older design notes |
