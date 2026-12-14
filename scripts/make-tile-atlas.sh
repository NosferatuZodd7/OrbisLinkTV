#!/bin/sh
# Builds the Consoles tiles' art: 8 frames of each Orbit video, 60 frames apart, scaled to 320x180 and packed 4x2 in
# one lossy WebP per palette (one decode for every tile). No metadata is written. Needs ffmpeg and Python 3 with Pillow.
set -eu
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
for palette in graphite indigo; do
    ffmpeg -loglevel error -y -i "app/src/main/res/raw/orbit_$palette.mp4" \
        -vf "select='not(mod(n\,60))',scale=320:180:flags=lanczos,tile=4x2" -frames:v 1 -map_metadata -1 "$tmp/$palette.png"
    python3 -I -c "import sys; from PIL import Image; Image.open(sys.argv[1]).convert('RGB').save(sys.argv[2], 'WEBP', quality=78, method=6)" \
        "$tmp/$palette.png" "app/src/main/res/drawable-nodpi/orbit_${palette}_tiles.webp"
done
rm -r "$tmp"
