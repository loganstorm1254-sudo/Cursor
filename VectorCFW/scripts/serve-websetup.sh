#!/usr/bin/env bash
# Daily usage: vector-web-setup serve → Chrome localhost
# Windows users: run serve-websetup.bat from VectorCFW instead.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec node "$ROOT/scripts/serve-websetup.mjs" "$@"
