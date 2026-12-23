# VENX 2.0 — UI/UX SPEC

**Document 6 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: tokens, components, screens, states, platform adaptation, design-to-requirement map. Cites `FINAL_SRS.md` for requirements and `FINAL_ARCHITECTURE.md` §11 for the token pipeline.

---

## 1. Principles

1. **The library is the interface.** The first screen is what you own, not what we sell.
2. **One accent, used sparingly.** Gold `#C9A227` marks the current thing and nothing else.
3. **Type carries the hierarchy.** A serif display face for titles, a tight sans for the interface, and no decoration standing in for structure.
4. **Every state is designed.** Empty, loading, error, missing, offline: each has a screen, not a fallback.
5. **Nothing moves without a reason.** Motion is 120–260 ms and can be turned off at the system level.

---

## 2. Tokens

`tokens.json` is the single source; `core:design/VenxTokens.kt` and `web/tokens.css` are generated from it. No colour, radius, duration or size may be written anywhere else (INV-5, `checkTokens`).

### 2.1 Colour

| Role | Ink (dark) | Porcelain (light) | Use |
|---|---|---|---|
| `bg` | `#0E0E12` | `#F2EEE5` | Window background |
| `bg-deep` | `#08080B` | `#E8E2D4` | Behind sheets, scrim |
| `surface` | `#15151B` | `#FFFFFF` | Cards, rows, player bar |
| `surface-2` | `#1C1C24` | `#F8F5EE` | Raised, selected |
| `surface-3` | `#24242E` | `#EFEAE0` | Pressed, dividers over surface |
| `line` | `rgba(242,238,229,0.09)` | `rgba(20,18,14,0.10)` | Hairline borders |
| `line-strong` | `rgba(242,238,229,0.16)` | `rgba(20,18,14,0.18)` | Focus rings, separators |
| `text` | `#F2EEE5` | `#14120E` | Primary text |
| `text-muted` | `#A9A396` | `#5E574A` | Secondary |
| `text-faint` | `#6F6859` | `#7A7264` | Tertiary, disabled labels |
| `accent` | `#C9A227` | `#C9A227` | Current track, primary action |
| `on-accent` | `#0E0E12` | `#0E0E12` | Text on accent |
| `state.ok` | `#6FBF73` | `#6FBF73` | Source healthy, import success |
| `state.warn` | `#E0A33A` | `#E0A33A` | Degraded source, missing file |
| `state.danger` | `#D8624B` | `#D8624B` | Failure, destructive action |
| `state.info` | `#6E9BD1` | `#6E9BD1` | Neutral notice |

**The three themes that ship in v1 are Ink, Porcelain and AMOLED.** AMOLED is defined in `tokens.json` as a true-black variant of Ink with the surface washes removed; its values live there and are not duplicated here. **Three themes, not five:** Dune and Tide exist in the design file as targets and are deferred to P8 by decision D-04. A build that shows five theme swatches is showing a promise it does not keep.

Contrast: body text on background is ≥ 12:1 in all three themes; `text-muted` on `surface` is ≥ 4.5:1; `text-faint` is only used for non-essential labels and is checked separately (NFR-08).

### 2.2 Type

| Token | Size / line / tracking | Weight | Family | Use |
|---|---|---|---|---|
| `display-xl` | 44 / 1.04 / −0.02em | 400 | Instrument Serif | Album title on Now Playing |
| `display-l` | 34 / 1.08 / −0.02em | 400 | Instrument Serif | Screen titles |
| `display-m` | 26 / 1.15 / −0.01em | 400 | Instrument Serif | Section headers |
| `title` | 18 / 1.3 / 0 | 600 | Inter Tight | Row titles, card titles |
| `body` | 15 / 1.45 / 0 | 400 | Inter Tight | Body |
| `body-strong` | 15 / 1.45 / 0 | 600 | Inter Tight | Emphasis |
| `caption` | 13 / 1.35 / 0 | 400 | Inter Tight | Metadata |
| `micro` | 11 / 1.2 / 0.06em, uppercase | 600 | Inter Tight | Labels, source badges |
| `arabic-body` | 16 / 1.65 / 0 | 400 | Inter Tight | Arabic body text |

Arabic uses `arabic-body` instead of `body`: the taller line height is not a preference, it is what Arabic diacritics and descenders need to avoid clipping. Numerals are tabular everywhere (`font-variant-numeric: tabular-nums`), so durations do not jitter while playing.

### 2.3 Space, radius, motion

- Space scale: 0, 4, 8, 12, 16, 20, 24, 32, 40, 48, 64, 80.
- Radius: `sm` 8, `md` 12, `lg` 18, `xl` 26, `pill` 999, `art` 10.
- Border: hairline 1 px, focus ring 2 px.
- Motion: 120 ms for state changes, 200 ms for sheet transitions, 260 ms for the player expanding. All of it collapses to 0 ms when the system's reduce-motion setting is on.

---

## 3. Components

| Component | States | Notes |
|---|---|---|
| `TrackRow` | default, current, playing, missing, selected | Title + artist/duration; `micro` source badge for catalogue items |
| `AlbumCard` | default, pressed, current | Artwork with `art` radius, title, year |
| `ArtistRow` | default, pressed | Monogram fallback when no image |
| `PlayerBar` | collapsed, expanded, buffering, error | Collapsed on every screen; expands to Now Playing |
| `SeekLine` | idle, dragging, buffering | The default surface (see §5) |
| `SeekRing` | idle, dragging | Used on Now Playing for albums with artwork |
| `SeekArc` | idle, dragging | Used in compact and desktop layouts |
| `TransportControls` | idle, playing, disabled (no track) | 48 dp targets minimum |
| `QueueSheet` | populated, empty, dragging | Reorder by long-press drag with a 200 ms hold |
| `SourceBadge` | ok, degraded, failing, disabled, needs-key | Colour plus a text label: never colour alone |
| `CatalogueRow` | idle, previewing, downloading, downloaded, failed | Shows source and licence |
| `DownloadProgress` | queued, running, done, failed, cancelled | Percentage plus a cancel action |
| `EmptyState` | — | Icon, one sentence, one action |
| `ErrorState` | retryable, terminal | Code in `micro`, sentence in `body`, one action |
| `ScanProgress` | running, cancelled, complete with skips | Counts, not a spinner |
| `SearchField` | idle, focused, with query, no results | Debounce 250 ms |
| `ThemeSwatch` | Ink, Porcelain, AMOLED | Three swatches only |
| `LanguageToggle` | Arabic, English | Shows the layout direction that will apply |
| `ConfirmDialog` | default, destructive | Destructive actions state what is *not* deleted |
| `Toast` | info, warn, error | Never the only record of a failure: also in diagnostics |

---

## 4. Screens

Sixteen screens exist as designs and as rendered images. Nine are phone, four are desktop, three are web.

| # | Screen | Platform | Purpose | Requirements | States designed |
|---|---|---|---|---|---|
| S1 | Library | Phone | The owned collection, sortable and searchable | FR-01…FR-05 | populated, empty, scanning, missing present |
| S2 | Now Playing | Phone | Current track, seek, transport, queue access | FR-11…FR-14, FR-27 | playing, paused, buffering, error |
| S3 | Lyrics | Phone | Timed lyrics with offset control | FR-29…FR-31 | with lyrics, plain lyrics, none |
| S4 | Queue | Phone | Reorder, remove, jump | FR-15, FR-16 | populated, empty |
| S5 | Search | Phone | Local search plus catalogue search | FR-05, FR-32…FR-34b | local results, catalogue loading, per-source failure |
| S6 | Sources | Phone | The eight sources with their status, health, enable/disable, and a key field for Jamendo and Pixabay | FR-34b, FR-38 | all ok, one failing, one disabled, one needs-key |
| S7 | Settings | Phone | Theme, language, storage, diagnostics, about | FR-26, FR-44…FR-47 | default, storage view |
| S8 | Onboarding | Phone | Permission and first folder | FR-01, SR-02 | first run, permission denied |
| S9 | States | Phone | The state library itself: empty, error, offline, import report | all | — |
| D1 | Library, three-pane | Desktop | Sidebar, list, detail at once | FR-48 | populated, empty |
| D2 | Lyrics dock | Desktop | Lyrics beside the library | FR-29, FR-30 | with lyrics, none |
| D3 | Queue and downloads drawer | Desktop | Queue plus download progress | FR-15, FR-35 | populated, downloading, failed |
| D4 | Command palette | Desktop | Keyboard-first navigation | FR-51 | idle, results |
| W1 | Desktop browser | Web | The web client at desktop width | FR-49 | populated, empty |
| W2 | Tablet | Web | The web client at tablet width | FR-49 | populated |
| W3 | Phone browser | Web | The web client at phone width | FR-49 | populated, empty |

**Design files:** `VENX_NEW_VERSION_PLANNING/design/mobile.html`, `desktop.html`, `web.html` (editable), with rendered images `mobile-01…09.jpg`, `desktop-01…04.jpg`, `web-01…03.jpg`, and the bound book `VENX_DESIGN_BOOK.pdf`.

**What the designs do not show:** the swatch row was drawn when all five were planned. The shipped spec is three (§2.1). The design is a target; the build follows this document.

---

## 5. Seek surfaces

Three in v1 (FR-27). Each is a real interaction, not a skin.

| Surface | Interaction | Accessibility | Where |
|---|---|---|---|
| **Line** | Tap to seek, drag to scrub with a 1 s precision; the time bubble follows the thumb | Exposed as a slider with a value in seconds; hardware volume-style keys seek in 5 s steps | Every screen with a player |
| **Ring** | The artwork's outer ring; drag clockwise to advance, counter-clockwise to rewind; snapping at chapter-free intervals of 5 s | Same slider semantics; the ring is a visual, the accessible control is a slider | Now Playing |
| **Arc** | A quarter arc above the transport; drag along the arc | Same slider semantics | Compact and desktop layouts |

Five further surfaces (wave, tape, vinyl, bars, ribbon) are designed and deferred to P8. A build that ships eight would need eight accessibility paths and eight sets of screenshots in two languages; that is why they wait.

---

## 6. Right-to-left and Arabic

1. The whole layout mirrors: navigation, lists, progress direction, icons with direction (back, next), and the seek surfaces' direction of travel.
2. Numbers, durations and the seek position stay left-to-right inside their own fields.
3. `arabic-body` line height 1.65 applies to Arabic text only.
4. Source names in Latin script keep their own direction inside an RTL sentence (bidirectional isolation), so a name does not reorder the sentence around it.
5. Every screen is reviewed in both languages; a screen with only one language's screenshot is not signed off.

---

## 7. Accessibility

| Requirement | Rule | Check |
|---|---|---|
| Names | Every interactive control has a name (the audit found 4 unnamed) | Automated scan, must be zero |
| Contrast | Body ≥ 4.5:1, large text ≥ 3:1, in all three themes | Measured per token pair |
| Targets | ≥ 48 dp / 48 px | Automated |
| Focus | Visible 2 px ring using `line-strong`; focus order follows reading order, mirrored in RTL | Manual pass |
| Screen reader | Announcements for track change, scan progress, download completion, source failure | Manual pass on device |
| Motion | Respects reduce-motion | Manual pass |
| Text scale | 1.3× system font scale without clipping (FR-28) | Screenshot pass |

---

## 8. States matrix

Every screen must exist in these states before it counts as done. A missing state is a defect, not a nice-to-have.

| State | What it shows | Rule |
|---|---|---|
| Empty | One sentence, one action | Never a blank screen |
| Loading | Skeleton or count, never an indefinite spinner without text | Under 300 ms, show nothing |
| Error | Code, sentence, one action | Retry only when `retryable` |
| Offline | Catalogue rows marked unavailable; library unaffected | Local playback never blocks on network |
| Missing file | Row marked, skip on play | Count in the scan summary |
| Degraded source | Badge plus reason | Never rendered as "no results" |

---

## 9. Platform adaptation

Only the six differences in `FINAL_ARCHITECTURE.md` §12 are permitted. Layout adapts at three breakpoints: phone (< 600 dp, single column), tablet (600–1024 dp, list + detail), desktop (> 1024 dp, three panes). The web client mirrors the same breakpoints.

---

## 10. Design to requirement map

| Requirement | Screens | Component |
|---|---|---|
| FR-01…FR-05 | S1, S5, S8, D1, W1 | `TrackRow`, `SearchField`, `ScanProgress` |
| FR-11…FR-16 | S2, S4, D3 | `PlayerBar`, `TransportControls`, `QueueSheet` |
| FR-17 | — | No UI: a behaviour, verified by AC-17 |
| FR-18…FR-20 | — | No UI on screen: notification and system controls |
| FR-21…FR-25 | S1, S4, D1 | Playlist sheets (part of `QueueSheet` patterns) |
| FR-26…FR-28 | S7, all | `ThemeSwatch`, tokens |
| FR-29…FR-31 | S3, D2 | Lyrics view |
| FR-32…FR-38 | S5, S6 | `CatalogueRow`, `SourceBadge`, `DownloadProgress` |
| FR-39…FR-43 | S9, S7 | Import report, confirmations |
| FR-44…FR-47 | S7 | `LanguageToggle`, storage view, diagnostics |
| FR-48…FR-51 | D1…D4, W1…W3 | Command palette |

---

## 11. How the design is verified

1. **Token check** (`checkTokens`): no raw colour, spacing or duration outside `core:design`.
2. **Screenshot baselines**: every screen, in three themes, in two languages, at two font scales. A change to a token regenerates them and a human looks at the diff.
3. **Contrast measurement** per token pair, not per screenshot.
4. **Manual passes**: RTL, focus order, screen reader, reduce-motion.
5. **Visual inspection before sign-off**: the rendered screen is looked at, not assumed from the code. This package's own design images were produced by rendering the HTML and inspecting the result.

---

## 12. Known gaps in this specification

| Gap | Why | Settles at |
|---|---|---|
| No tablet-native design for Android (only the web tablet layout) | Phone and desktop were the two native targets | P4, if tablets matter |
| No dark/light contrast audit of AMOLED yet | It is a variant of Ink; the audit is per token pair and has not run | P4 |
| Command palette (D4) is designed, not specified | Its behaviour is keyboard-first and better settled once the desktop app exists | P6 |
| Onboarding copy in Arabic is drafted, not reviewed | Needs a native review | P4 |
