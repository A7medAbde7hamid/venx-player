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
# script, so the rule can be read and argued with.
#
# The verdict is read from the JUnit XML AGP writes, never from Gradle's console text.
# The console text is for humans and it changes shape - the same job printed the test
# name and FAILED on one line in one run and on two lines in the next, and a console
# parser threw away a real catch for that reason twice. The capture is still printed
# below, because it is what a person reads when the verdict is surprising.
#
# Exit codes, because they are the result this job reports:
#   3  the break was never applied - the run measured the unmutated adapter, so nothing
#   1  the break was applied and the suite still passed - the mutation survived
#   2  no test result to score: the run died before writing results, or it failed
#      something that is not generation-dependent
#   0  the break was applied and every failing test is one that asserts on the generation
set -u

# Everything this script says goes into mutation.log as well as into the step's own output, and
# the step's output cannot be read from outside a failed run. The verdict lines - which tests
# failed, and whether they are the ones this mutation explains - are the whole result, and they
# used to exist only in a log nobody could open. The file is published to the ci-mutation branch.
exec > >(tee -a mutation.log) 2>&1

ADAPTER="apps/android/src/main/kotlin/com/venx/player/android/Media3AudioEngine.kt"
ORIGINAL="this.generation = generation"
MUTANT="this.generation = 0L"
RESULTS_DIR="apps/android/build/outputs/androidTest-results"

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

# Its output is already going into mutation.log through the tee above.
./gradlew --no-daemon :apps:android:connectedDebugAndroidTest
status=$?

# The failure text goes to stdout as well as to the log. Sealing the one piece of
# evidence that settles "was that a catch" inside an artifact nobody can open is what
# made earlier rounds of this question cost a conversation each.
echo "----- captured console output (full log in mutation.log) -----"
grep -E -A 12 "FAILED|AssertionError" mutation.log | head -80
echo "-------------------------------------------------------------"

if [ "${status}" -eq 0 ]; then
  echo "MUTATION SURVIVED: the contract suite passed against an adapter that drops the generation"
  tail -40 mutation.log
  exit 1
fi

# The verdict comes from the JUnit XML, not from the text above.
parsed=$(python3 tools/ci/failing-tests.py "${RESULTS_DIR}")
parse_status=$?
echo "----- failing tests, from the JUnit XML -----"
printf '%s\n' "${parsed}"
echo "---------------------------------------------"

if [ "${parse_status}" -ne 0 ]; then
  echo "NO TEST RESULT: no readable JUnit XML under ${RESULTS_DIR}."
  echo "The run failed before it produced a result to score - build, emulator or infrastructure."
  exit 2
fi

# awk, not cut: an empty parse leaves one empty line behind, and " " is not "empty" to
# the test below - which scored a catch on a run where nothing failed.
failed=$(printf '%s\n' "${parsed}" | awk -F'\t' 'NF && $1 != "" {print $1}' | sort -u | tr '\n' ' ')

if [ -z "${failed}" ]; then
  echo "NO TEST RESULT: the XML is there and no test in it failed, yet the run failed."
  echo "That is a build, emulator or infrastructure failure, not a caught mutation."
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
