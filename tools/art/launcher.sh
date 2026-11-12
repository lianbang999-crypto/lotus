#!/bin/sh
# Draws the app's icon from 蓮寶's rig and copies it into res/mipmap-*, and the website's 蓮寶 and home-screen icons
# into site/assets.
# Needs an emulator or phone with both debug APKs installed (never the beta's: see AGENTS.md):
#   sh tools/art/launcher.sh emulator-5580
set -e
DEVICE="$1"
ADB="${ANDROID_SDK_ROOT:-/Users/lianbang/Downloads/baolian-toolchain/sdk}/platform-tools/adb"
APP=org.foyue.lotus.dev
ROOT="$(dirname "$0")/../.."
RES="$ROOT/app/src/main/res"
SITE="$ROOT/site/assets"
"$ADB" -s "$DEVICE" wait-for-device shell am instrument -w -e class org.foyue.lotus.ui.lotus.LauncherArtTest \
  "$APP.test/androidx.test.runner.AndroidJUnitRunner" | tee /dev/stderr | grep -q "^OK"
for d in mdpi hdpi xhdpi xxhdpi xxxhdpi; do
  mkdir -p "$RES/mipmap-$d"
  "$ADB" -s "$DEVICE" wait-for-device exec-out run-as "$APP" cat "cache/launcher/$d.png" > "$RES/mipmap-$d/ic_launcher_foreground.png"
done
for f in apple-touch-icon icon-192 icon-512; do
  "$ADB" -s "$DEVICE" wait-for-device exec-out run-as "$APP" cat "cache/site/$f.png" > "$SITE/$f.png"
done
mkdir -p "$SITE/lotus"
for f in lotus-bust lotus-palms; do
  "$ADB" -s "$DEVICE" wait-for-device exec-out run-as "$APP" cat "cache/site/$f.png" > "$SITE/lotus/$f.png"
done
echo "icons written to $RES/mipmap-* and $SITE"
