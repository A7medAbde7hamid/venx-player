# Functional defects

## Fixed in 0.2.121
- B1 Accent row overlapped itself at 360px: the base rule fixed every chip at
  28px tall, so names spilled into the next row. Rebuilt as a full-width cover
  row plus a 4-column swatch grid; verified at 360px.
- B2 Seek control showed "undefined": it printed the stored id instead of
  looking up the style label.
- B3 A stored fixed accent beat the cover on an existing install. One-time
  migration to `accentModel: 2` with `accent: 'art'`.
- B4 The mini-player play button drew `--btn-face` (ivory), not the accent.
- B5 Tape duplicated time labels on the track; ring sat behind the play button;
  the waveform playhead floated over the bars as a separate white line.
- B6 "Seven shapes" hardcoded while there are eight; now counted from the
  style table (committed, ships next build).

## Open
- B7 MEDIUM - no downgrade guard (see D2).
- B8 LOW - artwork store has no ceiling (see D3).
- B9 MEDIUM - the app's module entry does not boot in headless Chrome, so the
  whole UI has no automated end-to-end path. Cause to be found.
