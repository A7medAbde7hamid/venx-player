# VENX 2.0 — decisions taken in P0

Recorded in the `DECISIONS_LOG.md` vocabulary. A-xx is a technical decision
inside the phase; D-xx is a question for Ahmed.

## Accepted (A-xx)

| ID | Decision | Reason | Alternatives rejected |
|---|---|---|---|
| **A-11** | The token generator is `tools/gen_tokens.py`, run from Gradle and standalone | It must run in the docs-and-gates job where no Kotlin toolchain is guaranteed, and the package already ships a Python gate (`tools/check_consistency.py`). Determinism is easier to prove than with a build-script task | A `buildSrc` Kotlin task: couples token generation to a JVM toolchain and cannot run in docs CI |
| **A-12** | The three CI gates live in a standalone Gradle build at `tools/gates`, not in the root build | The gates must fail the build on a machine that cannot compile the app (no SDK, no Kotlin plugin cache). A gate that needs the app to compile cannot protect the app | Root-build tasks: unrunnable without the Android SDK |
| **A-13** | The new build is a second, additive Gradle build at the repository root; the Capacitor app keeps `android/` | Hard rule: do not modify the existing application. The old app stays the rollback path and the parity reference | Merging the new modules into `android/settings.gradle`: rewrites a shipped build |
| **A-14** | `apps:android` is always included in the root build, even where no SDK exists | A conditional module hides breakage. The cost is that the JVM modules cannot be compiled in an SDK-less environment, which is a machine limitation, not a design choice | Making the module optional via a property |

## Open for Ahmed (D-xx)

| ID | Question | Why it blocks | Cost of each option |
|---|---|---|---|
| **D-09** | Where are the AMOLED theme's token values? `UI_UX_SPEC.md` §2.1 defines AMOLED as a true-black variant of Ink but places its values in `VENX_NEW_VERSION_PLANNING/design/tokens.json`, which is not in the execution package | The token pipeline cannot emit the third v1 theme without them, and inventing colours would make the contrast audit (AC-26) meaningless | Supplying the design pack's `tokens.json`: minutes. Deriving AMOLED from Ink and re-auditing contrast: a small design task inside P4 |
