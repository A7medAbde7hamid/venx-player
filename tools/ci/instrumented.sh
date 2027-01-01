#!/usr/bin/env bash
# The instrumented half of CI, as a file rather than as a block inside the workflow.
#
# Why a file. reactivecircus/android-emulator-runner does not run `script` as one shell: it
# splits the block into lines and runs each line through its own `sh -c`. Nothing carries from
# one line to the next - a variable set on one line is unset on the next, `exec 2>` on its own
# line redirects nothing, `set -x` traces nothing - and a construct that spans lines is a syntax
# error before it starts. Run 53114374397 is exactly that: `if ./gradlew ...; then` on its own
# line came back as "/usr/bin/sh: 1: Syntax error: end of file unexpected (expecting \"fi\")",
# and the whole job went red in 87 seconds with no tests, no XML and no frame. Every workaround
# accumulated in that block - the deliberately single line, the exec redirect, the trace file
# that stayed empty - was a workaround for a shell that was never one shell.
#
# So the script is a file, the workflow's script is one line that calls it, and ordinary shell
# rules apply again: state persists, exit codes are real, and a failure leaves its log behind.
set -u

mkdir -p ci-screenshots ci-test-results
printf 'script started %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" > ci-screenshots/script.log

mark() { printf '%s %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*" >> ci-screenshots/script.log; }

# The step's own output cannot be read from outside a failed run, so the trace goes to a file
# that is published with the frames. From here on, stderr and every traced command land there.
exec 2> ci-screenshots/trace.log
set -x

# The screen the frames are taken on, so a silent fall back to the 320-pixel default AVD is
# visible in the log rather than in a frame nobody can read.
adb shell wm size
adb shell wm density

classes=$(python3 tools/ci/instrumented-list.py)
denied=$(python3 tools/ci/instrumented-list.py --denied)
if [ -z "$classes" ] || [ -z "$denied" ]; then
  mark "the class list came back empty (first run '$classes', denied run '$denied')"
  exit 1
fi
mark "first run classes: $classes"
mark "denied run classes: $denied"

# Everything that runs with the audio permission held. The denied case is a separate invocation
# below, because revoking a runtime permission kills the process it is revoked from and
# instrumentation runs inside the app's process.
./gradlew --no-daemon :apps:android:connectedDebugAndroidTest \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true \
  -Pandroid.testInstrumentationRunnerArguments.class="$classes" \
  > ci-screenshots/first-run.log 2>&1
first_run=$?
mark "gradle finished with $first_run"
tail -n 80 ci-screenshots/first-run.log >> ci-screenshots/script.log

# Keep this run's names before the second invocation overwrites the output directory, and say so
# when there is nothing to keep rather than losing it quietly.
mkdir -p ci-test-results/1
if cp apps/android/build/outputs/androidTest-results/connected/debug/*.xml ci-test-results/1/ 2>/dev/null; then
  mark "kept $(ls ci-test-results/1/*.xml | wc -l) XML file(s) from the first run"
  # And a copy into the published directory: gradle's console prints the exception and not the
  # line of the test that threw it, so a red run without the XML can only be guessed at. The
  # stack trace in here names the test's own line.
  mkdir -p ci-screenshots/test-results
  cp ci-test-results/1/*.xml ci-screenshots/test-results/ 2>/dev/null || true
else
  mark "no instrumented XML after the first run"
fi

# The screenshots live in the app's own external files directory, and connectedDebugAndroidTest
# uninstalls the app at the end of its run - which deletes that directory. leaveApksInstalledAfterRun
# on the invocation above keeps the package on the device, and the pull happens here, before
# anything else touches it.
{
  printf 'after the tests: %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  adb shell pm list packages | grep com.venx.player || echo "com.venx.player is NOT installed"
  echo "--- app pictures ---"
  adb shell ls -l /sdcard/Android/data/com.venx.player/files/Pictures/screenshots 2>&1 | tail -20
  echo "--- downloads ---"
  adb shell ls -l /sdcard/Download/venx-frames 2>&1 | tail -20
} >> ci-screenshots/script.log 2>&1

adb pull /sdcard/Android/data/com.venx.player/files/Pictures/screenshots ci-screenshots || true
adb exec-out run-as com.venx.player tar cf - files/screenshots 2>/dev/null | tar xf - -C ci-screenshots || true
# The copy that belongs to the phone rather than to the app: it survives the uninstall the
# instrumented run does at the end, which is what was losing every frame on every slice.
adb pull /sdcard/Download/venx-frames ci-screenshots || true

find ci-screenshots -name '*.png' -print >> ci-screenshots/script.log 2>&1
if ! find ci-screenshots -name '*.png' | grep -q .; then
  {
    echo "no screenshots pulled from the device"
    echo "--- external files tree ---"
    adb shell ls -R /sdcard/Android/data/com.venx.player/files 2>&1 | head -80
    echo "--- internal files/screenshots ---"
    adb shell run-as com.venx.player ls -lR files/screenshots 2>&1 | head -40
    echo "--- downloads tree ---"
    adb shell ls -R /sdcard/Download 2>&1 | head -40
  } >> ci-screenshots/script.log 2>&1
fi

# A red first run stops here with its log kept: the log is the only thing that can say why a run
# that produced no XML and no frame failed, and the cold start below would only be a photograph
# of a broken app.
if [ "$first_run" -ne 0 ]; then
  mkdir -p ci-test-results/1
  tail -n 400 ci-screenshots/first-run.log > ci-test-results/1/build.log 2>/dev/null || true
  mark "the first instrumented run failed ($first_run); its log and frames are published, and the cold start and the denied run are skipped"
  exit "$first_run"
fi

# AC-21 as a person sees it: a real cold start. No test can produce one - the graph is built when
# the process starts, so the session has to be on disk before the process exists - so
# ResumeColdStartTest runs last, asserts the restore through the app's own wiring, and leaves the
# session file it restored from. This restarts the app on the device and photographs what comes
# back.
if ! adb shell run-as com.venx.player cat files/session.txt | grep -q '^row'; then
  mark "no saved session on the device, so a cold start would prove nothing"
  adb shell run-as com.venx.player cat files/session.txt >> ci-screenshots/script.log 2>&1
  exit 1
fi
adb shell am force-stop com.venx.player
adb shell am start -W -n com.venx.player/com.venx.player.android.MainActivity >> ci-screenshots/script.log 2>&1
sleep 8
adb exec-out screencap -p > ci-screenshots/16-resume-cold-start.png
ls -l ci-screenshots/16-resume-cold-start.png >> ci-screenshots/script.log 2>&1

# Start the denied invocation from a clean install, so the permission cannot be inherited from
# the run above and the test's own precondition stays meaningful.
adb shell pm uninstall com.venx.player || true
adb shell pm revoke com.venx.player android.permission.READ_MEDIA_AUDIO || true
./gradlew --no-daemon :apps:android:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class="$denied" \
  -Pandroid.testInstrumentationRunnerArguments.deniedRun=true \
  > ci-screenshots/denied-run.log 2>&1
denied_status=$?
mark "gradle finished the denied run with $denied_status"

mkdir -p ci-test-results/2
if cp apps/android/build/outputs/androidTest-results/connected/debug/*.xml ci-test-results/2/ 2>/dev/null; then
  mark "kept $(ls ci-test-results/2/*.xml | wc -l) XML file(s) from the denied run"
else
  mark "no instrumented XML after the denied run"
  [ "$denied_status" -ne 0 ] || denied_status=1
fi

exit "$denied_status"
