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
| 4 | `SECURITY_SPEC.md` | Threat model, permissions, SR-01…SR-21 |
| 5 | `FINAL_SRS.md` | FR-01…FR-51, NFR-01…NFR-14, use cases, traceability |
| 6 | `UI_UX_SPEC.md` | Tokens, components, 16 screens, states, RTL, accessibility |
| 7 | `DEVELOPMENT_ROADMAP.md` | P0…P8, entry and exit gates, bottom-up estimates, resources |
| 8 | `TESTING_STRATEGY.md` | Four test layers, the parity corpus, device matrix, CI gates |
| 9 | `ACCEPTANCE_CRITERIA.md` | AC-01…AC-40, method and evidence, the release gate |
| 10 | `AGENT_EXECUTION_GUIDE.md` | How to pick this up cold: invariants, conventions, per-phase checklists |
| 11 | `DECISIONS_LOG.md` | A-01…A-15 accepted, D-01/D-04/D-07/D-08/D-10 decided by Ahmed, D-02/D-03/D-05/D-06/D-09 open, S-01…S-06 superseded, requirement changes |
| 12 | `RISK_REGISTER.md` | R-01…R-32 with triggers, owners and phases |
| 13 | `P1_EXECUTION_PLAN.md` | **The greenfield P1, submitted for approval**: architecture, modules, sequence, database, playback, UI, testing, risks, revised estimates, P1 acceptance criteria |
| 14 | `FEATURE_TRACEABILITY_MATRIX.md` | All 50 audited features with a disposition each, and the 15 that need a decision |

Plus `REVISION_REPORT.md` (the seven answers) and `canon.json` (every shared number, in one place).

**Direction (23 December):** VENX 2.0 is a greenfield rebuild — new codebase, new architecture, product parity only. The migration plan, the old P1 and D-01's migration reading are superseded as S-04…S-06. Nothing is built before this plan is approved.

---

## The numbers, once

- 50 features audited: **19 Working, 9 Partially Working, 1 Not Working, 1 Missing, 20 Unverified**.
- **Eight** catalogue sources, four inside the Internet Archive: Internet Archive, Great 78, Netlabels, Musopen, Commons, LibriVox, and the two keyed ones, Jamendo and Pixabay. iTunes is a clip-only surface outside the eight; YouTube is browser-only and waits on D-05.
- **Three** themes and **three** seek surfaces in v1.
- MVP **23–31 weeks** (P0–P5). All three platforms **31–43 weeks** (P0–P8). One developer, ~15 hours a week. Four revisions are recorded in `canon.json`, each with its reason; the last one added the accessibility pass and the NFR measurements the release gate requires.
- 52 FR, 14 NFR, 40 acceptance criteria, 21 security controls, 13 tables, 32 risks, 5 open decisions.
- The new app is **Venx Player**, `com.venx.player`, installed beside the current app (`com.venx.music`), which stays as the rollback path and the behaviour reference.
- Reference device: **Samsung Galaxy A23**, named by Ahmed on 23 December.

---

## Verify it yourself

```
cd VENX_2.0_EXECUTION_PACKAGE
python3 tools/check_consistency.py     # exits 0 when every document agrees with canon.json
```

The gate checks that all fourteen documents exist, that the requirement, criterion, risk, control, table and feature counts match `canon.json`, and that no document contains a superseded figure (the old catalogue count, the old theme count, the old week counts, the old table count, the migration reading of P1).

**To change a number:** edit `canon.json`, then the owning document, then run the gate. A package that fails the gate is not delivered.

---

## What this package is not

It is not a claim that the app works. Nothing has been built. The 40 acceptance criteria have no evidence yet, and the 13 that need a physical phone cannot be run anywhere else. Every unverified claim is labelled as unverified, in every document.
