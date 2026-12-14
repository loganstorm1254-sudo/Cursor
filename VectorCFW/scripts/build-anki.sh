#!/usr/bin/env bash
# Build QuietOS /anki folder (wire-os-victor standalone).
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${QUIETOS_WORK:-$ROOT/.work}"
VICTOR="$WORK/wire-os-victor"

if [[ ! -d "$VICTOR" ]]; then
  "$ROOT/scripts/bootstrap-victor.sh"
fi

if ! command -v docker >/dev/null 2>&1; then
  echo "Docker is required to build QuietOS (WireOS victor toolchain)."
  echo "Install Docker, add your user to the docker group, then re-run."
  exit 1
fi

echo "==> Building QuietOS /anki via ./build/build-v.sh"
cd "$VICTOR"
# Non-interactive docker run: patch build-v.sh invocation by calling the
# underlying script if docker -it fails in CI; prefer stock script.
if [[ -t 0 ]]; then
  ./build/build-v.sh "$@"
else
  # Headless: reuse / create builder image then run without -it
  CURRENT_BUILDER="vic-standalone-builder-8"
  mkdir -p anki-deps build/cache/{ccache,go,user}
  if [[ -z $(docker images -q "$CURRENT_BUILDER") ]]; then
    docker build \
      --build-arg DIR_PATH="$(pwd)" \
      --build-arg USER_NAME="$USER" \
      --build-arg UID="$(id -u)" \
      --build-arg GID="$(id -u)" \
      -t "$CURRENT_BUILDER" \
      build/
  fi
  docker run --rm \
    -v "$(pwd)/anki-deps:/home/$USER/.anki" \
    -v "$(pwd):$(pwd)" \
    -v "$(pwd)/build/cache/ccache:/home/$USER/.ccache" \
    -v "$(pwd)/build/cache/go:/home/$USER/go" \
    -v "$(pwd)/build/cache/user:/home/$USER/.cache" \
    "$CURRENT_BUILDER" bash -c \
    "cd $(pwd) && ./project/victor/scripts/victor_build_release.sh $*"
fi

echo "==> /anki build finished under $VICTOR/_build (or project output dirs)"

# CMake only recopies assets it already knew about. Keep the static boot frames
# beside the boot animation in the built and staged /anki trees.
ANIM_REL="data/assets/cozmo_resources/config/engine/animations"
for DEST in \
  "$VICTOR/_build/vicos/Release/$ANIM_REL" \
  "$VICTOR/_build/staging/Release/anki/$ANIM_REL"
do
  if [[ -d "$DEST" ]]; then
    cp -f "$ROOT/boot/boot_static.raw" "$DEST/boot_static.raw"
    cp -f "$ROOT/boot/boot_static_20.raw" "$DEST/boot_static_20.raw"
  fi
done
