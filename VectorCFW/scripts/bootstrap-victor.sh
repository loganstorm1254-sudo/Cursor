#!/usr/bin/env bash
# Clone WireOS victor and apply QuietOS 898/899 ignore patch.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${QUIETOS_WORK:-$ROOT/.work}"
VICTOR="$WORK/wire-os-victor"
BASE_COMMIT="$(tr -d '[:space:]' < "$ROOT/patches/BASE_COMMIT.txt")"
PATCH="$ROOT/patches/0001-quietos-ignore-fault-898-899.patch"
PANEL_PATCH="$ROOT/patches/0002-quietos-cloud-panel.patch"
SCREEN_PATCH="$ROOT/patches/0003-quietos-panel-screen.patch"

mkdir -p "$WORK"

if [[ ! -d "$VICTOR/.git" ]]; then
  echo "==> Cloning os-vector/wire-os-victor @ $BASE_COMMIT"
  git clone https://github.com/os-vector/wire-os-victor.git "$VICTOR"
  git -C "$VICTOR" checkout "$BASE_COMMIT"
else
  echo "==> Reusing existing clone at $VICTOR"
  git -C "$VICTOR" fetch origin "$BASE_COMMIT" || true
  git -C "$VICTOR" checkout "$BASE_COMMIT"
  git -C "$VICTOR" reset --hard "$BASE_COMMIT"
fi

echo "==> Initializing EXTERNALS / submodules (required for build)"
git -C "$VICTOR" submodule sync --recursive
git -C "$VICTOR" submodule update --init --recursive

echo "==> Applying QuietOS patch"
git -C "$VICTOR" apply "$PATCH" || {
  echo "Patch already applied or fuzzy — verifying QuietOS markers..."
  grep -q 'ShouldIgnoreFaultCode' \
    "$VICTOR/robot/include/anki/cozmo/shared/factory/faultCodes.h"
}

echo "==> Applying QuietOS cloud panel patch"
git -C "$VICTOR" apply "$PANEL_PATCH" || {
  echo "Panel patch already applied or fuzzy — verifying panel markers..."
  grep -q 'PanelNotePairingPin' \
    "$VICTOR/animProcess/src/cozmoAnim/connectionFlow.h"
}

echo "==> Applying QuietOS panel screen patch"
git -C "$VICTOR" apply "$SCREEN_PATCH" || {
  echo "Screen patch already applied or fuzzy — verifying screen marker..."
  grep -q 'WritePanelFrame' \
    "$VICTOR/animProcess/src/cozmoAnim/faceDisplay/faceDisplay.cpp"
}

echo "==> QuietOS victor ready at $VICTOR"
echo "    Next: ./scripts/build-anki.sh   or   ./scripts/build-ota.sh -v <n>"
