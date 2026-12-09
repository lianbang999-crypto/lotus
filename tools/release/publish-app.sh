#!/bin/sh
# Builds the signed release APK and puts it on the site, with tools/release/notes.txt as the
# few lines the app shows before installing it: the APK to R2 first, then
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

# The site's build (docs/PLAY.md): it updates itself from release.json and pays on Waffo's page. Google Play's is
# tools/release/build-play.sh.
./gradlew -q :app:assembleSiteRelease
APK=app/build/outputs/apk/site/release/app-site-release.apk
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
# What this version fixes and makes better, said in the app when it is ready to install.
NOTES=tools/release/notes.txt
[ -s "$NOTES" ] || { echo "write $NOTES first: a few lines of what this version fixes" >&2; exit 1; }
python3 -I - "$OUT/release.json" "$NOTES" "$CODE" "$NAME" "$API/$FILE" "$SIZE" "$SHA" "$MIN" <<'PY'
import json, sys
out, notes, code, name, url, size, sha, min_sdk = sys.argv[1:]
lines = [l.strip() for l in open(notes, encoding="utf-8") if l.strip() and not l.lstrip().startswith("#")]
release = {"versionCode": int(code), "version": name, "url": url, "size": int(size), "sha256": sha,
           "minSdk": int(min_sdk), "notes": lines}
with open(out, "w", encoding="utf-8") as f:
    json.dump(release, f, ensure_ascii=False, indent=2)
    f.write("\n")
PY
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

# Which source an APK was built from. Without this, an APK someone installed months ago cannot be read back to the code
# that made it: the tag names the version, sits on the commit it was built from, and keeps the version code and the
# APK's own sha256 in its message, so a file in hand can be matched to a commit. Untracked files count as unclean too,
# as a source file no one committed is still compiled into the APK. The tag is made here and not pushed: what was
# released is what reached R2 above, and writing to a git remote stays the user's own step.
DIRT=$(git status --porcelain)
if [ -n "$DIRT" ]; then
  echo "not tagged: the tree is not the source this APK was built from; settle these, then: git tag -a v$NAME" >&2
  echo "$DIRT" >&2
elif git rev-parse -q --verify "refs/tags/v$NAME" >/dev/null; then
  echo "tag v$NAME is already there"
else
  git tag -a "v$NAME" -m "Lotus $NAME (versionCode $CODE)" -m "$FILE sha256 $SHA"
  echo "tagged v$NAME; push it with: git push origin v$NAME"
fi
