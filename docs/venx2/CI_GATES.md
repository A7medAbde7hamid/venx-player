# VENX 2.0 — running the P0 gates

```bash
# from the repository root, any machine with a JDK 17: the build carries its own wrapper
./gradlew -p tools/gates checkModules checkTokens checkUnits
```

Expected on a clean tree:

```
checkModules PASSED: 11 modules, every edge allowed by FINAL_ARCHITECTURE.md 3
checkTokens PASSED: 11 Kotlin files outside core:design carry no raw colour, size, radius or duration
checkUnits PASSED: 13 Kotlin files scanned, no bare position or duration type found
```

Adding a module means adding it to the allowed-edge table in
`tools/gates/build.gradle`; the gate fails until you do, so a new dependency edge
is a deliberate act with a line in the review, not an accident.

`--venxRoot=<path>` points the gates at another checkout.

## What `checkUnits` cannot catch (recorded, not hidden)

The gate reads names, because a source scan has nothing else to read. Three
consequences, all of them known:

1. **An epoch timestamp named `*At` is not caught.** `playedAt: Long`,
   `addedAt: Long` and `createdAt: Long` are time quantities by meaning, but
   `at` is not in the vocabulary and adding it would flag every correct use of
   the convention the schema already uses. The allowlist accepts the `*Ms`
   suffix instead, so `playedAtMs: Long` passes and `playedAt: Long` also passes.
   This is a schema-convention question before it is a gate question.
2. **A time quantity named `x`, `value` or `t` is not caught.** A single letter
   is not a name. That is a review problem, not a gate problem.
3. **A correct type holding the wrong unit passes.** `PositionMs(seconds)` is a
   type error the gate cannot see. What prevents it is that `core:model` has no
   second time unit at all, so there is nothing to pass by mistake.

`verifyCheckUnits` proves the gate fires on the shapes it claims: a bare `Long`
property, a bare `Long` parameter, a bare `Int` constructor property, a bare
`Long` return type and a `List<Long>` generic argument — five planted
violations, two controls it must leave alone, deleted in a `finally`.
