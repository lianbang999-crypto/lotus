#!/bin/sh
# Draws the website's 蓮寶 from its rig into site/assets/lotus. (The app's icon and the site's favicons and
# home-screen icons are the brush mark in 石青: python3 -I tools/icons/mark.py, then tools/art/Mark.java.)
# Needs an emulator or phone with both debug APKs installed (never the beta's: see AGENTS.md):
#   sh tools/art/launcher.sh emulator-5580
set -e
DEVICE="$1"
ADB="${ANDROID_SDK_ROOT:-/Users/lianbang/Downloads/baolian-toolchain/sdk}/platform-tools/adb"
APP=org.foyue.lotus.dev
ROOT="$(dirname "$0")/../.."
SITE="$ROOT/site/assets"
"$ADB" -s "$DEVICE" wait-for-device shell am instrument -w -e class org.foyue.lotus.ui.lotus.LauncherArtTest \
  "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee /dev/stderr | grep -q "^OK"
mkdir -p "$SITE/lotus"
for f in lotus-bust lotus-palms; do
  "$ADB" -s "$DEVICE" wait-for-device exec-out run-as "$APP" cat "cache/site/$f.png" > "$SITE/lotus/$f.png"
done
echo "蓮寶 written to $SITE/lotus"
