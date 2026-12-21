# Security

What the app exposes, what it stores, and what it does not do. This is a defensive
description of the shipped configuration, not a claim that nothing can go wrong.

## Exported surface

- **Activity:** `MainActivity` is the launcher and the only exported activity.
- **Widget provider:** exported with an intent filter for `APPWIDGET_UPDATE` only.
- **Widget transport:** a non-exported receiver; the commands it accepts come from the
  launcher, which Android only permits for the app that hosts the widget.
- **FileProvider:** exported with `grantUriPermissions`, so a file is shared only through a
  URI the app hands out explicitly.

## Media session commands (SEC-02a, recorded decision)

The session advertises five controls: shuffle, previous, play/pause, next, speed. Shuffle
and speed are the app's own custom commands. `onCustomCommand` runs
`ControllerPolicy.mayUseAppCommands(Process.myUid(), controller.getUid(),
session.isMediaNotificationController(controller))` and refuses anyone who is neither this
app's own process nor the media notification controller.

The connection result no longer narrows the advertised set. Narrowing it made media3 reject
the connection against the declared custom layout, which closed the process when a
controller appeared. **What a foreign controller can observe:** that a command named shuffle
and one named speed exist. **What it can do:** attempt them and be refused with
`RESULT_ERROR_PERMISSION_DENIED`, counted in `controllersDenied`. It gains no capability;
it gains visibility of two command names. This is a deliberate trade of a small information
disclosure against a crash, and it is recorded rather than hidden.

## Updates (SEC-03)

The update feed is fetched over the network and the APK is installed with
`REQUEST_INSTALL_PACKAGES`. The feed is not signed, so the control that matters is the one
the app now enforces before it hands a package to Android: the downloaded package's signing
certificate must match the installed app's (SHA-256 of the signer, with API-28 signing
history handled). A mismatch, an unsigned package or an unreadable one is refused with a
sentence and recorded in Device check. Android enforces the same rule at install time; the
check moves the failure to where it can be explained.

## What is stored (SEC-04, recorded decision)

Library metadata, settings, playlists and caches live in the app's own IndexedDB sandbox,
unencrypted. The audio files are the user's own, on the user's own phone. The app holds no
password, no token and no account, so there is no secret of its own to encrypt. Anyone with
the unlocked phone and a debugging tool can read the index; anyone with the phone can read
the music files anyway.

## Diagnostics and privacy (SEC-06)

Device check prints counts and statuses. Exception messages are the one place a path can
arrive on its own, so every line goes through `NativeDiag.scrub`, which replaces
`content://` URIs, path-shaped strings and audio file names with `[path]` and `[file]`
before anything is stored. The ring is bounded at 40 lines and holds no file contents.

## Permissions

`READ_MEDIA_AUDIO` (Android 13+) with `READ_EXTERNAL_STORAGE` as the older fallback,
`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MEDIA_PLAYBACK`,
`REQUEST_INSTALL_PACKAGES` for the updater, and Bluetooth permissions for the cast and
audio-route paths. No location, no contacts, no camera.

## Network

Three destinations: the update feed, artwork lookups, and lyric/translation lookups. All
three are optional and can be switched off; the player itself never needs the network.
