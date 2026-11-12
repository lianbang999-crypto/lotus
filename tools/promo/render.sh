#!/bin/sh
# 蓮寶's promotional film, from promo.html to build/promo/lotus-promo.mp4 (1080×1920, 30 fps, with its sounds).
#   sh tools/promo/render.sh
# Needs Google Chrome, Node 22 and Xcode's swift; nothing is installed. Opened in a browser, promo.html simply plays
# (sh tools/promo/stage.sh <dir>, then open <dir>/index.html).
set -e
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
sh "$ROOT/tools/promo/stage.sh" "$WORK/page" > /dev/null
node "$ROOT/tools/promo/render.mjs" "$WORK/page" "$WORK/frames"
mkdir -p "$ROOT/build/promo"
swift "$ROOT/tools/promo/encode.swift" "$WORK/frames" "$WORK/cues.json" "$WORK/page/assets" "$ROOT/build/promo/lotus-promo.mp4"
