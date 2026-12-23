# VENX 2.0 — DECISIONS LOG

**Document 11**
Version 2.0-rev1 · 22 December 2026

Every decision in this project, with its status, its reason, the alternatives that were rejected, and the date. Nothing is deleted: a decision that no longer holds is marked **Superseded** and stays.

**Status vocabulary**

| Status | Means | Who closes it |
|---|---|---|
| **Accepted** (A-xx) | Taken by the technical manager within the authority of this phase; reversible; does not change what Ahmed gets | Recorded here, reviewable by Ahmed |
| **Open** (D-xx) | Needs Ahmed. It changes scope, cost, licensing, or the product he receives | Ahmed |
| **Superseded** (S-xx) | Was true in the first pack, no longer true. Kept for history | Closed |
| **Deferred** | Deliberately postponed with a phase attached | Phase gate |

**P0 decisions are not in this sequence.** The decisions taken while P0 was built — the token generator, the standalone gate build, the additive root build, `apps:android` inclusion, the AMOLED token derivation and two open contrast questions — are in `DECISIONS_P0.md` under the prefix **P0-**, because they are decisions about how P0 was built rather than about the product. **No P0 decision may be cited as an A-number or a D-number:** `A-11` here is Arabic normalisation at write time, and the token generator is `P0-01`. Two of them are still open for Ahmed, `P0-06` (does tertiary text carry copy at 3:1) and `P0-07` (is the strong hairline a divider or a control boundary); they are recorded there, and this paragraph is what makes them findable from here.

---

## 1. Accepted technical decisions (A-01 … A-28)

| ID | Decision | Reason | Alternatives rejected | Date |
|---|---|---|---|---|
| **A-01** | Replace the WebView interface on Android with Compose Multiplatform | The audit's defect history is dominated by the page↔native seam: a missing annotation killed the queue for 80 builds, a millisecond/second mismatch played the wrong track. A native UI removes the boundary rather than documenting it | Keep the WebView (keeps the defect class, cannot reach desktop) | 21 Dec |
| **A-02** | Share the core in Kotlin Multiplatform | One queue rule, one data layer, two native platforms. The rule that took four fixes becomes one tested class | Separate implementations per platform (three copies of the same rule) | 21 Dec |
| **A-03** | The web client stays JavaScript; it is re-skinned, not rewritten | 17,930 working lines and a node suite that encodes behaviour; Compose Multiplatform's web target is Beta (JetBrains stability table), Kotlin/Wasm itself became Stable in 2.5.0 but the Compose web target did not | Compose/Wasm for the web now (slowest route to a slower page) | 21 Dec |
| **A-04** | SQLDelight on Android and Desktop; IndexedDB on Web; one repository interface with one contract test suite | Compile-checked SQL, real queries, desktop support; IndexedDB is the only durable store in a browser | Room (Android only); one store everywhere (not possible) | 21 Dec |
| **A-05** | Media3 (ExoPlayer + MediaSessionService) is the Android playback stack | The only supported Android path; background playback, notification, lock screen and Bluetooth all come from it | Hand-rolled audio output (no reason) | 21 Dec |
| **A-06** | No server in 2.0 | Local-first is the promise; a server adds cost, accounts, privacy obligations and an outage mode | A hosted catalogue proxy (a product change dressed as a technical fix) | 21 Dec |
| **A-07** | One token file, generated into Compose and CSS | The current UI is two stacked stylesheets (724 + 1,888 lines); a generated token layer makes drift impossible by construction | Hand-maintained styles in two places | 21 Dec |
| **A-08** | Queue ownership lives in one shared class with a generation counter | Two owners means a track played twice; the rule has already been fixed four times | Page-owned and service-owned variants | 21 Dec |
| **A-09** | Diagnostics is a subsystem (`core:diag`), not a screen | Every device question currently ends in asking a person to open a screen. A bounded, scrubbed, structured record answers it without them | Ad-hoc log lines | 21 Dec |
| **A-10** | **The eight catalogue sources are the set Ahmed was told**: Internet Archive, Great 78, Netlabels, Musopen, Commons, LibriVox, Jamendo, Pixabay. Jamendo and Pixabay are keyed and inactive until he registers his own keys. iTunes stays as a clip-only surface and YouTube as a browser-only one, both **outside** the eight | Rev-1 of this package listed seven probed sources plus YouTube, which substituted iTunes and YouTube for the two keyed sources and would have quietly changed what he was promised. The app's own fan-out (`js/catalog.js`, `searchAllSources`) builds seven unconditional jobs and adds the two keyed ones only when a key exists | Recording eight as "whatever was probed" (that is how the substitution happened) | 22 Dec |
| **A-11** | **Arabic search is normalised at write time**: `title_norm`, `artist_norm`, `album_norm` are computed by a pure function in `core:model` (shared with the web client) and the index covers those columns, not the display columns. `setting.norm_version` records the normaliser version and a bump forces a reindex migration. **The engine moved from FTS5 to FTS4 on 23 Dec and this decision did not change with it**, which is the evidence that it was made at the right level: normalising at write time is a decision about where the work happens, not about which index reads it | SQLite's tokenizer does not fold Arabic harakat at any `remove_diacritics` setting, at 2, at 1 or unset (measured 23 Dec on FTS4 and FTS5), and it does not fold alef forms (أ إ آ ا), teh marbuta (ة/ه) or yeh (ي/ى), which is the spelling variation an Arabic user types most. Normalising at query time cannot match unnormalised stored text, so the index must hold the normalised form | A query-time normaliser (fails against stored text), or `unicode61` alone (drops harakat only) | 23 Dec |
| **A-12** | **The two catalogue keys are wrapped by the Android Keystore**: an app-generated, hardware-backed key encrypts them, and only ciphertext is stored in `setting` | The earlier argument — "no user secret exists, so nothing to protect" — does not hold: Keystore needs no user secret, and these two keys spend someone's quota. The library database stays unencrypted for the documented reason (whole-database encryption is a dependency and a migration, not a control for this threat) | Plain app-private storage (readable on a rooted device); SQLCipher for the whole database (a dependency and a migration for a threat the user cannot see) | 23 Dec |
| **A-13** | **The web client keeps its own queue implementation, governed by the same specification**: one written state machine, one corpus, run against `core:playback` in the JVM and `queue.js` in node (`corpus-web`), plus a 1,000-sequence property test with a deterministic generator implemented identically in both languages | The alternative — the web client loses queue behaviour — breaks FR-15 on the one surface that keeps the bridge, and makes the web a second-class product. A shared specification plus a corpus that runs in both runtimes is a real contract, not a hope; it is the same instrument that makes the native rebuild verifiable | A second implementation with no shared test (the defect class returns); Compose/Wasm for web (Beta target, slower page) | 23 Dec |
| **A-14** | **Queue persistence has one owner and one shape**: `QueuePersister` in `core:playback` subscribes to `state` and writes through `QueueStore` (`core:data`), debounced 500 ms, on track change, reorder, repeat/shuffle, and a 10-second position checkpoint; `queue_item.shuffle_position` stores the permutation; restore is a gate carried by the return type, not a state: the machine is constructed with a restore pending, and while that holds every command except `restore` and `set` answers `VenxResult.Failed(IO, "queue restoring", retryable = false)` and the engine is not prepared; `restore` and `set` both open the gate, and a restore arriving after a `set` is ignored rather than overwriting it; `Prepared` carries the generation it was prepared for, the engine echoes it back on the ended event, and any user transition mints a new generation, so the prepared handle is invalidated by the same rule that makes a stale callback inert (amended 23 Dec, when the contract landed at `78542ba` and the interface turned out to have no channel for either rule as first written) | The generation counter makes stale callbacks inert but does not stop a second writer, and it would also discard the track gapless had lined up. Without a persisted permutation, FR-14 and AC-14 cannot survive a restart, and the missing field would surface on a phone in P5 | Writing queue state from the UI or the service (two writers, the original defect); persisting only the shuffle flag (reshuffles on restart) | 23 Dec |
| **A-15** | **Media parsing is bounded and single-sourced** (SR-21): Media3's extractors are the only parsers, every parse runs under a byte, tag-size and time cap, and a parse failure skips one file instead of failing the scan | The threat model's top entry (T1) had no isolating control; SR-07 covers paths and SR-17 covers downloads, neither covers a hostile tag. Hand-written parsers are where this class of bug lives, so the design removes the opportunity rather than testing for it | Hand-written ID3/FLAC/LRC parsers (more surface, no benefit); parsing in a separate process (real isolation, disproportionate for a local player) | 23 Dec |
| **A-16** | **The test harness is filled from the specification and the corpus, in that order**: one test per stated behaviour and per edge case in W0, then one per captured corpus case. The Capacitor template test is deleted rather than carried | The P0 harness's 60 slots assert nothing, so green there proves only that the harness runs. Filling slots from behaviour makes the number a consequence of coverage instead of a target. The template test asserts `4 == 2 + 2` and would pass for ever while proving nothing | Port the old suite (there is nothing to port: it tests Java classes that will not exist); leave the slots empty until P2 (P1's exit gate would then be unmeetable) | 23 Dec |
| **A-17** | **A real end advances the queue on every platform** (CAP-01). The position the end rule reads comes from the engine, not from a native-only progress callback | On the web build the app's own position is never advanced, so `endIsReal` tests a number frozen at the load position and discards every real end: the queue stops at the end of every song. Parity would carry that defect into a product whose web target is in v1 (F-44, F-48) | Reproduce the web behaviour as parity (it is a defect, not a decision); fix it later in the web client only (leaves the rule platform-dependent, which is how it broke) | 23 Dec |
| **A-18** | **An LRC timestamp in `h:mm:ss` is either parsed as hours or rejected; it is never misread** (CAP-02) | The old parser reads `[1:02:03]` as 62.03 s, because the third group is taken as a fraction. A lyric file in that format puts every line in the wrong place without an error, and the user has no way to tell a bad file from a bad player | Keep the misreading as parity (silent corruption); support the format only in the import path (the parser is the same code) | 23 Dec |
| **A-19** | **Transport state is honest at the end of a queue** (CAP-04): nothing reports playing when nothing is playing | The old app leaves `playing: true` at the end of the queue, because it pauses an element the end already paused and the pause event never fires. A button that offers "pause" over silence is the kind of small lie that erodes trust in every other state the UI shows | Reproduce it as parity; or track "playing" from the engine's own state (which is the same fix, so it is the same decision) | 23 Dec |
| **A-20** | **Five captured behaviours are carried as recorded, and each carries the case that shows it**: a skip always starts playback (CAP-03), duplicate LRC timestamps keep the first line (CAP-05), the playlist matcher's 72 % floor reports a transposition as missing (CAP-06), search has no cross-track OR (CAP-07), and sorts are collation-dependent (CAP-08) | Each is defensible as product behaviour rather than defect. Recording them as carried, with evidence, is what stops a later reviewer calling the new implementation wrong for matching them | Change them silently (then parity has no meaning); leave them undocumented (then nobody can tell a deliberate carry from a mistake) | 23 Dec |
| **A-21** | **The rebuild restores the saved session on launch**: queue, current row, position, shuffle order and repeat mode | The legacy app deliberately opens clean, and a comment in `restoreQueue` records that as his choice. The approved plan is newer than that comment and requires persistence in three places (F-17, F-19, F-20), and a queue that vanishes when the app is swiped away is the complaint that produced those requirements. Recorded as a **reversal of an earlier user choice**, not as an oversight: if he wants the clean open back, it is one line in the restore path and this entry is what to point at | Offer a "continue" card instead of restoring (a third state nobody asked for); keep the clean open and drop F-17/F-19's persistence clauses (contradicts the approved plan) | 23 Dec |
| **A-22** | **Next on the last row with repeat off pauses the track at its end; it does not rewind it.** The position stays where the track ended, the transport shows play, and pressing play starts that track again from 0:00 | Legacy rewinds the last row to 0:00 and pauses, which leaves a track that looks freshly loaded but is not playing and reports a position nobody chose. The plan already says a seek past the end "pauses at the end rather than wrapping", so the end is where it stops. One sentence, because "pauses at the end" and "rewinds" are two different apps and two testers would have built both | Keep the rewind as parity (a visible oddity with no benefit); stop and clear the current track (loses the now-playing screen for no reason) | 23 Dec |
| **A-23** | **Previous: above 3 seconds it restarts the current row; at 3 seconds or less it plays the previous row; on the first row it restarts that row in every repeat mode and never wraps; with shuffle on it walks the permutation backwards** | The plan fixes 3 s (F-17) and the legacy app used 3.5 s. Nothing in the audit or the corpus suggests 3 is wrong, so the plan's number stands and the legacy number is recorded as a difference rather than quietly adopted. The first-row rule and the shuffle direction were not written down at all, and both are the kind of detail two implementers settle differently | Adopt 3.5 to match the legacy app (changes an approved number for no stated reason); leave the first-row and shuffle cases unstated (they become accidents) | 23 Dec |
| **A-24** | **Media-controller authorisation boundary** (SR-22): play, pause, next, previous and seek are open to any connected controller; the app commands — shuffle, speed and repeat — are allowed only when the caller is the app's own uid or the platform identifies it as the app's own media-notification controller, and are otherwise refused with a permission error and counted. Identity comes from the platform, never from a package name. The command set is not narrowed at connect time; the refusal happens where the command runs | The plan had no controller policy at all, which is a security gap rather than a difference. The legacy rule is already tested four ways (`ControllerPolicyTest`) and encodes two hard-won facts: a package string can be imitated, and narrowing the connect-time command set is rejected by the media stack and takes the process down | Leave standard transport open and app commands unrestricted (any installed app could flip shuffle and speed); narrow at connect (the failure that crashed the legacy app) | 23 Dec |
| **A-25** | **The rebuild owns the transition order.** The engine is handed the queue already in play order, its own shuffle mode is always off, and every transition is decided by the app's queue state machine | The legacy app hands an ordered queue and also sets the engine's shuffle flag, so two components own the order and the phone's real sequence cannot be read out of the repository. Two owners of one decision is the defect class that killed the queue for eighty builds. Consequence: the device capture of the phone's current transition order is **not needed** to specify our behaviour; it stays a parity observation and is off the critical path | Inherit the engine's order (unknowable without a device, and a second owner by construction); capture the phone's order first and specify around it (blocks the spec on hardware to learn a behaviour we are replacing) | 23 Dec |
| **A-26** | **Six corrections taken from the build side's queue review**: F-20 is disposed **Redesigned** (behaviour retained, mechanism replaced); a queue edit under shuffle inserts the row into the permutation so it plays; the repeat control has **three states everywhere**, including the widget and the notification; the top-up threshold is **five rows ahead**, stated once; the end rule **never uses a clock**, so a track shorter than any guard still advances; a shuffle action permutes **once** | Each is a place where the legacy code and its own documents disagree, and each has a recorded consequence: a row that never plays until the next rebuild, a widget that cannot reach repeat-one, a top-up that differs by one row between the page and the phone, a track under 1.2 s that stalls the web queue, and a double permutation that makes the queue sheet disagree with the play order from the first press | Keep the two-state widget (an unreachable repeat-one); leave the guards and thresholds as inherited numbers (each is a defect we would be rebuilding) | 23 Dec |
| **A-27** | **Repeat joins the app-command set** in the controller policy (SR-22): shuffle, speed and repeat may be set only by the app's own process or its own media notification, and are refused with a permission error to anything else | SR-22 named only shuffle and speed, and the queue state machine document noticed the hole rather than filling it: its own interaction note says a repeat change "is outside this policy's allowed set as written". Repeat changes what plays at least as much as shuffle does — a foreign app could pin one track on loop — and the notification carries a repeat control, so the notification path has to be inside the allowed set anyway. Leaving repeat unprotected would also mean two of the three playback modes are guarded and the third is not, which is the sort of asymmetry that reads as an oversight in a security review | Leave repeat open to any controller (a foreign app can loop a track indefinitely); make repeat app-process only (then the notification's own button cannot work, contradicting R7) | 23 Dec |
| **A-28** | **`ErrorCode` gains `INVALID_ARGUMENT` as its ninth member**, for a command refused because its argument is impossible: `set` with an empty list, `jumpTo` a row outside the play order. It is a caller bug and not a user event, so it exists to make the bug visible in diagnostics, it carries no translation, and it is never retried | Two refusals the playback contract now needs had no honest code, and the nearest member (`IO`) would make the logs lie: the first person to debug a failed `set` would chase a disk problem that does not exist. The build side has not written against the interface yet, so the addition costs nothing today and a rewrite the moment they have | `Failed(IO, "invalid argument")`, which is the same smoothing in a different place and a code that means something else. `PERMISSION` for both, which would call a malformed argument a permission problem | 23 Dec |

---

## 2. Decisions for Ahmed (D-01 … D-10)

Two tables. **2.1** is what Ahmed has already decided in writing — recorded with the date and the message it came from, because a decision without its source is a rumour. **2.2** is what is still open, and each of those states the cost of each option so the answer is a choice, not a guess.

### 2.1 Decided by Ahmed

Ahmed decided five of these himself: four on **23 December at 12:52**, in his Telegram message "VENX 2.0 — P0 Execution Authorization". They are not open and they are not the technical manager's to change. What changed later the same day was the *framing* of D-01 (greenfield, not migration — see S-04…S-06); the choice itself did not move.

| ID | Ahmed's decision, verbatim | What it fixes | Recorded |
|---|---|---|---|
| **D-01** | "Option C — Full Native Architecture + Shared Core + Compose UI + Desktop" | The programme covers phone, desktop and the web re-skin. Under the greenfield framing this is the depth of the rebuild, not of a migration | 23 Dec 12:52 |
| **D-04** | "Three Themes + Three Seek Surfaces for the initial release" | v1 ships three of each; the rest stay deferred to P8 | 23 Dec 12:52 |
| **D-07** | "The AI Agent is the primary implementation owner, operating strictly under AGENT_EXECUTION_GUIDE.md, with human review and approval at defined milestones and release gates" | Who writes the code, and where the review gates sit | 23 Dec 12:52 |
| **D-08** | "Native First — proceed directly with the new native architecture. Do not perform a separate repair phase on the existing application before rebuilding" | The rebuild is the only track; the fix-first option is excluded by his own words, not by inference | 23 Dec 12:52 |
| **D-10** | "Venx Player", applicationId `com.venx.player` — a separate install beside the current app, distinguishable by name | The new app's identity, and the fact that it does not replace the old app in place: `com.venx.music` keeps its id, its name and its data, and stays installed as the rollback path and the behaviour reference | 23 Dec 16:37 |
| **D-09** | **Favourites enters v1**: F-10 as a full feature with FR-52 and AC-41, the F-03 favourites chip, and the F-07 folder entry point; F-02's genre and folder groupings specified as the matrix describes. The other 13 features the SRS does not carry stay out | Decided by **main**, not by Ahmed directly: he wrote **"ظبط الدنيا انتي بقا"** ("you sort it out then") on 23 December, handing the running of it over, and main decided Favourites in because a music player without a favourites filter is missing a core thing. Cost: about one week, carried in the estimate (24–32 / 32–44) | 23 Dec 17:00 |

The same message named the reference device: **Samsung Galaxy A23**, "the currently available reference testing device", with the explicit note that it is not the only device the app must support.

### 2.2 Still open


| ID | Decision | Options | Recommendation | What each option costs | Blocks |
|---|---|---|---|---|---|
| **D-02** | Desktop audio engine | JavaFX Media / libmpv / VLCJ | **libmpv** if FLAC and OGG matter (LGPL, notice required); **JavaFX Media** if MP3/AAC is enough (permissive, bundled) | Format coverage vs licence obligations. VLCJ is GPL: it constrains how the desktop app may be distributed | P6 |
| **D-03** | Is the web client public or private? | private link / public | **Private** | Public means a stranger opens an empty player; there are no accounts to protect it with | P7 |
| **D-05** | YouTube as a catalogue source | keep / drop | **Drop in 2.0** | It is the only source with real licensing exposure, and it cannot be verified from the browser build | P2 |
| **D-06** | Guest listener or sync | neither / guest profile / sync account | **Neither in 2.0** | A guest profile needs a permission model; sync needs a server, an account and the first real secret to protect | P0 |

**D-08 is the one that matters most.** It is the honest consequence of correcting the estimate: the native MVP cannot be done in the time the first pack implied. Option (b) is a legitimate answer and would change the roadmap, not the architecture.

---

### 2.3 Approval to start P1

On **23 December at 16:45** Ahmed wrote **"كمل"** ("continue"), immediately after the venx-player handoff was confirmed. Main read it as his go-ahead on the plan and asked him about Favourites in the same breath; D-09 is still unanswered.

| What | Detail |
|---|---|
| Words | "كمل" — continue |
| Date and source | 23 December 2026, 16:45, Telegram, relayed by main |
| Scope | **P1 is authorised.** Work starts on the **36 features the matrix puts in v1**; the **15 features the SRS does not carry stay untouched** until D-09 is answered |
| Not authorised | P2 or later. Nothing in the 15 gets built on a guess, and no phase beyond P1 starts without a separate approval |
| Recorded | canon `approvals`, this row, and the history table below |

**D-09 was answered on 23 December** (§2.1): Favourites is in v1, so P1's scope is now all **36 features with a requirement**, and W0 writes behaviour for F-10, the favourites chip, the folder entry point and both groupings. The 13 features that stay out are untouched.

## 3. Superseded decisions (S-01 … S-06)

| ID | What it said | Why it is superseded | Replaced by |
|---|---|---|---|
| **S-01** | "The MVP is a 6–8 week phase" (first pack, docs 11/12/14) | It excluded the Compose port from its own cost while requiring a native UI | MASTER_PLAN §4: MVP = P0–P5 = 23–31 weeks today (18–25 when this was written), and decision **D-08** |
| **S-02** | A 21–29 week total to all three platforms (first pack, docs 12/14/15) | It was built on S-01 and on a desktop estimate that did not include the web re-skin as its own phase | MASTER_PLAN §4: 31–43 weeks across P0–P8 (26–37 when this was written) |
| **S-03** | The catalogue list printed in rev-1: iTunes, Internet Archive, Great 78, Netlabels, Musopen, LibriVox, Commons, YouTube | It substituted iTunes (clip-only) and YouTube (browser-only, Not Working) for Jamendo and Pixabay, the two keyed sources he registers himself, and left those two out of the package entirely | **A-10**, and the eight-with-status table in `MASTER_PLAN.md` §3.3 |
| **S-04** | "Translate the existing application into Kotlin": the migration plan (pack 1, doc 08) and every estimate built on it | Ahmed's directive of 23 December: 2.0 is a new application, and the old one is a reference for behaviour only. A translation would carry the bridge, the two queue owners and the seconds/milliseconds mix into a codebase built to be free of them | **`P1_EXECUTION_PLAN.md`**, and INV-13 |
| **S-05** | P1 = port 33 Java files, keep 60 tests green, remove the bridge | There is nothing to port. P1 is now behaviour specification, contracts, schema and one vertical slice | `P1_EXECUTION_PLAN.md` §10 (P1-C1…P1-C12) |
| **S-06** | D-01 as "how far to take the Kotlin migration", with options measured in migration depth | The options were depths of a migration that no longer exists | **D-01 restated** in §2: depths of the rebuild |

Both are kept in this log because Ahmed read them, and a decision that changes must be traceable to what it changed from.

---

## 4. Requirement changes, with reasons

No requirement was deleted. Three were re-prioritised and one was split.

| Requirement | Was | Now | Reason | Owner |
|---|---|---|---|---|
| FR-26 (themes) | Five themes, **Must** | **Three themes, Must**; Dune and Tide deferred to P8 | Each theme is a contrast audit and a screenshot baseline in two languages. Five themes in v1 buys variety at the cost of the acceptance pass | D-04 |
| FR-27 (seek surfaces) | Eight surfaces, **Should** | **Three surfaces, Must** (line, ring, arc); five deferred to P8 | Same reason; the gesture and accessibility path of each surface is its own component | D-04 |
| FR-48…FR-50 (desktop, web, shared library) | **Must** | **Should**, delivered in P6 and P7 | A Must that is not in the MVP is not a Must. The MVP is the phone | C-08 |
| FR-34 (catalogue) | "search across online sources" | Split into FR-34a (search, per-source rows) and FR-34b (source health and honest failure) | The audit found two sources that failed silently; "search" and "tell the truth about search" are two requirements | C-10 |

---

| FR-32, FR-38 (catalogue) | Sources queried unconditionally; no key handling described | Keyed sources are queried only when a key is set, a keyless source is absent rather than failing, and a key can be entered, replaced or removed | A-10: the two keyed sources were missing from the package entirely |
| FR-14 (shuffle) | "plays every track once before repeating any" | Adds "and the shuffled order survives a restart" | A-14: the permutation had no column and no field, so the requirement was untestable after a restart |
| FR-05 (search) | "including Arabic with and without diacritics" | Keeps the wording, and A-11 supplies the normalised columns that make the common spelling variation work too | The reviewer's finding: diacritics alone are the narrow case |

---

## 5. Items already in the build agent's hands

Seven audit findings were passed to the build agent on 21 December. They are not decisions and they are not open questions; they are recorded here so nobody re-opens them as findings.

| Finding | What is being done | Status at the time of writing |
|---|---|---|
| VX-051 | Accept `application/ogg` in the Commons mime gate; retry once on a busy response; report busy as failed rather than empty | fixed in the agent's branch |
| VX-052 | Re-point LibriVox at the Archive's `librivoxaudio` collection, one row per chapter | fixed in the agent's branch |
| VX-053 | Move `@capacitor/cli` to `devDependencies`, re-audit | with the agent |
| SEC-07 | Narrow `FileProvider` to the app's own subdirectories | with the agent |
| AX-04 | Name the four unnamed controls | with the agent |
| DOC-01 | Correct the test counts in `README.md` (97 / 60, not 58 / 42). The JVM figure is 60 methods in `android/app/src/test`, counted in the repository; rev-1 of this package printed 59 and that was wrong | with the agent |
| DOC-02, DOC-03 | Correct the schema drift in `docs/ARCHITECTURE.md` and `DATABASE.md` | with the agent |

**None of these change this package's architecture, schema or roadmap.** They are corrections inside the current application.

---

## 6. Decision history (how we got here)

| Date | Event | Effect on decisions |
|---|---|---|
| 21 Dec, morning | Audit of `824e4d8`; eight new findings, two later corrected | A-01…A-09 formed |
| 21 Dec, evening | First planning pack delivered to Ahmed (16 documents, 3 designs) | D-01…D-07 raised |
| 22 Dec, 09:06 | Ahmed asked for the current APK before his exam | No decision change |
| 22 Dec, 16:45 | Ahmed reviewed the pack and found seven conflicts, ordered this revision | C-01…C-12; S-01, S-02; D-08 raised |
| 22 Dec, evening | This package | All conflicts resolved or escalated |
| 22 Dec, evening | Parent review: the catalogue list had substituted iTunes and YouTube for Jamendo and Pixabay, and the JVM test count was 59 rather than 60 | C-13, A-10, S-03; canon and every document corrected |
| 23 Dec, 12:52 | Ahmed's P0 execution authorization: D-01 option C, D-04 three themes and three seek surfaces, D-07 the agent as primary implementer, D-08 native first, and the reference device named (Samsung Galaxy A23) | D-01, D-04, D-07, D-08 recorded as decided by him; the device named in canon and the testing strategy |
| 23 Dec, 16:00 | Ahmed's directive: greenfield rebuild, product parity not code parity; no implementation before approval; no P2 or later | S-04, S-05, S-06; D-01 and D-08 restated; D-09 and D-10 raised; P1 rewritten; 50 features dispositioned; estimates 20–28 / 28–40 |
| 23 Dec, 16:37 | Ahmed named the new application: **Venx Player**, `com.venx.player`, a separate install beside the current app | D-10 recorded as decided; the identity swept through canon, the master, the architecture, the SRS, the acceptance criteria, the security spec, the testing strategy, the roadmap, the guide and the P1 plan |
| 23 Dec, 16:45 | Ahmed wrote "كمل" — main read it as approval of the P1 plan | P1 authorised on the 36 in-v1 features; the 15 stay untouched; D-09 open; recorded in §2.3 |
| 23 Dec, 16:43 | Ahmed confirmed the display name as **"Venx Player"** with a space, in answer to a direct either/or, superseding the "Venx.Player" wording given at 16:37 | D-10 final wording; package id unchanged |
| 23 Dec, 17:00 | Ahmed handed the running of the work over ("ظبط الدنيا انتي بقا"); main decided D-09: Favourites in v1, the other 13 out | D-09 recorded in §2.1; FR-52 and AC-41 added; F-02, F-03, F-07 and F-10 written in W0; estimates to 24–32 / 32–44 |
| 23 Dec, 17:00 | P1-C2 captured: six corpora, 99 cases, reproducible. Ten behaviours recorded that the audit ledger never had; five change and five are carried | A-16 to A-20; the P1 checklist's four fixed corpus totals replaced by a rule, here and in the P1-C2 criterion |
| 23 Dec, 16:49 | The P0 side reported that the legacy suite held one template test and asked for the 60 to be struck. A direct count on main `824e4d8` found 60 `@Test` methods across 9 files; the one-file figure comes from the `com/getcapacitor/myapp` directory, and `origin/feat/native-playback` (18 Dec, an ancestor of main) holds only the template | 60 stands, unchanged; C-13 still holds. Provenance recorded in canon, and the P0 harness's own 60 slots are named as placeholders so the two are never read as one number |

---

## 7. How a decision is added

1. Give it the next free ID in its class (`A-`, `D-`, `S-`).
2. State the decision in one sentence, then the reason, then the alternatives rejected and why.
3. If it changes a canonical number, change `canon.json` first.
4. If it changes a requirement, add a row to §4 with the reason.
5. Run `python3 tools/check_consistency.py`. A package that fails the gate is not delivered.
6. If it needs Ahmed, it goes in §2 with the cost of each option, not a yes/no question.
