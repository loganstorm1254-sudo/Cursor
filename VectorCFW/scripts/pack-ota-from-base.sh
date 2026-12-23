#!/usr/bin/env bash
# Inject a built QuietOS /anki tree into a WireOS (or other) base .ota and
# re-pack a flashable QuietOS OTA. Uses the public Anki OTA passphrase.
#
# Usage:
#   ./scripts/pack-ota-from-base.sh \
#       --base /path/to/wireos-dev.ota \
#       --anki /path/to/built/anki \
#       -v 3.0.1.898899d
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/out"
PAS="$ROOT/resources/ota.pas"
BASE=""
ANKI=""
VERSION="3.0.1.898899d"
WORKDIR="${TMPDIR:-/tmp}/quietos-ota-pack-$$"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --base) BASE="$2"; shift 2 ;;
    --anki) ANKI="$2"; shift 2 ;;
    -v|--version) VERSION="$2"; shift 2 ;;
    -h|--help)
      sed -n '2,12p' "$0"
      exit 0
      ;;
    *) echo "Unknown: $1"; exit 1 ;;
  esac
done

[[ -f "$BASE" ]] || { echo "--base OTA required"; exit 1; }
[[ -d "$ANKI" ]] || { echo "--anki directory required (built /anki tree)"; exit 1; }
[[ -f "$PAS" ]] || { echo "Missing $PAS"; exit 1; }
command -v openssl >/dev/null
command -v gzip >/dev/null

if [[ "$(id -u)" -ne 0 ]]; then
  echo "Loop-mount needs root — re-running with sudo"
  exec sudo QUIETOS_PASSTHROUGH=1 "$0" --base "$BASE" --anki "$ANKI" -v "$VERSION"
fi

cleanup() {
  if mountpoint -q "$WORKDIR/edits" 2>/dev/null; then
    umount "$WORKDIR/edits" || true
  fi
  rm -rf "$WORKDIR"
}
trap cleanup EXIT

mkdir -p "$WORKDIR/edits" "$WORKDIR/final" "$OUT"
cp -f "$BASE" "$WORKDIR/base.ota"
tar -xf "$WORKDIR/base.ota" -C "$WORKDIR"

echo "==> Decrypt + decompress sysfs"
openssl enc -d -aes-256-ctr -pass file:"$PAS" -md md5 \
  -in "$WORKDIR/apq8009-robot-sysfs.img.gz" \
  -out "$WORKDIR/apq8009-robot-sysfs.img.dec.gz"
gzip -d -f "$WORKDIR/apq8009-robot-sysfs.img.dec.gz"
mv "$WORKDIR/apq8009-robot-sysfs.img.dec" "$WORKDIR/apq8009-robot-sysfs.img"

echo "==> Mount sysfs and replace /anki"
mount -o loop,rw,sync "$WORKDIR/apq8009-robot-sysfs.img" "$WORKDIR/edits"
rm -rf "$WORKDIR/edits/anki"
mkdir -p "$WORKDIR/edits/anki"
rsync -a "$ANKI"/ "$WORKDIR/edits/anki"/
# Cloud panel agent, CA bundle, and site URL live outside the victor build.
if [[ -x "$ROOT/panel/vector-panel" ]]; then
  install -m 0755 "$ROOT/panel/vector-panel" "$WORKDIR/edits/anki/bin/vector-panel"
  install -m 0644 "$ROOT/panel/vector-panel-ca.pem" "$WORKDIR/edits/anki/etc/vector-panel-ca.pem"
  if [[ -f "$ROOT/panel/vector-panel.url" ]]; then
    install -m 0644 "$ROOT/panel/vector-panel.url" "$WORKDIR/edits/anki/etc/vector-panel.url"
  fi
fi
# Brand version files if present
echo "${VERSION%d}" > "$WORKDIR/edits/anki/etc/version" 2>/dev/null || true
echo "$VERSION" > "$WORKDIR/edits/etc/os-version" 2>/dev/null || true
# Zero free blocks so a rewritten sysfs still compresses.
# Turn on the original Vector backpack lights before the light processes start.
if [[ -f "$ROOT/resources/quietos-anki-lights.sh" ]]; then
  mkdir -p "$WORKDIR/edits/anki/bin" \
    "$WORKDIR/edits/usr/lib/systemd/system" \
    "$WORKDIR/edits/etc/systemd/system/vic-anim.service.wants" \
    "$WORKDIR/edits/etc/systemd/system/vic-robot.service.wants"
  cp -f "$ROOT/resources/quietos-anki-lights.sh" "$WORKDIR/edits/anki/bin/quietos-anki-lights.sh"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-anki-lights.sh"
  cp -f "$ROOT/resources/quietos-anki-lights.service" \
    "$WORKDIR/edits/usr/lib/systemd/system/quietos-anki-lights.service"
  ln -sfn /usr/lib/systemd/system/quietos-anki-lights.service \
    "$WORKDIR/edits/etc/systemd/system/vic-anim.service.wants/quietos-anki-lights.service"
  ln -sfn /usr/lib/systemd/system/quietos-anki-lights.service \
    "$WORKDIR/edits/etc/systemd/system/vic-robot.service.wants/quietos-anki-lights.service"
fi
dd if=/dev/zero of="$WORKDIR/edits/quietos-zero" bs=1M status=none || true
rm -f "$WORKDIR/edits/quietos-zero"
sync
umount "$WORKDIR/edits"

echo "==> Re-encrypt sysfs + rewrite manifest"
sysfsbytes=$(stat -c%s "$WORKDIR/apq8009-robot-sysfs.img")
gzip -k -f "$WORKDIR/apq8009-robot-sysfs.img"
openssl enc -e -aes-256-ctr -pass file:"$PAS" -md md5 \
  -in "$WORKDIR/apq8009-robot-sysfs.img.gz" \
  -out "$WORKDIR/final/apq8009-robot-sysfs.img.gz"

# Hash of decrypted uncompressed image (what update-engine verifies)
sysfssum=$(sha256sum "$WORKDIR/apq8009-robot-sysfs.img" | awk '{print $1}')

# Keep original boot image as-is
cp -f "$WORKDIR/apq8009-robot-boot.img.gz" "$WORKDIR/final/"

# Decrypt boot just to get size/hash for manifest
openssl enc -d -aes-256-ctr -pass file:"$PAS" -md md5 \
  -in "$WORKDIR/apq8009-robot-boot.img.gz" \
  -out "$WORKDIR/boot.dec.gz"
gzip -d -f "$WORKDIR/boot.dec.gz"
bootbytes=$(stat -c%s "$WORKDIR/boot.dec")
bootsha=$(sha256sum "$WORKDIR/boot.dec" | awk '{print $1}')

cat > "$WORKDIR/final/manifest.ini" <<EOF
[META]
manifest_version=1.0.0
update_version=${VERSION}
ankidev=1
num_images=2
reboot_after_install=0
[BOOT]
encryption=1
delta=0
compression=gz
wbits=31
bytes=${bootbytes}
sha256=${bootsha}
[SYSTEM]
encryption=1
delta=0
compression=gz
wbits=31
bytes=${sysfsbytes}
sha256=${sysfssum}
EOF

(
  cd "$WORKDIR/final"
  tar -cf "$OUT/quietos-${VERSION}.ota" manifest.ini apq8009-robot-boot.img.gz apq8009-robot-sysfs.img.gz
)
ln -sfn "quietos-${VERSION}.ota" "$OUT/quietos-latest.ota"
ls -lh "$OUT/quietos-${VERSION}.ota"
echo "==> Packed QuietOS OTA → $OUT/quietos-${VERSION}.ota"
