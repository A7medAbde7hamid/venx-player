# Project discovery report

Where the project stands at the start of this remediation cycle, for anyone picking it up.

## Identity

- **Name:** Venx. A local-first Android music player. Arabic by default, English by switch.
- **Package:** `com.venx.music`. **Repository:** `venx`, single tree, `js/` for the page and
  `android/` for the shell.
- **Build:** Capacitor 6.2.4 (pinned), Gradle, minSdk 24, targetSdk 34, compileSdk 35.
- **Version:** was 0.2.263 / versionCode 272 at the audit baseline; 0.2.276 / 285 now.

## State at discovery

- Working tree clean at `23f8f8c`; the audit baseline `85c6872` is the same code plus one
  test, so every line number in the audit applied.
- The queue path was registered but had been dead since 0.2.182: `setPlaylist` carried no
  `@PluginMethod` because the annotation had drifted onto a field, and the bridge drops an
  unknown method without answering.
- The crash he reported was a plugin exception the bridge turned into a process kill.
- Tests: 39 page-side, 32 JVM, both green, neither covering the queue path.

## Findings that still reproduced

VX-032 to VX-039, AX-01 to AX-03, UX-01, DAT-01, DAT-02, I18N-01, PKG-01 to PKG-03, PRF-01
to PRF-03, SEC-02a, SEC-03, SEC-04, DEP-01 to DEP-03, TST-01 to TST-03, DE-01 to DE-26. Two
(VX-030, VX-031) had been fixed in 0.2.262 and were not re-opened.

## Findings added by this cycle

VX-040 to VX-050: an off-main player read on the Device check path, a snapshot that touched a
null player, a diagnostic line that evicted the crash line, a tail answer that lied, duplicate
rows from the full push and the tail both owning a generation, an unbounded tail store,
listeners bound to a boolean, a controller never released, a sleep callback outliving the
service, dead code, and unbounded queue-edit calls.

## Where things live

| Concern | File |
|---|---|
| the queue, shuffle, repeat, position | `js/player.js` |
| the tail hand-off and its ownership | `js/continuation.js`, `android/.../TailStore.java` |
| what a failed track does | `js/failpolicy.js` |
| what a real end is | `js/playbackrules.js`, `android/.../playback/EndedRule.java` |
| the bridge | `js/native.js`, `android/.../VenxMediaPlugin.java` |
| the player and the session | `android/.../MediaPlaybackService.java` |
| diagnostics | `NativeDiag`, `CrashLog`, `js/diag.js` |
| the widget | `WidgetCard`, `VenxWidgetProvider`, `tools/gen-widget-layouts.py` |
