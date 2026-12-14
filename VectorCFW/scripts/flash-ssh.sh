#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec node "$ROOT/scripts/flash-ssh.mjs" 192.168.0.103 "${HOME}/Downloads/ssh_root_key"
