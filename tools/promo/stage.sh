#!/bin/sh
# Puts the promo and what it shows into one folder (default: a new temporary one), printing its path:
#   sh tools/promo/stage.sh [dir]
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
OUT="${1:-$(mktemp -d)}"
mkdir -p "$OUT/assets"
cp "$ROOT/tools/promo/promo.html" "$OUT/index.html"
cp "$ROOT/site/assets/lotus/lotus-bust.png" "$ROOT/site/assets/lotus/lotus-palms.png" \
   "$ROOT/site/assets/art/zaojing.png" "$ROOT/site/assets/icons/icon-privacy.png" "$OUT/assets/"
for b in blue ochre sage; do cp "$ROOT/app/src/main/res/drawable-nodpi/book_$b.png" "$OUT/assets/"; done
cp "$ROOT/app/src/main/res/raw/bell.wav" "$ROOT/app/src/main/res/raw/bead.wav" "$OUT/assets/"
printf 'window.MARK = "%s";\n' "$(tr -d '\n' < "$ROOT/tools/icons/mark.path")" > "$OUT/assets/mark.js"
echo "$OUT"
