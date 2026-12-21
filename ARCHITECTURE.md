# Architecture

## The shape

Three layers, one direction of control.

1. **The page** (`js/`) owns what the user sees and what the queue means: the order, the
   shuffle, the repeat mode, the position, the library index in IndexedDB.
2. **The bridge** (`js/native.js` -> `VenxMediaPlugin`) is the only door to the phone. Every
   call is asynchronous and every call answers, including a failure.
3. **The service** (`MediaPlaybackService`) owns the one ExoPlayer instance and the
   MediaSession. Nothing outside the main thread touches the player; everything else reads
   volatile copies of its state.

## Why the service holds the queue

A WebView is suspended the moment the screen goes off, so a page-owned timeline stops at
the end of the track that is playing. The phone therefore holds its own timeline: the page
hands over a window of tracks and then the rest of the queue, and the service advances
through it with the page asleep. The notification, the lock screen, the widget and Bluetooth
all read that same session.

## Ownership of the continuation, in one place

Two things can add rows behind the sound: the service, which holds the tail, and the page,
which can push rows across the bridge. Both adding the same segment plays a track twice, so
exactly one of them owns the continuation for a selection. The rule lives in two places that
agree:

- `js/continuation.js` decides on the page: claim before the call, accept only a definite
  answer, hand back on a refusal or a deadline.
- `TailStore` decides on the phone: a generation is either the service's (tail rows waiting),
  the page's (refused, because the page is appending), or authoritative (the whole queue is
  already in the timeline, so nothing more is needed).

A generation is a number that only moves forward and survives a page reload.

## Deadlines

A plugin method that throws used to kill the process; since 0.2.264 it answers. A call that
never answers is therefore possible, and every call in the queue path carries a deadline.
Expiry is always a refusal, never an acceptance, and an answer that arrives after the
deadline cannot reopen it.

## Failure that can be read

`NativeDiag` is a bounded ring of 40 lines in SharedPreferences, scrubbed of paths and file
names at the single door, printed by Device check. `CrashLog` records an uncaught throw and
lets the process continue on a Capacitor thread. A diagnostic that is written on every
callback evicts the failure it exists to explain, so high-frequency lines are written only
when what they describe changes.

## The widget

`VenxWidgetProvider` renders a card with `RemoteViews`. The geometry comes from
`WidgetCard` (plain Java), the layouts are generated from it by
`tools/gen-widget-layouts.py`, and the targets are checked against the drawing so a tap
lands on the glyph it looks like.
