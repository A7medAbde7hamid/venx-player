# VENX 2.0 — DEVELOPMENT ROADMAP

**Document 7 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: phase contents, entry and exit gates, estimates, dependencies, resources. The phase model itself is `MASTER_PLAN.md` §4 and is not redefined here.

---

## 1. How these estimates were made

Every phase below is built from work items with an hour range, and the hours are summed. The conversion is **one developer at about 15 hours a week**:

- **MVP (P0–P5): 352–480 hours = 24–32 weeks.**
- **All three platforms (P0–P8): 472–660 hours = 32–44 weeks.**

A full-time developer roughly halves the calendar time, not the effort: the same 472–660 hours at 35 hours a week is 14–19 weeks, and that arithmetic is only valid if the developer also has the device, the design and the answers to the open decisions on day one.

**What these estimates do not include:** new features, design changes after P4 starts, an iOS client, a server, and **review time**. Each phase gate costs 2–4 days of calendar for the build-side review and Ahmed's approval, which is roughly 3–4 weeks across nine gates; that is calendar, not effort, and it is not in the hour columns. The Arabic review (R-13) sits on the same critical path and has no fallback reviewer.

There is no exporter line because none is needed: the current application already writes a versioned backup (`js/backup.js`), so P3 reads a file that exists rather than shipping a change to the old app.

**Where the uncertainty is:** P4 is 120–180 hours on its own. It is the only phase whose band moves the total by more than two weeks, and it is the phase most likely to be re-estimated after the first three screens are ported.

---

## 2. Milestones

| Milestone | At the end of | What Ahmed can see |
|---|---|---|
| **M1 — Skeleton stands** | P0 | A build that runs, with the module graph enforced and tokens generated |
| **M2 — Logic in Kotlin** | P1 | The same app behaviour, native shell, tests green |
| **M3 — Core is shared** | P2 | The same queue rule in one tested class; parity corpus green |
| **M4 — Data survives the move** | P3 | His real library imported with a reconciliation report |
| **M5 — Native MVP** | P5 | A phone app at parity with the design, with device evidence |
| **M6 — Three platforms** | P8 | Desktop and web alongside, performance measured |

Dates are deliberately not given: they depend on the five open decisions and on approval of this package. Every milestone is expressed as "weeks from approval".

---

## 3. Phase detail

### P0 — Foundations · 15 hours · 1 week

| Work item | Hours |
|---|---|
| Module skeleton per `FINAL_ARCHITECTURE.md` §3, empty but wired | 4 |
| Token generator: `tokens.json` → Kotlin + CSS | 4 |
| CI gates: `checkModules`, `checkTokens`, `checkUnits` | 3 |
| Gradle dependency verification metadata | 1 |
| Test scaffolding: the 60 placeholder slots in `testing/jvm` (they assert nothing yet) | 3 |

**Entry:** this package approved; D-01 and D-07 answered.
**Exit:** a debug build runs on the device; the three CI checks fail when deliberately broken; tokens regenerate byte-identically.
**Risk:** the device may not be available yet. P0 can be done without one; P5 cannot.

### P1 — New codebase foundations · 45–65 hours · 3–4 weeks

Greenfield: there is no translation. P1 writes down what the product does, defines the contracts, and proves the seams with one slice. Full detail in `P1_EXECUTION_PLAN.md`.

| Work item | Hours |
|---|---|
| **W0** — behaviour specification for all 50 audited features (observable inputs and outputs), estimated on its own | 24–34 |
| Domain contracts and `core:model`, with unit-typed positions | 6–9 |
| The 13-table schema in SQLDelight, with failing-state tests per invariant | 5–8 |
| Parity corpus captured from the old app as data | 4–6 |
| One vertical slice: scan → database → list → play | 5–7 |
| `checkProvenance`: no old package name, no Capacitor import, no copied file | 1 |

**Entry:** P0 exit; this plan approved.
**Exit:** P1-C1…P1-C12 in `P1_EXECUTION_PLAN.md` §10, with evidence.
**Risk:** the specification is the phase. If W0 is rushed, every later phase invents behaviour, and the rebuild quietly becomes a different product.

### P2 — Core built from scratch · 90–130 hours · 6–9 weeks

| Work item | Hours |
|---|---|
| `core:data`: the 13 tables, repositories, migrations, transactions | 30–42 |
| `core:playback`: queue, generation counter, repeat/shuffle, persistence, engine seam | 25–35 |
| `core:catalogue`: the eight sources (two keyed), health, control queries, timeouts | 20–28 |
| `core:import`: scan, metadata, artwork dedup, the old app's backup reader | 10–15 |
| `core:lyrics`: LRC parse, offset, current line | 3–6 |
| `core:diag`: ring buffer, scrub policy, export | 2–4 |

Nothing is inherited from the old application, so every rule here is written and tested new. That is what moves this phase from 4–6 weeks to 6–9.

**Entry:** P1 exit.
**Exit:** the parity corpus passes; every source answers its control query; queue restore works in a JVM test.
**Risk:** the catalogue sources are third parties. Two of them were misdiagnosed once already (§7 of the architecture). A source that fails its control query is reported as failing, never quietly disabled.

### P3 — Data migration and export · 15 hours · 1 week

| Work item | Hours |
|---|---|
| Importer for the backup the current application already writes (`app:'venx'`, version 1) | 5 |
| Importer with matching rules, dry run and reconciliation report | 8 |
| M3U export and import | 2 |

**Entry:** P2 exit; a real backup file exported from the current app is in hand. Nothing in the old app is modified.
**Exit:** a real library of ~600 tracks imports with equal counts; the report lists every unmatched entry; a killed import leaves the database untouched.
**Risk:** the backup format is the only contract with the old app, so it is read defensively: version check, size cap, validation before any write. If a real export fails to validate, the report says which entry and why rather than importing a partial library.

### P4 — Compose UI · 130–194 hours · 9–13 weeks

| Work item | Hours |
|---|---|
| 16 screens, at roughly 6–9 hours each, behind a feature flag | 96–144 |
| Components and tokens in Compose | 10–20 |
| Arabic and RTL pass | 8–10 |
| Accessibility pass: automated scan (names, contrast, targets) 4 h + manual focus and screen-reader pass across 16 screens × 2 languages 10–16 h | 14–20 |

**Entry:** P2 exit; the design pack accepted.
**Exit:** every MVP screen at parity with its design in three themes and two languages; the WebView is deleted only after the last screen passes.
**Risk:** the widest band. If the first three screens take more than 30 hours, re-estimate the phase before continuing; that is a checkpoint, not a failure.

### P5 — MVP hardening and device release · 42–46 hours · 3 weeks

| Work item | Hours |
|---|---|
| The 13 device-dependent acceptance criteria on the reference phone | 15 |
| **NFR measurement**: NFR-01 cold start, NFR-02 scan, NFR-03 search, NFR-04 tap-to-sound, NFR-05 memory, NFR-06 size, NFR-07 battery, NFR-10 smoke run, NFR-12 proxy — each with the procedure in `TESTING_STRATEGY.md` §7, plus write-up | 12–16 |
| Fix pass on what the device run and the measurements find | 10 |
| Release artefacts: signed build of `com.venx.player`, versioning, licence screen | 5 |

**Entry:** P4 exit; a device is available.
**Exit:** all 40 acceptance criteria pass with evidence attached; the release gate in `ACCEPTANCE_CRITERIA.md` §6 is signed.
**Risk:** device-only behaviour (notification, Bluetooth, background playback, gapless) has never been verified in this project. Expect the fix pass to be real work, not a formality.

### P6 — Desktop client · 60–90 hours · 4–6 weeks

| Work item | Hours |
|---|---|
| Desktop shell, window, file access, audio backend per D-02 | 25–35 |
| Three-pane UI (D1–D4) from the shared components | 20–30 |
| Packaging for the target OS | 5–10 |
| 10,000-track benchmark | 10–15 |

**Entry:** P5 exit; D-02 answered.
**Exit:** a 10,000-track library opens, plays and searches within NFR thresholds; an export from the phone imports with the same report.
**Risk:** the audio backend choice is a licensing decision with format consequences. It is answered before this phase starts, not during it.

### P7 — Web re-skin · 15–30 hours · 1–2 weeks

| Work item | Hours |
|---|---|
| Tokens into CSS, replacing the two stacked stylesheets | 5–8 |
| Screen parity at three breakpoints | 6–14 |
| CSP, `npm audit` fixes (VX-053), third-party script removal | 4–8 |

**Entry:** P5 exit; the 97 node tests green.
**Exit:** visual parity with the native app at the three breakpoints; node tests still green; zero high advisories.
**Risk:** the web client is the one place the bridge remains, so it keeps its old defect class. It is re-skinned, not rebuilt (ADR-03).

### P8 — Optimisation and scaling · 45–60 hours · 3–4 weeks

| Work item | Hours |
|---|---|
| Performance work against NFR-01…NFR-07 | 20–25 |
| Deferred themes (Dune, Tide) and five further seek surfaces | 15–20 |
| Gapless verification across formats | 10–15 |

**Entry:** P5 exit; measurements from P5/P6 in hand.
**Exit:** every NFR measured and recorded; the deferred design items either shipped or explicitly re-deferred.

---

## 4. Dependencies and critical path

```
P0 ─▶ P1 ─▶ P2 ─▶ P3 ─▶ P4 ─▶ P5 ─▶ P6 ─▶ P7 ─▶ P8
                     │                  
                     └──▶ (P3 needs the exporter shipped by the build agent)
```

- **P3 depends on the build agent**, not on the developer: the exporter must exist in the current app before the importer can be tested against a real file.
- **P5 depends on hardware.** No device, no device criteria.
- **P6 depends on D-02.** No answer, no desktop phase.
- **P7 can run in parallel with P6** if two people work; with one, it follows.
- **P8 is the only phase that can be dropped** without breaking the product promise, at the cost of the deferred design items and the measured NFRs.

**Critical path:** P0 → P1 → P2 → P4 → P5. P3 can overlap P4 if the exporter arrives early.

---

## 5. The alternative shape (decision D-08, option b)

If Ahmed wants relief from the current defects before the rebuild lands, a fix-first track exists and is priced honestly:

| Work | Weeks | What it buys | What it costs |
|---|---|---|---|
| Fix the current app's top defects on the WebView: queue annotation, seconds/milliseconds, source mime gate, busy-as-empty, `FileProvider` scope, four unnamed controls, npm advisories | 4–6 | The shipped app stops losing the queue and stops lying about empty results | The WebView stays; some of this work is discarded at P4; the native rebuild still starts afterwards. **Excluded under the 23 December directive unless Ahmed explicitly asks for it**, because it modifies the old app |

**The two are not additive in effort.** The fix-first work is roughly 60–90 hours that the rebuild does not reuse. It is worth doing if the current build is hurting real users now; it is wasted if the rebuild starts next month.

---

## 6. Resources needed before P0

| Item | Why | Have it? |
|---|---|---|
| One Android phone (the reference device) | 13 acceptance criteria cannot be run anywhere else | **No** — must be named by Ahmed |
| Android Studio with a JDK 17 toolchain | The project requires 17; the audit environment had 11 | No |
| A signing key held offline | SR-19 | No |
| The design pack (accepted) | P4 input | Yes |
| This package (approved) | Everything | Yes |
| Answers to D-01 and D-07 | P0 start | No |

---

## 7. Checkpoints for Ahmed

| When | What he gets | What he decides |
|---|---|---|
| Before P1 | This package and the P1 plan | D-09 |
| End of P2 | A short demo of the shared core and the parity report | Continue to P4 or change scope |
| After the first 3 screens (P4, ~week 3) | Screenshots in three themes, two languages | Whether the direction is right |
| End of P4 | The app on his phone | Whether P5 hardening starts |
| End of P5 | The release candidate and the acceptance evidence | Whether it ships |
| End of P6/P7 | Desktop and web builds | Whether P8 runs |

---

## 8. Re-estimate triggers

The roadmap is re-estimated, not defended, when any of these happens:

1. P4's **first** screen exceeds 10 hours (the earlier trigger said three screens; one screen is enough to know, and finding out late is the expensive version).
2. A device test reveals a platform behaviour that changes the architecture (for example, background playback behaving differently than Media3 documents).
3. A catalogue source disappears or starts requiring a key.
4. Ahmed adds or removes a Must requirement.
5. The exporter cannot be shipped in the current app.

Each trigger produces a revised table in this document and an entry in `DECISIONS_LOG.md`, not a quiet slip.

---

## 9. What would compress the timeline

| Lever | Saves | Costs |
|---|---|---|
| A second developer on P4 | 3–5 weeks | Two people on one design system needs review discipline |
| Dropping the desktop client | 4–6 weeks | The shared core loses its second consumer, and FR-48 goes |
| Shipping the web re-skin later | 1–2 weeks | The web client keeps the old look longer |
| Reducing the MVP to the phone only (already the case) | — | — |
| Cutting the deferred design items (already deferred) | — | — |

Nothing here shortens P0–P2: the foundation is the part that cannot be parallelised or skipped.
