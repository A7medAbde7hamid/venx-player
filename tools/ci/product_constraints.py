#!/usr/bin/env python3
"""The product constraints, as a check that fails the build.

Ahmed's instructions, recorded in docs/venx2/PRODUCT_CONSTRAINTS.md: nothing is asked of the
user, and the published privacy policy is a commitment rather than a description. A constraint
that lives only in a document holds until the first person in a hurry, so this is the cheap
mechanical half of it.

The policy changed on 29 December 2026, with his approval, from "no network requests of any
kind" to this sentence, which is on the live page:

    Vex works offline. It connects to the internet in exactly two cases: to fetch the lyrics for
    a song when it is added to your library, and when you ask it to download a song from a
    catalogue source. Nothing else leaves your device.

So the check is no longer "the app has no internet permission". It is the harder, more useful
claim the page now makes:

  1. The internet permission is declared, in our manifest and in the merged one. Its absence is
     a failure too: a build that cannot connect makes the published page describe a capability
     the app does not have, and the fix for that is the page, not a quiet removal.
  2. Every source file that can make a network call is named in NETWORK_CALL_SITES, with the
     case it serves. A new call site fails the build until someone writes it down, so "nothing
     else leaves your device" is enforced where a person would otherwise only mean it.
  3. No permission that hands over who the person is, or where they are, is declared.
  4. No module in the new build depends on an advertising, analytics, billing, crash-reporting
     or auth library.

It checks what can be checked without a phone, and it says what it checked on the way out, so a
green run is evidence rather than silence. It is deliberately a name match: a list of things that
would each make the published page a lie, and no cleverness about what a dependency does.

The legacy application (`android/`, `com.venx.music`) is a different product, is not in the new
build's `settings.gradle.kts`, and is not scanned here.

Run from the repository root, after `:apps:android:assembleDebug` (the merged manifest is a
build output). Exits 1 with a reason when a constraint is broken, 2 when it cannot tell.
"""

from __future__ import annotations

import glob
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NEW_APP = ROOT / 'apps' / 'android'

# The permission the policy now names, for the two cases it describes.
REQUIRED_PERMISSION = 'android.permission.INTERNET'

# Permissions that would make the page a lie by handing over who the person is or where they are.
FORBIDDEN_PERMISSIONS = {
    'android.permission.READ_PHONE_STATE': 'a device identifier',
    'android.permission.GET_ACCOUNTS': 'an account',
    'android.permission.READ_CONTACTS': 'the address book',
    'android.permission.ACCESS_FINE_LOCATION': 'a location',
    'android.permission.ACCESS_COARSE_LOCATION': 'a location',
    'android.permission.ACCESS_BACKGROUND_LOCATION': 'a location',
    'android.permission.READ_SMS': 'messages',
    'android.permission.READ_CALL_LOG': 'call history',
    'android.permission.RECORD_AUDIO': 'the microphone',
    'android.permission.CAMERA': 'the camera',
}

# Every file allowed to contain a network call, and the policy case it serves. Adding one is a
# decision about a public promise; it is not a refactor. An entry is a path relative to the
# repository root.
NETWORK_CALL_SITES: dict[str, str] = {
    'core/lyrics/src/commonMain/kotlin/com/venx/player/lyrics/net/HttpUrlConnectionTransport.kt':
        'policy case 1: fetching the lyrics for a song when it is added to the library',
}

# The shapes a network call takes in Kotlin or Java. Broad on purpose: a false positive costs one
# line in NETWORK_CALL_SITES, a false negative costs the promise.
NETWORK_API = re.compile(
    # java.net is where the calls are, with one exception: URLEncoder and URLDecoder are text
    # handling, and a lyrics client needs the encoder to build a query string.
    r'java\.net\.(?!URLEncoder|URLDecoder)'
    r'|HttpURLConnection'
    r'|HttpsURLConnection'
    r'|URLConnection'
    r'|openConnection\s*\('
    r'|okhttp3'
    r'|OkHttpClient'
    r'|new\s+Socket\s*\('
    r'|SSLContext'
    r'|io\.ktor'
    r'|HttpClient'
    r'|WebSocket'
)

# Coordinates that would make the published page a lie. Matched as substrings against the module
# part of a dependency declaration, lower-cased. Kept short on purpose: every entry is something a
# person might add for a good reason, which is exactly why it needs to fail.
FORBIDDEN_MODULES = {
    'play-services-ads': 'advertising (AdMob)',
    'admob': 'advertising (AdMob)',
    'applovin': 'advertising',
    'unity-ads': 'advertising',
    'ironsource': 'advertising',
    'vungle': 'advertising',
    'chartboost': 'advertising',
    'firebase-analytics': 'analytics',
    'play-services-analytics': 'analytics',
    'appcenter-analytics': 'analytics',
    'mixpanel': 'analytics',
    'amplitude': 'analytics',
    'segment-analytics': 'analytics',
    'firebase-crashlytics': 'crash reporting that uploads',
    'crashlytics': 'crash reporting that uploads',
    'bugsnag': 'crash reporting that uploads',
    'sentry-android': 'crash reporting that uploads',
    'com.google.firebase': 'a Google backend the policy says does not exist',
    'billingclient': 'in-app purchases',
    'play-services-auth': 'an account and a sign-in',
    'com.google.android.gms:play-services-base': 'a Google backend the policy says does not exist',
}

problems: list[str] = []
notes: list[str] = []


def rel(p: Path) -> str:
    try:
        return str(p.relative_to(ROOT))
    except ValueError:
        return str(p)


def check_manifests() -> None:
    """The source manifest, then every merged one, because merge is where dependencies land."""
    source = NEW_APP / 'src' / 'androidMain' / 'AndroidManifest.xml'
    if not source.is_file():
        problems.append(f'MISSING: {rel(source)}')
        return
    text = source.read_text()
    notes.append(f'source manifest read: {rel(source)}')
    if REQUIRED_PERMISSION not in text:
        problems.append(
            f'MISSING PERMISSION: {rel(source)} does not declare {REQUIRED_PERMISSION}. '
            'The published policy says the app connects for lyrics and catalogue downloads, so '
            'a build that cannot is a page that describes something the app does not do. If the '
            'removal is deliberate, the policy page changes first.'
        )
    for permission, what in FORBIDDEN_PERMISSIONS.items():
        if permission in text:
            problems.append(
                f'FORBIDDEN PERMISSION: {rel(source)} declares {permission} ({what}). '
                'The published policy says there is no account, no identifier and no location.'
            )

    merged = sorted(glob.glob(str(NEW_APP / 'build' / 'intermediates' /
                                'merged_manifest*' / '*' / '*' / 'AndroidManifest.xml')))
    merged = [m for m in merged if '/androidTest/' not in m]
    if not merged:
        # A gate that passes because it found nothing to read is worse than no gate.
        problems.append(
            'NO MERGED MANIFEST: no merged manifest under '
            f'{rel(NEW_APP)}/build/intermediates/merged_manifest*/. '
            'Run `./gradlew :apps:android:assembleDebug` before this check - otherwise the '
            'transitive half of it proves nothing.'
        )
        return
    for path in merged:
        notes.append(f'merged manifest read: {rel(Path(path))}')
        merged_text = Path(path).read_text()
        if REQUIRED_PERMISSION not in merged_text:
            problems.append(
                f'MISSING PERMISSION IN MERGED MANIFEST: {rel(Path(path))} does not contain '
                f'{REQUIRED_PERMISSION}. The app cannot fetch lyrics or a catalogue download.'
            )
        for permission, what in FORBIDDEN_PERMISSIONS.items():
            if permission in merged_text:
                problems.append(
                    f'FORBIDDEN PERMISSION IN MERGED MANIFEST: {rel(Path(path))} contains '
                    f'{permission} ({what}), from the app or from a dependency.'
                )


def new_build_sources() -> list[Path]:
    """Every Kotlin and Java source in the new build: apps/, core/, testing/."""
    found: list[Path] = []
    for top in ('apps', 'core', 'testing', 'web'):
        base = ROOT / top
        if not base.is_dir():
            continue
        for pattern in ('**/*.kt', '**/*.java'):
            for path in base.glob(pattern):
                if '/build/' in str(path) or '/.gradle/' in str(path):
                    continue
                found.append(path)
    return sorted(found)


def check_network_call_sites() -> None:
    sources = new_build_sources()
    if not sources:
        problems.append('NO SOURCES READ: the network check proved nothing')
        return
    listed = {path for path in NETWORK_CALL_SITES}
    seen_listed: set[str] = set()
    for path in sources:
        text = path.read_text(errors='replace')
        if not NETWORK_API.search(text):
            continue
        relative = rel(path)
        if relative in listed:
            seen_listed.add(relative)
            continue
        line = next(
            (i for i, l in enumerate(text.split('\n'), start=1) if NETWORK_API.search(l)),
            0,
        )
        problems.append(
            f'UNDECLARED NETWORK CALL: {relative}:{line} uses a network API and is not named in '
            'NETWORK_CALL_SITES. The published policy says the app connects in exactly two cases '
            '(lyrics, catalogue download) and "nothing else leaves your device". If this call is '
            'one of the two, add it to the list with the case it serves; if it is not, it does not '
            'go in.'
        )
    for path in sorted(listed - seen_listed):
        problems.append(
            f'STALE NETWORK ENTRY: {path} is listed in NETWORK_CALL_SITES but no longer contains '
            'a network call. A list that keeps entries it does not need stops being read.'
        )
    notes.append(f'sources scanned for network calls: {len(sources)}')
    notes.append(f'declared network call sites: {len(NETWORK_CALL_SITES)}')


def build_files() -> list[Path]:
    """The new build's own files: root, catalogue, and every module settings includes."""
    files = [ROOT / 'build.gradle.kts', ROOT / 'gradle' / 'libs.versions.toml']
    settings = ROOT / 'settings.gradle.kts'
    if not settings.is_file():
        problems.append('MISSING: settings.gradle.kts')
        return [f for f in files if f.is_file()]
    for m in re.finditer(r'"(:[A-Za-z0-9:_.-]+)"', settings.read_text()):
        module = m.group(1).strip(':').replace(':', '/')
        for name in ('build.gradle.kts', 'build.gradle'):
            p = ROOT / module / name
            if p.is_file():
                files.append(p)
                break
    return [f for f in files if f.is_file()]


DECL = re.compile(r'^\s*(?:implementation|api|compileOnly|runtimeOnly|kapt|ksp)\s*\(?\s*"([^"]+)"')
TOML_LIB = re.compile(r'^\s*[A-Za-z0-9_-]+\s*=\s*\{\s*module\s*=\s*"([^"]+)"')


def check_dependencies() -> None:
    files = build_files()
    if not files:
        problems.append('NO BUILD FILES READ: the dependency check proved nothing')
        return
    for path in files:
        for lineno, line in enumerate(path.read_text().split('\n'), start=1):
            if line.lstrip().startswith('//') or line.lstrip().startswith('#'):
                continue
            m = DECL.match(line) or TOML_LIB.match(line)
            if not m:
                continue
            coordinate = m.group(1).lower()
            for token, what in FORBIDDEN_MODULES.items():
                if token in coordinate:
                    problems.append(
                        f'FORBIDDEN DEPENDENCY: {rel(path)}:{lineno} adds {m.group(1)} ({what}). '
                        'The published privacy policy says there is no account, no analytics and '
                        'no advertising. See docs/venx2/PRODUCT_CONSTRAINTS.md.'
                    )
    notes.append(f'dependency blocks read: {len(files)} files')


def main() -> int:
    check_manifests()
    check_network_call_sites()
    check_dependencies()
    for n in notes:
        print(f'  {n}')
    if problems:
        print()
        for p in problems:
            print(f'FAIL {p}')
        print(f'\n{len(problems)} problem(s). The product constraints in '
              'docs/venx2/PRODUCT_CONSTRAINTS.md are not met.')
        return 1
    print('\nOK: the internet permission is declared for the two cases the policy names, every '
          'network call site is listed with the case it serves, no permission hands over an '
          'identity or a location, and no advertising, analytics, billing, crash-reporting or '
          'auth library is in the new build.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
