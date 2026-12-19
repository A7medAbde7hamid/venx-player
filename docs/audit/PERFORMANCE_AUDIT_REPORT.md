# Performance audit

Measured 2026-12-19 in headless Chrome (puppeteer), 360x800, GPU disabled.
This is a browser render, not a phone.

## Cold start
- first paint: 164 ms
- first contentful paint: 164 ms
- DOMContentLoaded: 244 ms
- load: 244 ms
Not throttled. A 4x CPU throttle run is still to do, and none of this is a
phone number.

## IndexedDB writes
- 1000 synthetic track rows in one transaction: 88-91 ms (two runs).

## Library render at 1000 tracks
Not measured correctly: after seeding, the library view had 0 `.track` nodes, so
the render path never ran (the view is built from a scan, not from the store,
and the synthetic rows carry no file handles). Next step: seed through the real
scan path or measure the render function directly.

## Blob URL lifecycle
Checked. Five call sites: `js/library.js` x3 (never revoked - see B10, one live
blob per track played), `js/views.js` x1 (cover preview, leaks one per pick,
sheet-scoped), `js/main.js` x1 (revoked after 4 s), `js/ui.js` x1 (revoked on
replace).
