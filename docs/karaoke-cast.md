# Karaoke and Cast: implementation status

## Karaoke

Venx already highlights the current line for timed lyrics. In Chrome, actual
playback of a bundled demo MP3 advanced through four fixture lines at audio
positions of 0.077, 0.970, 1.754 and 2.554 seconds for timestamps 0, 0.85, 1.70
and 2.55 seconds. The Android audio clock was not tested on hardware. Plain
lyrics still have no timestamps to follow.

This is sing-along highlighting, not vocal reduction. Venx has neither an
accompaniment track for a mixed recording nor a packaged source separation
engine. Turning down the whole track, changing the EQ, or canceling the stereo
center would not reliably remove just the voice. No karaoke control was added.
A verified matching instrumental version or local stem separation tested on the
target device are two paths to actual vocal reduction. Neither path requires
sending the user's audio to a server.

Reference: https://github.com/facebookresearch/demucs/blob/main/README.md

## Cast

Real Google Cast is possible with a native Android sender. Google's official
setup uses the Cast framework and MediaRouter; Venx does not currently use
these dependencies. The APK should not rely on the Web Sender SDK: Google
supports that SDK on Cast-enabled browsers on HTTPS and documents a separate
native Android sender. The Default Media Receiver does not require registration.

The receiver plays the media itself. Phone-local MediaStore URIs are not URLs
it can open. The existing Wi-Fi server receives uploads; it does not serve the
currently authorized track to a receiver. Local music would need a short-lived,
track-scoped streaming endpoint that closes on disconnect, plus tests for
receiver discovery, playback, seek, next/previous, pause, and handoff back to the
phone. Test that path on a real Cast receiver before adding a control. No Cast
control or dependency was added to the current APK.

- https://developers.google.com/cast/docs/android_sender
- https://developers.google.com/cast/docs/web_sender
- https://developers.google.com/cast/docs/registration
- https://developers.google.com/cast/docs/media
