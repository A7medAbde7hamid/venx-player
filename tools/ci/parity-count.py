#!/usr/bin/env python3
"""The parity list's header must agree with its own table.

The header is the line everybody reads first - it is what Main quotes to Ahmed - and it is also
the line nobody updates when a row changes, because updating a row is where the attention is. It
has already been wrong once: the table said 27 in while the header still said 13.

So the number is not maintained, it is derived: this reads the verdict column out of the table,
counts it, and fails when the header disagrees. Same shape as the workflow's class list and the
language gate - the document cannot be quietly wrong if being wrong is a build failure.

Exit codes: 0 the header matches the table; 1 the header is stale or unreadable.
"""
import re
import sys

PATH = "docs/venx2/PARITY_LIST.md"

def main() -> int:
    try:
        text = open(PATH, encoding="utf-8").read()
    except OSError as error:
        print(f"cannot read {PATH}: {error}")
        return 1

    rows = []
    for line in text.splitlines():
        if not line.startswith("| ") or line.startswith("| Item") or set(line) <= set("|- "):
            continue
        cells = [c.strip() for c in line.strip("|").split("|")]
        if len(cells) < 4:
            continue
        rows.append(cells[3])

    if not rows:
        print("no rows found in the parity table; the parser or the table is broken")
        return 1

    def verdict(cell: str) -> str:
        bare = cell.replace("*", "").lower()
        if bare.startswith("in"):
            return "in"
        if "planned" in bare:
            return "planned"
        return "out"

    counts = {"in": 0, "planned": 0, "out": 0}
    for cell in rows:
        counts[verdict(cell)] += 1

    header = None
    for line in text.splitlines():
        if "**The count.**" in line:
            header = line
            break
    if header is None:
        print("the header line (**The count.**) is missing")
        return 1

    m = re.search(r"\*\*(\d+)\s+in\*\*", header)
    p = re.search(r"\*\*(\d+)\s+planned\*\*", header)
    t = re.search(r"(\d+)\s+items", header)
    if not (m and p and t):
        print(f"the header does not state items, in and planned: {header}")
        return 1
    stated = {"in": int(m.group(1)), "planned": int(p.group(1)), "total": int(t.group(1))}

    total = len(rows)
    problems = []
    if stated["total"] != total:
        problems.append(f"header says {stated['total']} items, the table has {total} rows")
    if stated["in"] != counts["in"]:
        problems.append(f"header says {stated['in']} in, the table has {counts['in']}")
    if stated["planned"] != counts["planned"]:
        problems.append(f"header says {stated['planned']} planned, the table has {counts['planned']}")

    print(f"parity list: {total} items, {counts['in']} in, {counts['planned']} planned, {counts['out']} out")
    if problems:
        for problem in problems:
            print("MISMATCH: " + problem)
        print("the header and the table disagree; update the header to the table, not the other way round")
        return 1
    return 0

if __name__ == "__main__":
    sys.exit(main())
