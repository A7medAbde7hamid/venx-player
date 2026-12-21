# Release report

## The artifact

- Version: 0.2.276, versionCode 285, package `com.venx.music`, minSdk 24, targetSdk 34.
- Size: 9,186,092 bytes. sha256 139c715d25e7d44536dbde90605828b2ac30702b27a6df82775897604d986979, md5 6af9859b76fe58b6525c334c516fd783.
- Signer: `CN=Venx, OU=Music, O=Venx, L=Cairo, C=EG`,
  SHA-256 `3df74b0e34c102b3e64bf116af9c5470514b44af2ce293e746b280a4ea0b3780` - the same
  certificate as every delivered build, so it installs as an update.
- Packaged icons: 11 (five store-listing images excluded).

## What is in it

The crash guard and the queue path from the 0.2.264-0.2.275 series, the off-by-one fix, the
transient-end fix, the failure policy, the accessibility and data fixes from batch B, the
hardened updater, and the documents in this tree.

## Gate

- 69 page-side tests, 50 JVM tests, 0 failures.
- 10 widget layouts inflate; targets inside the card.
- Packaged JS and packaged assets read out of the APK, not from the source tree.
- Clone from the bundle reproduces the tree with a clean working directory.

## What is not claimed

Nothing in this build has run on a phone. `HARDWARE_TEST_PLAN.md` lists the 22 steps that
need his device and none is marked passed. The three performance findings are measured or
open, never "improved".

## Publishing

Nothing published from here. The feed is the parent's step.
