# VENX 2.0 — P1 EXECUTION PLAN (greenfield rebuild)

**Document 13 · added 23 December 2026**
Version 2.1-rev1 · **approved by Ahmed on 23 December at 16:45** ("كمل", relayed by main)

**Status:** P1 is authorised and W0 has started. Working scope is the **35 features that have a requirement**; Favourites (F-10) and the other 14 features outside the SRS stay untouched until D-09 is answered. Nothing beyond P1 is authorised.
Supersedes: the Java→Kotlin migration reading of P1, and `08_KOTLIN_MIGRATION_PLAN` from the first pack (recorded as S-04)

---

## 0. The correction this plan answers

Ahmed's directive of 23 December: **VENX 2.0 is a new application.** A new codebase, a new architecture, new Kotlin implementations, a new UI, a new database layer, a new playback engine, new tests. The existing application is a **reference for behaviour and requirements**, not a codebase to migrate, modify, copy or depend on. Product parity, not code parity.

That overturns a premise this package was built on. Three things were wrong and are recorded as superseded rather than quietly left:

| Superseded | What it said | Why it is wrong now | Record |
|---|---|---|---|
| The migration plan (first pack, doc 08) | "Translate 33 Java files / 8,255 lines into Kotlin, then move the logic into a shared core" | There is no translation. The new app shares no code with the old one | **S-04** |
| P1 as a translation phase | P1 = mechanical Java→Kotlin port, 60 tests green, bridge removed | P1 is now foundations, contracts, behaviour specification and a first vertical slice | **S-05** |
| D-01 as "how far to take the migration" | Options were depths of a migration | There is no migration; the options are now depths of the **rebuild** | **S-06**, D-01 restated |

Nothing was deleted. The old text stays in `DECISIONS_LOG.md` with its reason.

**Two things this does not change:** the audit's evidence (it describes behaviour, which is exactly what a rebuild needs) and the parity corpus (it records the old app's behaviour as data, which is allowed and now more important, not less).

---

## 1. Greenfield architecture breakdown

### 1.1 What "new" means, concretely

| Layer | Old application | VENX 2.0 | Shared code |
|---|---|---|---|
| Interface | 44 JS modules (17,930 lines) in a Capacitor WebView | Compose Multiplatform, 16 designed screens | **none** |
| Bridge | 65 hand-written page↔native calls | does not exist on Android or Desktop | **none** |
| Shell | 33 Java files (8,255 lines) | Kotlin, written new | **none** |
| Storage | IndexedDB v3, 8 stores | SQLDelight/SQLite on native, IndexedDB v4 on web | **none** (schema designed new) |
| Playback | Media3 inside a Capacitor plugin | Media3 behind a new `AudioEngine` interface, queue in the core | **none** |
| Catalogue | `catalog.js` in the page | `core:catalogue`, eight sources, health, control queries | **none** |
| Tests | 97 node + 60 JVM | new tests in the P0 harness; the old tests are **specification**, not code | **none** |

**The rule:** not one line of the old application is copied. The old repository is read to learn behaviour, and nothing else. A CI check (`checkProvenance`) fails the build if a file under the new tree carries an old package name, a Capacitor import, or an old file's licence header. That is a cheap guard against the failure mode this directive exists to prevent.

### 1.2 Layers

```
apps/android        apps/desktop        web (existing JS, re-skinned at P7)
        └──────────────┬──────────────┘
                core:design   core:diag
        ┌──────────────┴──────────────┐
   core:playback  core:catalogue  core:import  core:lyrics
        └──────────────┬──────────────┘
                 core:data
                 core:model
```

Dependencies point one way only. `core:model` depends on nothing. The module set is the same eleven modules P0 already created, because they were drawn from the target architecture, not from the old code — which is the one reason the skeleton survives the change intact.

### 1.3 What is deliberately absent

No WebView on Android or Desktop. No bridge. No JavaScript in the native apps. No shared code with the old repository. No server. No account.

---

## 2. New module responsibilities

| Module | Owns | Must not contain | First deliverable in P1 |
|---|---|---|---|
| `core:model` | `Track`, `Album`, `Artist`, `Playlist`, `QueueState`, `Source`, `VenxResult`, ids, unit-typed time values | IO, coroutines, platform types | The domain types, with `Ms`/`Sec` as distinct types so the old seconds/milliseconds defect cannot recur |
| `core:data` | Repositories, SQLDelight queries, migrations, transactions | Business rules, UI | The 13-table schema in SQLDelight, with constraint tests |
| `core:playback` | `Queue`, transport state, repeat/shuffle, session handoff | Platform audio APIs | The queue as a pure state machine with a generation counter, tested against a fake engine |
| `core:catalogue` | Eight sources, per-source health, control queries, timeouts | Network client choice, keys in code | The `CatalogueSource` contract + the two corrected sources as behaviour tests |
| `core:import` | Scan, metadata, artwork, reconciliation | Playback, UI | The backup-file reader for the old app's existing export format |
| `core:lyrics` | LRC parse, offset, current line | Rendering | Parser + timing tests |
| `core:diag` | Structured ring buffer, scrubbing, export | Anything needing the UI | The event model and the scrub policy |
| `core:design` | Generated tokens, type scale, components | Business logic | Tokens generated from `tokens.json`, three themes |
| `apps:android` | `MediaSessionService`, Media3 `AudioEngine`, notification, permissions | Queue logic, queries | A service that plays one file from the new data layer |
| `apps:desktop` | Window, desktop `AudioEngine` (D-02) | Queue logic, queries | A window that opens (no audio yet) |
| `testing` | Shared test fixtures, the fake engine, the corpus runner | Production code | The corpus runner, wired to a first captured corpus |

**Nothing in this table is a translation target.** Each row is a specification of what the module answers for, and P1 builds only the parts marked in the last column.

---

## 3. Feature implementation sequence

The matrix in `FEATURE_TRACEABILITY_MATRIX.md` gives every one of the 50 audited features a disposition. This is the order the work happens in, and why.

| Wave | What | Depends on | Phase |
|---|---|---|---|
| **W0** | Behaviour specification: every retained feature written down as observable behaviour, plus the corpus captured from the old app | — | **P1** |
| **W1** | Read path: model → data → library list on screen (one vertical slice) | W0 | **P1** |
| **W2** | Playback: queue, engine, session, persistence | W1 | P2 |
| **W3** | Catalogue: eight sources, health, keys, download | W1 | P2 |
| **W4** | Import: scan, metadata, artwork, the old app's backup file, reconciliation | W1 | P2 |
| **W5** | Lyrics, diagnostics, settings, language | W2 | P2 |
| **W6** | UI: the remaining 15 screens against the design | W2–W5 | P4 |
| **W7** | Device verification of the 13 device criteria | W6 | P5 |
| **W8** | Desktop and web | W7 | P6–P7 |

**Why W0 first:** under a rebuild, behaviour that is not written down is behaviour that gets invented. The specification is not documentation for its own sake; it is the input to the tests and the only defence against "the new app is subtly different and nobody can say from what".

---

## 4. Database implementation strategy

- **New schema, designed for 2.0**: 13 tables (`DATABASE_SPEC.md`), not a translation of the old 8 IndexedDB stores. The old schema's shape (a document store with seven track indexes) does not survive contact with a relational engine, and should not.
- **SQLDelight** on Android and Desktop; **IndexedDB v4** on web behind the same repository contracts.
- **Migrations from the first commit**: version 1 is the initial schema; every later change ships a `.sqm`, tested against a checked-in database file of the previous version. Until the first `.sqm` exists there is nothing to migrate and nothing to test, so the migration check proves that the task runs and not that migration works. That distinction stays in the plan rather than in a build-file comment.
- **No import of the old database file.** The old app already writes a versioned backup (`app:'venx'`, `version:1`, tracks keyed by `key`, settings enums, playlists as `trackKeys`). The new app **reads that file**, which means the old application is not modified, not depended on at runtime, and still the user's rollback.
- **Constraints are tested by attempting the invalid state**, not by hoping. `INV-D1…INV-D9` each have a failing-insert test.

---

## 5. Playback engine strategy

| Concern | Decision |
|---|---|
| Engine | Media3 `ExoPlayer` behind `AudioEngine`; a `FakeAudioEngine` in tests drives the same interface |
| Queue | One owner (`core:playback`), one writer, a generation counter on every ended-event; stale generations ignored |
| Session | `MediaSessionService` owns the session, never the queue; it forwards commands |
| Persistence | `queue` + `queue_item` written on track change, reorder, repeat/shuffle; position in ms |
| Background | Foreground service + notification, from the session |
| Gapless | Pre-prepare the next track before `ended`; verified per format on the device (AC-17) |
| Units | Milliseconds everywhere, encoded in the type (`PositionMs`), checked by `checkUnits` |
| Not in v1 | Crossfade, equaliser, speed, sleep timer, cast — deferred, with the reasons in the matrix |

The old app's queue rules are the **specification** for this engine: the corpus replays its recorded sequences (33 at 23 Dec) and asserts the same play order, except where the audit or the capture recorded the old behaviour as a defect.

---

## 6. UI implementation strategy

- **Compose Multiplatform**, 16 screens from `UI_UX_SPEC.md`, built screen by screen behind a flag.
- **Tokens only**: no raw colour, spacing, radius or duration outside `core:design` (`checkTokens`).
- **Every screen in four states** (empty, loading, error, populated), in three themes and two languages, at two font scales.
- **RTL is not a pass at the end**: Arabic layout is built into each screen, because retrofitting mirroring is where RTL projects lose a month.
- **No WebView anywhere in the native apps.** There is nothing to port and nothing to bridge.
- **Parity is behavioural, not visual**: the old app's look is not a target. The design pack is.

---

## 7. Testing and feature-parity strategy

| Layer | Purpose in a greenfield build |
|---|---|
| Unit (JVM) | The new rules: queue, positions, parsing, catalogue mapping, reconciliation |
| Integration | The real schema, constraints, migrations, transactions |
| **Parity corpus** | The old app's **behaviour** captured as data; the new implementation must match, except where the audit recorded the old behaviour as wrong |
| Device matrix | The 13 criteria no emulator can settle |
| Manual | RTL, focus, screen reader, visual parity with the design |

**What changes from the migration plan:** the 60 old JVM tests are no longer ported. They are read as a specification of behaviour, and their assertions are re-expressed as new tests against new code. The P0 test scaffold keeps its harness and loses the porting premise.

**What does not change:** the corpus, the device matrix, the release gate, and the rule that a criterion without evidence is not met.

---

## 8. Dependencies and technical risks

| Dependency | Version basis | Risk |
|---|---|---|
| Kotlin / KMP | The P0 version matrix, each pin carrying its forcing constraint | KMP plugin and Compose compiler must stay in step; the matrix already records why each pin is what it is |
| Compose Multiplatform | Same | Desktop and Android from one source; desktop maturity is ahead of web |
| Media3 | Current stable | The only supported Android media path; its own bugs are inherited |
| SQLDelight | Current stable | Generates code at build time; schema changes need migrations from day one |
| AndroidX (Compose, Lifecycle, Activity) | Per the matrix | Nothing exotic |
| Cast, Glance (widget) | **not in v1** | Deferred with the features that need them |

**New risks this direction creates** (added to `RISK_REGISTER.md`):

- **R-31 — Behaviour drift.** With no code inherited, a feature can be "rebuilt" differently and nobody notices until a user does. Mitigation: W0 specification + the parity corpus + the matrix's per-feature acceptance criterion.
- **R-32 — Specification debt.** Fifty features must be written down before they are built; if W0 is skipped or rushed, every later phase invents behaviour. Mitigation: W0 is a P1 exit criterion, not a document to write later.

---

## 9. Revised effort and timeline, and what the change costs

| Phase | Migration plan | Greenfield | Change | Why |
|---|---|---|---|---|
| P0 | 1 w (15 h) | 1 w (15 h) — **done** | 0 | Infrastructure, not application code |
| P1 | 2–3 w (30–45 h) translating 33 Java files | 4–5 w (60–80 h): W0 specification 24–34 h, contracts, schema, corpus, first slice, and the Favourites behaviour D-09 added | **+2 w** | Specification replaces translation, and it is bigger than the 10–14 h the first draft folded into P1 |
| P2 | 4–6 w (60–90 h) moving logic into a shared core | 6–9 w (90–130 h) writing the core from scratch | **+2 to +3 w** | Nothing is inherited; every rule is written and tested new |
| P3 | 1 w (15 h) exporter in the old app + importer | 1 w (15 h) importer for the old app's existing backup | 0 | The old app already exports; nothing in it changes |
| P4 | 8–12 w (120–180 h) | 9–13 w (130–194 h) | **+1 w** | The UI was always new, but the accessibility pass was priced at 6 h for 16 screens × 2 languages × 3 themes, which is not a pass |
| P5 | 2 w (30 h) | 3 w (42–46 h) | **+1 w** | 13 device criteria, a fix pass, release — and the NFR measurements the release gate demands, which had no hours at all |
| **MVP (P0–P5)** | **18–25 w (270–375 h)** | **24–32 w (352–480 h)** | **+6 to +7 w** | P2 (+2 to +3), W0 (+1), P4 accessibility (+1), P5 NFR measurement (+1), Favourites in v1 (+1) |
| P6–P8 | 8–12 w (120–180 h) | 8–12 w (120–180 h) | 0 | Unchanged |
| **All platforms** | **26–37 w (390–555 h)** | **32–44 w (472–660 h)** | **+6 to +7 w** | The same five corrections |

**The answer to the question that matters: D-08's 18–25 week figure no longer holds.** The honest replacement is **24–32 weeks for the MVP** and **32–44 weeks for all three platforms**, measured from the start. From today, with P0 done, the remaining MVP is **23–31 weeks**. Four corrections account for it: P2 grows because nothing is inherited; W0 is 24–34 hours, not the 10–14 a line implied; the accessibility pass is 14–20 hours across 16 screens × 2 languages × 3 themes, not 6; and P5 now contains the 12–16 hours of NFR measurement that the release gate demands. None of those is new work — it is work that was invisible, which is worse.

**What that +2 to +3 weeks buys:** a codebase that is yours, with no inherited defect class, no bridge, and no obligation to reproduce a decision made in 2024 because it happened to be in a file. **What it costs:** there is no fallback to "the old code already did this", so P2's band is wider and its top end is the number to plan against, not the bottom.

---

## 10. Updated P1 acceptance criteria

P1 is done when all twelve hold, with evidence attached:

| ID | Criterion | Evidence |
|---|---|---|
| **P1-C1** | Every one of the 50 audited features has a written disposition and, where retained, a written behaviour specification (observable inputs and outputs) | `FEATURE_TRACEABILITY_MATRIX.md` complete, plus the behaviour spec document |
| **P1-C2** | The parity corpus exists: one case per behaviour and per edge case in `P1_W0_BEHAVIOUR_SPEC.md`, captured from the old app as data, with the count recorded in `P1_C2_CORPUS_CAPTURE.md` (101 at 23 Dec: 35 queue, 25 search, 20 library, 10 playlist, 10 lyric, 1 transport). Captured from its **web build in a headless browser**, the route the audit itself used — **no device needed**. The earlier wording fixed four totals before anything was captured; a total is met by padding, a rule is met by coverage | Corpus files, with the capture script and its run log |
| **P1-C3** | `core:model` compiles with unit-typed positions; `checkUnits` fails on a bare `Long`. The assignment is `P1_C3_MODEL_AND_UNIT_GATE.md` (Document 17), and the two findings it handed forward are in `P1_C3_FINDINGS.md` (Document 18) | Gate output |
| **P1-C4** | The 13-table schema exists in SQLDelight and every invariant in `DATABASE_SPEC.md` §4 has a failing-state test — including the normalised search columns (`title_norm`, `artist_norm`, `album_norm`) with a token probe for alef, teh marbuta and yeh, and `queue_item.shuffle_position` | Test output |
| **P1-C5** | The queue state machine passes the corpus's queue sequences against a fake engine, including stale-generation handling, the restore gate (every command but `restore` and `set` refused with `Failed(IO, ...)` while a restore is pending, and a late restore ignored after a `set`), shuffle order restored after a restart, and the single-writer check (`checkQueueWriters` fails when a second writer is introduced on purpose) | Test output + the planted-failure run The specification the machine and its tests were written against is `P1_QUEUE_STATE_MACHINE.md` (Document 19); until now no document cited it by name, which is how a code base gets built against a spec nobody is checking. |
| **P1-C6** | The old app's backup file is **read, not imported**: a real backup parses, validates, and produces a report of what it *would* do — counts, unmatched keys, playlists rebuildable — **with nothing written to the database**. The importer is P3 (`DATABASE_SPEC.md` §6) | Reader report from a real backup file |
| **P1-C7** | One vertical slice runs end to end on the emulator and in a JVM test: scan a folder → tracks in the database → library list on screen, with playback driven through the fake engine. **No physical device required** | Emulator recording + the JVM test |
| **P1-C8** | `checkProvenance` passes: no old package name, no Capacitor import, no copied file in the new tree | Gate output |
| **P1-C9** | `checkModules`, `checkTokens`, `checkUnits`, `checkProvenance` and the test suite are green in CI | CI log |
| **P1-C10** | On the **Samsung Galaxy A23** Ahmed named on 23 December: the app launches, the scan permission flow works including the denied path, and one file plays. The only criterion in P1 that needs hardware | Recording + diagnostics bundle |
| **P1-C11** | The behaviour specification is approved by Ahmed, or its open questions are listed as decisions | His approval |
| **P1-C12** | No code from the old application exists anywhere in the new tree, verified by inspection as well as by the gate | Review note |

### 10.1 What P1 can assert without a device

Eleven of the twelve criteria run on the JVM, in the emulator, or in a browser. The exception is P1-C10.

| Without hardware | How |
|---|---|
| The behaviour specification and the matrix | Documents, reviewed |
| The parity corpus | The old app's **web build** in a headless browser — the route the audit used for its own evidence |
| Contracts, schema, invariants | JVM tests against real SQLite |
| The queue state machine | JVM tests against the fake engine |
| The backup **reader** | JVM test over a real backup file |
| The vertical slice (scan → database → list) | Emulator or JVM UI test |
| Provenance, CI gates | CI |

**If the A23 is not physically with the builder during P1**, P1 closes with P1-C10 recorded as *carried to P5* — named in the exit report, not quietly dropped — and every other criterion stands on its own evidence. Ahmed's authorization names the A23 as "the currently available reference testing device", so the device exists; whether it is in the builder's hands is logistics, not a plan constraint.

**What P1 does not do:** no UI beyond the one slice, no catalogue implementation, no desktop, no release, no P2 work. If any of those starts before P1-C1…P1-C12 are met, the phase is out of control by definition.

---

## 11. What P0 delivered, and what survives

P0 is real, merged, and on GitHub at `venx2-p0` (`e7741a8`, on top of `main` at `5ea8dc6`). It builds: `assembleDebug` green, 61 of 61 tests, three gates green, dependency verification committed with 582 components, wrapper 8.14.9.

| P0 component | Verdict | Why |
|---|---|---|
| 11-module Gradle skeleton with an enforced dependency graph | **Keep** | Drawn from the target architecture, not from the old code. The module set is unchanged by the greenfield decision |
| Token pipeline (`tokens.json` → Kotlin + CSS, three themes incl. AMOLED) | **Keep** | In a rebuild the tokens are the origin, which is exactly right |
| `checkModules`, `checkTokens`, `checkUnits` | **Keep**, and add `checkProvenance` | The first two are architecture guards; the third catches the new failure mode |
| Dependency verification, 582 components | **Keep** | It is a supply-chain control, unrelated to how the code is written |
| Gradle wrapper 8.14.9 + the version matrix with forcing constraints | **Keep** | Reproducible builds; each pin documented |
| 60-slot JVM test scaffold | **Re-cut** | The harness is good; the "port 60 old tests" intent is gone. The slots become new behaviour tests, filled from W0 |
| `docs/venx2/` (P0_FOUNDATIONS, DECISIONS_P0, CI_GATES) | **Keep and amend** | Amend the parts that describe P1 as a translation |
| APK that installs and runs | **Keep** | It is the proof the toolchain works |

**One thing P0 did not settle, and the greenfield direction made urgent — now decided.** Ahmed named the application on 23 December at 16:37: **Venx Player**, `com.venx.player`. The current app keeps `com.venx.music` and its display name and stays installed, so the two coexist on the phone, distinguishable by name, until he deletes the old one himself. Had the id been reused, installing 2.0 would have replaced the old app and destroyed both the rollback path and the behaviour reference in the same install — which is why this was D-10 and why it is now closed.

---

## 12. What I need before starting

1. **Approval of this plan** (and of the matrix in `FEATURE_TRACEABILITY_MATRIX.md`).
2. **D-09**: the 15 features the SRS does not carry — confirm the list in the matrix §6. This is the only open decision that changes what P1 writes.
3. **The A23 in the builder's hands**, for P1-C10 and later P5. Ahmed named it on 23 December; if it is not physically available, P1-C10 is carried, not faked.

D-10 is settled: **Venx Player**, `com.venx.player`, a separate install beside `com.venx.music`.

D-01, D-04, D-07 and D-08 are **already decided by Ahmed** (23 Dec 12:52) and recorded in `DECISIONS_LOG.md` §2.1. D-02, D-03, D-05 and D-06 stay open but block P6, P7 and the catalogue choice, not P1.

Nothing is started before those. No P2, no UI beyond the slice, no code written against an unapproved plan.
