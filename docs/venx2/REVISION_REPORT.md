# VENX 2.0 — REVISION REPORT

**The seven answers Ahmed asked for.**
22 December 2026, revised 23 December · companion to the documents in this folder

---

## 1. Changes made

**The package.** The documents in this folder, one canonical number file (`canon.json`) and one gate (`tools/check_consistency.py`) that fails if any document contradicts another. The gate passes: 53 requirements, 14 non-functional requirements, 41 acceptance criteria, 21 security controls, 32 risks, 13 tables, 50 features dispositioned, all matching canon.

**What is new, not restated:**

- One phase model, P0…P8, used by every document. The first pack had three numbering schemes.
- The database schema rebuilt: 13 tables, five real defects in the first draft corrected (playlists that could not hold a song twice, a nullable source on catalogue tracks, a cascade that would delete the library, no queue table, no full-text search).
- Testing and acceptance separated into two documents, with four test layers, a parity corpus, a device matrix, and a release gate that requires evidence.
- An execution guide written so an agent can pick the project up cold.
- A decisions log that keeps every superseded decision instead of deleting it.
- The two corrected root causes (Commons mime gate, LibriVox exact-title) carried into the architecture unchanged, plus the rule they produced: a "does not work" claim needs a control request with a value known to exist.

**What changed on 23 December.** Ahmed's directive made 2.0 a greenfield rebuild. Three things the package was built on were withdrawn and recorded rather than edited away: the Kotlin migration plan (**S-04**), P1 as a translation of 33 Java files (**S-05**), and D-01 as a migration depth (**S-06**). P1 is rewritten in `P1_EXECUTION_PLAN.md`; all 50 audited features now carry a disposition in `FEATURE_TRACEABILITY_MATRIX.md`; the MVP moves from 18–25 to **23–31 weeks**, in four recorded steps: the greenfield direction, W0 estimated on its own, then the accessibility pass and the NFR measurement hours that the release gate requires and no phase contained — each with its reason stated phase by phase.

**What was corrected in the delivered pack.** The five documents that carried the wrong figures (`00_MASTER_DOCUMENT`, `11_MVP_DEFINITION`, `12_DEVELOPMENT_ROADMAP`, `14_FINAL_TECHNICAL_RECOMMENDATION`, `15_FINAL_HANDOVER_REPORT`) now open with a superseded notice stating the current numbers. Nothing was deleted from them: they remain the record of what was delivered on 21 December. The 93-page PDF and the zip of the first pack are the earlier snapshot and do not include those notices.

**The revision after the landing (23 Dec, 19:00).** Five things, all of them found by reading the directory rather than the documents.

- **The package is twenty-one documents.** `P1_QUEUE_STATE_MACHINE.md` came in because the merged queue machine and its 66 tests at `6ddc064` were written against it and no document cited it by name; `P1_C3_FINDINGS.md` came in because it holds two findings with no other home. `P1_EXECUTION_PLAN.md`'s P1-C5 and P1-C3 rows now cite both. The four files that sit beside the package rather than in it — `CI_GATES.md`, `DECISIONS_P0.md`, `P0_FOUNDATIONS.md`, `01_CURRENT_APPLICATION_AUDIT.md` — are named in the README with what each is, so the table is not mistaken for everything in the directory.
- **Every header said "Document N of 12".** The package had thirteen documents when that was written, then seventeen, then twenty-one, and no header was ever corrected; `P1_EXECUTION_PLAN.md` read "Document 13 of 12". The total is gone from the headers: each document now carries only its own number, and the total lives in the README and in the gate's count.
- **`DECISIONS_P0.md` used the product's id space.** Its `A-11` was the token generator and this log's `A-11` is Arabic normalisation at write time; its `D` ids collided the same way, one of them with an id the product log had already given to a different question. Every P0 decision now carries the `P0-` prefix, `DECISIONS_LOG.md` states the rule and says why, and the gate fails if a P0 decision re-uses an A, D or S number.
- **Two citations pointed at a path that does not exist.** `VENX_NEW_VERSION_PLANNING/01-audit/01_CURRENT_APPLICATION_AUDIT.md` is not in this repository; the audit is at `docs/venx2/01_CURRENT_APPLICATION_AUDIT.md`, and both citations now point there. The design files in the same table are labelled for what they are: delivered artefacts, not committed files.
- **The gate's limit is written down.** It registers ids and compares them against canon; it does not compare what two documents mean by the same id, so a duplicated id with divergent content passes. That is how the `A-11` collision stayed invisible. The sentence is in the header of `tools/check_consistency.py`, where the next person to change the gate will read it, and repeated in §7 below.

**The counts revision (23 Dec, 19:20).** The package disagreed with itself about how many things must pass, and the gate could not see it: it counted ids and never read the sentence that quotes them.

- **Criteria: four sentences said forty while the document defines 41.** `ACCEPTANCE_CRITERIA.md` line 5 says "the 41 criteria (AC-01 … AC-41)" and its release gate, ten paragraphs later, said that all forty had evidence attached. `FINAL_SRS.md`, `MASTER_PLAN.md` and `REVISION_REPORT.md` said 40 as well. All now 41.
- **Requirements: three numbers for one set.** 52 in `ACCEPTANCE_CRITERIA.md`, 51 in `FINAL_SRS.md` and `FEATURE_TRACEABILITY_MATRIX.md`, 53 in canon. The 51 and 52 predate FR-51 and FR-52, which arrived with Favourites (D-09). All now 53, and the 14 non-functional requirement count was already right.
- **Two acceptance criteria named a fixed number of screens.** AC-26 and AC-28 said "all 16 screens". A count inside a pass/fail criterion does not fail when a screen is added, it quietly stops covering it. Both now reference the screen inventory in `UI_UX_SPEC.md` §4, so the count lives where the screens are listed.
- **The gate reads prose counts now.** Any "N criteria" or "N (non-)functional requirements" in a document must equal canon, and the check found two more instances than the list I was working from - `MASTER_PLAN.md` and `REVISION_REPORT.md` itself. A count qualified by the device ("13 criteria need a physical device") is a subset and is skipped, because the sentence says so.
- **`01_CURRENT_APPLICATION_AUDIT.md` was the last header carrying a total**, "Document 01 of 14", against a package of twenty-one that it is not part of. It now carries no total, like the rest. That is the only change to that file.
- **Hand-written test counts are gone where a reader does not need them**, and attributed where the number is the evidence: the queue machine's 66 tests are now "66 tests at `6ddc064`". The corpus size is labelled a snapshot at 23 December, because it grows in P2.

**The counts revision, second pass (23 Dec, 19:40).** The first version of the prose check required the number and the noun to be adjacent. It caught a bare count followed by the word "criteria" and passed two shapes: one where a word sits between the number and the noun, and one where the number is the total in an evidence sentence with no noun after it. That is the same defect it was written to find - a check that confirms what it can parse and is silent about the rest. Seven sentences survived it, one of them in this report, half-corrected in the previous pass and arguing with itself inside a single table row.

- **The check now reads three shapes**: a number modifying criteria with "acceptance" or "device" between them, the "0 of N have evidence" sentence, and a number modifying (non-)functional requirements. It prints how many claims it read, so a green run says what it looked at rather than only that it found nothing.
- **The device subset is derived, not exempted.** The previous version skipped any sentence containing the word "device", which is a hole with a rule written on it - and the one wrong count in a device sentence passed because of it. The count now comes from the method column of `ACCEPTANCE_CRITERIA.md`: 13 criteria are Device, and a sentence that says any other number fails.
- **Seven sentences corrected**, in `DEVELOPMENT_ROADMAP.md`, `MASTER_PLAN.md`, `README.md` (twice) and `REVISION_REPORT.md` (three times), where the criteria total had been left at forty.
- **`FINAL_ARCHITECTURE.md` cited the queue rules to the wrong document.** "(R1 to R11)" was attributed to `P1_W0_BEHAVIOUR_SPEC.md`; the rules are in `P1_QUEUE_STATE_MACHINE.md`, so the citation now names the document that holds them and no range.
- **The check was tested in both directions before shipping**: a planted file carrying all seven bad shapes produced seven problems, and the same file rewritten correctly produced none.

**Claims withdrawn after review, and why.** Three claims were made in this package and are not true of the tree. Each is recorded here rather than quietly removed, because a reader who can see that a claim was considered can trust the ones that remain.

- **A row count as the search-index check.** `TESTING_STRATEGY.md` said the `track_fts` row count equals the `track` row count after every fixture load, and `DATABASE_SPEC.md` briefly repeated it while INV-D6 was being rewritten. No test does this. It was not added: a count cannot catch two rows swapping content, and the integrity check already catches the desync a count would catch, so the assertion would buy nothing and cost a claim to maintain. Both documents now say a row count is deliberately not the check, and why.
- **Two JVM tests that printed instead of asserting.** `tokenizerProbe` printed a tokenizer measurement and asserted nothing; it is deleted, because asserting it would freeze a measurement about SQLite into a specification about this product, and a future SQLite that folded harakat would then fail a test that no product behaviour depends on. The measurement itself lives in `DATABASE_SPEC.md` §3.1 as a finding. `integrityCheckProbe` printed and asserted nothing; it now asserts three things, including that a desynced index is refused with the engine's corruption error rather than any exception, since an unrelated throw would satisfy a laxer assertion.
- **A migration check that proves the task runs.** The migration task has no version 2 to migrate to, so it proves the task runs and nothing more. `TESTING_STRATEGY.md` says so in those words, and nothing in this package may report it as migration coverage until the first `.sqm` exists.

---

## 2. Every conflict resolved

Ahmed named seven. Fourteen existed by the time this revision closed, including one I introduced myself and he would have caught. Each is settled against the source documents, and where a resolution changes what he gets, it is a decision for him, not a silent choice.

| # | Conflict | Resolution | Decision? |
|---|---|---|---|
| C-01 | Audit figures differed across documents | The audit owns the count: 50 features = 19 Working / 9 Partially Working / 1 Not Working / 1 Missing / 20 Unverified. Every document cites one table | no |
| C-02 | Kotlin migration plan contradicted Compose timing | One phase model. The Compose port is P4 (8–12 weeks) and sits inside the MVP — 23–31 weeks (C-14) | **D-08** |
| C-03 | Theme count differed (SRS, MVP, recommendation) | Three themes and three seek surfaces in v1; the rest deferred to P8 with the reason recorded | **D-04** |
| C-04 | Web re-skin had three different homes | P7, 1–2 weeks, after desktop, outside the MVP | no |
| C-05 | Schema and constraint errors | Corrected: surrogate playlist entries, `origin` + `CHECK`, `RESTRICT` on source deletion, `queue`/`queue_item`, FTS5. 13 tables | no |
| C-06 | MVP estimates contradicted the roadmap | Same as C-02. The shorter figure is withdrawn as S-01 | **D-08** |
| C-07 | Device testing and release criteria missing | Two new documents: four test layers with a device matrix, and 41 acceptance criteria with a release gate | no |
| C-08 | Desktop and web were Must in the SRS but absent from the MVP | Downgraded to Should, delivered in P6 and P7. A Must outside the MVP is not a Must | no |
| C-09 | "Four independent defects" understated the audit | Eight new findings, named | no |
| C-10 | Catalogue count drifted (ten vs eight) | Eight sources, four inside the Internet Archive; "ten" recorded as superseded | **D-05** (YouTube) |
| C-11 | Two audit root causes were wrong | Corrected in the audit §4.4 and preserved un-softened in the architecture §7, with the method rule | no |
| C-12 | Designs showed five theme swatches while the plan said three | The design is the eventual target; v1 ships three | **D-04** |
| C-13 | The catalogue list, not just the count: rev-1 named iTunes and YouTube where **Jamendo and Pixabay** belonged, and left those two out entirely | The promised eight restored with a status for each; iTunes clip-only and YouTube browser-only, both outside the eight | **A-10**, **S-03** |
| C-14 | The rebuild premise: three documents assumed a Java→Kotlin migration, while the direction is a greenfield rebuild | Migration plan, P1 and D-01 withdrawn as S-04…S-06; P1 rewritten; all 50 features dispositioned; MVP 23–31 weeks | **D-01**, **D-09**, **D-10** |

---

## 3. Decisions that need approval

Eight. Each has options with a cost, in `DECISIONS_LOG.md` §2.

| ID | Decision | Recommendation | Blocks |
|---|---|---|---|
| D-01 | **Decided by Ahmed, 23 Dec 12:52:** option C — full native architecture, shared core, Compose UI, desktop. The greenfield clarification restated what C means, not whether | Settled | — |
| D-02 | Desktop audio engine (JavaFX Media / libmpv / VLCJ) | libmpv if FLAC and OGG matter; JavaFX if MP3/AAC is enough | P6 |
| D-03 | Is the web client public or private | Private | P7 |
| D-04 | **Decided by Ahmed, 23 Dec 12:52:** three themes and three seek surfaces for the initial release | Settled | — |
| D-05 | Keep YouTube as a catalogue source | Drop it in 2.0 | P2 |
| D-06 | Guest listener or sync | Neither in 2.0 | P0 |
| D-07 | **Decided by Ahmed, 23 Dec 12:52:** the agent is the primary implementation owner under `AGENT_EXECUTION_GUIDE.md`, with human review at milestones and release gates | Settled | — |
| **D-08** | **Decided by Ahmed, 23 Dec 12:52:** native first, no repair phase on the existing app. The rebuild is **23–31 weeks** | Settled — his own words exclude fix-first | — |

**D-08 is the honest consequence of correcting the estimate.** The native MVP cannot be delivered in the window the first pack implied, and pretending otherwise would repeat the mistake.

---

## 4. Unresolved problems

| Problem | Why it is unresolved | What settles it |
|---|---|---|
| **13 acceptance criteria need a physical phone** (background playback, notification, lock screen, Bluetooth, gapless, seek accuracy, resume, font scale, gestures) | No device, emulator or Android SDK existed in the audit environment; the JDK present was 11 against a project needing 17 | A device in hand at P5 |
| **20 audited features remain Unverified** | Same reason | The same device run |
| **Every performance number is a target, not a measurement** | Nothing has been built | P5, with the procedures in `TESTING_STRATEGY.md` §7 |
| **The parity corpus does not exist yet** | It is captured from the old app's behaviour in P1, from the web build in a headless browser with a stubbed media element — no device needed | P1 |
| **Jamendo and Pixabay are inactive until Ahmed registers a free key for each** | The app queries them only when a key exists; without one they are absent from results by design | Ahmed registering two keys, whenever he wants those sources |
| **The exporter does not exist yet** | It must ship in the current app; the build agent is the owner | P3 |
| **Desktop audio licensing is unresolved** | It is a decision, not an engineering problem | D-02 |
| **Arabic copy and RTL quality need a native review** | The audit environment cannot judge it | P4 |
| **AMOLED contrast has not been audited per token pair** | Same | P4 |

---

## 5. The roadmap, with estimates that add up

One developer at about 15 hours a week. Each phase is built from work items with hour ranges; the hours sum to the weeks. **Revised 23 December** for the greenfield rebuild: P1 is specification and foundations rather than translation, and P2 grows because nothing is inherited.

| Phase | Deliverable | Hours | Weeks |
|---|---|---|---|
| P0 | Foundations: modules, tokens, CI gates, tests wired | 15 | 1 |
| P1 | New codebase foundations: W0 specification (24–34 h), contracts, schema, corpus, first slice | 45–65 | 3–4 |
| P2 | Core built from scratch: data, playback, catalogue, import, lyrics, diagnostics | 90–130 | 6–9 |
| P3 | Data migration: export, import, reconciliation | 15 | 1 |
| P4 | Compose UI: 16 screens, three themes, two languages, accessibility pass | 130–194 | 9–13 |
| P5 | Hardening: device matrix, NFR measurement, fixes, release | 42–46 | 3 |
| **MVP (P0–P5)** | **A native phone app at parity, with evidence** | **337–465** | **23–31** |
| P6 | Desktop client | 60–90 | 4–6 |
| P7 | Web re-skin | 15–30 | 1–2 |
| P8 | Optimisation, deferred themes and seek surfaces | 45–60 | 3–4 |
| **All three platforms** | | **457–645** | **31–43** |

Full-time, the same effort is 11–16 weeks, provided the device, the design and the answers are in hand on day one. P4 is 44–48% of the MVP and the only phase whose band moves the total by more than two weeks.

---

## 6. Completion, per document

Every document is complete for its scope. "Evidence" is a different question from "written", and it is stated separately.

| Document | Written | Evidence behind it | Still open inside it |
|---|---|---|---|
| `MASTER_PLAN.md` | 100% | The audit and this revision | 5 open decisions |
| `FINAL_ARCHITECTURE.md` | 100% | Current app verified at `824e4d8`; target is design | Device performance (P5) |
| `DATABASE_SPEC.md` | 100% | Schema designed; constraints testable | FTS5 on the reference device; two product questions |
| `SECURITY_SPEC.md` | 100% | 3 of 21 controls exist today; 6 partial; 12 planned | Device tests (P5) |
| `FINAL_SRS.md` | 100% | Requirements traced to criteria | Three open questions |
| `UI_UX_SPEC.md` | 100% | 16 screens designed and rendered | Tablet design; AMOLED audit |
| `DEVELOPMENT_ROADMAP.md` | 100% | Bottom-up hours | Re-estimate at the three-screen checkpoint |
| `TESTING_STRATEGY.md` | 100% | Procedures written | The corpus is a P1 artefact |
| `ACCEPTANCE_CRITERIA.md` | 100% | 41 criteria defined | **0 of 41 have evidence: nothing is built** |
| `AGENT_EXECUTION_GUIDE.md` | 100% | — | — |
| `DECISIONS_LOG.md` | 100% | 15 accepted, 5 decided by Ahmed, 5 open, 6 superseded | The 5 open |
| `RISK_REGISTER.md` | 100% | 32 risks scored | Reviewed each gate |

**The honest overall number:** documentation 100%; P0 built and green (11 modules, three gates, 582 pinned components, 61 of 61 tests on `venx2-p0`); **0 of 41 acceptance criteria have evidence**, because no product feature has been built or run. The first pack's problem was that it read like both a plan and a result.

---

## 7. Readiness verdict

**P0 is done. Ready to start P1 — conditionally. Three conditions, all of them yours:**

1. **Approve the greenfield P1 plan** (`P1_EXECUTION_PLAN.md`) and answer D-09. D-01, D-04, D-07 and D-08 are already yours, in writing, from 23 December 12:52, and D-10 from 16:37: the new app is Venx Player, `com.venx.player`, a separate install beside the current one.
2. **Put the phone in the builder's hands.** You named the Samsung Galaxy A23 as the available reference device; thirteen acceptance criteria cannot run on anything else, and P5 cannot be signed without it.
3. **Accept or change D-04 and D-08.** These two decide what v1 contains and when it lands. Everything else in the package works either way.
4. **Register a free key for Jamendo and for Pixabay** whenever he wants those two sources live. Until then six of the eight answer, and the other two are absent rather than broken.

**Not ready for P4** until the design is accepted and the first three screens are estimated against real work. **Not ready to release** until the 41 criteria have evidence attached.

**What this package does not do:** it does not claim the app works, and it does not prove that two documents mean the same thing by the same id, and its prose checks reach only the number shapes they can parse: a count spelled in words, written as a range, or whose noun sits in another sentence is out of reach, as is any number canon does not hold - a test count, a corpus size, an estimate. Those are attributed to a commit or labelled a snapshot instead, and nothing checks them but a reader — the gate registers ids, and a duplicated id with divergent content passes it. The one duplicate-meaning case that is now checkable, a P0 decision re-using a product id, fails the gate. It claims that the plan is now internally consistent, that every number has one home, that every conflict is resolved or handed to you, and that every claim which has not been verified is labelled as such.

That is the difference between this pack and the last one.
