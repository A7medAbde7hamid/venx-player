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
