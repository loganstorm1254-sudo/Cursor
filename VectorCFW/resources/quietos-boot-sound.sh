#!/bin/sh
# Play the boot track once /data is up, unless this boot is the overnight
# RAM reboot. The player has to start with the boot animation. Waiting on
# mount-data from the unit itself cycles with sysinit and the track never starts.
wav=/anki/data/assets/cozmo_resources/sound/boot_sound.wav
[ -f "$wav" ] || exit 0

data_mounted() {
  while read -r _ mp _; do
    if [ "$mp" = "/data" ]; then
      return 0
    fi
  done < /proc/mounts
  return 1
}

i=0
while [ "$i" -lt 450 ]; do
  if data_mounted; then
    if [ -e /data/maintenance_reboot ]; then
      mkdir -p /run
      mv /data/maintenance_reboot /run/after_maintenance_reboot 2>/dev/null \
        || rm -f /data/maintenance_reboot
      exit 0
    fi
    break
  fi
  i=$((i + 1))
  sleep 0.1
done

exec /usr/bin/aplay -q "$wav"
