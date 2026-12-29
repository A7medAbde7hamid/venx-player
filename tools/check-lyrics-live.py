#!/usr/bin/env python3
"""One real request to the lyrics service, reported rather than asserted.

This is not part of CI and must never be. It exists because the app's lyrics fetch depends on a
service nobody here controls, and the thing worth knowing is whether that service still answers
in the shape the client expects. A push should not find that out; a person running this should.

    python3 tools/check-lyrics-live.py "Dernière danse" "Indila"

What it checks, in the client's own order:
  1. the search endpoint answers 200 for a title and an artist;
  2. the body parses as the array of records the client reads;
  3. at least one record carries `syncedLyrics` or `plainLyrics`;
  4. the fields the client matches on (`trackName`, `artistName`, `duration`) are present.

Exit code 0 means the shape still looks right; 1 means the client would refuse everything this
service now sends, which is worth knowing before a person finds out on their phone.
"""

from __future__ import annotations

import json
import sys
import urllib.parse
import urllib.request

BASE = 'https://lrclib.net'
USER_AGENT = 'Venx Player/check (+https://a7medabde7hamid.github.io/venx-legal/privacy/)'


def main(argv: list[str]) -> int:
    if len(argv) < 3:
        print(__doc__.strip().split('\n\n')[1])
        return 2
    title, artist = argv[1], argv[2]
    url = f'{BASE}/api/search?q={urllib.parse.quote(title)}%20{urllib.parse.quote(artist)}'
    request = urllib.request.Request(url, headers={'User-Agent': USER_AGENT, 'Accept': 'application/json'})
    print(f'GET {url}')
    print(f'User-Agent: {USER_AGENT}')
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            status = response.status
            body = response.read().decode('utf-8', errors='replace')
    except Exception as error:  # noqa: BLE001 - the point is to report, not to raise
        print(f'FAILED: {error}')
        return 1

    print(f'status {status}, {len(body)} bytes')
    if status != 200:
        print(f'body: {body[:300]}')
        return 1

    try:
        records = json.loads(body)
    except json.JSONDecodeError as error:
        print(f'FAILED: the body is not JSON ({error})')
        return 1
    if not isinstance(records, list):
        print('FAILED: the body is not the array of records the client reads')
        return 1

    print(f'{len(records)} record(s)')
    usable = 0
    for record in records[:5]:
        has_synced = bool(record.get('syncedLyrics'))
        has_plain = bool(record.get('plainLyrics'))
        fields = all(k in record for k in ('trackName', 'artistName', 'duration'))
        if (has_synced or has_plain) and fields:
            usable += 1
        print(
            f"  {record.get('trackName')!r} / {record.get('artistName')!r} "
            f"duration={record.get('duration')} synced={has_synced} plain={has_plain} "
            f"instrumental={record.get('instrumental')} fields={fields}"
        )
    if usable == 0:
        print('FAILED: no record carried lyrics and the fields the client matches on')
        return 1
    print('OK: the shape the client expects is still there')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
