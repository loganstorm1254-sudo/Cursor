#!/usr/bin/env bash
# Inject a built QuietOS /anki tree into a WireOS (or other) base .ota and
# re-pack a flashable QuietOS OTA. Uses the public Anki OTA passphrase.
#
# Usage:
#   ./scripts/pack-ota-from-base.sh \
#       --base /path/to/wireos-dev.ota \
#       --anki /path/to/built/anki \
#       -v 3.0.1.898899
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
OUT="$ROOT/out"
PAS="$ROOT/resources/ota.pas"
BASE=""
ANKI=""
VERSION="3.0.1.898899"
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
# Brand version files if present
echo "${VERSION%d}" > "$WORKDIR/edits/anki/etc/version" 2>/dev/null || true
echo "$VERSION" > "$WORKDIR/edits/etc/os-version" 2>/dev/null || true

# QuietOS boot screen: the DVT1 red square. The first frame is also the rampost splash.
ANIM_DIR="$WORKDIR/edits/anki/data/assets/cozmo_resources/config/engine/animations"
SOUND_DIR="$WORKDIR/edits/anki/data/assets/cozmo_resources/sound"
mkdir -p "$ANIM_DIR" "$SOUND_DIR"
if [[ -f "$ROOT/boot/boot_anim.raw" ]]; then
  cp -f "$ROOT/boot/boot_anim.raw" "$ANIM_DIR/boot_anim.raw"
fi
if [[ -f "$ROOT/boot/boot_anim_20.raw" ]]; then
  cp -f "$ROOT/boot/boot_anim_20.raw" "$ANIM_DIR/boot_anim_20.raw"
fi
rm -f "$ANIM_DIR/boot_static.raw" "$ANIM_DIR/boot_static_20.raw"
# The WireOS logo is one frame inside rampost, shown before vic-bootAnim.
# Replace it with the first frame of the boot video.
if [[ -f "$ROOT/boot/boot_anim.raw" && -f "$WORKDIR/edits/usr/bin/rampost" ]]; then
  dd if="$ROOT/boot/boot_anim.raw" of="$WORKDIR/rampost-frame.raw" bs=35328 count=1 status=none
  python3 "$ROOT/scripts/patch-rampost-screen.py" \
    "$WORKDIR/edits/usr/bin/rampost" \
    "$WORKDIR/rampost-frame.raw"
fi
# Clear a custom eye picture left on /data by an older QuietOS image.
if [[ -f "$ROOT/resources/quietos-eye-overlay.sh" ]]; then
  mkdir -p "$WORKDIR/edits/anki/bin" \
    "$WORKDIR/edits/usr/lib/systemd/system" \
    "$WORKDIR/edits/etc/systemd/system/vic-anim.service.wants"
  cp -f "$ROOT/resources/quietos-eye-overlay.sh" "$WORKDIR/edits/anki/bin/quietos-eye-overlay.sh"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-eye-overlay.sh"
  cp -f "$ROOT/resources/quietos-eye-overlay.service" \
    "$WORKDIR/edits/usr/lib/systemd/system/quietos-eye-overlay.service"
  ln -sfn /usr/lib/systemd/system/quietos-eye-overlay.service \
    "$WORKDIR/edits/etc/systemd/system/vic-anim.service.wants/quietos-eye-overlay.service"
fi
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
# Use the same charger search as the other QuietOS robots. Do not install the
# DVT2-only navigation service, and remove it if an older image left it behind.
rm -f "$WORKDIR/edits/anki/bin/quietos-nav.sh" \
  "$WORKDIR/edits/usr/lib/systemd/system/quietos-nav.service" \
  "$WORKDIR/edits/etc/systemd/system/vic-engine.service.wants/quietos-nav.service"
if [[ -f "$ROOT/resources/nav/findHome.json" ]]; then
  HOME_JSON="$WORKDIR/edits/anki/data/assets/cozmo_resources/config/engine/behaviorComponent/behaviors/victorBehaviorTree/highLevelDelegates/getHomeBehaviors"
  cp -f "$ROOT/resources/nav/findHome.json" "$HOME_JSON/findHome.json"
  cp -f "$ROOT/resources/nav/findHomeInHabitat.json" "$HOME_JSON/findHomeInHabitat.json"
fi
# On-robot listener for "go to sleep", "fist bump", and "go home".
if [[ -f "$ROOT/voice/build-arm.sh" ]]; then
  bash "$ROOT/voice/build-arm.sh"
  VOICE_OUT="$ROOT/.work/voice-out"
  mkdir -p "$WORKDIR/edits/anki/bin" \
    "$WORKDIR/edits/anki/lib" \
    "$WORKDIR/edits/anki/etc" \
    "$WORKDIR/edits/anki/data/quietos" \
    "$WORKDIR/edits/etc/ssl/certs/local" \
    "$WORKDIR/edits/usr/lib/systemd/system" \
    "$WORKDIR/edits/usr/lib/systemd/system/anki-robot.target.wants" \
    "$WORKDIR/edits/etc/systemd/system/vic-cloud.service.wants"
  cp -f "$VOICE_OUT/quietos-chipper" "$WORKDIR/edits/anki/bin/quietos-chipper"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-chipper"
  cp -f "$VOICE_OUT/libvosk.so" "$WORKDIR/edits/anki/lib/libvosk.so"
  rm -rf "$WORKDIR/edits/anki/data/quietos/vosk-model-small-en-us-0.15"
  cp -a "$VOICE_OUT/vosk-model-small-en-us-0.15" \
    "$WORKDIR/edits/anki/data/quietos/vosk-model-small-en-us-0.15"
  cp -f "$ROOT/resources/quietos-voice.sh" "$WORKDIR/edits/anki/bin/quietos-voice.sh"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-voice.sh"
  if [[ -f "$ROOT/kfc/kfc_anim.raw" && -f "$ROOT/kfc/kfc_sound.wav" ]]; then
    mkdir -p "$WORKDIR/edits/anki/data/quietos/kfc"
    cp -f "$ROOT/kfc/kfc_anim.raw" "$WORKDIR/edits/anki/data/quietos/kfc/kfc_anim.raw"
    if [[ -f "$ROOT/kfc/kfc_anim_20.raw" ]]; then
      cp -f "$ROOT/kfc/kfc_anim_20.raw" "$WORKDIR/edits/anki/data/quietos/kfc/kfc_anim_20.raw"
    fi
    cp -f "$ROOT/kfc/kfc_sound.wav" "$WORKDIR/edits/anki/data/quietos/kfc/kfc_sound.wav"
    cp -f "$ROOT/resources/quietos-play-kfc.sh" "$WORKDIR/edits/anki/bin/quietos-play-kfc.sh"
    chmod 755 "$WORKDIR/edits/anki/bin/quietos-play-kfc.sh"
  fi
  cp -f "$ROOT/resources/quietos-chipper.service" \
    "$WORKDIR/edits/usr/lib/systemd/system/quietos-chipper.service"
  ln -sfn /usr/lib/systemd/system/quietos-chipper.service \
    "$WORKDIR/edits/etc/systemd/system/vic-cloud.service.wants/quietos-chipper.service"
  ln -sfn /usr/lib/systemd/system/quietos-chipper.service \
    "$WORKDIR/edits/usr/lib/systemd/system/anki-robot.target.wants/quietos-chipper.service"
  cp -f "$ROOT/resources/quietos-server-config.json" \
    "$WORKDIR/edits/anki/data/assets/cozmo_resources/config/server_config.json"
  openssl req -x509 -newkey rsa:2048 -sha256 -days 3650 -nodes \
    -keyout "$WORKDIR/quietos-chipper.key" \
    -out "$WORKDIR/quietos-chipper.crt" \
    -subj "/CN=127.0.0.1" \
    -addext "subjectAltName=IP:127.0.0.1,DNS:localhost" \
    -addext "basicConstraints=critical,CA:TRUE" \
    -addext "keyUsage=critical,digitalSignature,keyEncipherment,keyCertSign" \
    -addext "extendedKeyUsage=serverAuth"
  cp -f "$WORKDIR/quietos-chipper.crt" "$WORKDIR/edits/anki/etc/quietos-chipper.crt"
  cp -f "$WORKDIR/quietos-chipper.crt" "$WORKDIR/edits/anki/etc/wirepod-cert.crt"
  cp -f "$WORKDIR/quietos-chipper.crt" "$WORKDIR/edits/etc/ssl/certs/local/root.crt"
  cp -f "$WORKDIR/quietos-chipper.key" "$WORKDIR/edits/anki/etc/quietos-chipper.key"
  chmod 644 "$WORKDIR/edits/anki/etc/quietos-chipper.crt" \
    "$WORKDIR/edits/anki/etc/wirepod-cert.crt" \
    "$WORKDIR/edits/etc/ssl/certs/local/root.crt"
  chmod 600 "$WORKDIR/edits/anki/etc/quietos-chipper.key"
fi
# Controller dashboard on http://ROBOT-IP:8214. The robot firewall drops every
# inbound port that is not listed, so open 8214 before the dashboard can load.
if [[ -f "$ROOT/drive/build-arm.sh" ]]; then
  bash "$ROOT/drive/build-arm.sh"
  mkdir -p "$WORKDIR/edits/anki/bin" \
    "$WORKDIR/edits/usr/lib/systemd/system" \
    "$WORKDIR/edits/etc/systemd/system/anki-robot.target.wants"
  cp -f "$ROOT/.work/drive-out/quietos-drive" "$WORKDIR/edits/anki/bin/quietos-drive"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-drive"
  cp -f "$ROOT/resources/quietos-drive.sh" "$WORKDIR/edits/anki/bin/quietos-drive.sh"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-drive.sh"
  cp -f "$ROOT/resources/quietos-drive.service" \
    "$WORKDIR/edits/usr/lib/systemd/system/quietos-drive.service"
  ln -sfn /usr/lib/systemd/system/quietos-drive.service \
    "$WORKDIR/edits/etc/systemd/system/anki-robot.target.wants/quietos-drive.service"
  python3 - "$WORKDIR/edits/etc/iptables/iptables.rules" "$WORKDIR/edits/etc/iptables/ip6tables.rules" <<'PY'
import sys
from pathlib import Path
rule = "-A INPUT -p tcp -m tcp --dport 8214 -j ACCEPT\n"
for name in sys.argv[1:]:
    path = Path(name)
    text = path.read_text()
    if "--dport 8214" in text:
        continue
    needle = "# ssh\n"
    if needle not in text:
        raise SystemExit(f"{path} is missing the ssh firewall section")
    path.write_text(text.replace(needle, rule + needle, 1))
PY
fi
if [[ -f "$ROOT/boot/boot_sound.wav" ]]; then
  cp -f "$ROOT/boot/boot_sound.wav" "$SOUND_DIR/boot_sound.wav"
  mkdir -p "$WORKDIR/edits/anki/bin"
  cp -f "$ROOT/resources/quietos-boot-sound.sh" "$WORKDIR/edits/anki/bin/quietos-boot-sound.sh"
  chmod 755 "$WORKDIR/edits/anki/bin/quietos-boot-sound.sh"
  cp -f "$ROOT/resources/quietos-boot-sound.service" \
    "$WORKDIR/edits/usr/lib/systemd/system/quietos-boot-sound.service"
  mkdir -p "$WORKDIR/edits/etc/systemd/system/sysinit.target.wants"
  ln -sfn /usr/lib/systemd/system/quietos-boot-sound.service \
    "$WORKDIR/edits/etc/systemd/system/sysinit.target.wants/quietos-boot-sound.service"
  python3 - "$WORKDIR/edits/usr/sbin/rebooter.sh" <<'PY'
import sys
from pathlib import Path
path = Path(sys.argv[1])
text = path.read_text()
old = "  status /data/maintenance_reboot 1\n  /sbin/reboot\n"
new = """  if mount -o remount,rw / >/dev/null 2>&1; then
    echo 1 > /etc/quietos-maintenance-reboot
    mount -o remount,ro / >/dev/null 2>&1 || true
  fi
  status /data/maintenance_reboot 1
  /sbin/reboot
"""
if old not in text:
    raise SystemExit("rebooter.sh is missing the maintenance reboot lines")
path.write_text(text.replace(old, new, 1))
PY
fi

# Zero free blocks so a rewritten sysfs still compresses.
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
