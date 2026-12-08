#!/usr/bin/env bash
# Build a full QuietOS .ota via os-vector/wire-os + patched victor submodule.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${QUIETOS_WORK:-$ROOT/.work}"
VICTOR="$WORK/wire-os-victor"
WIREOS="$WORK/wire-os"
OUT="$ROOT/out"
INCREMENT=898899
BUILD_TYPE=dev

while [[ $# -gt 0 ]]; do
  case "$1" in
    -v|--version) INCREMENT="$2"; shift 2 ;;
    -bt|--build-type) BUILD_TYPE="$2"; shift 2 ;;
    -h|--help)
      echo "Usage: $0 [-v <increment>] [-bt dev|oskr]"
      exit 0
      ;;
    *) echo "Unknown arg: $1"; exit 1 ;;
  esac
done

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker is required for full QuietOS OTA builds."
  exit 1
fi

"$ROOT/scripts/bootstrap-victor.sh"

if [[ ! -d "$WIREOS/.git" ]]; then
  echo "==> Cloning os-vector/wire-os (full OTA builder)"
  git clone --recurse-submodules https://github.com/os-vector/wire-os.git "$WIREOS"
fi

echo "==> Injecting QuietOS-patched victor into wire-os submodule"
# wire-os keeps victor under anki/victor (or similar) — detect
VICTOR_SUB=""
for cand in "$WIREOS/anki/victor" "$WIREOS/victor" "$WIREOS/anki/wire-os-victor"; do
  if [[ -d "$cand" ]]; then
    VICTOR_SUB="$cand"
    break
  fi
done

if [[ -z "$VICTOR_SUB" ]]; then
  # Fall back: look for .gitmodules path
  if [[ -f "$WIREOS/.gitmodules" ]]; then
    echo "==> .gitmodules:"
    cat "$WIREOS/.gitmodules"
  fi
  # Common layout in WireOS README: submodule named like anki/victor
  mapfile -t SUBS < <(git -C "$WIREOS" submodule status --recursive | awk '{print $2}')
  for s in "${SUBS[@]}"; do
    if [[ "$s" == *victor* ]]; then
      VICTOR_SUB="$WIREOS/$s"
      break
    fi
  done
fi

if [[ -z "$VICTOR_SUB" || ! -d "$VICTOR_SUB" ]]; then
  echo "Could not locate victor submodule inside wire-os. Inspect $WIREOS"
  exit 1
fi

echo "    Using submodule path: $VICTOR_SUB"
rsync -a --delete \
  --exclude '.git' \
  --exclude 'anki-deps' \
  --exclude 'build/cache' \
  "$VICTOR"/ "$VICTOR_SUB"/

mkdir -p "$OUT"
echo "==> Building QuietOS OTA (type=$BUILD_TYPE increment=$INCREMENT)"
cd "$WIREOS"
if [[ -t 0 ]]; then
  ./build/build.sh -bt "$BUILD_TYPE" -v "$INCREMENT"
else
  # Prefer bare-metal-ish docker path with -nd only if documented; else try stock.
  # Stock script expects interactive TTY — force docker without -it when possible.
  ./build/build.sh -bt "$BUILD_TYPE" -v "$INCREMENT" || {
    echo "Interactive build failed in headless mode; retrying with -nd if supported"
    ./build/build.sh -nd -bt "$BUILD_TYPE" -v "$INCREMENT"
  }
fi

# Collect OTA
shopt -s nullglob
OTAS=("$WIREOS"/_build/*.ota "$WIREOS"/_build/**/*.ota)
FOUND=""
for f in "${OTAS[@]}"; do
  if [[ -f "$f" ]]; then FOUND="$f"; fi
done

if [[ -z "$FOUND" ]]; then
  echo "Build finished but no .ota found under $WIREOS/_build — listing:"
  find "$WIREOS/_build" -type f 2>/dev/null | head -50 || true
  exit 1
fi

DEST="$OUT/quietos-3.0.1.${INCREMENT}.ota"
cp -f "$FOUND" "$DEST"
ln -sfn "$(basename "$DEST")" "$OUT/quietos-latest.ota"
echo "==> QuietOS OTA ready:"
echo "    $DEST"
ls -lh "$DEST"
echo "    Register with web setup: ./scripts/setup-websetup.sh --add-quietos-ota"
