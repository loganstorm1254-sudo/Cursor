#!/usr/bin/env bash
# Set up Digital Dream Labs vector-web-setup (Linux/macOS).
# Windows users: run setup-websetup.bat from VectorCFW instead.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec node "$ROOT/scripts/setup-websetup.mjs" "$@"
