#!/bin/sh
set -eu
cd "$(dirname "$0")"
exec /Users/lianbang/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3 render.py
