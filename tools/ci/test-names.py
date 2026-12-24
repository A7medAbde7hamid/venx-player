#!/usr/bin/env python3
"""Print every instrumented test by name, from the JUnit XML the run already writes.

The emulator job's log contains "Starting 7 tests" and "Finished 7 tests" and nothing else.
That means a green run can prove a count and never a name: the difference between "the suite
passed" and "MainActivityLaunchTest passed" is invisible in the log, and the artifact that
holds the names cannot be read from a chat. This step closes that: it reads the XML the run
leaves behind and prints one line per test, then a total.

It fails when there is no XML to read, because a step that prints nothing and exits zero is
exactly how a gate stops working without anyone noticing.

Usage: python3 tools/ci/test-names.py [directory ...]
Defaults to the two directories `connectedDebugAndroidTest` writes into.
"""

from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_DIRS = (
    # The workflow copies each invocation's XML here before the next invocation overwrites
    # the build directory, so both runs are reported and neither can hide the other.
    ROOT / 'ci-test-results',
    ROOT / 'apps' / 'android' / 'build' / 'outputs' / 'androidTest-results',
    ROOT / 'apps' / 'android' / 'build' / 'reports' / 'androidTests',
)


def testcases(path: Path):
    """Every testcase element in a JUnit XML file, whether it is a suite or a bundle."""
    try:
        root = ET.parse(path).getroot()
    except ET.ParseError as e:
        print(f'UNREADABLE {path}: {e}')
        return
    if root.tag == 'testsuite':
        yield from root.iter('testcase')
    else:
        for suite in root.iter('testsuite'):
            yield from suite.iter('testcase')


def main(argv: list[str]) -> int:
    dirs = [Path(a) for a in argv] or list(DEFAULT_DIRS)
    files: list[Path] = []
    for d in dirs:
        if d.is_dir():
            files.extend(sorted(d.rglob('*.xml')))

    if not files:
        looked = ', '.join(str(d) for d in dirs)
        print(f'NO TEST XML: looked in {looked}')
        print('The run wrote no JUnit XML, so nothing can be proven by name. '
              'That is a failure, not a quiet pass.')
        return 2

    # The same testcase can be in two of the files above: the workflow copies each
    # invocation's XML into ci-test-results/ and the build directory it came from is
    # also searched, so the second invocation is found twice. Deduplicate by
    # classname#name rather than by dropping a directory - a directory can be skipped
    # by accident, a duplicate cannot be counted twice once it is keyed.
    unique: dict[str, ET.Element] = {}
    duplicates = 0
    for f in files:
        for case in testcases(f):
            cls = case.get('classname') or ''
            name = case.get('name') or ''
            label = f'{cls}#{name}' if cls else name
            if label in unique:
                duplicates += 1
                continue
            unique[label] = case

    passed = failed = skipped = 0
    failures: list[str] = []
    for label, case in unique.items():
        seconds = case.get('time') or '?'
        # Not `find('failure') or find('error')`: an ElementTree Element is falsy when
        # it has no *child* elements, so a <failure> holding only text - which is what
        # every JUnit failure looks like - reads as absent and the test prints as PASS.
        problem = case.find('failure')
        if problem is None:
            problem = case.find('error')
        if problem is not None:
            failed += 1
            message = (problem.get('message') or problem.text or '').strip().split('\n')[0]
            print(f'FAIL {label} {seconds}s :: {message[:300]}')
            failures.append(label)
        elif case.find('skipped') is not None:
            skipped += 1
            print(f'SKIP {label} {seconds}s')
        else:
            passed += 1
            print(f'PASS {label} {seconds}s')

    total = passed + failed + skipped
    deduped = f', {duplicates} duplicate row(s) ignored' if duplicates else ''
    print(f'\n{total} test(s) from {len(files)} file(s): {passed} passed, '
          f'{failed} failed, {skipped} skipped{deduped}')
    if failed:
        print('Failed: ' + ', '.join(failures))
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
