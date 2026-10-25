#!/bin/sh
# Uploads the book packs from tools/corpus/make_packs.py to R2, the index last,
# so the index never names a pack that is not there yet. Packs already uploaded
# keep their name (it carries the version), so re-running only adds new ones.
set -eu
DIR=${1:-../build/books}
W="npx -y wrangler@4.45.0"
for f in "$DIR"/*.db.gz; do
  $W r2 object put "lotus-v2-books/$(basename "$f")" --file "$f" --content-type application/gzip --remote >/dev/null
  echo "uploaded $(basename "$f")"
done
$W r2 object put lotus-v2-books/index.json --file "$DIR/index.json" --content-type "application/json; charset=utf-8" --remote >/dev/null
echo "uploaded index.json"
