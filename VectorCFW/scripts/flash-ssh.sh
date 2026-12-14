#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
if [[ $# -lt 3 ]]; then
  echo "Usage: $0 IP KEY_PATH OTA_URL" >&2
  exit 1
fi
exec node "$ROOT/scripts/flash-ssh.mjs" "$1" "$2" "$3"
