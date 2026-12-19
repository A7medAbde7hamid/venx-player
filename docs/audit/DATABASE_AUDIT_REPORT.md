# Storage audit

No server database. Everything lives in the browser engine on the device, so
SQL injection, RLS, database users, server backups and server migrations are
NOT APPLICABLE.

## What is stored

| Store | Engine | Contents | Leaves the device |
| --- | --- | --- | --- |
| `venx` | IndexedDB | `tracks` (title, artist, album, folder, duration, file handle/path), `art` blobs, `lyrics`, `sources`, `playlists`, `meta` | only via OS backup (H1) |
| settings | localStorage | theme, accent, seek style, layout, motion, language | only via OS backup |
| `venx.diag` | localStorage | 160 diagnostic events, no paths | only via OS backup |
| audio | the files themselves | never copied into app storage | no |

## Findings
- D1 HIGH - the backup set is the whole database. See H1.
- D2 MEDIUM - no downgrade guard: `db.js` creates missing stores but does not
  verify an existing store still has the shape the code expects. Installing an
  older APK over a newer one can leave records the old code mis-reads.
  Proposed: keep `DB_VERSION` in `meta` and refuse to run below it with a plain
  message.
- D3 LOW - `art` blobs are never evicted; artwork grows without a ceiling.
- D4 INFO - `sources` keeps the folder/file handles needed to re-read audio
  after a restart; the minimum needed, not duplicated.

## Integrity checks to run
- Upgrade from 0.2.120 with a large library: track, playlist and history counts
  identical before and after (`diag.snapshot()` already measures this).
- Kill the app during a scan: no duplicate rows, no half-written records.
- Install an older APK over a newer one.
