# Performance audit

Measured 2026-12-19 in headless Chrome (puppeteer), 390x844, GPU disabled.
These are browser-render numbers. No phone has been available, so nothing here
is a device measurement, and the document says so rather than implying otherwise.

## Cold start

| | first contentful paint | DOMContentLoaded | load |
| --- | --- | --- | --- |
| unthrottled | 196 ms | 279 ms | 279 ms |
| 4x CPU throttle | 264 ms | 466 ms | 475 ms |

The shell is a static page with a module entry; the first paint does not wait on
the database. Under a 4x throttle first paint is 264 ms and the app is
interactive at 475 ms.

## Library at 1000 tracks

Measured on the real sort function (`library.sortedTracks()`) and the real row
template, drawn into the live view:

| step | time |
| --- | --- |
| sort 1000 tracks | 1 ms |
| build the row template | 2 ms |
| insert into the DOM | 2 ms |
| **total** | **5 ms** |

1000 rows were in the DOM after the insert. The list path is not the problem at
this size, and there is no quadratic loop in the sort or the template.

## Artwork hydration at 1000 rows

`hydrateArt` over the same 1000 rows, with 11 distinct covers shared between them:

| step | time |
| --- | --- |
| cold (covers read from IndexedDB, blob URLs created) | 17 ms |
| warm (covers already resolved) | 1 ms |
| covers filled | 1000 of 1000 |

Caveat that matters: the demo library has 11 covers for 1000 rows. With 1000
*distinct* covers this becomes 1000 IndexedDB reads and 1000 blob URLs, held
under the 400-entry art cache - that is the case worth measuring against a real
library, and it is not measured here because there is no real library to load.

## Scroll at 1000 rows

40 programmatic scroll steps on the 1000-row list: 681 ms total, 17 ms per
frame - one frame at 60 Hz, so no jank at this size in this environment.

## IndexedDB writes

- 1000 synthetic track rows in one transaction: 88-91 ms (two runs).

## Blob URLs

Five `createObjectURL` call sites. Fixed in 0.2.127: `library.resolveUrl` used to
mint a new object URL per call and never release it, so each track played pinned
its file in memory. It now keeps three, revokes the ones that fall out, and
returns the cached URL for a track it has already resolved.

## Next button

Press to first audible sample, five different files, browser path:

- before the 0.2.127 work: 195, 261, 253, 229, 201 ms
- after: 231, 237, 207, 252, 197 ms

Unchanged, because the web path was already playing from a file-backed source.
The phone's 3-4 s was the audio command being issued *after* the artwork render;
0.2.127 issues it first, and the app now logs press-to-sound milliseconds per
track to the device check, so the phone can report its own number.

## Still to measure

- Hydration with 1000 *distinct* covers, which is the real-library case.
- Memory over a long session, now that blob URLs are released.
- Anything at all on a phone: every number above is a browser render.
