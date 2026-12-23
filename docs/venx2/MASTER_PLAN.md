# VENX 2.0 — MASTER PLAN

**Document 1 of 12 · the reference document**
Version 2.0-rev1 · 22 December 2026 · supersedes nothing, governs everything in this package
Baseline audited: `824e4d8` (383 commits), shipped build 0.2.281 / versionCode 290
New application: **Venx Player**, `com.venx.player` — a separate install beside the current app

> **Authority.** If any document in this package disagrees with this one, this one wins and the other is a defect. If this one disagrees with `canon.json`, `canon.json` wins and this is a defect. The gate that enforces this is `tools/check_consistency.py`, and it exits non-zero on any contradiction.

---

## 1. What this package is, and what changed

Ahmed read the first planning pack and found seven conflicts in it. He was right on every one. This package is the revision he asked for: the same project, re-derived, with every number in one place, every phase in one model, and every contradiction resolved or escalated to him.

### 1.1 The rebuild direction (23 December)

On 23 December Ahmed made the direction explicit: **VENX 2.0 is a new application.** New codebase, new architecture, new Kotlin implementations, new UI, new database layer, new playback engine, new tests. The existing application is a **reference for behaviour and requirements only** — not modified, not copied, not translated, not depended on at runtime. Product parity, not code parity.

**Two apps, not one.** On 23 December at 16:37 Ahmed named the new application: **Venx Player**, applicationId **`com.venx.player`**. The current app keeps `com.venx.music` and its display name, and it stays installed as the rollback path and the behaviour reference until he deletes it himself. The two installs are separate, distinguishable by name, share no storage and no database, and no document in this package describes the rebuild as replacing the old app in place.

That overturns the migration premise three documents were built on. The migration plan, P1 as a translation and D-01 as a migration depth are recorded as **S-04, S-05 and S-06**; P1 is rewritten in `P1_EXECUTION_PLAN.md`; every one of the 50 audited features now has a disposition in `FEATURE_TRACEABILITY_MATRIX.md`. The phase model below carries the revised estimates, and C-14 in §5 records the change rather than absorbing it silently.

**What this package is not:** a restatement. Every document here states its own subject and points at the one document that owns each shared fact. Where a fact is repeated for readability, the repetition is marked as a citation of the owner.

**What was verified, and what was not.** Two words are used strictly:

| Word | Means | Where it can come from |
|---|---|---|
| **Verified** | Established by running something and recording the result | The audit's evidence log (document 01 of the first pack, appendix A) |
| **Unverified** | Stated but not run here | Marked inline, with the check that would settle it |

Nothing in this package is upgraded to Verified on the strength of code that looks right. The Android application was never run: no device, emulator or Android SDK existed in the audit environment, and the JDK present was 11 against a project that requires 17.

---

## 2. The product, in one paragraph

VENX is a local-first music player: it indexes the audio already on the device, plays it through the platform's own media session, and never uploads or copies the library. Arabic is the default language. There is no account, no server and no analytics. Version 2.0 rebuilds the interface natively (Compose Multiplatform), moves the logic into a shared Kotlin core so a desktop client becomes possible, and keeps the existing JavaScript client for the web. It ships in three platforms from one core, one token file and one set of decisions.

**The promise the product is judged on:** *it plays your library reliably, looks like something you made, and tells you the truth when it fails.*

---

## 3. Canonical numbers

These are the only values any document in this package may state. They live in `canon.json`; this table is a rendering of it.

### 3.1 The application as audited

| Fact | Value | Status |
|---|---|---|
| Baseline commit / commits | `824e4d8` / 383 | Verified (bundle cloned) |
| Shipped build | 0.2.281, versionCode 290 | Verified (facts document) |
| Package, current app | `com.venx.music` | Verified (manifest). Unchanged, and it stays installed |
| **New app** | **Venx Player**, `com.venx.player` | Decided by Ahmed, 23 Dec 16:37 |
| Native language | **Java** (0 Kotlin files) | Verified (`find` returns nothing) |
| Page modules / lines | 44 / 17,930 | Verified (tree) |
| Java files / lines | 33 / 8,255 | Verified (tree) |
| CSS lines | 3,471 across 5 files | Verified (tree) |
| Node tests | 97, all passing | Verified (run) |
| JVM test methods | 60 | Verified (counted in `android/app/src/test`; not run here) |
| Bridge methods | 65 page calls / 65 implementations | Verified (mechanical diff) |
| IndexedDB | version 3, 8 stores | Verified (code + run) |
| i18n keys / unused | 738 / 111 | Verified (tool run) |
| Unnamed controls | 4 | Verified (tool run) |
| npm advisories | 5 (1 critical, 1 high, 3 moderate) | Verified (`npm audit`) |

### 3.2 The audit's verdict on the features

| Class | Count |
|---|---|
| Working | **19** |
| Partially Working | **9** |
| Not Working | **1** (YouTube search in the browser build) |
| Missing | **1** (gapless) |
| Unverified (needs a device) | **20** |
| **Total features audited** | **50** |

The audit classifies 50 features in total: 19 Working, 9 Partially Working, 1 Not Working, 1 Missing and 20 Unverified.

New findings this audit added: **8** (VX-051, VX-052, VX-053, SEC-07, AX-04, DOC-01, DOC-02, DOC-03). Two of them (VX-051, VX-052) were first written with the wrong root cause and corrected against a live fix; the correction is recorded in the audit's section 4.4 and is **not** softened anywhere in this package.

### 3.3 The catalogue

The catalogue is **eight sources**, four of them Internet Archive collections, with **no dead rows after the build agent's fixes**. They are the eight Ahmed was told:

| # | Source | Status |
|---|---|---|
| 1 | Internet Archive (`audio_music`, `etree`, `opensource_audio`) | wired |
| 2 | Great 78 Project (Archive collection) | wired |
| 3 | Netlabels (Archive collection) | wired |
| 4 | Musopen (Archive collection) | wired |
| 5 | Wikimedia Commons | wired |
| 6 | LibriVox (via the Archive's `librivoxaudio`) | wired |
| 7 | **Jamendo** | **keyed — waiting on his own key** |
| 8 | **Pixabay Music** | **keyed — waiting on his own key** |

Two surfaces sit **outside** the eight and are not counted in them:

- **iTunes** — clip-only (30-second previews). Wired, and labelled as a preview source wherever it appears.
- **YouTube** — browser/WebView only. It is the audit's one **Not Working** feature, and whether it belongs in 2.0 is decision **D-05**.

A keyed source with no key is **not queried, cannot fail and never appears as a row** (`js/catalog.js`, `searchAllSources`). That is a requirement, not an implementation detail: FR-32 and AC-31 depend on it. The figure "ten" is superseded: ten was never implemented.

### 3.4 The product in v1

| Fact | Value |
|---|---|
| Themes in v1 | **3** (Ink, Porcelain, AMOLED); Dune and Tide deferred |
| Seek surfaces in v1 | **3** (line, ring, arc); five deferred |
| Languages | 2 (Arabic default, English) |
| MVP features | **16** |
| Functional requirements | **52** (FR-01…FR-51, with FR-34 split into FR-34a and FR-34b) |
| Non-functional requirements | **14** (NFR-01…NFR-14) |
| Acceptance criteria | **40** (AC-01…AC-40) |
| Security controls | **21** (SR-01…SR-21) |
| Database tables | **13** (the eleven from the first draft, plus `queue` and `queue_item`; `track_fts` is a virtual search index on top, not a table) |
| Risks | **32** (R-01…R-32) |
| Decisions | 15 accepted (A-01…A-15), **5 decided by Ahmed** (D-01, D-04, D-07, D-08 on 23 Dec 12:52; D-10 at 16:37), 5 open (D-02, D-03, D-05, D-06, D-09), 6 superseded (S-01…S-06) |
| Reference device | **Samsung Galaxy A23** — named by Ahmed on 23 Dec as the currently available test device; not the only device the app must support |
| Features | 50 audited; **36 in v1**, 14 out (12 deferred with a phase, 2 removed with a reason). D-09 was decided on 23 Dec: Favourites is in, with FR-52 and AC-41; the other 13 stay out |

---

## 4. The phase model (one numbering, every document)

The first pack had three different phase numbering schemes. This one has one.

| Phase | What it delivers | Weeks (part-time) | Gate |
|---|---|---|---|
| **P0** | Foundations — **done** 23 Dec on `venx2-p0`: 11 modules with an enforced graph, token pipeline, three CI gates, dependency verification (582 components), test harness | 1 | Build green, 61 tests, three gates |
| **P1** | **Authorised 23 Dec 16:45** — new codebase foundations: W0 behaviour specification for all 50 features (24–34 h of its own), domain contracts, the 13-table schema, the parity corpus, the first vertical slice | 3–4 | P1-C1…P1-C12 in `P1_EXECUTION_PLAN.md` |
| **P2** | Core built from scratch: data, playback, catalogue, import, lyrics, diagnostics | 6–9 | Parity corpus green |
| **P3** | Data migration: importer for the backup the current app already writes, reconciliation in the new app | 1 | A real library imports with equal counts |
| **P4** | Compose UI: 16 screens, three themes, two languages, accessibility pass, built behind a flag | 9–13 | Every MVP screen matches the design |
| **P5** | MVP hardening, device verification, NFR measurement, release | 3 | All 40 acceptance criteria pass, 13 of them on a phone |
| **P6** | Desktop client | 4–6 | 10,000-track library opens and plays |
| **P7** | Web re-skin from shared tokens | 1–2 | Visual parity, node suite green |
| **P8** | Optimisation and scaling | 3–4 | Every NFR measured |

**MVP = P0 through P5 = 24–32 weeks part-time.** **All three platforms = 32–44 weeks.** The first figure was 18–25; five revisions later it is 24–32, and each step is in `canon.json` under `estimate_revisions` with its reason: the greenfield direction, W0 estimated on its own, the accessibility pass and the NFR measurements the release gate requires, which had no hours at all, and then Favourites entering v1 when D-09 was decided. A full-time developer roughly halves the calendar, not the effort. P4 is the widest single band (9–13 weeks); P2 is the phase the rebuild changed, and its top end is the number to plan against. From 23 December, with P0 done, the remaining MVP is **23–31 weeks**.

---

## 5. The conflict register (the audit of the audit)

Ahmed named seven. I found five more. All twelve are resolved below, each with the resolution and the document that now carries it. A resolution that changes what he gets is marked as a decision for him.

| # | Conflict | Where it was | Resolution | Type |
|---|---|---|---|---|
| C-01 | **Audit figures differ**: the audit said 19 Working / 9 Partially / 1 Not Working after correction, while the master document and the handover still said 19 / 7 / 3 | Pack 1, master §4 and handover §1 against audit §3 | The audit is the owner. Canonical: **19 / 9 / 1 / 1 / 20 = 50**. Every document now cites this table | corrected |
| C-02 | **Kotlin migration and Compose timing contradict**: the migration plan priced the native app at 7–11 weeks (shell + core) while the roadmap sold a 6–8 week MVP that includes a Compose UI the migration plan priced at 8–12 weeks on its own | Pack 1, doc 08 against docs 11/12/14 | One phase model (§4), now the greenfield one: MVP **23–31 weeks** as it stood at this correction, raised to **24–32** when Favourites entered v1 (C-14), and it contains P4. The 6–8 week figure is withdrawn as **S-01**; the migration reading is withdrawn as **S-04** | corrected, and escalated as **D-08** |
| C-03 | **Theme count differs**: the SRS made all five a Must, the MVP listed all five, and the recommendation told Ahmed to cut to three | Pack 1, docs 02/11 against 14/15 | v1 ships **three themes and three seek surfaces**; the other two and five are deferred to P8. Requirement FR-26/FR-27 re-prioritised with the reason recorded | corrected, and escalated as **D-04** |
| C-04 | **Web re-skin timing had three homes**: 1–2 weeks in the migration plan, inside a 4–6 week Phase 4 in the roadmap, and a non-existent "phase 6" in the MVP document | Pack 1, docs 08, 11, 12 | Web re-skin is **P7, 1–2 weeks**, after desktop, and explicitly outside the MVP and outside P6 | corrected |
| C-05 | **Database schema and constraint errors**: a playlist could not hold the same track twice (primary key on `(playlist_id, track_id)`), `source_id` was nullable while the validation rules demanded it, deleting a source would have cascaded into deleting the library, and there was no table for the queue that FR-15 requires to survive a restart | Pack 1, doc 04 | Corrected schema: surrogate keys, explicit `ON DELETE` behaviour, `queue` and `queue_item` tables, full-text search over `track_fts`. **13 tables** | corrected |
| C-06 | **MVP estimates contradict the roadmap**: the MVP document put the whole MVP in the same 6–8 week window the roadmap used for its Phase 1; the migration plan priced the shell alone at 2–3 and the core at 4–6 | Pack 1, docs 11, 12, 08 | Same as C-02: one model, MVP 23–31 weeks at this correction, later 24–32 (C-14) | corrected |
| C-07 | **Device testing and release criteria were missing**: acceptance criteria existed (13) but there was no device matrix, no release gate, no artefact verification list, and no statement of what each test layer cannot prove | Pack 1, docs 11, 13 | `TESTING_STRATEGY.md` (four layers, device matrix, what each cannot prove) and `ACCEPTANCE_CRITERIA.md` (40 criteria with method and evidence, plus a release gate) | added |
| C-08 | **Desktop and web were Must in the SRS but absent from the MVP** | Pack 1, doc 02 (FR-48…FR-50 marked M) | Re-prioritised to **S** (P6, P7). A Must that is not in the MVP is not a Must | corrected |
| C-09 | **"Four independent defects"** understated the audit: the audit lists eight new findings | Pack 1, doc 14 §2 | Eight new findings, named | corrected |
| C-10 | **The catalogue count drifted**: the parent brief said ten, the audit's live probes covered seven plus YouTube, and the build agent's working count was eight | Brief against audit §3.3 | **Eight sources, four inside the Internet Archive** (§3.3). "Ten" recorded as superseded. The *list* was still wrong in rev-1 — see C-13 | corrected |
| C-11 | **Two root causes in the audit were wrong** and were corrected by the build agent's live requests (Commons mime gate, LibriVox exact-title) | Audit VX-051/VX-052 | Corrected in the audit §4.4, carried into this package unchanged, and the method rule adopted: a "does not work" claim needs a control request with a value known to exist | corrected, preserved |
| C-12 | **The UI designs showed five theme swatches** while the recommendation said three | Pack 1, design mockup against doc 14 | The design keeps five as the eventual set; `UI_UX_SPEC.md` states three ship in v1 and marks the other two deferred, so the design is a target, not a v1 claim | corrected |
| C-14 | **The rebuild premise was wrong**: three documents assumed a Java→Kotlin migration of the existing application, while Ahmed's direction is a greenfield rebuild — new code, new architecture, product parity only | Ahmed's directive, 23 Dec, against pack 1 doc 08, P1 and D-01 | Migration plan, P1 scope and D-01's reading recorded as **S-04, S-05, S-06**; P1 rewritten in `P1_EXECUTION_PLAN.md`; all 50 features dispositioned in `FEATURE_TRACEABILITY_MATRIX.md`; estimates revised from 18–25 to **24–32 weeks**, in five recorded steps | corrected, and escalated as **D-01**, **D-09**, **D-10** |
| C-13 | **The catalogue list drifted, not only the count**: rev-1 named iTunes, Internet Archive, Great 78, Netlabels, Musopen, LibriVox, Commons and YouTube — substituting iTunes and YouTube for **Jamendo and Pixabay**, the two keyed sources he registers himself. Those two appeared nowhere in the package | This package, rev-1, against `js/catalog.js` | The promised eight restored, each with its status (§3.3); iTunes kept as a clip-only line and YouTube as a browser-only line, both outside the eight. Recorded as **A-10**, superseded as **S-03** | corrected |

**Nothing was deleted without a reason.** Every requirement that changed priority, and every claim that was withdrawn, is recorded in `DECISIONS_LOG.md` under its own ID.

---

## 6. The document map

Each document owns its subject. Where two documents touch the same fact, one owns it and the other cites it.

| # | Document | Owns | Must not restate |
|---|---|---|---|
| 1 | `MASTER_PLAN.md` (this) | Scope, canonical numbers, phase model, conflict register, reading order | Requirements detail, schema detail, test detail |
| 2 | `FINAL_ARCHITECTURE.md` | Modules, interfaces, threading, error model, ADRs A-01…A-09 | Schema, requirements text |
| 3 | `DATABASE_SPEC.md` | Tables, constraints, indexes, invariants, migration, backup | Playback rules, UI |
| 4 | `SECURITY_SPEC.md` | Threat model, permissions, exposure, controls SR-01…SR-21 | Roles matrix detail beyond the summary |
| 5 | `FINAL_SRS.md` | Requirements FR-01…FR-51, NFR-01…NFR-14, use cases, traceability | Phase timing (cites MASTER §4) |
| 6 | `UI_UX_SPEC.md` | Tokens, components, screens, states, platform adaptation, design-to-requirement map | Requirements text |
| 7 | `DEVELOPMENT_ROADMAP.md` | Phase contents, dependencies, entry/exit, estimates, resources | Phase model itself (cites MASTER §4) |
| 8 | `TESTING_STRATEGY.md` | Test layers, device matrix, fixtures, CI gates, what each layer cannot prove | Acceptance thresholds (cites AC doc) |
| 9 | `ACCEPTANCE_CRITERIA.md` | AC-01…AC-40 with method and evidence, release gate | Test mechanics |
| 10 | `AGENT_EXECUTION_GUIDE.md` | How a new agent picks this up: reading order, invariants, conventions, per-phase checklist | Any product decision |
| 11 | `DECISIONS_LOG.md` | Every decision, its status, rationale, alternatives, history | Implementation detail |
| 12 | `RISK_REGISTER.md` | R-01…R-32 with triggers, owners, phase |
| 13 | `P1_EXECUTION_PLAN.md` | The greenfield P1: architecture breakdown, module responsibilities, sequence, database, playback and UI strategy, testing, risks, revised estimates, P1 acceptance criteria |
| 14 | `FEATURE_TRACEABILITY_MATRIX.md` | All 50 audited features with a disposition each, and the 13 that need Ahmed's confirmation | Mitigation implementation |

---

## 7. Reading order

**Ahmed, ten minutes:** this document, §3 and §4, then `DECISIONS_LOG.md` §2 (the eight open decisions).
**Ahmed, an hour:** add `DEVELOPMENT_ROADMAP.md` and `ACCEPTANCE_CRITERIA.md`.
**A new agent, first day:** this document → `AGENT_EXECUTION_GUIDE.md` → `P1_EXECUTION_PLAN.md` → `FINAL_ARCHITECTURE.md` → `DATABASE_SPEC.md` → `FINAL_SRS.md`.
**Before writing any code:** `FEATURE_TRACEABILITY_MATRIX.md`, because a feature with no disposition is a feature that will be invented.
**A reviewer:** `FINAL_SRS.md` against `UI_UX_SPEC.md` against `ACCEPTANCE_CRITERIA.md`, then `SECURITY_SPEC.md` against the manifest.

---

## 8. Rules this package follows

1. **No deletion without a record.** A requirement that is dropped or downgraded carries an entry in `DECISIONS_LOG.md` with the reason and who decided.
2. **No invented results.** A test that was not run says so. A number that was measured says where.
3. **Verified and Unverified are separate columns**, never merged.
4. **Every decision keeps its history.** Superseded decisions stay in the log with the date they were replaced.
5. **No duplication without an owner.** §6 says who owns what.
6. **This document is the reference.** A conflict with it is a defect in the other document.
7. **Unresolvable conflicts go to Ahmed** as a numbered decision, never as a silent choice.
8. **The application is not touched.** No code, no database, no migration. This package is documents.
9. **Nothing is built before Ahmed approves this package.** P0 does not start on a verbal yes.

---

## 9. What is open

| Open | Count | Where |
|---|---|---|
| Decisions for Ahmed | 5 open (D-02, D-03, D-05, D-06, D-09); 5 already decided by him on 23 Dec | `DECISIONS_LOG.md` §2.1 and §2.2 |
| Unverified claims that need a device | 20 features, 13 acceptance criteria | `ACCEPTANCE_CRITERIA.md` §5 |
| Estimates with wide bands | 2 phases (P4, P6) | `DEVELOPMENT_ROADMAP.md` §6 |
| Items in the build agent's hands | 7 audit findings | `DECISIONS_LOG.md` §5 |

---

## 10. Change log

| Date | Version | Change |
|---|---|---|
| 21 Dec 2026 | 1.0 | First planning pack (16 documents, 3 designs) |
| 22 Dec 2026 | 2.0-rev1 | This package: twelve conflicts resolved, one phase model, canonical numbers, corrected schema, testing and acceptance documents added, eight decisions escalated |
| 23 Dec 2026 | 2.1-rev1 | Greenfield rebuild: migration premise withdrawn (S-04…S-06), P1 rewritten, 50 features dispositioned, estimates revised, D-09 and D-10 raised |
| 23 Dec 2026 | 2.2-rev1 | D-01, D-04, D-07 and D-08 recorded as decided by Ahmed (12:52, with the source), the reference device named, W0 estimated on its own |
| 23 Dec 2026 | 2.5-rev1 | P1 authorised by Ahmed ("كمل", 16:45): W0 started on the 35 features that have a requirement; the 15 outside the SRS stay untouched pending D-09 |
| 23 Dec 2026 | 2.4-rev1 | D-10 decided by Ahmed: the new app is Venx Player, `com.venx.player`, a separate install beside the current app; identity swept through every document |
| 23 Dec 2026 | 2.3-rev1 | Build-side technical review answered: Arabic normalised search columns, queue persistence and shuffle permutation, web queue rule, single-writer enforcement, bounded media parsing (SR-21), keystore-wrapped keys, measurable acceptance criteria, corpus capture method, accessibility and NFR hours; estimates to 23–31 / 31–43 weeks |

**How to change a number in this package:** change `canon.json`, then the owning document, then run `python3 tools/check_consistency.py`. A package that fails the gate is not delivered.
