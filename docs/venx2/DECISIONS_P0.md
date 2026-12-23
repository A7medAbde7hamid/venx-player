# VENX 2.0 — decisions taken in P0

Every decision taken while P0 was built, kept in this file rather than merged into
`DECISIONS_LOG.md`, because they are decisions about how P0 was built and not about the
product.

**They carry the `P0-` prefix and nothing else.** Until 23 December they used the product's
own ids, and the collision that made this visible was `A-11`: in `DECISIONS_LOG.md` that is
Arabic normalisation at write time, and here it was the token generator, so a reader who
saw the id had two answers depending on which file they opened. The `D` ids in this file
collided the same way, one of them with an id the product log had already given to another
question. **No P0 decision may be cited as an A-number or a D-number.**

## Accepted (P0-xx)

| ID | Decision | Reason | Alternatives rejected |
|---|---|---|---|
| **P0-01** | The token generator is `tools/gen_tokens.py`, run from Gradle and standalone | It must run in the docs-and-gates job where no Kotlin toolchain is guaranteed, and the package already ships a Python gate (`tools/check_consistency.py`). Determinism is easier to prove than with a build-script task | A `buildSrc` Kotlin task: couples token generation to a JVM toolchain and cannot run in docs CI |
| **P0-02** | The three CI gates live in a standalone Gradle build at `tools/gates`, not in the root build | The gates must fail the build on a machine that cannot compile the app (no SDK, no Kotlin plugin cache). A gate that needs the app to compile cannot protect the app | Root-build tasks: unrunnable without the Android SDK |
| **P0-03** | The new build is a second, additive Gradle build at the repository root; the Capacitor app keeps `android/` | Hard rule: do not modify the existing application. The old app stays the rollback path and the parity reference | Merging the new modules into `android/settings.gradle`: rewrites a shipped build |
| **P0-04** | `apps:android` is always included in the root build, even where no SDK exists | A conditional module hides breakage. The cost is that the JVM modules cannot be compiled in an SDK-less environment, which is a machine limitation, not a design choice | Making the module optional via a property |

## Closed as data

| ID | Question | How it closed |
|---|---|---|
| **P0-05** | Where are the AMOLED theme's token values? | The palette did not exist in the design pack either. It was derived from Ink, anchored at true black, with the surface ramp solved to keep Ink's contrast ratios (worst error 0.0054), and arrived as tokens 2.1.0 with its derivation script and contrast audit. The generator emits all three themes; no colour was invented in this repository |

## Open for Ahmed

| ID | Question | Why it blocks | Cost of each option |
|---|---|---|---|
| **P0-06** | Does tertiary text (`text-faint`) carry caption copy at the 3:1 tier, or move to 4.5:1? | Measured at caption size (13 px), `text-faint` fails 4.5:1: 3.49 ink, 4.03 amoled, 4.10 porcelain on `bg`; 2.78 / 3.21 / 3.96 on `surface-3`. If it carries copy, three themes ship a failing pair that AC-26 will record | Keeping the 3:1 tier: no colour changes, but `text-faint` may never carry meaning alone and the rule must be enforced in components. Raising it to 4.5:1 (`#8D8471` is the audit's 4:1 candidate): the gap to `text-muted` compresses and Ink changes, which is frozen by the 2.1.0 decision |
| **P0-07** | Is `line-strong` a divider or a boundary? | As a control boundary it fails 3:1 in all three themes: 1.50 ink, 1.48 amoled, 1.47 porcelain on `bg`; 1.60 / 1.70 / 1.46 on `surface-3`. Either the UI stops using it to bound controls, or it stops being quiet | Keep it quiet as a divider and forbid border-only controls (no colour change; a component rule). Raise the alpha to 0.37, composite `#5A5855`, which reaches 3:1 (every hairline gets visually heavier and Ink changes). Add an eleventh key `line-control` at 3:1 (one more token, a rule about which key is a boundary, and Ink gains a key) |

Both options are the audit's, with its numbers; nothing here was re-derived.
