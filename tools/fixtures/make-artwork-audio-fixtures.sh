#!/bin/sh
# The two screenshot fixtures that exist for the artwork path, so the binaries in
# apps/android/src/androidTest/assets can be rebuilt instead of trusted.
#
#   venx-no-cover.mp3   audio only, so the placeholder has a file to prove itself against.
#   venx-wide-cover.mp3 a 600x300 picture, so cropping can be seen rather than assumed: the
#                       circle in it stays a circle when cropped and becomes an ellipse when
#                       stretched.
#
# The three older fixtures (Arabic title, accented title, long name) were made the same way and
# predate this script; only their pictures are older than the artwork work.
set -eu
assets="$(dirname "$0")/../../apps/android/src/androidTest/assets"
src="$assets/venx-arabic-title.mp3"
cover="${TMPDIR:-/tmp}/venx-wide-cover.png"

python3 - "$cover" <<'PY'
import sys
from PIL import Image, ImageDraw
w, h = 600, 300
im = Image.new("RGB", (w, h), (24, 26, 38))
d = ImageDraw.Draw(im)
d.ellipse((w // 2 - 90, h // 2 - 90, w // 2 + 90, h // 2 + 90), fill=(226, 176, 74))
d.rectangle((0, h - 24, w, h), fill=(226, 176, 74))
d.rectangle((0, 0, w, 12), fill=(226, 176, 74))
im.save(sys.argv[1])
PY

ffmpeg -v error -y -i "$src" -map 0:a -c:a copy -map_metadata -1 -id3v2_version 3 \
  -metadata title="No Cover Art" -metadata artist="Test Fixture" -metadata album="Fixtures" \
  "$assets/venx-no-cover.mp3"

ffmpeg -v error -y -i "$src" -i "$cover" -map 0:a -map 1:v -c:a copy -c:v png \
  -id3v2_version 3 -disposition:v attached_pic \
  -metadata:s:v title="Album cover" -metadata:s:v comment="Cover (front)" \
  -metadata title="Wide Cover Art" -metadata artist="Test Fixture" -metadata album="Fixtures" \
  "$assets/venx-wide-cover.mp3"

echo "wrote venx-no-cover.mp3 and venx-wide-cover.mp3 into $assets"
