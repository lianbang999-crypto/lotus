#!/bin/sh
# Builds the signed release APK and puts it on the site: the APK to R2 first, then
# release.json naming it, so neither the site's button nor the app's updater ever
# points at a file that is not there. Raise versionCode and versionName in
# app/build.gradle.kts before publishing again; a version already published is refused.
#
#   sh tools/release/publish-app.sh            (from the repository root)
#   sh tools/release/publish-app.sh --dry-run  (build and print release.json only)
#
# The release key stays outside the repository (../keys/keystore.properties, or
# $LOTUS_KEYSTORE). Keep a copy of that folder: an update must be signed with it.
set -eu
cd "$(dirname "$0")/../.."
SDK=${ANDROID_HOME:-/Users/lianbang/Downloads/baolian-toolchain/sdk}
BT=$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)
W="npx -y wrangler@4.45.0"
API=https://lotus-api.foyue.org/v1/app

./gradlew -q :app:assembleRelease
APK=app/build/outputs/apk/release/app-release.apk
"$BT/apksigner" verify "$APK" >/dev/null || { echo "the APK is not signed with the release key" >&2; exit 1; }

BADGING=$("$BT/aapt2" dump badging "$APK")
CODE=$(echo "$BADGING" | sed -n "s/.*versionCode='\([0-9]*\)'.*/\1/p" | head -1)
NAME=$(echo "$BADGING" | sed -n "s/.*versionName='\([^']*\)'.*/\1/p" | head -1)
MIN=$(echo "$BADGING" | sed -n "s/^minSdkVersion:'\([0-9]*\)'.*/\1/p" | head -1)
SIZE=$(wc -c < "$APK" | tr -d ' ')
SHA=$(shasum -a 256 "$APK" | cut -d' ' -f1)
FILE="lotus-$NAME.apk"

OUT=build/release
mkdir -p "$OUT"
cp "$APK" "$OUT/$FILE"
cat > "$OUT/release.json" <<EOF
{
  "versionCode": $CODE,
  "version": "$NAME",
  "url": "$API/$FILE",
  "size": $SIZE,
  "sha256": "$SHA",
  "minSdk": $MIN
}
EOF
cat "$OUT/release.json"
[ "${1:-}" = "--dry-run" ] && exit 0

# A published APK is cached for a year under its name, so a name is never reused.
if curl -fsI "$API/$FILE" >/dev/null 2>&1; then
  echo "$FILE is already published; raise the version in app/build.gradle.kts" >&2
  exit 1
fi
$W r2 object put "lotus-v2-books/app/$FILE" --file "$OUT/$FILE" \
  --content-type application/vnd.android.package-archive --remote >/dev/null
echo "uploaded $FILE"
$W r2 object put lotus-v2-books/app/release.json --file "$OUT/release.json" \
  --content-type "application/json; charset=utf-8" --remote >/dev/null
echo "uploaded release.json"
