#!/bin/bash
# Publish a Venx build as a GitHub release and then prove it is really there.
#
#   VENX_GH_TOKEN=<token> tools/publish-release.sh /downloads/Venx-0.2.151.apk "what changed"
#
# The token comes from the vault at run time and is never written to disk. The
# release tag is the version name. After uploading, both public URLs are fetched
# again from outside and compared with the files on disk: status, byte size and
# SHA-256. A release GitHub accepted but the world cannot read correctly is
# reported as not done.
set -u
APK="${1:?path to the apk}"
NOTES="${2:-}"
REPO="A7medAbde7hamid/venx"
TOKEN="${VENX_GH_TOKEN:-}"
[ -n "$TOKEN" ] || { echo "no token in VENX_GH_TOKEN" >&2; exit 1; }
[ -f "$APK" ] || { echo "no such apk: $APK" >&2; exit 1; }
DIR=$(dirname "$APK")
JSON="$DIR/version.json"
bash tools/make-update-json.sh "$APK" "$NOTES" >/dev/null
CODE=$(python3 -c "import json;print(json.load(open('$JSON'))['versionCode'])")
NAME=$(python3 -c "import json;print(json.load(open('$JSON'))['versionName'])")
TAG="v$NAME"
API="https://api.github.com/repos/$REPO"
AUTH=(-H "Authorization: Bearer $TOKEN" -H "Accept: application/vnd.github+json" -H "X-GitHub-Api-Version: 2022-11-28")

echo "creating release $TAG (versionCode $CODE)"
CREATE=$(curl -sS -X POST "${AUTH[@]}" "$API/releases" \
  -d "{\"tag_name\":\"$TAG\",\"name\":\"Venx $NAME\",\"body\":$(python3 -c "import json,sys;print(json.dumps(sys.argv[1] or 'Venx '+sys.argv[2]))" "$NOTES" "$NAME"),\"draft\":false,\"prerelease\":false}")
UPLOAD=$(printf '%s' "$CREATE" | python3 -c "import sys,json;d=json.load(sys.stdin);print(d.get('upload_url','').split('{')[0] or '')" 2>/dev/null)
if [ -z "$UPLOAD" ]; then
  printf '%s\n' "$CREATE" | head -c 400; echo; echo "release was not created" >&2; exit 1
fi

for f in "$APK" "$JSON"; do
  echo "uploading $(basename "$f")"
  curl -sS -X POST "${AUTH[@]}" -H "Content-Type: application/octet-stream" \
    --data-binary @"$f" "$UPLOAD?name=$(basename "$f")" >/dev/null || { echo "upload failed: $f" >&2; exit 1; }
done

echo "verifying from outside, with no credentials"
BASE="https://github.com/$REPO/releases/latest/download"
ok=1
for f in "$(basename "$APK")" version.json; do
  url="$BASE/$f"
  got=$(curl -sSL -w '%{http_code}' -o "/tmp/verify-$f" "$url")
  local_sha=$(sha256sum "$( [ "$f" = version.json ] && echo "$JSON" || echo "$APK" )" | cut -d' ' -f1)
  got_sha=$(sha256sum "/tmp/verify-$f" | cut -d' ' -f1)
  size=$(stat -c%s "/tmp/verify-$f")
  echo "$f: status $got, $size bytes, sha256 $got_sha"
  [ "$got" = "200" ] || ok=0
  [ "$got_sha" = "$local_sha" ] || ok=0
done
[ "$ok" = "1" ] && echo "release verified" || { echo "RELEASE NOT DONE: what came back does not match the files" >&2; exit 1; }
