#!/usr/bin/env bash
# Set up Digital Dream Labs vector-web-setup per
# https://github.com/digital-dream-labs/vector-web-setup
#
# Guide steps:
#   1. Install Node.js
#   2. Install vector-web-setup
#   3. vector-web-setup configure
#   4. vector-web-setup ota-sync
# Daily: vector-web-setup serve → http://localhost:8000/ in Chrome
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WEB="$ROOT/websetup/vector-web-setup"
OUT="$ROOT/out"
ADD_QUIETOS=0

while [[ $# -gt 0 ]]; do
  case "$1" in
    --add-quietos-ota) ADD_QUIETOS=1; shift ;;
    -h|--help)
      echo "Usage: $0 [--add-quietos-ota]"
      exit 0
      ;;
    *) echo "Unknown arg: $1"; exit 1 ;;
  esac
done

if ! command -v node >/dev/null 2>&1 || ! command -v npm >/dev/null 2>&1; then
  echo "Node.js + npm are required."
  exit 1
fi

echo "==> [1/4] npm install (vendored digital-dream-labs/vector-web-setup)"
cd "$WEB"
npm install

VWS=(node "$WEB/vector-web-setup.js")

echo "==> [2/4] vector-web-setup configure"
"${VWS[@]}" configure

echo "==> [3/4] Register firmware sources"
# DDL README example — GooeyChickenman archive
"${VWS[@]}" ota-add -f -n "1.6.0.3331.ota" \
  "https://github.com/GooeyChickenman/victor/raw/master/firmware/prod/1.6.0.3331.ota" || true

# Latest community WireOS (dev) — useful base / fallback
"${VWS[@]}" ota-add -f -n "wireos-latest-dev.ota" -e quietos \
  "http://ota.pvic.xyz/vic/latest/dev.ota" || true

if [[ "$ADD_QUIETOS" -eq 1 ]]; then
  if [[ ! -e "$OUT/quietos-latest.ota" ]]; then
    echo "No QuietOS OTA at $OUT/quietos-latest.ota — run ./scripts/build-ota.sh first"
    exit 1
  fi
  REAL="$(readlink -f "$OUT/quietos-latest.ota")"
  mkdir -p "$WEB/site/firmware/quietos"
  cp -f "$REAL" "$WEB/site/firmware/quietos/quietos-latest.ota"
  # Also publish via a tiny static URL path the robot can pull during OTA
  # by adding inventory entry pointing at the served firmware folder.
  HOST_IP="$(hostname -I 2>/dev/null | awk '{print $1}')"
  [[ -z "$HOST_IP" ]] && HOST_IP="127.0.0.1"
  # /static maps to site/, so firmware is under /static/firmware/...
  "${VWS[@]}" ota-add -f -n "quietos-latest.ota" -e quietos \
    "http://${HOST_IP}:8000/static/firmware/quietos/quietos-latest.ota" || true
  echo "    Installed QuietOS OTA into site/firmware/quietos/"
fi

echo "==> [4/4] vector-web-setup ota-sync"
"${VWS[@]}" ota-sync || true

echo
echo "DDL vector-web-setup is configured."
echo "  Start:   ./scripts/serve-websetup.sh"
echo "  Open:    Chrome → http://localhost:8000/"
echo "  BLE tip: use localhost (or https); Chrome only."
