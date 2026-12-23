# VENX 2.0 — SECURITY SPEC

**Document 4 of 12**
Version 2.0-rev1 · 22 December 2026
Owns: threat model, permissions, exposure, controls SR-01…SR-22. Cited by `FINAL_ARCHITECTURE.md` §13 and `ACCEPTANCE_CRITERIA.md`.

---

## 1. The security posture in one paragraph

VENX is a local-first player with **no account, no server, no telemetry and no advertising**. That removes most of the usual attack surface and leaves four real ones: the files it reads, the sources it queries, the components it exposes to the rest of the phone, and the diagnostics it writes. This document treats those four seriously and says plainly which controls exist today and which are planned.

**Verified facts about the current application** (from the audit of `824e4d8`, re-checked against the manifest on 23 December): **13 permissions declared**, 6 components carrying an intent filter with an exported status, one `FileProvider` whose declared paths are wider than the app needs (SEC-07), and 5 npm advisories (1 critical, 1 high, 3 moderate).

The 13, enumerated because a count nobody can check is not evidence: `REQUEST_INSTALL_PACKAGES`, `WRITE_SETTINGS`, `INTERNET`, `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE`, `READ_MEDIA_AUDIO`, `READ_EXTERNAL_STORAGE` (maxSdk 32), `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `WAKE_LOCK`, `BLUETOOTH_CONNECT`, `BLUETOOTH` (maxSdk 30).

**Target for 2.0: nine.** Removed: `REQUEST_INSTALL_PACKAGES` (no self-update, SR-19), `WRITE_SETTINGS` (set-as-ringtone deferred, feature 36), `ACCESS_WIFI_STATE` (Wi-Fi transfer removed, feature 35). Under review: `BLUETOOTH_CONNECT` — media buttons arrive through the session and do not need it; it stays only if a feature that talks to a device ships.

---

## 2. Assets

| Asset | Where it lives | Why it matters | Sensitivity |
|---|---|---|---|
| Audio files | User's storage | The user's property | High (content), path reveals taste |
| Library metadata (titles, artists, paths) | Local database | Reveals listening taste and file layout | Medium |
| Listening history (`play_stat`) | Local database | Behavioural profile | Medium |
| Playlists | Local database | Personal, sometimes shared | Medium |
| Settings | Local database | Low | Low |
| Diagnostics bundle | Generated on request | Can leak paths and titles if not scrubbed | High if unscrubbed |
| Catalogue API keys (Jamendo, Pixabay) | App-private `setting` storage, supplied by the user | They unlock two of the eight sources on his own free accounts | Medium: his keys, not ours |

There is no account, no password and no session in this product. The only secrets it holds are the two catalogue keys the user registers himself, and they are governed by SR-09 and SR-12. Any future feature that adds an account (D-06 sync) reopens this document.

---

## 3. Threat model

| # | Threat | Path | Impact | Control |
|---|---|---|---|---|
| T1 | A malicious audio file exploits the metadata parser | File scan | Code execution, crash | **SR-21** (bounded parsing, one parser per family, per-file failure), SR-07, SR-17 |
| T2 | A crafted filename escapes the app directory on import | Import | Write outside sandbox | SR-07 |
| T3 | A malicious or compromised catalogue response injects script into the web client | Catalogue | XSS in the browser build | SR-06, SR-16, SR-18 |
| T4 | Another app on the phone invokes an exported component | Intent | Data read or unintended playback | SR-05 |
| T5 | A network attacker intercepts or alters a catalogue response | Network | Content spoofing | SR-04, SR-16 |
| T6 | Diagnostics exported by the user leak paths or titles | Support flow | Privacy leak to whoever receives the file | SR-12 |
| T7 | A compromised npm or Gradle dependency ships code | Build | Full compromise | SR-10, SR-11 |
| T8 | Cloud auto-backup copies the database to a third party | OS backup | Silent exfiltration | SR-14 |
| T9 | A downloaded catalogue track is not what it claims | Download | Malware, wrong content | SR-17 |
| T10 | SQL injection through a search string | Search | Data loss | SR-08 |
| T11 | The WebView loads an arbitrary URL or exposes a broad JS bridge | Bridge | Native access from web content | SR-06 |
| T12 | A lost or shared device exposes the library | Physical | Privacy | SR-19 (documented, not enforced by the app) |
| T13 | A catalogue key leaks through a log, a diagnostics bundle or a cloud backup | App | Quota abuse on the user's own account | SR-09, SR-12, SR-14 |

---

## 4. Controls

Twenty controls. Status is honest: **exists** means it is in the current application and was verified; **planned** means it belongs to a phase in `DEVELOPMENT_ROADMAP.md`; **partial** means some of it exists.

| ID | Control | Threat | Implementation | Status | Verified by |
|---|---|---|---|---|---|
| **SR-01** | Manifest minimisation | T4 | Every declared permission has a justification and a line in §5; the 13 declared today become 9 in 2.0, each named in §1 | partial | Manifest review at P0; a test asserting the exact permission set, so a new permission fails the build |
| **SR-02** | Runtime audio permission | T1 | Request the version-appropriate audio permission at first scan; degrade to a folder picker if denied; never crash | planned (P4) | Device test on Android 11 and 14 |
| **SR-03** | Scoped `FileProvider` | T2, T5 | Paths limited to the app's own subdirectories; no `external-path` root; no `files-path` root | planned (P4, SEC-07 today) | Provider path review + a test that a foreign path is refused |
| **SR-04** | TLS only | T5 | `cleartextTrafficPermitted=false`; no HTTP fallback anywhere | exists | Network config review + proxy test |
| **SR-05** | Exported components minimised | T4 | Each of the 6 components reviewed: keep only what the system requires, guard the rest with a signature permission; no exported receiver without a check | planned (P4) | `aapt` dump + an intent-fuzz test from a second app |
| **SR-06** | WebView lockdown | T3, T11 | JS enabled only for the app's own assets; no `addJavascriptInterface` beyond the existing bridge; navigation to any non-app URL opens the system browser; no file access from the WebView | planned (P7) | WebView config test |
| **SR-07** | Path traversal defence | T1, T2 | Every imported path is normalised and checked against the app's allowed roots; archive entries with `..` or absolute paths rejected | planned (P3) | Fuzz test with 40 crafted names |
| **SR-08** | Parameterised queries only | T10 | SQLDelight generates all statements; no string-built SQL; the one raw query path is removed | exists (SQLDelight) / planned (removal) | Static check `checkSql` at P0 |
| **SR-09** | No secrets in the build; user keys wrapped by the platform keystore | T13 | No key is compiled into the app. The two keyed sources (Jamendo, Pixabay) take a key the user registers himself; it is **encrypted with an Android Keystore key generated by the app** (hardware-backed where the device offers it) and only the ciphertext is stored in `setting`. Never logged, sent only to that source's own API, and unwrapped in memory for the length of a request | planned (P4) | `strings` scan of the release APK; a test that the stored value is not the plaintext key; a review that no key reaches a log line or a diagnostics bundle |
| **SR-10** | Dependency hygiene | T7 | Lockfile committed; `npm audit` gate in CI at `high` or above; no `postinstall` scripts; the 5 current advisories (VX-053) fixed before P7 | partial | CI log |
| **SR-11** | Gradle supply chain | T7 | Pinned versions, dependency verification metadata, no dynamic versions | planned (P0) | `gradle --write-verification-metadata` output |
| **SR-12** | Diagnostics scrubbing | T6, T13 | The exporter drops paths, titles, artist names, device ids and catalogue keys; it keeps codes, counts, durations and versions | planned (P5) | Unit test over a fixture with planted secrets, including a fake key |
| **SR-13** | Logging policy | T6 | No PII in release logs; verbose logging compiled out; log tags carry an area code, not user data | partial | Release build inspection |
| **SR-14** | Backup rules | T8 | Android auto-backup excludes the database and the artwork cache; the user-initiated export (FR-41) is the only backup path | planned (P4) | `backup_rules.xml` review + a restore test |
| **SR-15** | No unsolicited network | T5 | The only outbound requests are user-initiated catalogue searches and downloads; no analytics, no crash reporting, no update check | exists (by design) | Proxy test: idle for 10 minutes, expect zero requests |
| **SR-16** | Catalogue response handling | T3, T5 | HTTPS only; response size cap; JSON parsed into typed models, never into HTML; source-supplied text escaped at render | partial | Source-parity tests + a 5 MB hostile fixture |
| **SR-17** | Download integrity | T1, T9 | Download to a temp file, enforce the size cap, then **sniff the bytes**: the file must parse as one of the supported containers (an MP4/OGG/FLAC/MP3/WAV signature the extractor recognises), and only then is it moved into place. A server's `Content-Type` is a claim, not evidence; an HTML error page labelled `audio/mpeg` is rejected here | planned (P4) | Tests with a truncated file, a wrong mime, and an HTML body labelled `audio/mpeg` — the last must be rejected |
| **SR-18** | Web client hardening | T3 | No third-party scripts; CSP meta tag limiting script sources to the app's own; IndexedDB stays origin-scoped; no `eval` | planned (P7) | CSP review + a scan for `eval` |
| **SR-19** | Build integrity | T7 | Release APK signed with a key held offline; no dynamic code loading; no self-update outside the store | exists | Signing config review |
| **SR-20** | Security verification gate | all | Each control above has a named test in `TESTING_STRATEGY.md`; the release gate in `ACCEPTANCE_CRITERIA.md` requires SR-01…SR-19, SR-21 and SR-22 to have a passing test or a documented exception | planned (P5) | The gate itself |
| **SR-22** | Media-controller authorisation | T4 | Standard transport (play, pause, next, previous, seek) is open to any connected controller. The app's own commands, **shuffle, speed and repeat**, are allowed only when the caller's uid is the app's own or the platform identifies it as the app's media-notification controller; everything else is refused with `RESULT_ERROR_PERMISSION_DENIED` and counted. Identity is taken from the platform, never from a package name. The connect-time command set is **not** narrowed: the refusal happens where the command executes, because a narrowed set is rejected by the media stack | planned (P1) | `ControllerPolicyTest`-equivalent in the new tree: own uid allowed, notification controller allowed, another app refused, a privileged uid alone refused, and a caller presenting the app's package name with a different uid refused |
| **SR-21** | Bounded media parsing | T1 | One parser per format family, and it is Media3's own extractors — no hand-written ID3, Vorbis-comment, FLAC-block or LRC parser in the new tree. Every parse runs under a byte cap, a declared-tag-size cap and a time limit; a parse failure marks **one file skipped** and never fails the scan; the file is not opened over the network; and the hostile fixture set (§T1) runs in CI | planned (P2) | `hostile-media` fixtures: oversized declared tag, truncated container, malformed UTF-16 in ID3, a 200 MB "MP3", an LRC with 10,000 timestamp lines — each must produce a skipped file and a live scan |

**The count is deliberate:** 20 controls, of which 3 exist and verified, 6 are partial, and 11 are planned. A document that claimed all 20 were in place would be lying about a product that has not been rebuilt.

---

## 5. Permissions policy

| Capability | Why it is needed | What it must never do |
|---|---|---|
| Read audio / media | Scan and play the library | Read images or documents |
| Foreground service | Keep playback alive with the screen off | Run without a visible notification |
| Post notifications | Show the playback notification | Post anything else |
| Wake lock | Keep the CPU awake during playback | Be held when nothing is playing |
| Network | Catalogue search and download | Any background sync, analytics or update check |
| Query packages (if declared) | Nothing in this product needs it | Be used for fingerprinting |
| Install packages (if declared) | Nothing in this product needs it | Remain declared |

**Rule:** a permission with no capability in this table is removed at P0. The audit's verified count is 12; the target is the smallest set that covers the table.

---

## 6. Data at rest

- The database, artwork cache and any downloaded file live in the app's private storage.
- **The new app's package id differs from the current app's** (`com.venx.player` against `com.venx.music`), so the two share no private storage, no `FileProvider`, no database and no key material. That separation is a security property, not a naming preference: it means the rebuild cannot read, corrupt or leak the data of the app it replaces.
- No encryption at rest in 2.0. The threat that would justify it (a lost device with a determined attacker) is not addressed by app-level encryption without a user secret, and the product has no secret to derive a key from. This is a **documented limitation**, not an oversight: T12 is accepted, and the mitigation is the operating system's own device encryption.
- Auto-backup is disabled for the database (SR-14) because a cloud copy of file paths is a privacy leak the user did not ask for.
- The two catalogue keys live in the same app-private storage, unencrypted. That is the same documented limitation as the library itself: there is no user secret to derive a key from. They are excluded from backup (SR-14) and scrubbed from diagnostics (SR-12).

---

## 7. Data in transit

Only two flows: catalogue search and catalogue download. Both are HTTPS, both are user-initiated, neither carries any user data except the search string the user typed. No identifiers, no device model, no library content.

**A test enforces this:** the app runs idle for ten minutes behind a proxy and must produce zero requests.

---

## 8. Roles and capabilities

There are no roles in the product: one local user, no accounts, no sharing, no server-side permissions. The only permission model is the operating system's. This section exists to state that explicitly, because the first pack's requirement list implied a permissions system that the product does not have and does not need.

If D-06 (sync or guest profiles) is ever approved, this document must gain a real role matrix before that feature is designed.

---

## 9. What an attacker can still do

| Residual risk | Why it remains | Accepted? |
|---|---|---|
| Read the library database with root access | App-private storage is not encrypted | Yes, documented |
| Learn listening habits from a stolen unlocked device | No app lock | Yes, documented |
| Serve wrong catalogue results | Sources are third parties; no signature on results | Yes, mitigated by attribution (FR-37) |
| Deny service by making all sources fail | Eight third-party dependencies | Yes, mitigated by per-source health (FR-34b) |

---

## 10. Verification plan

| Control group | Test | Phase |
|---|---|---|
| SR-01, SR-05 | Manifest and exported-component dump asserted against an allowlist | P0 (static), P4 (device) |
| SR-02, SR-14 | Device test on two Android versions, permission denied path included | P5 |
| SR-03, SR-07 | Path traversal and provider-path tests | P3, P4 |
| SR-04, SR-15 | Proxy test: idle traffic zero, catalogue traffic TLS only | P4 |
| SR-08, SR-11 | Static checks in CI | P0 |
| SR-10 | `npm audit` gate | P0 onward |
| SR-12, SR-13 | Fixture test with planted secrets | P5 |
| SR-16, SR-17, SR-18 | Hostile fixtures and CSP review | P4, P7 |
| SR-19, SR-20 | Signing review and the release gate itself | P5 |

**Nothing in this document is claimed as implemented.** The status column is the claim, and it says four controls exist today.

---

## 11. Open items

| Item | Owner | Settles |
|---|---|---|
| SEC-07 (`FileProvider` scope) | Build agent | Before P4 |
| VX-053 (npm advisories) | Build agent | Before P7 |
| Whether to add an app lock | Ahmed | Not in 2.0; a product question |
| Whether sync ever arrives | Ahmed (D-06) | Reopens this document |
| Whether the two catalogue keys should move to encrypted storage | Developer | P4; today they sit in app-private storage |
