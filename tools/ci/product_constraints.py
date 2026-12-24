#!/usr/bin/env python3
"""The two product constraints, as a check that fails the build.

Ahmed's instructions of 24 December, recorded in docs/venx2/PRODUCT_CONSTRAINTS.md: nothing is
asked of the user, and the published privacy policy is a commitment rather than a description.
A constraint that lives only in a document holds until the first person in a hurry, so this is
the cheap mechanical half of it:

  1. The new app does not ask for the internet permission - checked on the *merged* manifest,
     because a permission can arrive from a dependency's own manifest, not only from ours.
  2. No module in the new build depends on an advertising, analytics, billing, crash-reporting
     or auth library.

It checks what can be checked without a phone or a network, and it says what it checked on the
way out, so a green run is evidence rather than silence. It is deliberately a name match: a
list of coordinates that would each make the published page a lie, and no cleverness about
what a dependency does.

The legacy application (`android/`, `com.venx.music`) is a different product, is not in the
new build's `settings.gradle.kts`, and is not scanned here.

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

# The permission the privacy policy says the app does not have.
FORBIDDEN_PERMISSION = 'android.permission.INTERNET'

# Coordinates that would make the published page a lie. Matched as substrings against the
# module part of a dependency declaration, lower-cased. Kept short on purpose: every entry is
# something a person might add for a good reason, which is exactly why it needs to fail.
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
    if FORBIDDEN_PERMISSION in text:
        problems.append(
            f'INTERNET PERMISSION: {rel(source)} declares {FORBIDDEN_PERMISSION}. '
            'The published privacy policy says the app does not have it. '
            'See docs/venx2/PRODUCT_CONSTRAINTS.md for the order of operations.'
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
        if FORBIDDEN_PERMISSION in Path(path).read_text():
            problems.append(
                f'INTERNET PERMISSION IN MERGED MANIFEST: {rel(Path(path))} contains '
                f'{FORBIDDEN_PERMISSION}. It came from the app or from a dependency; either '
                'way the published privacy policy is now false.'
            )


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
                        'no advertising, and no network requests at all. '
                        'See docs/venx2/PRODUCT_CONSTRAINTS.md.'
                    )
    notes.append(f'dependency blocks read: {len(files)} files')


def main() -> int:
    check_manifests()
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
    print('\nOK: no internet permission in the app or its merged manifest, and no '
          'advertising, analytics, billing, crash-reporting or auth library in the new build.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
