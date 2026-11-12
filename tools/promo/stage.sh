#!/bin/sh
# Puts the promo and what it shows into one folder (default: a new temporary one), printing its path:
#   sh tools/promo/stage.sh [dir]
# The screen recordings it cuts into frames are in build/promo/footage (see clips.json).
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:-$(mktemp -d)}"
mkdir -p "$OUT/assets"
cp "$ROOT/tools/promo/promo.html" "$OUT/index.html"
cp "$ROOT/site/assets/lotus/lotus-palms.png" "$ROOT/site/assets/art/zaojing.png" "$ROOT/site/assets/icons/icon-privacy.png" "$OUT/assets/"
cp "$ROOT/app/src/main/res/raw/bell.wav" "$OUT/assets/"
printf 'window.MARK = "%s";\n' "$(tr -d '\n' < "$ROOT/tools/icons/mark.path")" > "$OUT/assets/mark.js"
printf 'window.CLIPS = %s;\n' "$(cat "$ROOT/tools/promo/clips.json")" > "$OUT/assets/clips.js"
if [ ! -d "$OUT/assets/clips" ]; then
  swift "$ROOT/tools/promo/extract.swift" "$ROOT/tools/promo/clips.json" "$ROOT/build/promo/footage" "$OUT/assets/clips" 2>&1 | grep -v -i warning >&2
fi
echo "$OUT"
