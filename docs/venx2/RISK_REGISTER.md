# VENX 2.0 — RISK REGISTER

**Document 12 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: the 32 risks (R-01 … R-32), their triggers, owners and phases. Mitigations that are decisions live in `DECISIONS_LOG.md`; mitigations that are tests live in `TESTING_STRATEGY.md`.

---

## 1. How this register works

Likelihood (L) and impact (I) are scored 1–5. Score = L × I. Anything at 12 or above is reviewed at every phase gate; anything at 20 or above blocks the phase until it has a mitigation with an owner.

A risk is not closed by hoping. It is closed when its trigger can no longer fire, or when the phase that carried it is done and the evidence says it did not.

---

## 2. Technical risks

| ID | Risk | L | I | Score | Trigger (how we would know) | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-01** | The Compose port takes longer than 12 weeks | 4 | 4 | 16 | The first three screens exceed 30 hours | Re-estimate at the three-screen checkpoint; the port is per-screen behind a flag, so a slow screen does not block the others | Developer | P4 |
| **R-02** | The shared core's queue still diverges from the old app in an edge case | 3 | 4 | 12 | A parity-corpus difference | The corpus covers 40 recorded sequences; differences are red builds, not review comments | Developer | P2 |
| **R-03** | Device-only behaviour (notification, Bluetooth, background) does not work as Media3 documents | 3 | 4 | 12 | A Device criterion failing on the reference phone | P5 exists as its own phase with a fix budget of 10 hours; the device is in the matrix from P0 | Developer | P5 |
| **R-04** | Gapless playback (FR-17) turns out to need per-format handling | 3 | 3 | 9 | AC-17 fails for one format | Designed as pre-prepare in the engine; if it needs format-specific work, it moves to P8 with Ahmed's agreement | Developer | P4 |
| **R-05** | SQLite on the reference device lacks FTS5 | 1 | 4 | 4 | The FTS test fails at P0 | **Closed 23 Dec: the trigger fired.** AOSP's framework SQLite ships FTS3 and FTS4 with extension loading disabled, so the schema uses FTS4 over the normalised columns. The fallback this row named, an indexed `LIKE`, was not taken and is not needed: FTS4 keeps a real index with field-priority ordering, where `LIKE` would have meant a table scan and a re-stated NFR-03. The build side ran an Arabic `MATCH` against FTS4 and got the expected row on 23 Dec; the claim is theirs, recorded here as their evidence rather than as this document's verification | Developer | P0, closed |
| **R-06** | The import cannot match enough tracks, leaving playlists half-empty | 3 | 4 | 12 | The reconciliation report shows more than 10% unmatched on a real library | Match by path, then by metadata with a duration tolerance; unmatched entries are reported, never invented | Developer | P3 |
| **R-07** | A migration corrupts a real library | 2 | 5 | 10 | Any migration test failing against the previous-version fixture | Migrations are forward-only, transactional, and tested against a checked-in database file; the old app stays installed as the rollback | Developer | P3, P4 |
| **R-08** | Performance misses NFR-01…NFR-07 on a mid-range phone | 3 | 3 | 9 | A measured NFR outside its threshold | Measured, not assumed; misses become known limitations or P8 work | Developer | P5, P8 |
| **R-31** | **Behaviour drift**: with no code inherited, a feature is rebuilt differently and nobody notices until a user does | 4 | 4 | 16 | A parity-corpus difference, or a user reporting behaviour the old app had | The W0 behaviour specification plus the corpus plus a per-feature acceptance criterion; nothing is "done" without a criterion that names the behaviour | Developer | P1–P5 |
| **R-32** | **Specification debt**: 50 features must be written down before they are built, and a rushed W0 makes every later phase invent behaviour | 3 | 4 | 12 | A P1 exit review where a retained feature has no written behaviour | W0 is a P1 exit criterion (P1-C1, P1-C2), not a document to write later | Developer | P1 |
| **R-09** | The desktop audio backend cannot cover FLAC or OGG without a copyleft obligation | 3 | 3 | 9 | D-02 answered late, or a format test failing | D-02 is answered before P6 starts; the `AudioEngine` interface makes the backend swappable | Ahmed (D-02) | P6 |

---

## 3. Product and scope risks

| ID | Risk | L | I | Score | Trigger | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-10** | Scope grows during P4 (a new screen, a new feature) | 4 | 3 | 12 | A requirement appearing that is not in the SRS | Nothing enters P4 without a `D-xx` and an estimate; the SRS is the list | Ahmed | P4 |
| **R-11** | The three-theme decision is reversed after P4, doubling the contrast and screenshot work | 2 | 3 | 6 | D-04 reopened after the port | D-04 is answered before P4; the deferred themes are P8 work, already priced | Ahmed (D-04) | P4 |
| **R-12** | The native app loses a behaviour the WebView had, and nobody notices until release | 3 | 4 | 12 | A parity corpus entry or a Device criterion failing | The corpus is the guard; every old behaviour is either reproduced or recorded as intentionally dropped | Developer | P2–P5 |
| **R-13** | Arabic and RTL quality slips because the developer is not a native speaker | 3 | 3 | 9 | Screenshot review in Arabic | Native review at P4; every screen is signed off in both languages | Ahmed or a reviewer | P4 |
| **R-14** | The product's promise ("local-first, no account") is quietly eroded by a feature request | 2 | 4 | 8 | Any proposal involving a server or an account | ADR-06 and SR-15; a server is a decision, not a task | Ahmed | all |

---

## 4. External and dependency risks

| ID | Risk | L | I | Score | Trigger | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-15** | A catalogue source changes its API, or a keyed source rejects the user's key | 4 | 3 | 12 | A control query failing in CI, or a keyed source returning an error | Per-source health plus a control query per source; a bad or revoked key is reported on that source only, and the other seven keep working | Developer | P2 onward |
| **R-16** | A source disappears entirely | 3 | 2 | 6 | Repeated control-query failure with no fix | Disable it in the build; the requirement says eight sources, and losing one is reported, not hidden | Developer | P2 |
| **R-17** | Wikimedia Commons or the Archive rate-limits the app | 3 | 2 | 6 | Busy responses above a threshold | One retry, a per-source timeout, and busy reported as a retryable failure | Developer | P2 |
| **R-18** | A dependency ships a vulnerability after the audit | 3 | 3 | 9 | `npm audit` or Gradle verification failing | Advisories gate at high; lockfiles; dependency verification metadata | Developer | all |
| **R-19** | YouTube's terms change and the source becomes a liability | 3 | 3 | 9 | A terms change, or a takedown notice | D-05 recommends dropping it in 2.0; the source is behind a flag either way | Ahmed (D-05) | P2 |

---

## 5. Data and privacy risks

| ID | Risk | L | I | Score | Trigger | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-20** | Diagnostics exported for support leak a file path or a track title | 2 | 4 | 8 | The scrub test failing | SR-12 with a fixture containing planted secrets; the exporter is tested, not trusted | Developer | P5 |
| **R-21** | A user's library is lost by a bad restore | 2 | 5 | 10 | Restore tests failing, or a report of a lost library | Restore is additive by default; replace needs a typed confirmation; the old app stays installed until confirmed | Developer | P3 |
| **R-22** | The database reaches a cloud backup without the user knowing | 2 | 4 | 8 | Backup rules reviewed, or a device showing a cloud copy | SR-14 excludes the database from auto-backup; the only backup is user-initiated | Developer | P4 |
| **R-23** | The web client's browser storage is cleared by the browser, and the user thinks data was lost | 3 | 2 | 6 | A support question about an empty web library | The web client says it is a browser library and offers export; no promise of permanence | Developer | P7 |

---

## 6. Security risks

| ID | Risk | L | I | Score | Trigger | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-24** | An exported component is invoked by another app | 2 | 3 | 6 | The intent-fuzz test succeeding | SR-05 minimises exported components and guards the rest | Developer | P4 |
| **R-25** | A malicious audio file or response exploits a parser | 2 | 5 | 10 | A crash on a hostile fixture | Hostile fixtures in CI; typed parsing; no HTML from a source is rendered | Developer | P2–P4 |
| **R-26** | A download delivers something other than audio | 2 | 4 | 8 | The integrity test failing | SR-17: temp file, type and size check, then move | Developer | P4 |
| **R-27** | The release key is lost or leaked | 1 | 5 | 5 | A signing failure, or a key in a repository | Key held offline; documented recovery; no key in CI logs | Ahmed | P5 |

---

## 7. Schedule and delivery risks

| ID | Risk | L | I | Score | Trigger | Mitigation | Owner | Phase |
|---|---|---|---|---|---|---|---|---|
| **R-28** | The named device is not physically with the builder when P5 needs it, and the release slips | 2 | 4 | 8 | P1-C10 or P5 starting with no phone in hand | Ahmed named the Samsung Galaxy A23 as available on 23 Dec; the residual risk is logistics, and P1-C10 is carried rather than faked if the phone is absent | Ahmed | P1, P5 |
| **R-29** | Only one person can work on this, and a two-week gap resets context | 4 | 3 | 12 | No commit for 14 days | This package is written so a cold reader can resume: `AGENT_EXECUTION_GUIDE.md` §10 is the first-day path | Ahmed | all |
| **R-30** | The estimate is wrong in the same way the first one was: a plausible number that hides a phase | 3 | 4 | 12 | Any phase exceeding its upper band | Bottom-up hours per work item; a public re-estimate trigger list (`DEVELOPMENT_ROADMAP.md` §8); the band, never a single number | Developer | all |

---

## 8. The five that matter most

| Risk | Score | Why it matters |
|---|---|---|
| **R-01** Compose port overruns | 16 | It is 44–48% of the MVP effort and the widest band in the plan |
| **R-28** No device at P5 | 16 | 13 criteria cannot be run without one; the release simply cannot be signed |
| **R-02** Queue divergence | 12 | The queue is the product's most-repaired rule; a divergence is the defect class returning |
| **R-12** Silent behaviour loss | 12 | The failure mode this package exists to prevent |
| **R-30** The estimate is wrong again | 12 | Ahmed was sold a number once; a second wrong number costs more than the first |

---

## 9. Closed and carried

| Item | Status |
|---|---|
| "The WebView seam is acceptable if documented" | Closed by ADR-01 |
| "The MVP can be done in a shorter window" | Closed by `MASTER_PLAN.md` §4 and D-08 |
| "Ten catalogue sources" | Closed: eight sources, four inside the Internet Archive |
| "The catalogue sources cannot work" (VX-051, VX-052 as first diagnosed) | Closed by the corrected diagnoses in `FINAL_ARCHITECTURE.md` §7 |
| "2.0 is a Kotlin migration of the existing app" | Closed by the 23 Dec greenfield directive: S-04, S-05, S-06 |
| Device verification | **Carried**, and it is the largest carried risk in the project |

---

## 10. Review cadence

- Every phase gate: R-01, R-02, R-12, R-28, R-30 are read aloud against the evidence.
- Any new risk gets the next free id and an owner; nothing is added without one.
- A risk whose phase has passed is either closed with a note or re-assigned; it is not left with a stale phase number.
