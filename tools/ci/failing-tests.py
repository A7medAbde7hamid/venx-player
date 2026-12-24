#!/usr/bin/env python3
"""Failing tests, from the JUnit XML the connected run writes.

The mutation job used to read Gradle's console text to decide whether the suite failed
the test the mutation is supposed to break. That text changes shape between runners and
between runs - the same job produced the test name and FAILED on one line once, and on
two lines the next time - and twice it threw away a genuine catch for that reason alone.
The XML under apps/android/build/outputs/androidTest-results is the machine-readable
result AGP writes for every connected run; this reads that and nothing else.

Output, one failing test per line: <name>\t<first line of its message>
Exit: 0 when the XML was found and read (whatever it says), 2 when there is no XML at all
- which is genuinely "the run produced no test result" and not a verdict about the code.
"""

import os
import sys
import xml.etree.ElementTree as ET


def main(argv):
    if len(argv) != 2:
        print("usage: failing-tests.py <androidTest-results dir>", file=sys.stderr)
        return 2

    root = argv[1]
    if not os.path.isdir(root):
        print("NO XML: " + root + " does not exist")
        return 2

    files = []
    for dirpath, _dirnames, filenames in os.walk(root):
        for name in sorted(filenames):
            if name.endswith(".xml"):
                files.append(os.path.join(dirpath, name))

    if not files:
        print("NO XML: no .xml under " + root)
        return 2

    failures = {}
    for path in sorted(files):
        try:
            tree = ET.parse(path)
        except ET.ParseError as error:
            print("UNREADABLE " + path + ": " + str(error))
            continue
        for case in tree.iter("testcase"):
            problem = case.find("failure")
            if problem is None:
                problem = case.find("error")
            if problem is None:
                continue
            name = case.get("name") or "?"
            message = (problem.get("message") or problem.text or "").strip()
            first_line = message.splitlines()[0] if message else ""
            failures.setdefault(name, first_line)

    for name in sorted(failures):
        print(name + "\t" + failures[name])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
