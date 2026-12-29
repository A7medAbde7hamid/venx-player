# VENX 2.0 — PRODUCT CONSTRAINTS

**Read this before adding a dependency, a screen, a service or a permission.**

Two things Ahmed stated plainly on 24 December 2026, in his own voice, that are not preferences and not defaults to be traded against a feature: they are the shape of the product. Everything below is his, and a proposal that contradicts either one does not go in until he changes it himself.

---

## 1. Nothing is asked of the user

His words: the program has no ads, it is very simple — no ads, no subscriptions, nothing in it; we do not want anything from the user.

How the money question is settled: **parked, by him.** How VENX earns is not decided and is not a builder's problem. It is not permission to add a mechanism that earns.

**Forbidden in the build, without him saying otherwise first:**

| Not this | Why it is the same thing |
|---|---|
| An advertising SDK, an ad slot, an interstitial, a "promoted" row | The obvious reading |
| An analytics or attribution SDK, a tracking identifier, a device fingerprint | Data about him sold as "improving the product" is the same trade |
| Crash reporting that uploads | The report leaves the device; that is what he ruled out |
| An account, a sign-in, an email capture, a "sync your library" | A user is something to be asked for |
| An in-app purchase, a subscription, a tip jar, a paid tier, a licence key | Money from the user by another route |
| A nag: rate-us prompt, "upgrade to unlock", a newsletter opt-in | Asking is asking, whatever is being asked for |

A feature that cannot exist without one of these does not exist in v1. Say so and move on; do not build a version with the SDK in it and a flag to switch it off.

**What is allowed, and is not a contradiction of the above:** asking Android for a permission the feature genuinely needs, once, in context — the audio read today. A local notification the user asked for by pressing play. A file the user picks and hands to the app.

---

## 2. The privacy policy is a commitment, not a description

The policy is published at **https://a7medabde7hamid.github.io/venx-legal/privacy/** and Play
links to it. **It changed on 29 December 2026**, with Ahmed's approval, from "the app does not
have the Android internet permission and makes no network requests of any kind" to this, which
is the sentence on the live page:

> Vex works offline. It connects to the internet in exactly two cases: to fetch the lyrics for a
> song when it is added to your library, and when you ask it to download a song from a catalogue
> source. Nothing else leaves your device.

That is a narrower promise than it looks, and it is the one the build has to keep:

- **Lyrics fetch themselves when a song is added.** Nobody presses anything, so the request has
  to be cheap, spaced out, capped, cached on disk, and silent when it finds nothing or the phone
  is offline. A song with no lyrics is not an error a person sees, and an offline phone is not a
  retry loop.
- **A download happens only when a person asks for it**, and the file comes from the catalogue
  source's own server.
- **What travels is the song's title, artist and album.** Not the library, not the listening
  history, not a device identifier. `LyricsQuery` is the type that carries it and it has no
  field for anything else.
- **Nothing else.** No analytics, no crash upload, no update check, no artwork fetch.

**The order of operations when a future feature wants the network** - a second lyrics provider,
a second catalogue source, anything:

1. Stop. Do not add the dependency or the code path.
2. Tell main, with what the feature needs, what it would send, to whom, and what the policy
   would have to say instead.
3. The policy page changes first, with a new effective date.
4. Only then does the build change.

Reversing 3 and 4 means a release that contradicts the page Play links to, which is the kind of
thing that gets an app pulled rather than reviewed.

Note the scope: the policy describes `com.venx.player`, the new app. The legacy app is a
different package with network access and its own history; this page must never be pointed at it.

## 3. Where this stands in the code, today

Checked against the tree at the time of writing, not remembered:

- `apps/android/src/androidMain/AndroidManifest.xml` declares `android.permission.INTERNET`, for
  the two cases the policy names, and the comment beside it says so. It also declares the audio
  reads, the foreground media service and the notification permission.
- `tools/ci/product_constraints.py` is the gate, and it is no longer the gate it was. It fails
  the build when the permission is missing, when any source file outside a named list contains a
  network call, when a permission that hands over an identity or a location is declared, or when
  a forbidden dependency appears. `NETWORK_CALL_SITES` in that file is the list: one entry per
  file allowed to connect, each naming the policy case it serves. A new network path fails the
  build until someone writes it down, which is the moment a person would otherwise only mean it.
- `apps/android/build.gradle.kts` depends on the project's own modules, Compose, `activity-compose`
  and Media3 ExoPlayer. No advertising, analytics, billing, crash-reporting or auth library appears
  in the dependency block or the version catalogue.
- The lyrics fetch machinery (`core:lyrics`, `...lyrics.fetch`) is built and tested against a fake
  source: the on-add trigger, the disk cache, the rate limit and the silent-failure policy. It
  makes no request; the source behind the interface is what will.

*Written 24 December 2026 from Ahmed's voice notes of the same day; section 2 rewritten 29 December 2026 when he changed the network instruction and the policy page went live with his sentence on it. If he changes either instruction, this file changes with the date, and the old text stays in git.*
