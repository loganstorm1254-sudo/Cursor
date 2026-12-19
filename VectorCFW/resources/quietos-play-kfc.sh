#!/bin/sh
# Play the music clip on the face with sound, then put the eyes and voice back.
# Spoken as "hey vector" then "kfc" or "music". Only one play at a time.
lock=/run/quietos-play-kfc.lock
if ! mkdir "$lock" 2>/dev/null; then
  exit 0
fi

raw=/anki/data/quietos/kfc/kfc_anim.raw
raw20=/anki/data/quietos/kfc/kfc_anim_20.raw
wav=/anki/data/quietos/kfc/kfc_sound.wav

anim_dir=/anki/data/assets/cozmo_resources/config/engine/animations
santek=$anim_dir/boot_anim.raw
midas=$anim_dir/boot_anim_20.raw
bound_santek=
bound_midas=

cleanup_binds() {
  [ -n "$bound_santek" ] && umount "$santek" >/dev/null 2>&1 || true
  [ -n "$bound_midas" ] && umount "$midas" >/dev/null 2>&1 || true
  bound_santek=
  bound_midas=
}

# Eyes first, then the brain, then the listener. Stopping only the face leaves
# the engine on a dead socket, and leaving cloud down means he stops hearing.
restore_robot() {
  systemctl stop vic-bootAnim >/dev/null 2>&1 || true
  cleanup_binds
  mount -o remount,ro / >/dev/null 2>&1 || true

  systemctl reset-failed vic-anim.service vic-engine.service vic-cloud.service quietos-chipper.service >/dev/null 2>&1 || true
  systemctl stop vic-engine.service >/dev/null 2>&1 || true
  systemctl stop vic-anim.service >/dev/null 2>&1 || true

  # Face process back immediately so the panel is not left black.
  systemctl start vic-anim.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 40 ]; do
    pidof vic-anim >/dev/null 2>&1 && break
    i=$((i + 1))
    sleep 0.05
  done

  systemctl start vic-engine.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 80 ]; do
    systemctl is-active --quiet vic-engine.service && break
    i=$((i + 1))
    sleep 0.05
  done

  # Cloud and the on-robot listener have to come back or wake word dies
  # until the next reboot.
  systemctl restart quietos-chipper.service >/dev/null 2>&1 || systemctl start quietos-chipper.service >/dev/null 2>&1 || true
  systemctl restart vic-cloud.service >/dev/null 2>&1 || systemctl start vic-cloud.service >/dev/null 2>&1 || true
  systemctl start quietos-chipper.service >/dev/null 2>&1 || true
}

trap 'cleanup_binds; rmdir "$lock" 2>/dev/null || true' EXIT

[ -f "$raw" ] && [ -f "$wav" ] || exit 0

mount -o remount,rw / >/dev/null 2>&1 || true
rm -f /persist/boot_anim.raw

if mount --bind "$raw" "$santek" >/dev/null 2>&1; then
  bound_santek=1
else
  # Bind can fail if the rootfs was still read-only. Copy is slower, but the
  # song still has to start.
  cp -f "$raw" "$santek" || exit 0
fi
if [ -f "$raw20" ] && [ -f "$midas" ]; then
  if mount --bind "$raw20" "$midas" >/dev/null 2>&1; then
    bound_midas=1
  fi
fi

systemctl stop quietos-boot-sound >/dev/null 2>&1 || true
systemctl stop vic-bootAnim >/dev/null 2>&1 || true
systemctl stop vic-anim >/dev/null 2>&1 || true
systemctl start vic-bootAnim >/dev/null 2>&1 || true

amixer -c 0 cset name='RX3 MIX1 INP1' RX1 >/dev/null 2>&1 || true
amixer -c 0 cset name='SPK DAC Switch' 1 >/dev/null 2>&1 || true
amixer -c 0 cset name='RX3 Digital Volume' 74 >/dev/null 2>&1 || true
/usr/bin/aplay -q "$wav" || true

systemctl stop vic-bootAnim >/dev/null 2>&1 || true
restore_robot
exit 0
