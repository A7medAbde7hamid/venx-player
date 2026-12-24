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

The policy is published at **https://a7medabde7hamid.github.io/venx-legal/privacy/** and Play links to it. It says, in the section headed *What leaves your device*: the app does not have the Android internet permission and makes no network requests of any kind, and there is no account and no sign-in.

That is true of the code today and it is now a public promise. It is not a snapshot to be brought up to date later.

**The order of operations when a feature wants the network** — lyrics lookup, artwork fetch, update check, crash upload, catalogue search, anything:

1. Stop. Do not add the permission, the dependency or the code path.
2. Tell main, with what the feature needs, what it would send, to whom, and what the policy would have to say instead.
3. The policy page changes first, with a new effective date.
4. Only then does the build change.

Reversing 3 and 4 means a release that contradicts the page Play links to, which is the kind of thing that gets an app pulled rather than reviewed.

Note the scope: the policy describes `com.venx.player`, the new app. The legacy app is a different package with network access and its own history; this page must never be pointed at it.

---

## 3. Where this stands in the code, today

Checked against the tree at the time of writing, not remembered:

- `apps/android/src/androidMain/AndroidManifest.xml` declares two permissions, both about reading audio, and **no `android.permission.INTERNET`**. The only `INTERNET` in the repository is in the legacy module `android/app`, which is a separate application and is not part of the new build.
- `apps/android/build.gradle.kts` depends on the project's own modules, Compose, `activity-compose` and Media3 ExoPlayer. No advertising, analytics, billing, crash-reporting or auth library appears in the dependency block or the version catalogue.
- No network call appears in `apps/android/src`: no `java.net`, no `HttpURLConnection`, no client library.

The build enforces none of this. There is no gate that fails a pull request for adding the internet permission. Until there is one, the check is this page and a reviewer.

---

*Written 24 December 2026 from Ahmed's voice notes of the same day. If he changes either instruction, this file changes with the date, and the old text stays in git.*
