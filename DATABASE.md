# Database

IndexedDB, one database named `venx`, `DB_VERSION = 3`. The version is unchanged by this
remediation cycle: nothing here needed a schema change, so nothing was migrated.

## Stores

| Store | Key | Holds |
|---|---|---|
| `tracks` | `id` | one row per track: path, uri, nativeId, tags, artId, duration, missing flag |
| `playlists` | `id` | name and the ordered track ids |
| `folders` | `id` | folder rows for the folder view |
| `meta` | `k` | settings, per-track lyric and translation caches, counters, restore snapshots |

## Settings

Settings are one row in `meta` under key `settings`. Since 0.2.270 that row carries a
checksum:

```
{ k: 'settings', v: { ...preferences }, h: '<fnv1a of v>' }
```

- **Reading:** a row whose `h` does not match its `v` is treated as damaged, not as a fresh
  install. The copy under `settings.bak` is tried next, then the defaults. Both outcomes are
  recorded in Device check (`settings restored` / `settings damaged`).
- **Backward compatibility:** a row written before the checksum existed has no `h` and is
  accepted as it is.
- **Writing:** the new value is written first, then the previous good value to
  `settings.bak`, and only when it differs - the volume and the position pass through the
  same function.

## Tracks that are not on the phone

A track is marked `missing` only when the phone explicitly answers that the row is absent.
Three answers are distinguished: present, absent, and unknown because the volume it lives on
is not mounted. An SD card that is out is unknown, so nothing is marked.

## What is not encrypted

Library metadata and settings are stored in plain IndexedDB inside the app's own sandbox.
That is by design and is recorded as SEC-04: the files themselves are the user's, on the
user's phone, and the app adds no secret of its own to protect. Nothing leaves the device
except the optional online lookups (covers, lyrics, translation) and the update check.

## Restore and backup

`commitLibraryRestore` writes tracks, playlists, settings and listening months in one
transaction, so a restore either lands whole or not at all.
