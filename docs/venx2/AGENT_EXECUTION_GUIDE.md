# VENX 2.0 — AGENT EXECUTION GUIDE

**Document 10**
Version 2.0-rev1 · 22 December 2026
Audience: whoever builds this, human or agent. If you are an agent picking this project up cold, read this document second, after `MASTER_PLAN.md`.

---

## 1. In one page

You are building VENX 2.0: a local-first music player. The phone app is being rebuilt with a native Compose interface over a shared Kotlin core; a desktop client and a re-skinned web client follow. There is no server, no account and no telemetry, and adding any of them is a decision for Ahmed, not for you.

**Read in this order:** `MASTER_PLAN.md` (scope, numbers, phases) → this document → `FINAL_ARCHITECTURE.md` → `DATABASE_SPEC.md` → `FINAL_SRS.md`. Keep `ACCEPTANCE_CRITERIA.md` open while you work; it is what "done" means.

**The three things that will get you fired by the project:** inventing a test result, changing a number without changing `canon.json`, and building something Ahmed has not approved.

---

## 2. Before you write a line

| Check | Where |
|---|---|
| Which phase am I in, and what is its exit gate? | `DEVELOPMENT_ROADMAP.md` §3 |
| Is the decision I need already taken? | `DECISIONS_LOG.md` (A-xx accepted, D-xx open) |
| Is the requirement I am implementing written down? | `FINAL_SRS.md` |
| Is there a schema consequence? | `DATABASE_SPEC.md` — and a schema change needs a migration plus an entry in the decisions log |
| Is there a security consequence? | `SECURITY_SPEC.md` |
| How will this be proven? | `ACCEPTANCE_CRITERIA.md` — find the criterion first, not after |

If the answer to "which criterion proves this?" is "none", stop and write the criterion before the code.

---

## 3. Invariants you must not break

From `FINAL_ARCHITECTURE.md` §16 and `DATABASE_SPEC.md` §4, in the order they are most often broken:

1. **One queue owner.** `Queue` writes queue state; nothing else does.
2. **Milliseconds everywhere**, with the unit in the field name (`positionMs`). No bare `Long`.
3. **Empty ≠ failed ≠ not-asked.** Use `VenxResult`; never return an empty list for a failure.
4. **No SQL outside `core:data`.**
5. **No raw colour, spacing or duration outside `core:design`.**
6. **No dependency edge backwards** in the module graph.
7. **Every source has a control query**, and CI runs it.
8. **The old app's data is never read directly**; it is exported and imported.
9. **Diagnostics never records a path, a title or a device id.**
10. **No code from the old application.** It is a behaviour reference; `checkProvenance` fails the build if a copied file, an old package name or a Capacitor import appears in the new tree.

Each of these has a CI check or a test. If you find one that does not, adding the check is part of the work.

---

## 4. Conventions

### 4.1 Code

- Kotlin only in the new native code. The web client stays JavaScript.
- Suspend functions for anything that touches IO; no `runBlocking` in production code.
- One public type per file, file named after the type.
- Errors are values (`VenxResult`), not exceptions, at module boundaries. Exceptions inside a module are fine.
- Comments explain *why*, never *what*. A comment that restates the code is deleted.
- No new dependency without a line in the pull request saying what it buys and what it costs. A dependency with a copyleft licence on the desktop needs D-02's answer first.

### 4.2 Tests

- A defect fix starts with a test that fails.
- An S1 or S2 defect gets a regression test that names the criterion it protects.
- The parity corpus is data, not code: add entries to the JSON files, do not write a second implementation to compare against.
- A test that cannot run in CI (device tests) is recorded with its device and its evidence, not skipped silently.

### 4.3 Documents

- A decision goes in `DECISIONS_LOG.md` with its reason and the alternatives rejected.
- A number goes in `canon.json` first, then the document, then run `python3 tools/check_consistency.py`.
- A requirement change gets a row in `DECISIONS_LOG.md` §4. Nothing is deleted without a row.

---

## 5. What you must not do

| Never | Why |
|---|---|
| Modify the current application at all, or copy, translate or import its code | It is the rollback path and the behaviour reference, and the 23 Dec directive forbids touching or reusing it |
| Run a database migration on a user's device without a tested rollback | Data loss is the one unrecoverable failure |
| Mark a feature done without its acceptance criterion's evidence | This is the failure the whole package exists to prevent |
| Report a device behaviour you have not observed | 20 features in the audit are Unverified for exactly this reason |
| Add a server, an account, analytics or a crash reporter | ADR-06, SR-15: it is a product change, not a technical one |
| Delete a requirement or a decision to make a phase easier | It needs a documented reason and Ahmed's agreement |
| Change `canon.json` to match a document | The other direction: the document is wrong |
| Change the current app's package id or display name | It stays `com.venx.music` and stays installed: it is the rollback path and the behaviour reference. The new app is **Venx Player**, `com.venx.player`, a separate install beside it |
| Ship a build with a known S1 | The release gate forbids it |

---

## 6. Per-phase checklist

### P0 — Foundations
- [ ] Modules exist and the graph is enforced by a failing test when reversed
- [ ] `tokens.json` generates Kotlin and CSS byte-identically on two runs
- [ ] `checkUnits` catches a bare `Long` position
- [ ] Dependency verification metadata committed
- [ ] The 60 placeholder slots in `testing/jvm` are wired to run. They assert nothing yet: green here means the harness runs, not that behaviour is verified

### P1 — New codebase foundations
- [ ] All 50 features have a disposition and, where retained, a written behaviour specification
- [ ] The parity corpus is captured as data: one case per behaviour and per edge case in W0, count recorded in `P1_C2_CORPUS_CAPTURE.md`. No fixed total: a total invites padding
- [ ] `core:model` compiles with unit-typed positions; `checkUnits` catches a bare `Long`
- [ ] The 13-table schema exists with a failing-state test per invariant
- [ ] The queue state machine passes the corpus against a fake engine
- [ ] The old app's backup file imports with a full reconciliation report
- [ ] One vertical slice works on the device: scan → database → list → play
- [ ] `checkProvenance` is green, and a human has looked too

### P2 — Shared core
- [ ] 13 tables created by SQLDelight; constraints tested by attempting the invalid state
- [ ] Queue survives restore in a JVM test; stale generation ignored
- [ ] The six keyless sources pass their control query; the two keyed ones pass with a key, or their exclusion is recorded and printed
- [ ] Parity corpus green

### P3 — Migration
- [ ] Exporter shipped in the current app (build agent)
- [ ] Dry run, then commit, in one transaction
- [ ] Reconciliation report accounts for every entry
- [ ] A real library imports with equal counts

### P4 — Compose UI
- [ ] All 16 screens built against the design pack, behind a flag; nothing carries over from the old interface
- [ ] Every screen in empty, loading, error and populated states
- [ ] Three themes, two languages, RTL, 1.3× font scale
- [ ] Zero unnamed controls; contrast measured per token pair

### P5 — Hardening
- [ ] The 13 Device criteria run on the matrix
- [ ] Every NFR measured or recorded as not measured
- [ ] Release gate signed with evidence attached

### P6 — Desktop
- [ ] D-02 answered before the first line of audio code
- [ ] 10,000-track benchmark within NFR thresholds
- [ ] Cross-platform export/import round trip

### P7 — Web
- [ ] Tokens replace the two stacked stylesheets
- [ ] 97 node tests green
- [ ] Zero high advisories; CSP in place

### P8 — Optimisation
- [ ] Every NFR measured and recorded
- [ ] Deferred design items shipped or explicitly re-deferred

---

## 7. How to ask a question

1. Check `DECISIONS_LOG.md` first. Most questions are already answered.
2. If it is a technical choice within the phase, take it, record it as `A-xx`, and say so in your report.
3. If it changes scope, cost, licensing or what Ahmed receives, it is a `D-xx`: state the options, the cost of each, and your recommendation. Do not pick one and move on.
4. If it is a conflict between two documents, `MASTER_PLAN.md` wins and the other document is the defect; fix it and note it.
5. If you cannot proceed without the answer, do the independent work first and report the blocker with what you already know.

---

## 8. How to report

Every report states, in this order:

1. **What is done**, with the criterion ids and their evidence.
2. **What is not done**, and why.
3. **What changed** in the documents or in `canon.json`.
4. **What you could not verify**, explicitly.
5. **What you need decided**, as `D-xx` options.

A report that says "all good" without evidence is worse than no report: it moves the checking burden back onto Ahmed, which is the thing this project is trying to remove.

---

## 9. Where the assets are

| Asset | Path |
|---|---|
| This package | `VENX_2.0_EXECUTION_PACKAGE/` |
| Canonical numbers | `VENX_2.0_EXECUTION_PACKAGE/canon.json` |
| Consistency gate | `VENX_2.0_EXECUTION_PACKAGE/tools/check_consistency.py` |
| The first pack (16 documents) | `VENX_NEW_VERSION_PLANNING/` |
| Design source (HTML, editable) | `VENX_NEW_VERSION_PLANNING/design/mobile.html`, `desktop.html`, `web.html` |
| Design tokens | `VENX_NEW_VERSION_PLANNING/design/tokens.json`, `tokens.css`, `Theme.kt` |
| Rendered screens (16) | `VENX_NEW_VERSION_PLANNING/design/*.jpg` |
| Design book | `VENX_NEW_VERSION_PLANNING/design/VENX_DESIGN_BOOK.pdf` |

Everything in that table except the audit was **delivered as an artefact, not committed to this repository**: the first pack, its design sources, the rendered screens and the design book were handed over on 21 December and live in the delivered zip. The paths name what is inside that zip, so a reader who cannot find them here is not looking in the wrong place. The audit is different: it is in the tree, at the path above, because every feature id in `FEATURE_TRACEABILITY_MATRIX.md` is a citation of it.
| Audit and evidence log | `docs/venx2/01_CURRENT_APPLICATION_AUDIT.md` |
| The current application | the repository at commit `824e4d8` (read-only for this project) |

---

## 10. Your first day

1. Read `MASTER_PLAN.md`, then this document, then `FINAL_ARCHITECTURE.md`.
2. Open `ACCEPTANCE_CRITERIA.md` and read the 13 Device criteria; they shape everything.
3. Check `DECISIONS_LOG.md` §2: if D-01, D-02 or D-07 are unanswered, you cannot start P0 or P6, and you should say so rather than guess.
4. Run `python3 tools/check_consistency.py` and confirm it exits 0. If it does not, the package is broken; fix the package before the code.
5. Write down, in one paragraph, what you think the phase gate is. Compare it with `DEVELOPMENT_ROADMAP.md`. If they differ, your reading is wrong.

---

## 11. The one rule above all others

**Do not tell Ahmed something is done unless you can show him the evidence.** He is relying on these documents to decide whether to spend months of his life on this. A plausible sentence that turns out to be wrong costs him more than a slow week.
