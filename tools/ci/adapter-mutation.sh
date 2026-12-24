#!/usr/bin/env bash
# The adapter mutation, as a file rather than as the emulator runner's `script:` input.
#
# The runner executes that input one line at a time, each in its own sh -c, so a line
# continued with a backslash ends there and the next line runs as a separate command:
# sed received a literal "\" as its filename. Keeping the logic in a file removes the
# whole class of that bug - and this script can be run by hand, which the YAML cannot.
#
# Exit codes, because they are the result this job reports:
#   3  the break was never applied - the run measured the unmutated adapter, so nothing
#   1  the break was applied and the suite still passed - the mutation survived
#   2  the run died before reaching a test result (build, emulator, infrastructure)
#   0  the break was applied and the named test failed on the named assertion
set -u

ADAPTER="apps/android/src/main/kotlin/com/venx/player/android/Media3AudioEngine.kt"
ORIGINAL="this.generation = generation"
MUTANT="this.generation = 0L"

sed -i "s/${ORIGINAL}/${MUTANT}/" "${ADAPTER}"

if ! grep -q "${MUTANT}" "${ADAPTER}"; then
  echo "MUTATION NOT APPLIED: the substitution did not take, so this job proved nothing"
  grep -n "generation" "${ADAPTER}" | head -5
  exit 3
fi
grep -n "${MUTANT}" "${ADAPTER}"

./gradlew --no-daemon :apps:android:connectedDebugAndroidTest > mutation.log 2>&1
status=$?

if [ "${status}" -eq 0 ]; then
  echo "MUTATION SURVIVED: the contract suite passed against an adapter that drops the generation"
  tail -40 mutation.log
  exit 1
fi

# A non-zero exit is not a catch. It is a catch only if the run failed the specific test
# with the specific assertion this mutation must break.
if grep -q "Media3AudioEngineContractTest" mutation.log \
   && grep -q "prepareEchoesTheGenerationItWasGiven" mutation.log \
   && grep -q "the generation carried in is the generation handed back" mutation.log; then
  echo "MUTATION CAUGHT: prepareEchoesTheGenerationItWasGiven failed on the generation assertion"
  grep -E "prepareEchoesTheGenerationItWasGiven|generation carried in" mutation.log | head -10
  exit 0
fi

echo "RUN DID NOT REACH A TEST RESULT: non-zero exit, but not the expected test failure."
echo "This is a build, emulator or infrastructure failure, not a caught mutation."
grep -E "FAILED|error:|Exception|What went wrong" mutation.log | head -30
exit 2
