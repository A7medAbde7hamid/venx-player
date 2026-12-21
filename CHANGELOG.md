# Changelog

Versions are `versionName` and the versionCode the phone compares. Every entry below is a
release that was built, signed and measured; the numbers are from the artifact, not from
the plan.

## 0.2.270 - versionCode 279

The release for this remediation cycle. No new features; every change closes a finding in
the audit of 0.2.263.

- Queue path: every bridge call carries a deadline; a call that does not answer is a
  refusal, never a silent success. The count that landed decides success, not the first
  answer. A refused tail is reported as refused (VX-032, VX-033, VX-043).
- The full-queue push marks its generation authoritative and clears the tail, so rows
  cannot be appended twice at the end of a queue (VX-044).
- A re-hand after the page has appended takes ownership back, and the page-owned mark is
  set only after the rows are in the timeline and cleared when the append fails
  (VX-044 follow-ups).
- The selection counter is persisted and reconciled with the phone's at boot, so a
  reloaded page cannot reuse a generation the phone has already seen.
- A player that cannot be built is retried three times and then the service stops, instead
  of staying alive with a dead notification (VX-037).
- Diagnostics: the shade-buttons line is written only when it changes, so it cannot evict
  the crash line; a tail that cannot be appended is recorded (VX-034, VX-042).
- `describe()` reads cached fields only, and the session flag it reports is volatile
  (VX-040, N11).
- Listeners are bound to a player instance, and the MediaController is released with the
  plugin (VX-046, VX-047).
- Accessibility: porcelain muted text reaches 4.77:1 (was 4.49:1, below AA); every
  equaliser band slider carries a name (AX-01, AX-03).
- A first launch whose database will not open now reads Arabic, the app's default, instead
  of the markup's English (VX-038).
- The 4x1 widget row sits inside the card: 28dp with a 1dp margin, was 32dp at -1dp
  (VX-039).
- An SD card that is out is no longer reported as deleted music (DAT-01).
- Settings carry a checksum and a backup copy, and a damaged row is recovered and recorded
  instead of silently resetting every preference (DAT-02).
- A second toast no longer takes an undo button away (UX-01).
- The update installer refuses a package not signed by this app's certificate (SEC-03).

## 0.2.269 - versionCode 278

- One definition of the light theme's muted colour, at the AA value.
- A named storage volume that cannot be found answers unknown, not mounted.
- A native answer that lands after the webview fallback started stops the fallback.
- The selection counter is reconciled at boot rather than on the 3.5s self-check.

## 0.2.268 - versionCode 277

- The update installer compares signing certificates before handing a package to Android.
- Dependency versions pinned; NOTICE added; five store-listing images excluded from the
  packaged assets.

## 0.2.267 - versionCode 276

- An unanswered load is unknown, not failed: no second playback path, and the fallback is
  stopped if the phone answers late.
- A replacement tail does not clear the page-owned mark.
- A second undo offer queues behind a live one.

## 0.2.266 - versionCode 275

- A shuffle or repeat change after a top-up takes ownership back instead of being refused.
- The page-owned mark is placed after the rows land and cleared on failure.

## 0.2.265 - versionCode 274

- An explicit zero count is zero, and a redundant tail counts as landed without claiming
  the phone stored it.
- A tail that expires and then lands is refused for that generation.

## 0.2.264 - versionCode 273

- Every plugin method answers instead of closing the app; a throw is recorded with its
  method and frames.
- `setPlaylist` is registered again (it had no `@PluginMethod` since 0.2.182).
- The crash record survives to the next launch and is printed by Device check.

## 0.2.263 - versionCode 272

- Plugin registration is a test, so an annotation cannot drift off a method again.
