#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
PARTS="$ROOT/ota-parts"
OUT="$ROOT/out"
DEST="$OUT/quietos-3.0.1.898899d.ota"

shopt -s nullglob
mapfile -t files < <(ls "$PARTS"/quietos-3.0.1.898899d.ota.part* 2>/dev/null | sort)
if [[ ${#files[@]} -eq 0 ]]; then
  echo "No OTA parts in $PARTS"
  exit 1
fi

mkdir -p "$OUT"
cat "${files[@]}" > "$DEST"
ln -sfn "$(basename "$DEST")" "$OUT/quietos-latest.ota"
ls -lh "$DEST"
echo "Next: ./scripts/setup-websetup.sh --add-quietos-ota"
