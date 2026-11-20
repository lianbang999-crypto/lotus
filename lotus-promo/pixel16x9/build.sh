#!/bin/sh
set -eu
LIB=${LIB:-/private/tmp/lotus-lemo-opuscar}
export LIB
cd "$(dirname "$0")"
py=${LOTUS_DEMO_PYTHON:-/Users/lianbang/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3}
if [ "$#" -eq 0 ]; then
  "$py" render.py pond
  "$py" render.py ledger
else
  "$py" render.py "$@"
fi
