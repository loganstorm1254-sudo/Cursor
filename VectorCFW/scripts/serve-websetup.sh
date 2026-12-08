#!/usr/bin/env bash
# Daily usage from DDL guide: vector-web-setup serve → Chrome localhost
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WEB="$ROOT/websetup/vector-web-setup"
OUT="$ROOT/out"
PORT="${1:-8000}"

cd "$WEB"
if [[ ! -d node_modules ]]; then
  npm install
fi

# Ensure configure artifacts exist
if [[ ! -f site/data/settings.json || ! -f site/data/inventory.json ]]; then
  node "$WEB/vector-web-setup.js" configure
fi

mkdir -p site/firmware/quietos
if [[ -e "$OUT/quietos-latest.ota" ]]; then
  cp -f "$(readlink -f "$OUT/quietos-latest.ota")" \
    site/firmware/quietos/quietos-latest.ota
  echo "==> QuietOS OTA at /static/firmware/quietos/quietos-latest.ota"
fi

HOST_IP="$(hostname -I 2>/dev/null | awk '{print $1}')"
echo "==> Serving vector-web-setup (DDL)"
echo "    Open Chrome → http://localhost:${PORT}/"
echo "    LAN IP (for robot OTA pulls): ${HOST_IP:-unknown}"
echo "    Pair: Vector on charger, double-tap backpack."
echo "    Recovery/custom OTA: hold backpack ~15s on charger."
exec node "$WEB/vector-web-setup.js" serve -p "$PORT"
