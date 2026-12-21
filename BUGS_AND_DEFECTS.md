# Bugs and defects

The ledger from the audit of 0.2.263, with the state of each finding in 0.2.270. The
authoritative table, including severity, fix, tests and status, is `REMEDIATION_REPORT.md`;
this file records the ones that are still open and why, so nothing disappears into a green
summary.

## Closed in this cycle

VX-032 (tail path only), VX-033, VX-034, VX-035, VX-036, VX-037, VX-038, VX-039, VX-040,
VX-041, VX-042, VX-043, VX-044, VX-045, VX-046, VX-047, VX-048, VX-049, AX-01, AX-03, UX-01,
DAT-01, DAT-02, I18N-01, PKG-01, SEC-03, DEP-01, DEP-02.

Six of those are closed at the desk and need a phone before they are called done: VX-044
(the queue must not grow duplicates), VX-035 (a repeat change re-hands the tail), VX-037 (a
failed player build), VX-046 (a restarted service re-attaches its listener), DAT-01 (an
unmounted card is not deleted music) and SEC-03 (a package with a foreign signer is
refused). They are listed in `HARDWARE_TEST_PLAN.md`.

## Still open

| ID | What it is | Why it is still open |
|---|---|---|
| VX-050 | `insertNext`, `addToQueue` and `removeFromQueue` await their bridge call with no deadline, and their failure path calls `pushQueueToPlayer` unbounded, so a call that never answers leaves the action stuck while the screen already shows the new order | Not fixed in this cycle; it is the same deadline treatment as the tail path, applied to three calls |
| PRF-01 | A library refresh runs three passes over MediaStore | The cost is device-side. Measuring it here would produce a number from a different machine, which is worse than no number |
| PRF-02 | The tail costs one bridge call per 400 rows, sequentially | The order is what makes the cursor accounting correct; changing it needs a device measurement first |
| PRF-03 | DOMContentLoaded regressed from ~150 ms to ~420 ms between 0.2.219 and 0.2.255 | Not re-measured in this environment |
| PKG-02 | 2,016 library resource files | Needs R8 or resource stripping, which can break the reflection-based plugin path invisibly. A design decision, not a line |
| PKG-03 | The web layer ships unminified | A bundle step has to be verified against dynamic imports, the debug namespace and both languages end to end |
| TST-03 | No instrumentation or UI tests | Needs a device or an emulator |
| AX-02 | No screen-reader pass | Needs TalkBack on the phone, in both languages |
| DEP-03 | No advisory check has run | `npm audit` needs a network; `tools/dependency-check.mjs` exits non-zero saying so rather than passing |
| I18N-02 | Keys that look unused | A static search cannot see the boot sentences read through `say()` or keys built at runtime; deleting on that evidence would remove live strings |
| DE-01..26 | Exports nothing names | Same reason: `window.__venx` exposes the library at runtime, so absence from a static search is not absence |

## Recorded decisions

- **SEC-02a:** a foreign controller can observe that the shuffle and speed commands exist,
  and is refused when it runs them. The alternative was a connection media3 rejects, which
  closed the process.
- **SEC-04:** library metadata and settings are stored unencrypted in the app's own
  sandbox. There is no secret of the app's own to encrypt.
