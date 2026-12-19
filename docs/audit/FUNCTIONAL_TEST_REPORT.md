# Tests

## Existing
- `tools/verify/*.mjs` - browser-side checks (layout, i18n, duplicates, library
  rows, lyrics page, scroll, motion, smoke, others).
- `tools/fixtures/*.test.mjs` - backup and i18n unit tests.
- `tools/fixtures/WifiTransferPolicyTest.java` - Wi-Fi parsing and limits.

## Added by this audit
- `tools/verify/accent-migration.mjs` - drives the real app in Chrome: seeds an
  install that saved a fixed blue under the old model, reloads, checks the
  accent migrated to the cover; then picks blue and checks it survives.

## Run on 2026-12-19
| Suite | Result |
| --- | --- |
| `tools/verify/accent-migration.mjs` | 3/3 ok |
| `tools/fixtures/i18n.test.mjs` | 486 Arabic, 486 English, 0 wrong |
| `tools/fixtures/backup.test.mjs` | 9/9 ok |
| Settings layout at 360px (puppeteer, real screen) | 38 boxes, 0 overlaps, no "undefined" |

## A tooling correction
The app does boot in a browser. An earlier note said the module entry never runs
in headless Chrome; that was wrong, and the cause was the harness: Chrome's
`--virtual-time-budget` fast-forwards timers while IndexedDB callbacks do not
complete in virtual time, so the first render never happens and the page looks
blank. With puppeteer and real time the app renders onboarding, library and
Settings normally. Screenshots taken with `--virtual-time-budget` on this app
are unreliable.
