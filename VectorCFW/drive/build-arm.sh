#!/usr/bin/env bash
# Cross-build the on-robot controller dashboard for Vector's ARM CPU.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/.work/drive-out"
mkdir -p "$OUT"

export GOTOOLCHAIN=local
export CGO_ENABLED=0
export GOOS=linux
export GOARCH=arm
export GOARM=7

cd "$ROOT/drive"
go build -trimpath -ldflags "-s -w" -o "$OUT/quietos-drive" .
echo "built $OUT/quietos-drive"
file "$OUT/quietos-drive"
