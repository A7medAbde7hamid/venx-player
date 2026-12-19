# Remediation log

Nothing is pushed or deployed.

## 0.2.121 (shipped before the audit)
- `js/main.js` - one-time accent migration (`accentModel: 2`, `accent: 'art'`).
- `js/views.js` - accent row rebuilt; seek label looked up in the style table.
- `js/i18n.js` - `accentArt`, `accentTheme`, `accentFixed`.
- `css/familiar.css` - accent grid, cover row, mini-player button and theme tile
  take the accent.
- `js/seekstyles.js`, `js/seek.js`, `css/seek.css` - eight distinct styles.

## After 0.2.121, committed, not yet built
- `js/i18n.js`, `js/views.js` - "Seven shapes" replaced by a count from the
  style table (`seekHint` takes `{n}`).

## 0.2.122
- `js/db.js` - `SCHEMA_VERSION`, `recordSchemaVersion()`, `newerLibraryVersion()`.
- `js/main.js` - refuse to run on a library written by a newer build, and record
  the schema version on every clean boot. Nothing is deleted or migrated.
- `js/views.js` - Wi-Fi transfer warns once when the network is not private
  (open Wi-Fi or a VPN), then starts on the next press; never blocks.
- `js/native.js` - `wifiPrivacy()` bridge.
- `android/.../VenxMediaPlugin.java` - `wifiPrivacy` plugin method.
- `AndroidManifest.xml` - `ACCESS_WIFI_STATE` (normal permission, no prompt);
  the VIEW filter now accepts `content:` audio only, not `file:`.
- `js/i18n.js` - three new keys; also removed seven English Wi-Fi strings that
  sat inside the Arabic table and were overriding the Arabic wording on the
  transfer sheet (pre-existing bug, invisible until the i18n test ran).
- `css/familiar.css` - `.wifi-warn`.
- `tools/verify/accent-migration.mjs` - new test.

## 0.2.123
Ahmed removed two seek styles ("امسحهم مش عايزهم").
- `js/seekstyles.js` - `dial` and `bigtime` removed from `STYLES` and their
  markup and paint cases deleted; header comment corrected.
- `js/seek.js` - header comment: six styles.
- `css/seek.css` - the dead `.sk-dial*` and `.sk-bigtime*` rules removed.
- `js/i18n.js` - dead style labels removed (seekRuler, seekLens, seekGrip,
  seekSplit, seekBubble, seekGhost, seekDial, seekEdge, seekPlayring, seekSide).
- Saved styles fall back to `bar` automatically: `seekUI.mount()` already ran
  `isStyle(s.seek) ? s.seek : 'bar'`, so an install saved on dial or bigtime
  opens on bar, and the stored value is rewritten to bar on mount so what is
  saved matches what is on screen. Verified by driving the app: seeding dial and
  bigtime both land on `seek-host is-bar`, the settings label resolves to Bar,
  and no page errors fire.
