#!/bin/bash
# Write the small file the app's update check reads, next to an APK.
#   tools/make-update-json.sh /downloads/Venx-0.2.151.apk "what changed"
# It prints the JSON and writes version.json beside the APK.
set -e
APK="$1"
NOTES="${2:-}"
[ -f "$APK" ] || { echo "no such apk: $APK" >&2; exit 1; }
CODE=$(grep -m1 'versionCode' android/app/build.gradle | tr -dc '0-9')
NAME=$(grep -m1 'versionName' android/app/build.gradle | sed -E 's/.*"([^"]+)".*/\1/')
SIZE=$(stat -c%s "$APK")
SHA=$(sha256sum "$APK" | cut -d' ' -f1)
BASE=$(basename "$APK")
JSON=$(printf '{\n  "versionCode": %s,\n  "versionName": "%s",\n  "apk": "%s",\n  "size": %s,\n  "sha256": "%s",\n  "notes": "%s"\n}\n' "$CODE" "$NAME" "$BASE" "$SIZE" "$SHA" "$NOTES")
echo "$JSON" | tee "$(dirname "$APK")/version.json"
