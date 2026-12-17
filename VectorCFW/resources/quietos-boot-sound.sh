#!/bin/sh
# Start the boot track with the animation and keep it going until that
# animation is stopped. The overnight RAM reboot leaves a flag on the
# rootfs so this can stay quiet without waiting for /data.
wav=/anki/data/assets/cozmo_resources/sound/boot_sound.wav
[ -f "$wav" ] || exit 0

if [ -e /etc/quietos-maintenance-reboot ]; then
  mount -o remount,rw / >/dev/null 2>&1 || true
  rm -f /etc/quietos-maintenance-reboot
  mount -o remount,ro / >/dev/null 2>&1 || true
  mkdir -p /run
  echo 1 > /run/after_maintenance_reboot
  exit 0
fi

i=0
while [ ! -e /sys/class/sound/card0 ]; do
  i=$((i + 1))
  [ "$i" -ge 200 ] && exit 0
  sleep 0.05
done

amixer -c 0 cset name='RX3 MIX1 INP1' RX1 >/dev/null 2>&1 || true
amixer -c 0 cset name='SPK DAC Switch' 1 >/dev/null 2>&1 || true
amixer -c 0 cset name='RX3 Digital Volume' 74 >/dev/null 2>&1 || true

night_reboot() {
  if [ -e /data/maintenance_reboot ]; then
    mkdir -p /run
    mv /data/maintenance_reboot /run/after_maintenance_reboot 2>/dev/null \
      || rm -f /data/maintenance_reboot
    return 0
  fi
  return 1
}

# Loop until vic-bootAnim stops this service, so the track covers the
# whole boot even when startup outlasts one pass of the clip.
while true; do
  /usr/bin/aplay -q "$wav" &
  pid=$!
  while kill -0 "$pid" 2>/dev/null; do
    if night_reboot; then
      kill "$pid" 2>/dev/null || true
      wait "$pid" 2>/dev/null || true
      exit 0
    fi
    sleep 0.1
  done
  wait "$pid" || sleep 0.2
done
