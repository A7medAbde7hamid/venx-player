# VENX 2.0 — EXECUTION PACKAGE

**Revision of the VENX planning pack · 22 December 2026**

Ahmed read the first pack and found seven conflicts in it. This package settles them, plus five more I found while checking, and replaces the first pack as the reference.

---

## Start here

| If you have | Read |
|---|---|
| 10 minutes | `MASTER_PLAN.md` §3–§5, then `DECISIONS_LOG.md` §2 (the eight decisions waiting for you) |
| 1 hour | `REVISION_REPORT.md` — the seven answers, in order |
| A day, as the builder | `AGENT_EXECUTION_GUIDE.md` §10 |

---

## The documents

| # | File | Owns |
|---|---|---|
| 1 | `MASTER_PLAN.md` | Scope, canonical numbers, phase model, the twelve conflicts, reading order. **The reference: if another document disagrees, this one wins** |
| 2 | `FINAL_ARCHITECTURE.md` | Modules, interfaces, threading, errors, the two corrected root causes, ADR-01…ADR-09 |
| 3 | `DATABASE_SPEC.md` | 13 tables, constraints, indexes, invariants, migration, backup |
| 4 | `SECURITY_SPEC.md` | Threat model, permissions, SR-01…SR-22 |
| 5 | `FINAL_SRS.md` | FR-01…FR-52 (FR-34 split into a and b), NFR-01…NFR-14, use cases, traceability |
| 6 | `UI_UX_SPEC.md` | Tokens, components, 16 screens, states, RTL, accessibility |
| 7 | `DEVELOPMENT_ROADMAP.md` | P0…P8, entry and exit gates, bottom-up estimates, resources |
| 8 | `TESTING_STRATEGY.md` | Four test layers, the parity corpus, device matrix, CI gates |
| 9 | `ACCEPTANCE_CRITERIA.md` | AC-01…AC-41, method and evidence, the release gate |
| 10 | `AGENT_EXECUTION_GUIDE.md` | How to pick this up cold: invariants, conventions, per-phase checklists |
| 11 | `DECISIONS_LOG.md` | A-01…A-28 accepted, D-01/D-04/D-07/D-08/D-10 decided by Ahmed, D-09 decided by main under the handover he gave on 23 Dec, D-02/D-03/D-05/D-06 open, S-01…S-06 superseded, requirement changes |
| 12 | `RISK_REGISTER.md` | R-01…R-32 with triggers, owners and phases |
| 13 | `P1_EXECUTION_PLAN.md` | **The greenfield P1, submitted for approval**: architecture, modules, sequence, database, playback, UI, testing, risks, revised estimates, P1 acceptance criteria |
| 14 | `FEATURE_TRACEABILITY_MATRIX.md` | All 50 audited features with a disposition each, and the ones that need a decision |
| 15 | `P1_W0_BEHAVIOUR_SPEC.md` | The behaviour each P1 feature is built from: F-01…F-50 and FR-01…FR-52 as behaviour, with the corpus query each is tested with |
| 16 | `P1_C2_CORPUS_CAPTURE.md` | The parity corpus, captured from the old web build: six files, 101 cases at 23 December (a snapshot - the corpus grows in P2), reproducible |
| 17 | `P1_C3_MODEL_AND_UNIT_GATE.md` | The `core:model` assignment and the unit gate, written for the toolchain agent and governed by the plan and the behaviour spec |
| 18 | `P1_C3_FINDINGS.md` | The two findings that assignment handed forward, with the corpus case that shows each, and what the queue machine can and cannot do about them |
| 19 | `P1_QUEUE_STATE_MACHINE.md` | The queue specification the state machine and its tests were written against |
| 20 | `REVISION_REPORT.md` | The seven answers, and the claims this package withdrew with the reason |

This page is the twenty-first. `canon.json` holds every shared number and `tools/check_consistency.py` checks all twenty-one against it.

**Five files sit in `docs/venx2/` without being part of the package**, because they record P0, process and a standing product constraint rather than the P1 specification: `CI_GATES.md` (how the CI gates run), `DECISIONS_P0.md` (the decisions taken while P0 was built, under the `P0-` prefix), `P0_FOUNDATIONS.md` (the P0 build record), `01_CURRENT_APPLICATION_AUDIT.md` (the audit of the current app, and the source of every feature id) and `PRODUCT_CONSTRAINTS.md` (the two things Ahmed ruled out on 24 December, and the order in which the published privacy policy changes against the build). They are read as provenance, and the gate reads their ids; they are not part of what is being approved. **`PRODUCT_CONSTRAINTS.md` is not provenance — read it before adding a dependency, a screen or a permission.**

**Direction (23 December):** VENX 2.0 is a greenfield rebuild — new codebase, new architecture, product parity only. The migration plan, the old P1 and D-01's migration reading are superseded as S-04…S-06. Nothing is built before this plan is approved.

---

## The numbers, once

- 50 features audited: **19 Working, 9 Partially Working, 1 Not Working, 1 Missing, 20 Unverified**.
- **Eight** catalogue sources, four inside the Internet Archive: Internet Archive, Great 78, Netlabels, Musopen, Commons, LibriVox, and the two keyed ones, Jamendo and Pixabay. iTunes is a clip-only surface outside the eight; YouTube is browser-only and waits on D-05.
- **Three** themes and **three** seek surfaces in v1.
- MVP **24–32 weeks** (P0–P5). All three platforms **32–44 weeks** (P0–P8). One developer, ~15 hours a week. Five estimate revisions are recorded in `canon.json`, each with its reason; the last one moved the MVP up a week when Favourites entered v1 under D-09.
- 53 FR, 14 NFR, 41 acceptance criteria, 22 security controls, 13 tables, 32 risks, 4 open decisions.
- The new app is **Venx Player**, `com.venx.player`, installed beside the current app (`com.venx.music`), which stays as the rollback path and the behaviour reference.
- Reference device: **Samsung Galaxy A23**, named by Ahmed on 23 December.

---

## Verify it yourself

```
python3 tools/check_consistency.py                  # from the package, or from the repo root
python3 tools/check_consistency.py --package docs/venx2
```

One file, Python 3 standard library only. It exits 0 when the package agrees with `canon.json` and 1 otherwise, naming each disagreement.

What it checks: that every document exists; that the requirement, criterion, risk, control, table and feature counts match `canon.json`; that no document contains a superseded figure (the old catalogue count, the old theme count, the old week counts, the old table count, the migration reading of P1); that each document's declared id range matches the rows it actually has; that the decision ids in `DECISIONS_LOG.md` and `canon.json` match in both directions, by id and not by count; and that every id-shaped token anywhere in the package is registered by some document.

**Run it in the layout it will live in, not the layout it was authored in.** The script finds the package itself, beside `tools/` or in `docs/venx2/` next to it, and `--package` overrides that. A gate run against the author's tree is only a claim about that tree: the first run against the landed repository found a file the package did not contain, and the check was right and the tree was incomplete. Documents must not invent ids, even as examples, because the check cannot tell a hypothetical id from a real one.

**The gate's scope and the package's scope move together.** The script reads the files in the package directory, so a file that is not there is not checked, and a script that reads a file the package does not yet carry fails on the tree it runs against. A new document and the check that covers it land in the same commit, or the gate reports on a package that no longer exists.

**To change a number:** edit `canon.json`, then the owning document, then run the gate. A package that fails the gate is not delivered.

---

## What this package is not

It is not a claim that the app works. Nothing has been built. The 41 acceptance criteria have no evidence yet, and the 13 that need a physical phone cannot be run anywhere else. Every unverified claim is labelled as unverified, in every document.
