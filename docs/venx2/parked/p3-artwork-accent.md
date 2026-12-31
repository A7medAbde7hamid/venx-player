# Parked, then picked up: the accent taken from the cover

**Branch.** `p3-artwork-accent`. This note is here while the slice is unproven; it goes when the
slice lands.

**What is built.** The rule, in the core and tested without a phone: which pixels can be an accent,
which colour wins (weighted by saturation, so one vivid object beats a washed-out background), and
the range the answer is held to so it can carry a glyph on either palette. The Android side decodes
a small copy of the cover, hands the pixels over, and remembers the colour per album under the same
key the album list groups by. It is a setting beside the theme rather than the only behaviour,
because a sleeve gives colours no palette would ship and some of them cannot carry text.

**Where it stopped the first time, and why that reason was wrong.** Three runs were red in the
instrumented job and I read that as the emulator: the job failed in six or seven minutes with no
test named, and a job on this branch that has nothing to do with the change failed the same way.
That was wrong. The workflow was losing the evidence, not the tests. Once it kept the run's log,
the same shape of failure in the backup slice named itself at once: a test that clicks a settings
row which is not composed until it is scrolled to. This test did the same thing.

**What changed.** The test scrolls to the row before it clicks it, and waits for the library again
after coming back from Settings. The workflow changes this branch used to carry are dropped in
favour of the ones on `main`, which are the ones that worked.
