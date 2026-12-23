#!/usr/bin/env python3
"""Consistency gate for the VENX 2.0 execution package.

Every shared number lives in canon.json. This script fails if a document states
a value that contradicts canon, or if a document is missing from the package.

Run: python3 tools/check_consistency.py
Exit code 0 = consistent. Exit code 1 = at least one contradiction.
"""
import json, pathlib, re, sys

# The package directory, found rather than assumed, so the same file works from the
# package itself (tools/ inside it) and from the repository root (tools/ beside
# docs/venx2/). An explicit path always wins: --package <dir>.
def _package_root():
    args = sys.argv[1:]
    for i, a in enumerate(args):
        if a == '--package' and i + 1 < len(args):
            return pathlib.Path(args[i + 1]).resolve()
        if a.startswith('--package='):
            return pathlib.Path(a.split('=', 1)[1]).resolve()
    here = pathlib.Path(__file__).resolve().parent
    for candidate in (here.parent, here.parent / 'docs' / 'venx2'):
        if (candidate / 'canon.json').is_file():
            return candidate
    sys.exit('check_consistency: no canon.json found next to tools/ or in docs/venx2/; '
             'pass --package <dir>')

ROOT = _package_root()
CANON = json.loads((ROOT / 'canon.json').read_text())

# One limit, stated here because this is the file the next person to change it opens:
# the id check registers ids and compares them against canon. It does not compare what two
# documents MEAN by the same id. Two files can give one id two different meanings and this
# check passes, because a registered id mentioned twice looks exactly like a registered id
# mentioned twice. That is how DECISIONS_P0.md's A-11 (the token generator) sat beside this
# log's A-11 (Arabic normalisation) with nothing failing: the id was registered, so no
# conflict was raised. A duplicated id with divergent content has to be caught by reading.
# The one place that is now checkable is enforced below, on DECISIONS_P0.md.
# Second limit: the prose count check allows one word between number and noun, so "12 device-dependent acceptance criteria" is not seen.

DOCS = [
    'MASTER_PLAN.md', 'FINAL_ARCHITECTURE.md', 'DATABASE_SPEC.md', 'SECURITY_SPEC.md',
    'FINAL_SRS.md', 'UI_UX_SPEC.md', 'DEVELOPMENT_ROADMAP.md', 'TESTING_STRATEGY.md',
    'ACCEPTANCE_CRITERIA.md', 'AGENT_EXECUTION_GUIDE.md', 'DECISIONS_LOG.md', 'RISK_REGISTER.md',
    'P1_EXECUTION_PLAN.md', 'FEATURE_TRACEABILITY_MATRIX.md', 'README.md',
    'P1_W0_BEHAVIOUR_SPEC.md', 'P1_C2_CORPUS_CAPTURE.md', 'P1_C3_MODEL_AND_UNIT_GATE.md',
    'REVISION_REPORT.md', 'P1_C3_FINDINGS.md', 'P1_QUEUE_STATE_MACHINE.md',
]

# Phrases that must appear somewhere in the package, with the document that owns them.
# (document, phrase it must contain, what the phrase is for). The third field is the
# message a failure prints: a gate that says "expected 53" invites a guess, and a gate that
# says "README.md must state the functional requirement count" gets the sentence re-pinned in
# a minute. Every phrase here has a source of truth in canon.json, so it can only be right or
# wrong. Nothing is pinned that canon cannot answer.
REQUIRED = [
    ('MASTER_PLAN.md', '50 features', 'the audited feature count'),
    ('MASTER_PLAN.md', '19 Working', 'the Working count'),
    ('MASTER_PLAN.md', '9 Partially Working', 'the Partially Working count'),
    ('MASTER_PLAN.md', 'eight sources', 'the catalogue source count, in words'),
    ('MASTER_PLAN.md', '23–31', 'the pre-D-09 MVP range, kept as history'),
    ('MASTER_PLAN.md', '31–43', 'the pre-D-09 all-platform range, kept as history'),
    ('FINAL_SRS.md', 'FR-51', 'the last functional requirement id of the original set'),
    ('FINAL_SRS.md', 'NFR-14', 'the last non-functional requirement id'),
    ('DATABASE_SPEC.md', '13 tables', 'the table count'),
    ('DATABASE_SPEC.md', 'track_fts', 'the full-text search table'),
    ('SECURITY_SPEC.md', 'SR-20', 'control SR-20'),
    ('SECURITY_SPEC.md', 'SR-21', 'control SR-21'),
    ('ACCEPTANCE_CRITERIA.md', 'AC-40', 'criterion AC-40'),
    ('DEVELOPMENT_ROADMAP.md', 'P8', 'the last phase'),
    ('TESTING_STRATEGY.md', 'parity corpus', 'the parity corpus'),
    ('DECISIONS_LOG.md', 'D-08', 'decision D-08'),
    ('RISK_REGISTER.md', 'R-30', 'risk R-30'),
    ('UI_UX_SPEC.md', 'three themes', 'the v1 theme count, in words'),
    ('FINAL_ARCHITECTURE.md', 'ADR-09', 'ADR-09'),
    ('P1_EXECUTION_PLAN.md', 'greenfield', 'the greenfield direction'),
    ('P1_EXECUTION_PLAN.md', 'P1-C12', 'the last P1 checkpoint'),
    ('FEATURE_TRACEABILITY_MATRIX.md', 'New in 2.0', 'the New in 2.0 disposition'),
    # The README is the first thing anyone reads and it is not one of the numbered documents,
    # so nothing read it until it was found stating twelve facts from before D-09. These pin
    # the ones canon can answer; the D-09 line and the open-decision count are left to the
    # decisions check, which covers them by id, and the revision count is left alone because
    # canon does not carry it and a pinned number with no source behind it is a fact that
    # drifts with a gate that will not notice.
    ('README.md', '53 FR', 'the functional requirement count'),
    ('README.md', 'FR-01…FR-52', 'the functional requirement range'),
    ('README.md', '41 acceptance criteria', 'the acceptance criteria count'),
    ('README.md', '22 security controls', 'the security control count'),
    ('README.md', '24–32 weeks', 'the MVP range'),
    ('README.md', '32–44 weeks', 'the all-platform range'),
    ('README.md', 'A-01…A-28', 'the accepted decision range'),
    ('README.md', 'AC-01…AC-41', 'the acceptance criteria range'),
    ('README.md', 'SR-01…SR-22', 'the security control range'),
]

# Phrases that contradict canon and must not appear anywhere in the package.
FORBIDDEN = [
    ('ten sources', 'canon: eight sources'),
    ('seven sources', 'canon: eight sources'),
    ('five themes', 'canon: three themes in v1'),
    ('eight seek surfaces', 'canon: three seek surfaces in v1'),
    ('6–8 weeks', 'canon: MVP is 18–25 weeks'),
    ('21–32 weeks', 'canon: 26–37 weeks to all platforms'),
    ('11 tables', 'canon: 13 tables'),
    ('four independent defects', 'canon: eight new findings'),
    ('7 partially working', 'canon: 9 partially working'),
    ('3 not working', 'canon: 1 not working'),
    ('translate the 33 Java files', 'canon: greenfield rebuild, S-05'),
    ('Java → Kotlin migration', 'canon: greenfield rebuild, S-04'),
    ('18–25 weeks', 'canon: MVP is 21–29 weeks'),
    ('20–28 weeks', 'canon: MVP is 21–29 weeks (W0 estimated on its own)', ('when this was written', 'remaining', 'greenfield revision')),
    ('26–37 weeks', 'canon: 31–43 weeks to all platforms'),
    ('21–29 weeks', 'canon: MVP is 23–31 weeks'),
    ('29–41 weeks', 'canon: 31–43 weeks to all platforms'),
    ('28–40 weeks', 'canon: 29–41 weeks to all platforms (W0 estimated on its own)', ('when this was written', 'remaining')),
]

problems = []

missing = [d for d in DOCS if not (ROOT / d).exists()]
for d in missing:
    problems.append(f'MISSING DOCUMENT: {d}')

texts = {}
for d in DOCS:
    p = ROOT / d
    if p.exists():
        texts[d] = p.read_text()

for doc, phrase, label in REQUIRED:
    t = texts.get(doc, '')
    if phrase not in t:
        problems.append(f'MISSING: {doc} must state {label}, and no longer contains "{phrase}". '
                        f'Restore the phrase, or re-pin it in tools/check_consistency.py if the wording changed.')

for entry in FORBIDDEN:
    phrase, why = entry[0], entry[1]
    markers = entry[2] if len(entry) > 2 else ()
    for doc, t in texts.items():
        for line in t.split('\n'):
            if phrase in line and not any(mk in line for mk in markers):
                problems.append(f'CONTRADICTION: {doc} contains "{phrase}" ({why})')
                break

# identifier coverage: every requirement id in the SRS must be referenced by the traceability matrix
srs = texts.get('FINAL_SRS.md', '')
frs = set(re.findall(r'FR-\d{2}[ab]?', srs))
nfrs = set(re.findall(r'NFR-\d{2}', srs))
print(f'documents present: {len(texts)}/{len(DOCS)}')
print(f'requirements found: {len(frs)} functional, {len(nfrs)} non-functional (canon: {CANON["product"]["requirements_functional"]}, {CANON["product"]["requirements_nonfunctional"]})')
if len(frs) != CANON['product']['requirements_functional']:
    problems.append(f'COUNT: SRS defines {len(frs)} functional requirements, canon says {CANON["product"]["requirements_functional"]}')
if len(nfrs) != CANON['product']['requirements_nonfunctional']:
    problems.append(f'COUNT: SRS defines {len(nfrs)} non-functional requirements, canon says {CANON["product"]["requirements_nonfunctional"]}')

acs = set(re.findall(r'AC-\d{2}', texts.get('ACCEPTANCE_CRITERIA.md', '')))
print(f'acceptance criteria found: {len(acs)} (canon: {CANON["product"]["acceptance_criteria"]})')
if len(acs) != CANON['product']['acceptance_criteria']:
    problems.append(f'COUNT: {len(acs)} acceptance criteria, canon says {CANON["product"]["acceptance_criteria"]}')

risks = set(re.findall(r'R-\d{2}', texts.get('RISK_REGISTER.md', '')))
print(f'risks found: {len(risks)} (canon: {CANON["risks"]["total"]})')
if len(risks) != CANON['risks']['total']:
    problems.append(f'COUNT: {len(risks)} risks, canon says {CANON["risks"]["total"]}')

srs_controls = set(re.findall(r'SR-\d{2}', texts.get('SECURITY_SPEC.md', '')))
print(f'security controls found: {len(srs_controls)} (canon: {CANON["security"]["controls"]})')
if len(srs_controls) != CANON['security']['controls']:
    problems.append(f'COUNT: {len(srs_controls)} security controls, canon says {CANON["security"]["controls"]}')

feat_rows = set(re.findall(r'^\| (\d{1,2}) \|', texts.get('FEATURE_TRACEABILITY_MATRIX.md', ''), re.M))
feat_rows = {int(n) for n in feat_rows if 1 <= int(n) <= 50}
print(f'features dispositioned: {len(feat_rows)} (canon: {CANON["features"]["audited"]})')
if len(feat_rows) != CANON['features']['audited']:
    problems.append(f'COUNT: matrix dispositions {len(feat_rows)} features, canon says {CANON["features"]["audited"]}')

tables = set(re.findall(r'CREATE TABLE (\w+)', texts.get('DATABASE_SPEC.md', '')))
# Prose counts. The id scan counts ids and says nothing about the sentences that quote
# them. A number is a claim about the whole set when it modifies "criteria" - with or
# without "acceptance" or "device" in between - or when it is the total in an "N of M"
# phrase on a line that names criteria. The first version of this check required the number
# and the noun to be adjacent, so "40 acceptance criteria" and "0 of 40 have evidence" both
# passed it: a check that confirms what it can parse and is silent about the rest. The
# device subset is not exempt by word either - it is derived from the method column of
# ACCEPTANCE_CRITERIA.md, so a wrong count in a sentence that mentions a device fails like
# any other count.
_ac_rows = [l for l in texts['ACCEPTANCE_CRITERIA.md'].split('\n')
            if re.match(r'^\| \*\*AC-\d\d\*\* \|', l)]
device_criteria = sum(
    1 for l in _ac_rows
    if 'Device' in [c.strip() for c in l.strip().strip('|').split('|')][2]
)
AC_CANON = CANON['product']['acceptance_criteria']
PROSE_CRIT = re.compile(r'(?<![\w-])(\d+)\s+(?:acceptance\s+|device\s+)?criteria\b')
# The only "N of M" shape this package uses to talk about the criteria set is the
# evidence sentence, "0 of 41 have evidence", where no noun follows the number. A general
# "N of M" rule flagged "61 of 61 tests" on a line that merely mentioned criteria, so the
# rule is the sentence shape and not the pattern.
PROSE_EVIDENCE = re.compile(r'(?<![\w-])(\d+)\s+of\s+(\d+)\s+have evidence')
PROSE_REQ = re.compile(r'(?<![\w-])(\d+)\s+(?:(non-functional|functional)\s+)?requirements\b')
prose_checked = 0
for f in sorted(ROOT.glob('*.md')):
    for line in f.read_text().split('\n'):
        if 'criteria' in line.lower():
            for m in PROSE_CRIT.finditer(line):
                n = int(m.group(1))
                if n == AC_CANON:
                    prose_checked += 1
                elif n == device_criteria and re.search(r'device|emulator|phone', line, re.I):
                    prose_checked += 1
                else:
                    problems.append(f'PROSE COUNT: {f.name} says "{m.group(0)}"; canon has {AC_CANON} acceptance criteria, {device_criteria} of them Device')

        # Outside the criteria branch on purpose: "0 of 41 have evidence" is the sentence
        # shape that carries the count without ever naming the noun, so gating it on the
        # word "criteria" would miss exactly the sentence this rule exists for.
        for m in PROSE_EVIDENCE.finditer(line):
            if int(m.group(2)) != AC_CANON:
                problems.append(f'PROSE COUNT: {f.name} says "{m.group(0)}"; canon has {AC_CANON} acceptance criteria')
            elif int(m.group(1)) > AC_CANON:
                problems.append(f'PROSE COUNT: {f.name} says "{m.group(0)}"; more criteria than the {AC_CANON} that exist')
            else:
                prose_checked += 1
        for m in PROSE_REQ.finditer(line):
            kind = 'requirements_nonfunctional' if m.group(2) == 'non-functional' else 'requirements_functional'
            if int(m.group(1)) != CANON['product'][kind]:
                problems.append(f'PROSE COUNT: {f.name} says "{m.group(0)}"; canon has {CANON["product"][kind]} {m.group(2) or "functional"} requirements')
            else:
                prose_checked += 1
print(f'prose counts: {prose_checked} claims read, canon: {AC_CANON} criteria ({device_criteria} Device), '
      f'{CANON["product"]["requirements_functional"]} functional and {CANON["product"]["requirements_nonfunctional"]} non-functional requirements')

print(f'tables defined: {len(tables)} (canon: {CANON["database"]["tables_v2"]})')
if len(tables) != CANON['database']['tables_v2']:
    problems.append(f'COUNT: {len(tables)} tables, canon says {CANON["database"]["tables_v2"]}')

# Declared-ID-range check. A document that owns a list declares its range
# ("A-01 ... A-10") and must have a row for every id in it, and no id beyond it.
OWNERS = {
    'DECISIONS_LOG.md': ['A', 'D', 'S'],
    'RISK_REGISTER.md': ['R'],
    'ACCEPTANCE_CRITERIA.md': ['AC'],
    'SECURITY_SPEC.md': ['SR'],
    'FINAL_SRS.md': ['FR', 'NFR'],
    'FINAL_ARCHITECTURE.md': ['ADR'],
}
RANGE_RE = re.compile(r'([A-Z]{1,5})-(\d{2})\s*(?:…|\.\.\.)\s*\1-(\d{2})')
ROW_RE = re.compile(r'^\|\s*\**\s*([A-Z]{1,5}-\d{2}[a-z]?)\s*\**\s*\|', re.M)
for doc, prefixes in OWNERS.items():
    body = texts.get(doc, '')
    rows = set(ROW_RE.findall(body))
    for prefix in prefixes:
        # a row may carry a letter suffix (FR-34a); it satisfies the number 34
        listed_nums = {int(r.split('-')[1][:2]) for r in rows if r.startswith(prefix + '-')}
        declared_ranges = [(int(m.group(2)), int(m.group(3))) for m in RANGE_RE.finditer(body) if m.group(1) == prefix]
        if not declared_ranges:
            continue
        lo = min(a for a, b in declared_ranges)
        hi = max(b for a, b in declared_ranges)
        gap = [f'{prefix}-{i:02d}' for i in range(lo, hi + 1) if i not in listed_nums]
        if gap:
            problems.append(f'RANGE: {doc} declares {prefix}-{lo:02d} to {prefix}-{hi:02d} but has no row for ' + ', '.join(gap))
        if listed_nums:
            top, low = max(listed_nums), min(listed_nums)
            if top > hi:
                problems.append(f'RANGE: {doc} lists {prefix}-{top:02d} but its declared range stops at {prefix}-{hi:02d}')
            if low < lo:
                problems.append(f'RANGE: {doc} lists {prefix}-{low:02d} below its declared range start {prefix}-{lo:02d}')

# Decision registry: canon.json is the package's single source of truth for decisions,
# and until 23 Dec nothing in this gate read its decisions block. It was wrong for twelve
# decisions while every run stayed green: the accepted list stopped at A-15, D-09 was still
# listed as open after it had been decided, and D-10 was missing. A green gate over the wrong
# thing is worse than no gate, because it is the thing people trust. So the ids are compared
# in both directions rather than the counts: a renumbering that keeps the count must fail too.
log_rows = set(ROW_RE.findall(texts.get('DECISIONS_LOG.md', '')))
dec = CANON['decisions']
canon_ids = {
    'A': set(dec.get('accepted', [])),
    'D': (set(dec.get('open_for_ahmed', []))
          | {e['id'] for e in dec.get('decided_by_user', [])}
          | {e['id'] for e in dec.get('decided_by_main', [])}),
    'S': set(dec.get('superseded', [])),
}
for prefix, cids in canon_ids.items():
    lids = {r for r in log_rows if r.startswith(prefix + '-')}
    for missing in sorted(cids - lids):
        problems.append(f'DECISIONS: canon.json lists {missing} but DECISIONS_LOG.md has no row for it')
    for extra in sorted(lids - cids):
        problems.append(f'DECISIONS: DECISIONS_LOG.md has a row for {extra} but canon.json does not list it')

# Closed-world id check. Everything above reads ids from table rows, so an id written
# into a paragraph and never given a row is invisible to it, and that is the failure
# that actually happened: a decision recorded in prose and never registered. So every
# id-shaped token anywhere in the package must be registered somewhere. A, D and S live
# in canon.json; R, AC, SR, FR, NFR, ADR and INV must have a row in the document that
# owns them. VX ids belong to the audit, which is not part of this package, so they are
# out of scope here.
OWNER_DOC = {
    'R': 'RISK_REGISTER.md', 'AC': 'ACCEPTANCE_CRITERIA.md', 'SR': 'SECURITY_SPEC.md',
    'FR': 'FINAL_SRS.md', 'NFR': 'FINAL_SRS.md', 'ADR': 'FINAL_ARCHITECTURE.md',
    'INV': 'FINAL_ARCHITECTURE.md',
}
ID_RE = re.compile(r'(?<![A-Za-z0-9-])(A|D|S|R|AC|SR|FR|NFR|ADR|INV)-(\d{2})([a-z]?)(?![0-9])')
registered = set()
for ids in canon_ids.values():
    registered |= ids
for prefix, doc in OWNER_DOC.items():
    registered |= {r for r in ROW_RE.findall(texts.get(doc, '')) if r.startswith(prefix + '-')}
# A row that opens with an id registers it even when the cell continues with prose, which
# is how a superseded requirement keeps its old id: DECISIONS_LOG's "FR-34 (catalogue)"
# row is the record that FR-34 existed and was split, and the bare id appears in prose
# elsewhere as that history rather than as a requirement with no row.
ROW_ID_RE = re.compile(r'^\|\s*\**\s*([A-Z]{1,5}-\d{2}[a-z]?)\b', re.M)
for f in sorted(ROOT.glob('*.md')):
    registered |= set(ROW_ID_RE.findall(f.read_text()))
unregistered = set()
for f in sorted(ROOT.glob('*.md')):
    for m in ID_RE.finditer(f.read_text()):
        ident = f'{m.group(1)}-{m.group(2)}{m.group(3)}'
        if ident not in registered:
            unregistered.add((f.name, ident))
for name, ident in sorted(unregistered):
    problems.append(f'UNREGISTERED: {name} mentions {ident}, which no document registers')

# DECISIONS_P0.md sits beside the package rather than in it (README names the four files),
# but it must never re-use the product's id space: an A-number there means a different
# decision from the same A-number here, and the check above cannot see that, because the id
# is registered either way. This is the one duplicate-meaning case the gate can catch.
p0 = ROOT / 'DECISIONS_P0.md'
if p0.exists():
    for m in ROW_ID_RE.finditer(p0.read_text()):
        ident = m.group(1)
        if ident.startswith(('A-', 'D-', 'S-')):
            problems.append(f'DECISIONS_P0: {ident} re-uses the product id space; P0 decisions carry the P0- prefix (DECISIONS_LOG.md says why)')

# An id in two canon lists is the shape the drift took: D-09 was both open and decided.
seen = {}
for name in ('open_for_ahmed', 'decided_by_user', 'decided_by_main', 'superseded'):
    for entry in dec.get(name, []):
        ident = entry if isinstance(entry, str) else entry['id']
        if ident in seen:
            problems.append(f'DECISIONS: {ident} is in both {seen[ident]} and {name}')
        seen[ident] = name

print()
if problems:
    print(f'{len(problems)} problem(s):')
    for p in problems:
        print('  -', p)
    sys.exit(1)
print('CONSISTENT: no contradictions found against canon.json')
