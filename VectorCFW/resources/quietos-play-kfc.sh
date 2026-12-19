#!/bin/sh
# Play the music clip on the face with sound, then put the eyes and voice back.
# Spoken as "hey vector" then "kfc" or "music". Only one play at a time.
lock=/run/quietos-play-kfc.lock
if ! mkdir "$lock" 2>/dev/null; then
  old=
  [ -f "$lock/pid" ] && old=$(cat "$lock/pid" 2>/dev/null)
  if [ -n "$old" ] && kill -0 "$old" 2>/dev/null; then
    exit 0
  fi
  rm -rf "$lock"
  mkdir "$lock" 2>/dev/null || exit 0
fi
echo $$ > "$lock/pid"

raw=/anki/data/quietos/kfc/kfc_anim.raw
raw20=/anki/data/quietos/kfc/kfc_anim_20.raw
wav=/anki/data/quietos/kfc/kfc_sound.wav

anim_dir=/anki/data/assets/cozmo_resources/config/engine/animations
santek=$anim_dir/boot_anim.raw
midas=$anim_dir/boot_anim_20.raw
bound_santek=
bound_midas=
copied_santek=
copied_midas=
bak_santek=/data/quietos-boot-santek.bak
bak_midas=/data/quietos-boot-midas.bak

cleanup_binds() {
  [ -n "$bound_santek" ] && umount "$santek" >/dev/null 2>&1 || true
  [ -n "$bound_midas" ] && umount "$midas" >/dev/null 2>&1 || true
  if [ -n "$copied_santek" ] && [ -f "$bak_santek" ]; then
    cp -f "$bak_santek" "$santek" >/dev/null 2>&1 || true
  fi
  if [ -n "$copied_midas" ] && [ -f "$bak_midas" ]; then
    cp -f "$bak_midas" "$midas" >/dev/null 2>&1 || true
  fi
  bound_santek=
  bound_midas=
  copied_santek=
  copied_midas=
}

chipper_up() {
  pidof quietos-chipper >/dev/null 2>&1
}

cloud_up() {
  systemctl is-active --quiet vic-cloud.service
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

  # Leave a healthy listener alone. Reloading the speech model makes the next
  # hey vector wait, and a failed reload means he only hears one command.
  if ! chipper_up; then
    systemctl start quietos-chipper.service >/dev/null 2>&1 || true
    i=0
    while [ "$i" -lt 80 ]; do
      chipper_up && break
      i=$((i + 1))
      sleep 0.05
    done
  fi

  systemctl restart vic-cloud.service >/dev/null 2>&1 || systemctl start vic-cloud.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 40 ]; do
    cloud_up && chipper_up && break
    i=$((i + 1))
    sleep 0.05
  done
  if ! cloud_up; then
    systemctl start vic-cloud.service >/dev/null 2>&1 || true
  fi
  if ! chipper_up; then
    systemctl start quietos-chipper.service >/dev/null 2>&1 || true
  fi
}

trap 'cleanup_binds; rm -rf "$lock" 2>/dev/null || true' EXIT

[ -f "$raw" ] && [ -f "$wav" ] || exit 0

mount -o remount,rw / >/dev/null 2>&1 || true
rm -f /persist/boot_anim.raw

if mount --bind "$raw" "$santek" >/dev/null 2>&1; then
  bound_santek=1
else
  mount -o remount,rw / >/dev/null 2>&1 || true
  if mount --bind "$raw" "$santek" >/dev/null 2>&1; then
    bound_santek=1
  else
    cp -f "$santek" "$bak_santek" && cp -f "$raw" "$santek" && copied_santek=1 || exit 0
  fi
fi
if [ -f "$raw20" ] && [ -f "$midas" ]; then
  if mount --bind "$raw20" "$midas" >/dev/null 2>&1; then
    bound_midas=1
  else
    cp -f "$midas" "$bak_midas" && cp -f "$raw20" "$midas" && copied_midas=1 || true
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
