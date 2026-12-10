#!/bin/sh
# Uploads the voice pack from tools/voice/make_voice_pack.py to R2, voice.json last, so the list
# never names a file that is not there yet. A file already uploaded keeps its name (it carries the
# hash of what is inside it), so re-running only adds what is new.
set -eu
DIR=${1:-../build/voice}
W="npx -y wrangler@4.45.0"
for f in "$DIR"/*.gz; do
  $W r2 object put "lotus-v2-books/voice/$(basename "$f")" --file "$f" --content-type application/gzip --remote >/dev/null
  echo "uploaded $(basename "$f")"
done
$W r2 object put lotus-v2-books/voice/voice.json --file "$DIR/voice.json" --content-type "application/json; charset=utf-8" --remote >/dev/null
echo "uploaded voice.json"
