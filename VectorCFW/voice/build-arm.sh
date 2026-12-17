#!/usr/bin/env bash
# Cross-build the on-robot chipper for Vector's ARM hard-float CPU.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
DEPS="$ROOT/.work/voice-deps"
OUT="$ROOT/.work/voice-out"
SDK="/home/ubuntu/.anki/vicos-sdk/dist/6.1.0-r09"
CC="$SDK/prebuilt/bin/arm-oe-linux-gnueabi-clang"
SYSROOT="$SDK/sysroot"
VOSK_VER="0.3.45"
MODEL="vosk-model-small-en-us-0.15"

mkdir -p "$DEPS" "$OUT"

if [[ ! -f "$DEPS/vosk-linux-armv7l-${VOSK_VER}/libvosk.so" ]]; then
  curl -L --fail -o "$DEPS/vosk-arm.zip" \
    "https://github.com/alphacep/vosk-api/releases/download/v${VOSK_VER}/vosk-linux-armv7l-${VOSK_VER}.zip"
  unzip -q -o "$DEPS/vosk-arm.zip" -d "$DEPS"
fi

if [[ ! -d "$DEPS/$MODEL/conf" ]]; then
  curl -L --fail -o "$DEPS/model.zip" \
    "https://alphacephei.com/vosk/models/${MODEL}.zip"
  unzip -q -o "$DEPS/model.zip" -d "$DEPS"
fi

OPUS_SRC="$ROOT/.work/wire-os-victor/_build/staging/Release/anki/lib/libopus.so.0"
if [[ ! -f "$OPUS_SRC" ]]; then
  echo "missing $OPUS_SRC" >&2
  exit 1
fi
mkdir -p "$DEPS/opus-arm"
ln -sfn "$OPUS_SRC" "$DEPS/opus-arm/libopus.so"
ln -sfn "$OPUS_SRC" "$DEPS/opus-arm/libopus.so.0"

export GOTOOLCHAIN=local
export CC
export CGO_ENABLED=1
export GOOS=linux
export GOARCH=arm
export GOARM=7
export CGO_CFLAGS="--sysroot=${SYSROOT} -I${DEPS}/vosk-linux-armv7l-${VOSK_VER}"
export CGO_LDFLAGS="--sysroot=${SYSROOT} -L${DEPS}/vosk-linux-armv7l-${VOSK_VER} -L${DEPS}/opus-arm -lvosk -lopus -lm -lstdc++ -latomic -Wl,-rpath,/anki/lib"

cd "$ROOT/voice"
go build -trimpath -ldflags "-s -w" -o "$OUT/quietos-chipper" .
cp -f "$DEPS/vosk-linux-armv7l-${VOSK_VER}/libvosk.so" "$OUT/libvosk.so"
rm -rf "$OUT/$MODEL"
cp -a "$DEPS/$MODEL" "$OUT/$MODEL"
echo "built $OUT/quietos-chipper"
file "$OUT/quietos-chipper"
