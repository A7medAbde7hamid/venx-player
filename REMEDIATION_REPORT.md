# Remediation report

Baseline: 0.2.263 / `85c6872`. Final: 0.2.270 / versionCode 279. Every status below is
about the shipped artifact, not about a plan. "Device verification required" means the code
is in the APK and the desk-level evidence exists, but the behaviour can only be confirmed on
a phone.

| Finding ID | Severity | Original problem | Implemented fix | Tests | Final status |
|---|---|---|---|---|---|
| VX-032 | P1 | A plugin call that hangs hangs for ever: the process now survives a throw, so the tail's `extendTail` await never finished and the tail stopped silently | Every call in the **tail path** goes through one deadline (`answer`/`handOff` in js/continuation.js): the seed, the load, the first tail, each extension and the top-up. Expiry is a refusal, the page takes the rows back, and a late success cannot move ownership. The queue-edit calls are not covered - see VX-050 | `handoff.test.mjs`: never-answers, late-success, refused-first-batch | FIXED AND VERIFIED (tail path) |
| VX-033 | P1 | A partial tail was reported as success: only the first answer was read, so a batch that failed halfway still left the phone as owner | The count decides (`tailVerdict`), reported with landed and expected, and the cursor advances by exactly what landed before ownership returns | `handoff.test.mjs`: fails-halfway asserts 800/880 landed and state page | FIXED AND VERIFIED |
| VX-043 (N4) | P1 | `setTail` returned void and the plugin answered `ok:true` with a count even when the store refused the rows | `setTail` returns boolean; the plugin reports `stale`, `service` or `page-owns` and a count of zero | `handoff.test.mjs` refused-first-batch; TailStore page-owned tests | FIXED AND VERIFIED |
| VX-044 (N5) | P1 | Nothing cleared the tail when a full playlist replaced the timeline, so stale rows were appended again at the end of the queue | The full-queue push marks its generation authoritative and clears the waiting rows; a late tail is accepted as nothing to do; the mark is set after the rows land and cleared on failure | TailStoreTest: authoritative, late tail, failed append releases the mark | FIXED - DEVICE VERIFICATION REQUIRED |
| VX-034 | P2 | `appendFromTail` swallowed every failure, so a tail that could not be appended left no trace | The catch records `tail-append` in Device check | source + artifact check of the packaged class | FIXED AND VERIFIED |
| VX-035 | P2 | A repeat change never re-handed the tail, so repeat-all wrapped at the seed window | `cycleRepeat` calls `rehandOrder` after the mode lands | source; the re-hand path is covered by the TailStore replace tests | FIXED - DEVICE VERIFICATION REQUIRED |
| VX-036 | P2 | An empty re-hand cleared the waiting rows when the playing row was not found in the new order | `rehandOrder` returns without a call when the identity lookup misses | source; TailStore replace test covers the accepted path | FIXED AND VERIFIED |
| VX-037 | P3 | A failed player build left a live service with no player and a dead notification | Three attempts with a teardown between them, then `stopSelf()`; `playerState` printed in Device check | source; the state machine is exercised only on a device | FIXED - DEVICE VERIFICATION REQUIRED |
| VX-040 (N1) | P2 | `describe()` read the player from the plugin thread, the read that crashed Device check before | Cached volatile fields only; the rule is written at the field block | source; Device check prints the string | FIXED AND VERIFIED |
| VX-041 (N2) | P3 | `snapshot()` touched the player before its null check, recording an NPE per call | Null check first; ring pollution only, as re-scoped | source | FIXED AND VERIFIED |
| VX-042 (N3) | P2 | The shade-buttons line was written on every play, pause and track change, evicting the crash line from the 40-line ring | Written only when the row it describes changes | source | FIXED AND VERIFIED |
| VX-045 (N6) | P3 | `TailStore` never freed the consumed prefix; a large queue stayed in memory for the session | The consumed prefix is dropped once 256 rows have been consumed, which caps what is held rather than freeing everything at the end | TailStoreTest trim: at 0.2.263 all 600 rows were still held after the whole tail was consumed; with the trim the end state is 256 and the peak during that run is 340, because the prefix is dropped every 256 consumed rows rather than continuously | FIXED AND VERIFIED |
| VX-046 (N7, N12) | P3 | Listener flags were booleans, so a restarted service never re-attached, and the closure captured the old player | One instance field per listener, compared against the player instance | source | FIXED - DEVICE VERIFICATION REQUIRED |
| VX-047 (N8) | P3 | The MediaController was never released, holding the connection and the service for the process lifetime | Released, with its future cancelled, in `handleOnDestroy` | source | FIXED AND VERIFIED |
| VX-048 (N9) | P4 | The sleep-timer runnable kept a destroyed service reachable | Callback removed on destroy; the preference stays so onCreate re-arms | source | FIXED AND VERIFIED |
| VX-049 (N10) | P4 | `advertisedCommands` and `playerCommands()` were dead since the connect change | Removed | compile | FIXED AND VERIFIED |
| AX-01 | P3 | Porcelain muted text was 4.49:1 on its card, below AA, and was defined twice | `#6f6859` in both places: 4.77:1 on the card, 5.21:1 raised | measured with the WCAG formula in the same run | FIXED AND VERIFIED |
| AX-02 | P3 | No systematic label audit of the controls | `tools/a11y-audit.mjs` scans every module and the page for an icon-only button with no name; four found, all named at runtime. The TalkBack pass needs the phone, in both languages | the tool itself | FIXED - HARDWARE VERIFICATION REQUIRED |
| AX-03 | P3 | Two inputs had no label and no id | The equaliser sliders carry an `aria-label` per band; the duplicate radio is inside a `<label>` and already had an implicit name | i18n key test; source | FIXED AND VERIFIED |
| UX-01 | P3 | A second toast cancelled a pending undo, and a second offer replaced a live one | The rule lives in js/toastqueue.js: plain messages wait behind an offer, offers wait behind offers, backlog bounded | toastqueue.test.mjs, five tests | FIXED AND VERIFIED |
| VX-038 | P4 | A first launch whose database would not open read English although the app defaults to Arabic | A pre-boot script sets lang and dir from the stored choice or Arabic; boot uses the same default | source; the blocked-database harness path | FIXED AND VERIFIED |
| VX-039 | P4 | The 4x1 widget row extended 1dp below the card | Row height derived from the space it has: 28dp with a 1dp bottom margin | generator geometry check + packaged layouts | FIXED AND VERIFIED |
| DAT-01 | P4 | A volume that was not mounted was treated as absent, so an SD card that was out marked its tracks deleted | Three answers from `exists`: present, absent, unknown-because-not-mounted; a named volume that cannot be found answers unknown | source; the page only marks on an explicit absent | FIXED - DEVICE VERIFICATION REQUIRED |
| DAT-02 | P4 | One settings blob; a corrupt write lost every preference silently | Checksum on the row, previous good copy beside it, recovery and a Device check line, old rows still read | settingsguard.test.mjs, five tests | FIXED AND VERIFIED |
| I18N-01 | P4 | `diagHelp2` was an empty string defined only in English | Removed | i18n key test | FIXED AND VERIFIED |
| I18N-02 | P4 | 160 keys appear unused | `tools/i18n-unused.mjs` reports 111 after allowing for dynamic prefixes; the boot sentences are read through a local `say()`, so a static search over-reports | the tool | NOT APPLICABLE - WITH EVIDENCE (deleting on a static search would remove live strings) |
| PKG-01 | P3 | 2.07 MB of launcher icons across 16 files | Five store-listing images no code references (1.7 MB) excluded from the packaged assets and kept in the repository. No other icon binary changed: the whole drop is those five files | packaged asset count by name in the artifact, 16 -> 11 icons, APK 11,058,766 -> 9,182,537 bytes | FIXED AND VERIFIED |
| PKG-02 | P3 | 2,016 library resource files | Not attempted: closing it means R8 or resource stripping, which can break the reflection-based plugin path invisibly | measurement only | NOT FIXED |
| PKG-03 | P4 | The web layer ships unminified | BLOCKED: there is no bundler or minifier in this tree or in `node_modules`, and a bundle step would have to be verified against dynamic imports, the debug namespace and both languages end to end | — | BLOCKED |
| PRF-01 | P3 | A library refresh runs three passes over MediaStore | Not changed: the cost needs a library on a phone and the same run twice, and this environment has neither | — | NOT FIXED |
| PRF-02 | P3 | The tail costs one bridge call per 400 rows, sequentially | Measured, not changed: the batches must arrive in order for the cursor accounting to be right. `tools/measure-prf.mjs` puts a 20,000-row queue at 50 calls and 1507ms sequentially, 392ms pipelined, at a simulated 30ms round trip | the measurement script | NOT FIXED |
| PRF-03 | P4 | DOMContentLoaded was 411-439 ms at 0.2.250/0.2.255 | Measured on this build in headless Chrome, served locally, one cold load: DOMInteractive 158ms, FCP 176ms, DCL 261ms. The old figure was a different machine state, so this is a number to compare against, not a regression closed | one measured run | NOT FIXED |
| SEC-02a | P3 | The session no longer narrows the advertised command set | Recorded decision: a foreign controller can observe that shuffle and speed exist and is refused when it runs them | source | NOT APPLICABLE - WITH EVIDENCE |
| SEC-03 | — | The update feed is unsigned | The installer refuses a package not signed by this app's certificate, with the reason recorded | source; the packaged class | FIXED - DEVICE VERIFICATION REQUIRED |
| SEC-04 | P4 | Library metadata and settings unencrypted | Recorded decision: there is no secret of the app's own to encrypt | — | NOT APPLICABLE - WITH EVIDENCE |
| SEC-06 | — | Device check must not print folder paths | Holds for the new crash and plugin lines: every line goes through `NativeDiag.scrub` at one door | source | FIXED AND VERIFIED |
| DEP-01 | P4 | Every dependency used a caret range | Pinned to 6.2.4 | package.json | FIXED AND VERIFIED |
| DEP-02 | P4 | No licence file | NOTICE added for Capacitor, AndroidX and Media3 | — | FIXED AND VERIFIED |
| DEP-03 | P4 | No advisory check | `tools/dependency-check.mjs` records versions and exits non-zero saying NOT CHECKED when `npm audit` cannot run, which is the case here | the tool | BLOCKED |
| VX-050 | P2 | `insertNext`, `addToQueue`, `removeFromQueue` awaited their bridge call with no deadline, and the failure path called `pushQueueToPlayer`, also unbounded | All three now go through the tail path's deadline (2.5s); `pushQueueToPlayer` is bounded and, when the answer never comes, makes one replacement push 1.5s later so a late insert cannot leave its row in the timeline twice | `failpolicy` tests cover the failure rule; the deadlines are the same helper the tail tests exercise | FIXED - HARDWARE VERIFICATION REQUIRED |
| DE-01..DE-26 | P4 | Exported names nothing references | `tools/unused-exports.mjs` checks every module, the tests and the page; 75 names are unreferenced, but the app exposes a debug namespace and builds keys at runtime, so a static search is not proof | the tool | NOT APPLICABLE - WITH EVIDENCE |
| TST-01 | P3 | 29 of 40 modules had no fixture | 12 new page-side tests this cycle (58 total) covering the queue path, the toast rule and settings integrity | the suite | NOT FIXED |
| TST-02 | P4 | The JVM tests were counted, not executed, in the audit environment | Executed here: 42 tests, 0 failures, on every build of this cycle | gradle output | FIXED AND VERIFIED |
| TST-03 | P4 | No instrumentation or UI tests | BLOCKED: they need a device or an emulator, neither of which exists here; nothing was added that cannot be run | — | BLOCKED |

## What is left open, and why

PRF-01, PRF-02 and PRF-03 are performance findings that need a phone and the same machine
state twice. Reporting a number from a different machine would be worse than reporting none.

PKG-02 and PKG-03 are build-configuration decisions with a real chance of breaking something
invisible at runtime; they are recorded with the measurement rather than guessed at.

TST-03 needs hardware. AX-02 needs a screen reader on the phone.
