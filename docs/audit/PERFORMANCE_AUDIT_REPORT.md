# Performance audit

Nothing here is a claim yet. Measurements to run:

1. Cold start to first paint and interactive, 4x CPU throttle, browser and (if
   hardware ever exists) device.
2. Library scan time at 200 / 1000 / 5000 files; flag any `.find` inside a
   `.map` over the track list as quadratic.
3. Artwork decode cost per grid render; thumbnail caching by size.
4. Scroll cost on a 1000-row library.
5. Blob URL lifecycle: every `createObjectURL` needs a matching
   `revokeObjectURL` on unmount (five call sites: `js/library.js` x4,
   `js/main.js`, `js/ui.js`, `js/views.js`).

## Unmeasured observations
- `js/views.js` (2531 lines) re-renders whole views through `innerHTML`, which
  rebuilds every node on each state change.
