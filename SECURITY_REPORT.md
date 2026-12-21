# Security report

Build 0.2.276. What changed in this cycle, what was recorded as a decision, and what is
still open.

## Changed

- **SEC-03, the updater.** The downloaded package must carry this app's package name and be
  signed by the certificate the installed app currently carries. A mismatch, an unsigned
  package or an unreadable one is refused before Android is asked to install anything, with
  the reason written to Device check. This closes the practical risk of a tampered download
  from a feed the app cannot sign.
- **The crash and diagnostic paths.** A plugin method that throws now answers instead of
  closing the process, and the record goes through `NativeDiag.scrub`, so the new lines
  cannot print a folder path or a file name. The ring is bounded at 40 lines and the
  high-frequency line that used to evict it is written only when it changes.
- **Dependencies pinned.** All three Capacitor packages at exactly 6.2.4, lockfile root
  block agrees, so a fresh install cannot take a later minor.

## Recorded decisions

- **SEC-02a.** A foreign controller can observe that the shuffle and speed commands exist
  and is refused when it runs them. The alternative - narrowing the advertised set - makes
  media3 reject the connection and closed the process. The trade is recorded, not hidden.
- **SEC-04.** Library metadata and settings are stored unencrypted in the app's sandbox.
  There is no secret of the app's own to encrypt; the audio files are the user's, on the
  user's phone.

## Open

- **DEP-03: BLOCKED.** No advisory lookup has run. `tools/dependency-check.mjs` says so and
  exits non-zero. A networked machine must run `npm audit --omit=dev`.
- **SEC-06 continues to hold** for the new lines: every line goes through the one scrubbing
  door, and frames carry class, method and line number, not values.

## What was not assessed

No third-party app was written to probe the exported surface, no network attack was
attempted, and the update feed itself was not examined beyond what the app does with it.
