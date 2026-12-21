# Hardware test plan

Everything here needs Ahmed's phone. Nothing on this list has been run on a device, and
none of it is marked as passed. The desk-level evidence for each item is in
`REMEDIATION_REPORT.md`.

## Install and boot

1. Install 0.2.270 over 0.2.263 without clearing data. It must install as an update (same
   signing certificate) and open with the library, playlists, theme and language intact.
2. Force-stop, reopen. The library is there and the last track is restored.
3. Open Device check. Record the first line of the native block and the `playerState` value.

## The queue, which is live again for the first time since 0.2.182

4. Play a long album. Let one track end on its own. The next track starts with no gap and
   the notification shows the new track.
5. Keep playing to the end of the album with the app in the background. Playback continues
   past the twentieth track (the seed window) rather than stopping.
6. Reach the end of the queue and watch it for a minute: it must not grow duplicate rows or
   start repeating tracks that are already behind it.
7. Turn shuffle on mid-playback, then off. The phone follows the new order; nothing stops.
8. Turn repeat-all on mid-playback, then off. With repeat-all on, the queue wraps to the
   first row of the selection, not to the row that was tapped.
9. With repeat-all on, skip backwards past the first row of the window and check that the
   tracks before it play.
10. Kill the app from recents while paused, reopen, and play: the notification comes back
    and next/previous work.

## The crash path

11. If anything closes the app, reopen it and open Device check. The first native line
    names the plugin method and the frames; send that line.
12. Leave the app open for five minutes with a track playing and the screen off. It must
    not close, and the shade controls must stay live.

## The widget

13. Place the 4x1 widget. The transport row must sit inside the card, with the bar above it,
    and no part of a button outside the card's bottom edge.
14. Tap each of the five buttons: shuffle, previous, play/pause, next, speed. Each does what
    its glyph says.
15. Let the card sit for a minute while playing: the progress line moves about once a
    second, with the app closed.

## Storage and missing files

16. With the library on an SD card, remove the card (or unmount it) and refresh the library.
    Tracks must NOT be marked missing; nothing should say the music was deleted.
17. Put the card back, refresh: the tracks are still there and playable.
18. Delete one real file from the phone's storage, refresh: that one row is marked missing
    and stays in the library with its explanation.

## Language and first launch

19. Switch to English, close the app, reopen: it opens in English. Switch back to Arabic.
20. Clear the app's data and launch with the phone in airplane mode and the index unable to
    open: the failure screen must be in Arabic.

## Accessibility

21. With TalkBack on, in Arabic and in English, move through the player, the settings and
    the equaliser. Every control announces a name, and the band sliders announce their
    frequency.

## Settings integrity

22. Change several settings (theme, language, crossfade, normalisation), force-stop, reopen:
    they are all still there.
