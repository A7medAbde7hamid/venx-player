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
