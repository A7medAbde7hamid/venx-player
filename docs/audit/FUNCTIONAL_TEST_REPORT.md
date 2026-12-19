# Tests

## Existing
- `tools/verify/*.mjs` - 19 browser-side checks (layout, i18n, duplicates,
  library rows, lyrics page, scroll, motion, smoke, others).
- `tools/fixtures/*.test.mjs` - backup and i18n unit tests.
- `tools/fixtures/WifiTransferPolicyTest.java` - Wi-Fi parsing and limits.

## Run for this audit
| Suite | Result |
| --- | --- |
| pending | |

## Gaps
- No test starts the app shell itself (B9).
- No test covers the accent migration on an existing install.
- Nothing covers the Android layer beyond the Wi-Fi policy.
