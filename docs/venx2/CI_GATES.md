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
