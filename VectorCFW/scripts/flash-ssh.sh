#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
HOST="$(hostname -I | awk '{print $1}')"
exec node "$ROOT/scripts/update-os.mjs" 192.168.0.103 "${HOME}/Downloads/ssh_root_key" "http://${HOST}:8010/quietos-3.0.1.898899d.ota"
