#!/bin/sh
set -eu
cd "$(dirname "$0")"
if [ -n "${LOTUS_DEMO_PYTHON:-}" ]; then
  py="$LOTUS_DEMO_PYTHON"
elif [ -x /Users/lianbang/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3 ]; then
  py=/Users/lianbang/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3
else
  py=python3
fi
exec "$py" render.py "$@"
