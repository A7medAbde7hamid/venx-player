#!/usr/bin/env python3
"""The instrumented class list, read from a file, and checked against the source tree.

The emulator job runs an explicit list of classes. A class that is not on that list runs
nowhere, and it does not fail - it produces silence, which reads as green. That is how the
scan's row rules went in with 18 passing tests CI never ran. So the list is a file with one
class per line, this script prints it for the run, and it fails when the file and the tree
disagree in either direction.

A line beginning with `!` is a class that only means something in the second invocation, the
one that runs after the permission has been revoked (LibraryScanDeniedTest skips itself when
`deniedRun` is not true, so it belongs to that run and no other).

Usage:
  python3 tools/ci/instrumented-list.py            # comma-joined, for the first run
  python3 tools/ci/instrumented-list.py --denied   # comma-joined, for the revoked run
  python3 tools/ci/instrumented-list.py --check    # fail if the file and the tree disagree
"""

from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / 'apps' / 'android' / 'src' / 'androidInstrumentedTest' / 'kotlin'
LIST = ROOT / 'tools' / 'ci' / 'instrumented-classes.txt'


def entries() -> list[tuple[bool, str]]:
    """(denied_only, fully qualified class name) for every line that is not a comment."""
    out: list[tuple[bool, str]] = []
    for raw in LIST.read_text(encoding='utf-8').splitlines():
        line = raw.strip()
        if not line or line.startswith('#'):
            continue
        denied = line.startswith('!')
        out.append((denied, line[1:].strip() if denied else line))
    return out


def tree_classes() -> dict[str, Path]:
    """Every class the instrumented source tree declares, keyed by its qualified name."""
    found: dict[str, Path] = {}
    for path in sorted(SOURCE.rglob('*Test.kt')):
        text = path.read_text(encoding='utf-8')
        package = ''
        for line in text.splitlines():
            if line.startswith('package '):
                package = line[len('package '):].strip()
                break
        stem = path.stem
        if f'class {stem}' not in text:
            # A file named *Test.kt whose class is named something else would be listed under
            # a name nothing runs. Say so rather than guess which one is right.
            found[f'{package}.{stem}'] = path
            continue
        found[f'{package}.{stem}' if package else stem] = path
    return found


def main(argv: list[str]) -> int:
    listed = entries()
    names = [name for _, name in listed]

    if '--check' in argv:
        tree = tree_classes()
        missing = sorted(set(tree) - set(names))
        stale = sorted(set(names) - set(tree))
        for name in missing:
            print(f'MISSING FROM THE LIST: {name} ({tree[name].relative_to(ROOT)})')
            print('  A class that is not listed runs nowhere, and the run stays green.')
        for name in stale:
            print(f'LISTED BUT NOT IN THE TREE: {name}')
        if missing or stale:
            return 1
        print(f'{len(names)} instrumented class(es), all present in the tree '
              f'({len(tree)} file(s) under {SOURCE.relative_to(ROOT)})')
        return 0

    wanted = [name for denied, name in listed if denied == ('--denied' in argv)]
    print(','.join(wanted))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
