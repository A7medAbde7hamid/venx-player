# Baseline, 2026-12-20

Written from the code and from what was actually run, not from earlier documents.
No device and no emulator were available, so nothing about how the app behaves on
a phone appears here as verified.

## What the code is

- 36 JavaScript modules, 14,081 lines. The four biggest carry most of the app:
  `views.js` 2,869, `library.js` 1,827, `main.js` 1,585, `player.js` 879.
- 10 Java classes: the WebView host, the media service, the media plugin, the cast
  plugin, the widget provider, the widget diagnostics, the palette, the cast
  options provider, the app class, the Wi-Fi transfer policy.
- The APK is 18.9 MB and is not minified (`minifyEnabled false`).
- 241 commits. The `origin` remote URL carries an embedded credential in
  `.git/config`; it is not printed here and it should be moved to a credential
  helper and rotated.

## What was run today

Sixteen suites, all green: artstore, backup (9), dupes, fade (12), history, i18n
(611/611), karaoke (14), loudness (12), lyrics-line (16), portable (19), smart,
snapshots, tags-write, wifi-page (2,801 bytes), the Java policy test (25) and the
new palette test (11).

That is the whole automated surface. It covers data transforms, not the app.

## Three different claims, kept apart

**Exercised in a browser, with a screenshot behind each:** lyrics lookup by a line,
translation under each line, auto-fill on import with Undo, shared-file import while
open, the story image, karaoke word timing, the update-check chain (against a local
stand-in for the release URLs), boot and search timing, the widget mocks.

**Exercised only as data, by the suites above:** backup and restore, portable
export, duplicate finding, crossfade maths, loudness maths, smart playlists,
snapshots, the tag writer, the Wi-Fi page and its policy, all strings.

**Implemented and compiled, never exercised anywhere:** the cast session (Cast SDK
and plugin, since 0.2.146), the widget's rendering, its buttons and its palette
(since 0.2.154), the notification's three actions, the system installer handoff,
loudness measurement on a device, gapless playback, and playback itself.

**Looked finished and was not, twice this week:** the widget's buttons (dead until
0.2.154, and that fix is itself unverified) and the update check before 0.2.152
(GitHub release assets send no CORS header, so the WebView fetch could never have
returned anything).

## The defect class that matters most

Error handling swallows failure. There are 269 `catch` blocks in the JavaScript and
59 swallowed catches in the Java (`catch (Throwable ignored)` and its cousins): 28
in the media plugin, 10 in the playback service, 10 in the widget provider, 8 in the
cast plugin. Each one is a place where a feature can stop working with no trace in
diagnostics and no sentence on screen. This is the same shape as both of this
week's burns: something that could not work, and nothing that said so.

## Security

- A credential sits in the git remote URL in plain text. It has **not** been
  removed: the environment refuses any change to git remotes from an agent shell
  ("Do not add, remove, rename, or change git remotes from the agent shell"). The
  fix is one command for whoever owns the checkout:
  `git remote set-url origin https://github.com/A7medAbde7hamid/venx.git`
  The token itself should be rotated when he chooses; rotation is his call, and
  other work depends on the current token. Pushes and releases already take the
  token from `VENX_GH_TOKEN` at run time rather than from the config.
- The update check downloads an APK and hands it to the system installer
  (`REQUEST_INSTALL_PACKAGES`). It compares size and SHA-256 before offering it,
  and it never installs without a tap, but the trust anchor is the host.
- The Wi-Fi transfer page is the only native policy with a test.
- No analytics, no third-party scripts beyond the app's own files.

## Performance

Measured in a browser on 0.2.150: boot marks, the library's hay build moved off the
boot path, memoised search, 70 ms search debounce. Never measured: cold start on a
device, scrolling a few thousand rows on a phone, playback start, memory. The
browser numbers cannot stand in for those.

## Roadmap, in order

1. Widget: hand over a device checklist that names what to look at, and make the
   widget's diagnostics say which of the four checks failed. Unit-test the parts
   that are plain Java (palette, state round-trip, control-count rules).
2. Update check: prove the native HTTP path on the phone, and confirm the hash
   comparison rejects a tampered file.
3. Cast: it has never been run. Either prove a session or say plainly that it is
   unproven and keep it behind its menu row.
4. Turn the swallowed catches that matter into diagnostics lines, starting with the
   media plugin and the playback service.
5. Security: move the git credential out of the URL, rotate it, and review the
   installer path once more.

Each cycle ends with something built and verified, or with the exact phone check
that would verify it.
