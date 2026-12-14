#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
IP="${1:-192.168.0.103}"
shift || true
if [[ ! -f "$ROOT/out/quietos-3.0.1.898899d.ota" ]]; then
  "$ROOT/scripts/join-ota.sh"
fi
exec node "$ROOT/scripts/flash-ssh.mjs" "$IP" "$@"
