#!/usr/bin/env bash
# Cross-compile the QuietOS panel agent for Vector.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="$ROOT/.work/wire-os-victor/anki-deps/vicos-sdk/dist/6.1.0-r09"
CC="$SDK/prebuilt/bin/arm-oe-linux-gnueabi-clang"
SYSROOT="$SDK/sysroot"
OUT="$ROOT/panel/vector-panel"
"$CC" --sysroot="$SYSROOT" -O2 -Wall \
  -I"$SYSROOT/usr/include" \
  "$ROOT/panel/vector-panel.c" \
  -L"$SYSROOT/usr/lib" -lcurl -lnghttp2 -lidn2 -lssl -lcrypto -lz \
  -o "$OUT"
file "$OUT"
echo "Built $OUT"
