#!/usr/bin/env bash
# The adapter mutation, as a file rather than as the emulator runner's `script:` input.
#
# The runner executes that input one line at a time, each in its own sh -c, so a line
# continued with a backslash ends there and the next line runs as a separate command:
# sed received a literal "\" as its filename. Keeping the logic in a file removes the
# whole class of that bug - and this script can be run by hand, which the YAML cannot.
#
# The mutation zeroes the generation the adapter stores at prepare. Two tests in the
# contract suite assert on that generation, so the rule this job scores by is: the run
# failed, and every test that failed is one of them. The set is named here, in the
# script, so the rule can be read and argued with instead of being inferred from a
# sentence in a log nobody can open.
#
# Exit codes, because they are the result this job reports:
#   3  the break was never applied - the run measured the unmutated adapter, so nothing
#   1  the break was applied and the suite still passed - the mutation survived
#   2  the run died before reaching a test result, or failed something that is not
#      generation-dependent - a build, emulator or infrastructure failure, or a test
#      failing for a reason this mutation does not explain
#   0  the break was applied and every failing test is one that asserts on the generation
set -u

ADAPTER="apps/android/src/main/kotlin/com/venx/player/android/Media3AudioEngine.kt"
ORIGINAL="this.generation = generation"
MUTANT="this.generation = 0L"

# Every test in the shared contract suite that asserts on the generation. Adding a test
# that checks the generation means adding it here; a failure that is not in this list is
# not a catch and the job says so rather than scoring it.
GENERATION_DEPENDENT="prepareEchoesTheGenerationItWasGiven playingReportsPositionsAndEndsWithTheSameGeneration"

sed -i "s/${ORIGINAL}/${MUTANT}/" "${ADAPTER}"

if ! grep -q "${MUTANT}" "${ADAPTER}"; then
  echo "MUTATION NOT APPLIED: the substitution did not take, so this job proved nothing"
  grep -n "generation" "${ADAPTER}" | head -5
  exit 3
fi
grep -n "${MUTANT}" "${ADAPTER}"

./gradlew --no-daemon :apps:android:connectedDebugAndroidTest > mutation.log 2>&1
status=$?

# The failure text goes to stdout as well as to the log. Sealing the one piece of
# evidence that settles "was that a catch" inside an artifact nobody can open is what
# made the last two rounds of this question cost a conversation each.
echo "----- captured failure output (full log in mutation.log) -----"
grep -E -A 12 "FAILED|AssertionError" mutation.log | head -80
echo "-------------------------------------------------------------"

if [ "${status}" -eq 0 ]; then
  echo "MUTATION SURVIVED: the contract suite passed against an adapter that drops the generation"
  tail -40 mutation.log
  exit 1
fi

# Which tests actually failed, by name, from Gradle's own per-test lines.
failed=$(grep -E "^[^ ]+ > [A-Za-z0-9_]+.* FAILED$" mutation.log \
  | sed -E 's/^[^>]*> ([A-Za-z0-9_]+).*/\1/' | sort -u | tr '\n' ' ')

if [ -z "${failed}" ]; then
  echo "RUN DID NOT REACH A TEST RESULT: non-zero exit, but no test is reported as failed."
  echo "This is a build, emulator or infrastructure failure, not a caught mutation."
  grep -E "FAILED|error:|Exception|What went wrong" mutation.log | head -30
  exit 2
fi

echo "tests that failed: ${failed}"
echo "generation-dependent set: ${GENERATION_DEPENDENT}"

unexpected=""
for name in ${failed}; do
  case " ${GENERATION_DEPENDENT} " in
    *" ${name} "*) ;;
    *) unexpected="${unexpected} ${name}" ;;
  esac
done

if [ -n "${unexpected}" ]; then
  echo "MUTATION NOT SCOPED: failures outside the generation-dependent set:${unexpected}"
  echo "A failing test this mutation does not explain is not a catch."
  exit 2
fi

echo "MUTATION CAUGHT: every failing test asserts on the generation this mutation drops"
exit 0
