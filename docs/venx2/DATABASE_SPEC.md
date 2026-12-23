# VENX 2.0 — DATABASE SPEC

**Document 3 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: schema, constraints, indexes, invariants, migration, backup. Cited by `FINAL_ARCHITECTURE.md` §9 and `TESTING_STRATEGY.md` §4.

---

## 1. Scope and engine

| Platform | Engine | Notes |
|---|---|---|
| Android | SQLDelight over SQLite | Ships with the OS; no extra dependency |
| Desktop | SQLDelight over SQLite | Same schema, same migrations, same tests |
| Web | IndexedDB | Version 3 today (8 stores), version 4 in P7; search done in memory because there is no FTS equivalent |

**13 tables.** They are the same 13 on every platform that has a SQL engine. The web client maps the same logical tables onto object stores; `track_fts` has no web equivalent and is replaced by an in-memory index over the loaded library.

Units: **durations and positions are integers of milliseconds and end in `_ms`** (`duration_ms`, `position_ms`, `played_ms`). **Timestamps are integers of epoch milliseconds in UTC and end in `_at`** (`added_at`, `checked_at`). Two suffixes, two meanings, no exceptions — the first draft mixed seconds and milliseconds, and that mixing is what once played the wrong track.

---

## 2. What the first draft got wrong

Five defects, all corrected below. Each one is a real failure of the draft schema, not a matter of taste.

| # | Defect in the draft | Consequence | Correction |
|---|---|---|---|
| **DB-1** | `playlist_track` had a primary key on `(playlist_id, track_id)` | A playlist could not hold the same track twice, and reordering had to rewrite a primary key | Surrogate `id` on each entry; duplicates allowed; order in a `position` column |
| **DB-2** | `track.source_id` was nullable, while the validation rules required a source for catalogue tracks | Invalid states were representable; the importer could write a catalogue track with no source | `origin` column plus a `CHECK` that ties nullability to it |
| **DB-3** | `source` deletion cascaded into `track` | Removing a source would have deleted the user's library | `ON DELETE RESTRICT`; a source is disabled, never deleted while it has tracks |
| **DB-4** | No table for the queue, though FR-15 requires the queue to survive a restart | The queue could only live in memory; a restart lost it | `queue` (one row) and `queue_item` |
| **DB-5** | No full-text search; search was a `LIKE` over three columns | Slow at scale, no ranking, no prefix behaviour | `track_fts` (FTS5), kept in sync by triggers |

Two further corrections that came from the audit rather than the draft: `artwork` is deduplicated by content hash (the same album cover was stored once per track), and `catalogue_health` exists so a failing source is a stored fact rather than a transient message.

---

## 3. The schema

```sql
CREATE TABLE track (
  id            TEXT PRIMARY KEY NOT NULL,
  title         TEXT NOT NULL,
  title_norm    TEXT NOT NULL,
  artist        TEXT,
  artist_norm   TEXT,
  album         TEXT,
  album_norm    TEXT,
  album_artist  TEXT,
  track_no      INTEGER,
  disc_no       INTEGER,
  year          INTEGER,
  duration_ms   INTEGER NOT NULL DEFAULT 0,
  origin        TEXT NOT NULL CHECK (origin IN ('local','catalogue')),
  source_id     TEXT REFERENCES source(id) ON DELETE RESTRICT,
  folder_id     TEXT REFERENCES folder(id) ON DELETE SET NULL,
  local_uri     TEXT,
  mime          TEXT,
  bitrate_kbps  INTEGER,
  sample_rate   INTEGER,
  channels      INTEGER,
  artwork_id    TEXT REFERENCES artwork(id) ON DELETE SET NULL,
  added_at      INTEGER NOT NULL,
  modified_at   INTEGER NOT NULL,
  missing       INTEGER NOT NULL DEFAULT 0 CHECK (missing IN (0,1)),
  CHECK (
    (origin = 'local'     AND source_id IS NULL     AND local_uri IS NOT NULL) OR
    (origin = 'catalogue' AND source_id IS NOT NULL)
  )
);
```

The `CHECK` at the end is DB-2: a local track has no source and must have a file; a catalogue track must have a source. No third state exists.

```sql
CREATE TABLE artwork (
  id         TEXT PRIMARY KEY NOT NULL,
  hash       TEXT NOT NULL UNIQUE,
  mime       TEXT NOT NULL,
  width      INTEGER,
  height     INTEGER,
  bytes      BLOB,
  cached_at  INTEGER NOT NULL
);

CREATE TABLE source (
  id           TEXT PRIMARY KEY NOT NULL,
  name         TEXT NOT NULL,
  kind         TEXT NOT NULL,
  enabled      INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  builtin      INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0,1)),
  added_at     INTEGER NOT NULL
);

CREATE TABLE folder (
  id               TEXT PRIMARY KEY NOT NULL,
  path             TEXT NOT NULL UNIQUE,
  tree_uri         TEXT,
  included         INTEGER NOT NULL DEFAULT 1 CHECK (included IN (0,1)),
  permission_state TEXT NOT NULL DEFAULT 'granted'
                     CHECK (permission_state IN ('granted','denied','revoked')),
  last_scan_at     INTEGER,
  track_count      INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE playlist (
  id          TEXT PRIMARY KEY NOT NULL,
  name        TEXT NOT NULL,
  created_at  INTEGER NOT NULL,
  updated_at  INTEGER NOT NULL,
  cover_id    TEXT REFERENCES artwork(id) ON DELETE SET NULL
);

CREATE TABLE playlist_track (
  id          TEXT PRIMARY KEY NOT NULL,
  playlist_id TEXT NOT NULL REFERENCES playlist(id) ON DELETE CASCADE,
  track_id    TEXT NOT NULL REFERENCES track(id)    ON DELETE CASCADE,
  position    INTEGER NOT NULL,
  added_at    INTEGER NOT NULL
);

CREATE TABLE queue (
  id          INTEGER PRIMARY KEY CHECK (id = 1),
  origin      TEXT NOT NULL DEFAULT 'library',
  cursor      INTEGER NOT NULL DEFAULT 0,
  repeat_mode TEXT NOT NULL DEFAULT 'off' CHECK (repeat_mode IN ('off','all','one')),
  shuffle     INTEGER NOT NULL DEFAULT 0 CHECK (shuffle IN (0,1)),
  position_ms INTEGER NOT NULL DEFAULT 0,
  updated_at  INTEGER NOT NULL
);

CREATE TABLE queue_item (
  id               TEXT PRIMARY KEY NOT NULL,
  queue_id         INTEGER NOT NULL REFERENCES queue(id) ON DELETE CASCADE,
  track_id         TEXT NOT NULL REFERENCES track(id) ON DELETE CASCADE,
  position         INTEGER NOT NULL,
  shuffle_position INTEGER
);

CREATE TABLE lyric (
  track_id   TEXT PRIMARY KEY NOT NULL REFERENCES track(id) ON DELETE CASCADE,
  format     TEXT NOT NULL DEFAULT 'lrc' CHECK (format IN ('lrc','plain')),
  body       TEXT NOT NULL,
  offset_ms  INTEGER NOT NULL DEFAULT 0,
  source     TEXT,
  updated_at INTEGER NOT NULL
);

CREATE TABLE play_stat (
  track_id      TEXT PRIMARY KEY NOT NULL REFERENCES track(id) ON DELETE CASCADE,
  play_count    INTEGER NOT NULL DEFAULT 0,
  skip_count    INTEGER NOT NULL DEFAULT 0,
  last_played_at INTEGER,
  played_ms     INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE setting (
  key        TEXT PRIMARY KEY NOT NULL,
  value      TEXT NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE catalogue_health (
  source_id            TEXT PRIMARY KEY NOT NULL REFERENCES source(id) ON DELETE CASCADE,
  state                TEXT NOT NULL CHECK (state IN ('ok','degraded','failing')),
  reason_code          TEXT,
  latency_ms           INTEGER,
  checked_at           INTEGER NOT NULL,
  consecutive_failures INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE download (
  id          TEXT PRIMARY KEY NOT NULL,
  track_id    TEXT NOT NULL REFERENCES track(id) ON DELETE CASCADE,
  state       TEXT NOT NULL CHECK (state IN ('queued','running','done','failed','cancelled')),
  bytes_total INTEGER,
  bytes_done  INTEGER NOT NULL DEFAULT 0,
  path        TEXT,
  error_code  TEXT,
  created_at  INTEGER NOT NULL,
  updated_at  INTEGER NOT NULL
);
```

That is the **13 tables**: `track`, `artwork`, `source`, `folder`, `playlist`, `playlist_track`, `queue`, `queue_item`, `lyric`, `play_stat`, `setting`, `catalogue_health`, `download`.

### 3.1 Full-text search

```sql
CREATE VIRTUAL TABLE track_fts USING fts5(
  title_norm, artist_norm, album_norm,
  content='track', content_rowid='rowid',
  tokenize='unicode61 remove_diacritics 2'
);
```

`remove_diacritics 2` handles harakat: it makes "مكتبة" match "مَكْتَبَة" without the user typing the marks. **It does not fold the alef forms (أ إ آ ا), teh marbuta (ة/ه) or yeh (ي/ى)** — so the index is built over the normalised columns, not the display columns. `core:data` computes `title_norm`/`artist_norm`/`album_norm` with a pure function in `core:model` (shared with the web client) on every insert and update; the triggers only copy the stored values into the index. `setting.norm_version` records the normaliser version, and a version bump ships a migration that reindexes every row.

Three triggers (`AFTER INSERT`, `AFTER UPDATE`, `AFTER DELETE` on `track`) keep the index in sync, and the index is verified by content, not by counting rows (§4, INV-D6).

### 3.2 Indexes

```sql
CREATE INDEX idx_track_artist      ON track(artist);
CREATE INDEX idx_track_album       ON track(album);
CREATE INDEX idx_track_folder      ON track(folder_id);
CREATE INDEX idx_track_source      ON track(source_id);
CREATE INDEX idx_track_added       ON track(added_at);
CREATE INDEX idx_track_origin      ON track(origin, missing);
CREATE INDEX idx_playlist_track_p  ON playlist_track(playlist_id, position);
CREATE INDEX idx_playlist_track_t  ON playlist_track(track_id);
CREATE INDEX idx_queue_item_q      ON queue_item(queue_id, position);
CREATE INDEX idx_queue_item_shuf   ON queue_item(queue_id, shuffle_position);
CREATE INDEX idx_download_state    ON download(state);
CREATE UNIQUE INDEX idx_folder_path ON folder(path);
CREATE UNIQUE INDEX idx_artwork_hash ON artwork(hash);
```

No unique index on `position`. Reordering a playlist or a queue is a transaction that rewrites the affected positions; a unique constraint would force a temporary negative range or a deferred check, and SQLite's deferred constraints are not available to SQLDelight in a portable way. The invariant is maintained by the repository inside one transaction (§4, INV-D3), and tested.

---

## 4. Invariants

| # | Invariant | Enforced by | Tested by |
|---|---|---|---|
| **INV-D1** | No track without an existing `folder_id` (or null) and `artwork_id` (or null) | Foreign keys, `PRAGMA foreign_keys = ON` | FK test suite |
| **INV-D2** | `origin` and `source_id` agree; `local_uri` present for local tracks | `CHECK` | Constraint test (attempts both invalid shapes) |
| **INV-D3** | **Positions** in `playlist_track` and `queue_item` are unique and dense from 0 within their parent — the same **track** may appear more than once in a queue or playlist, which is intended (the queue is a play order, not a set). **Not enforceable by a schema constraint** (a unique index would need a temporary negative range during a reorder) | Repository transaction, one per reorder | Property test over 1,000 random reorder sequences, **each followed by a density query** (`count(*) = max−min+1` and `min = 0`), plus a test that queues the same track twice and expects two entries with distinct positions |
| **INV-D4** | Exactly one row in `queue` | `CHECK (id = 1)` | Schema test |
| **INV-D5** | A source with tracks cannot be deleted | `ON DELETE RESTRICT` | Test expects a foreign-key error, then asserts the library count is unchanged |
| **INV-D6** | The search index matches the table **in content**, not merely in row count | Triggers keep it in sync | Two checks after every fixture load: FTS5 `integrity-check` against the external content table, and a token probe — 20 known tracks searched by a distinctive word must each return their own row. A row count alone proves nothing and is not used |
| **INV-D7** | Deleting a playlist deletes its entries, not its tracks | `ON DELETE CASCADE` on `playlist_track` only | Test |
| **INV-D8** | Deleting a track deletes its queue entries, lyric, stats and downloads | Cascades | Test |
| **INV-D9** | `_ms` columns are durations or positions; `_at` columns are epoch-millisecond timestamps; no column holds seconds | Naming rule + a schema lint over the generated schema | `checkUnits` in CI |

**Deliberately not cascaded:** `track.folder_id` is `SET NULL` rather than `CASCADE`. Removing a folder from the scan list must not delete the user's tracks; it marks them unreachable and the UI shows them as missing (FR-08).

---

## 5. The web projection

IndexedDB has no joins, no foreign keys and no transactions across stores in the way SQLite does. The web client therefore keeps the same 13 logical tables as object stores with the same field names, and enforces the invariants in code:

- Referential checks (INV-D1, D5, D7, D8) are done in the repository layer inside one IndexedDB transaction, because IndexedDB has no foreign keys. **This is the web's one duplicated rule set, and it is the most dangerous kind of duplication**, so it is governed by a contract suite rather than by good intentions: one specification document (the invariant table in §4), two implementations (SQL constraints on native, transaction checks on web), and one test file per invariant that runs twice — once against SQLite in the JVM, once against IndexedDB in node — with the same fixtures and the same expected outcomes. A new invariant is not "done" until both runs exist. The suite is the only thing standing between the web client and silent referential drift, so it is a P2 exit item, not a P7 one.
- Position density (INV-D3) is enforced by rewriting the affected store records in a single transaction.
- Search runs over an in-memory index built at load; at the library sizes a browser tab can hold, this is measured, not assumed (see `TESTING_STRATEGY.md` §4).
- The store set moves from IndexedDB version 3 to version 4 in P7, with an upgrade function that creates the missing stores and leaves existing data untouched.

---

## 6. Export, import and reconciliation

The old application cannot be read directly by the new one (INV-8). P3 builds a bridge:

**What the old app already writes — and nothing in it changes:**
- one JSON document with `app: 'venx'` and `version: 1`, capped at 8 MB by its own validator (`js/backup.js`);
- `tracks[]` keyed by `key` (the file handle), carrying title, artist, album, album artist, genre, composer, track and disc number, year, play count, loudness and a favourite flag;
- `settings` with closed enum sets (theme, accent, layout, language, seek style, sort) and two booleans;
- `playlists[]` with a name and an ordered list of track keys.

**Where P1 stops and P3 starts.** P1 builds the **reader**: parse that document, validate every field against its bounds, and report what it *would* do — counts, unmatched keys, playlists it could rebuild — **with nothing written**. P3 builds the **importer**: matching against a real library, the dry run, the transactional commit, the merge policy and the M3U path. P1-C6 is the reader; AC-37 is the importer. They share the format, not the work.

**Import (new app):**
1. Validate the document: `app` and `version` known, every field within its bounds, the 8 MB cap enforced.
2. Match tracks by `(path, duration_ms)` first, then by `(title, artist, album, duration_ms ± 1000)`. **Unverified:** the backup's `key` is the old app's own track handle, and whether it resolves to a path the new app can read on a real device has not been checked (R-06). The metadata fallback exists for exactly that case, and the reconciliation report counts which path matched.
3. Insert unmatched tracks as catalogue-origin? **No.** Unmatched entries are reported, never invented. The report lists them.
4. Write playlists with duplicate entries preserved (DB-1 makes this possible).
5. Write settings that still exist; unknown keys are kept in `setting` under a `legacy.` prefix rather than dropped.
6. Produce a reconciliation report whose buckets are **mutually exclusive and exhaustive**: every exported entry lands in exactly one of `restored` (matched by path and duration, metadata identical), `merged` (matched by metadata within the duration tolerance, library values kept), `unmatched` (no candidate in the library), `rejected` (failed validation). The report asserts `restored + merged + unmatched + rejected = entries_total`, and prints both totals.

**Dry run first.** The import runs against a copy, prints the report, and only then commits. A failed import leaves the database untouched (single transaction).

**Rollback:** the old app (`com.venx.music`) stays installed beside the new one (`com.venx.player`) until the user confirms the new library. That is the real rollback, and it is why P3 does not delete anything.

---

## 7. Backup and restore

- `setting` and library metadata can be exported to a single file (FR-41) and restored (FR-42).
- Audio files are never included: the backup is metadata, not media.
- Restore is additive by default (merge), with an explicit replace option that requires a typed confirmation.
- The backup carries a schema version; a backup from a newer schema is refused with a clear message rather than half-read.

---

## 8. Migration policy

1. Every schema change increments the SQLDelight version and ships a `.sqm` migration.
2. Migrations are forward-only and are tested against a fixture of the previous version (a real database file, checked in as a test asset).
3. A migration runs inside a transaction; failure rolls back and the app reports it (never silently recreates the database).
4. No destructive migration is allowed without a documented entry in `DECISIONS_LOG.md`.
5. The current application's IndexedDB version 3 data is not migrated by the native app. It is exported (P3) and imported (§6).

---

## 9. Performance expectations

Measured, not assumed, at 10,000 tracks (NFR-02, NFR-03 own the thresholds; this section owns the plan):

| Operation | Index used | Fixture |
|---|---|---|
| Library list, sorted by artist | `idx_track_artist` | 10,000 tracks, 800 artists |
| Search "مكتب" | `track_fts` | same, with Arabic titles |
| Playlist open | `idx_playlist_track_p` | 200 playlists, 50 entries each |
| Queue restore | `queue` + `idx_queue_item_q` | 500-entry queue |
| Import 10,000 tracks | batch inserts in one transaction | generated files with real durations |

If any of these misses its NFR at P6, the plan is an index change or a projection table, not a rewrite.

---

## 10. Open questions in this document

| Question | Why it is open | Settles at |
|---|---|---|
| Does the reference device's SQLite build support FTS5? | Android 8.0+ ships SQLite with FTS5 enabled, but this has not been checked on the actual device | P0, on device |
| Should `play_stat` survive a library clear? | Product question, not technical | Ahmed, at review |
| Is a 500-entry queue the right cap? | Performance guard vs. user expectation | P5 measurement |

None of these blocks P0.
