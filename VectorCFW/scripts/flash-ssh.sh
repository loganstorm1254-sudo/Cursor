#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IP="${1:-192.168.0.103}"
shift || true
exec node "$ROOT/scripts/flash-ssh.mjs" "$IP" "$@"
