# In flight: getting the frames back out of the instrumented run

**Branch.** `p6-frames`, off `main` at `cb8a467`. This is not a feature; it is the fault that has
cost every slice a frame since 31 December.

**The symptom.** The instrumented job's tests pass - seventy-five, then seventy-seven - and the step
still goes red. No screenshot is published, the test XML is not published, and the step's own log
cannot be read from here.

**What has been established, in order.**

1. The emulator script wrote a marker at its start into a directory that gets published. The marker
   survives; everything after gradle does not. So the script begins and then stops.
2. With gradle's output piped through `tee`, the script stopped at the pipeline. With gradle's output
   redirected to a file, the script reached the line after gradle - the log says "gradle finished" -
   and then stopped again, before the next block.
3. The difference between what survives and what does not is where it writes: the marker and the
   "gradle finished" line go to a file, and the commands that died wrote to the step's stdout. The
   runner's stdout pipe is gone by the time gradle returns, so a write to it kills the shell.

**The change that follows.** After gradle, the script redirects its own stdout and stderr into the
published log (`exec >> ci-screenshots/script.log 2>&1`), so nothing later can touch the dead pipe.
That also means the device facts - whether the package is installed, what is in the app's pictures
directory, what is in the phone's Downloads - are written where they can be read.

**And the belt to that braces.** Every frame is now written twice: into the app's own pictures
directory as before, and into the phone's Downloads collection through MediaStore, which belongs to
the person and survives the uninstall the instrumented run does at the end. The workflow pulls from
both.

**Where it stands.** The last run of this branch failed before the emulator booted - the step lived
sixty seconds - so the change has not yet had a clean run to prove it. The next run is the test: if
`script.log` shows the device facts and `*.png` files come back, it works.
