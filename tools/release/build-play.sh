#!/bin/sh
# Builds Google Play's App Bundle (docs/PLAY.md): the play flavor, which Play updates and whose credits are bought
# through Play's billing, signed with the release key (or the upload key $LOTUS_UPLOAD_KEYSTORE names), and copied to
# build/release/lotus-<version>.aab for Play Console. Nothing is uploaded: the first upload is by hand in Play Console.
#
#   sh tools/release/build-play.sh            (from the repository root)
#
# The version is the one in app/build.gradle.kts, shared with the site's APK: raise it once, and publish both.
# tools/release/notes.txt is what is new, and is printed for Play Console's 版本資訊 (500 characters at most).
set -eu
cd "$(dirname "$0")/../.."

# The books the APK carries are generated, not committed (AGENTS.md): a bundle without them would ship an empty shelf.
[ -s app/src/main/assets/corpus/corpus.db ] || { echo "build the corpus first (AGENTS.md): app/src/main/assets/corpus/corpus.db is missing" >&2; exit 1; }
NOTES=tools/release/notes.txt
[ -s "$NOTES" ] || { echo "write $NOTES first: a few lines of what this version fixes" >&2; exit 1; }

# An upload key of its own, when one is kept apart from the app's signing key (Play App Signing holds that one):
# $LOTUS_UPLOAD_KEYSTORE names its properties file, written as ../keys/keystore.properties is.
if [ -n "${LOTUS_UPLOAD_KEYSTORE:-}" ]; then export LOTUS_KEYSTORE="$LOTUS_UPLOAD_KEYSTORE"; fi

./gradlew -q :app:bundlePlayRelease
AAB=app/build/outputs/bundle/playRelease/app-play-release.aab
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}
# jarsigner says "jar is unsigned" and still succeeds, so its words are read rather than how it ends.
"${JAVA}jarsigner" -verify "$AAB" 2>&1 | grep -q "jar verified" || { echo "the bundle is not signed: see ../keys/keystore.properties" >&2; exit 1; }

NAME=$(sed -n 's/^ *versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts | head -1)
CODE=$(sed -n 's/^ *versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts | head -1)
# Nothing that updates itself or installs APKs may be in Play's build.
if unzip -p "$AAB" base/manifest/AndroidManifest.xml | grep -a -q "REQUEST_INSTALL_PACKAGES"; then
  echo "Play's bundle asks to install packages: the site's updater has leaked into it" >&2
  exit 1
fi

OUT=build/release
mkdir -p "$OUT"
cp "$AAB" "$OUT/lotus-$NAME.aab"
echo "built $OUT/lotus-$NAME.aab (versionCode $CODE, $(wc -c < "$OUT/lotus-$NAME.aab" | tr -d ' ') bytes)"
echo
echo "版本資訊 for Play Console:"
grep -v '^ *#' "$NOTES" | sed '/^ *$/d'
