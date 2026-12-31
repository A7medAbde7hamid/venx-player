# Parked: the accent taken from the cover

**Branch.** `p3-artwork-accent`, last commit `961253d`. Nothing of it is on `main`.

**What is built.** The rule, in the core and tested without a phone: which pixels can be an
accent, which colour wins (weighted by saturation, so one vivid object beats a washed-out
background), and the range the answer is held to so it can carry a glyph on either palette. The
Android side decodes a small copy of the cover, hands the pixels over, and remembers the colour
per album under the same key the album list groups by. It is a setting beside the theme rather
than the only behaviour, because a sleeve gives colours no palette would ship and some of them
cannot carry text.

**What is proven.** `AccentTest` (six cases, no device) and `AccentBookTest` (six cases, the file
on disk). The device test `ArtworkAccentTest` exists, is in the workflow's class list, and takes
frame `49-artwork-accent.png`.

**Where it stopped.** Three runs, all red in the instrumented job, none of them naming a test:

- 52932811164 - failed with no frame and no XML published; the emulator script ran under `bash -e`
  and stopped before pulling either.
- 52934254864 - same, after the script was made to collect its evidence.
- 52939841597 - same again, after the run's log was published on failure.

The `adapter-mutation` job, which this branch does not touch, failed in the same two runs at its
own emulator step. That is why this is parked rather than fixed: the failure is in the device
environment, not in the slice, and a fourth attempt costs twenty minutes to learn the same thing.

**What to do next.** Run it again when the emulator jobs are healthy - the jvm and apk jobs of
every one of those runs were green. If it is still red with nothing named, the marker
`ci-screenshots/script.log` now says whether the emulator script started at all, which is the one
thing a failed run could not previously say.
