#!/bin/sh
# Play the KFC clip on the face with sound, then hand the screen back.
# Spoken as "hey vector" then "kfc" or "music". Only one play at a time.
# File swaps are rename/hardlink so playback starts right away.
lock=/run/quietos-play-kfc.lock
if ! mkdir "$lock" 2>/dev/null; then
  exit 0
fi
trap 'rmdir "$lock" 2>/dev/null || true' EXIT

raw=/anki/data/quietos/kfc/kfc_anim.raw
raw20=/anki/data/quietos/kfc/kfc_anim_20.raw
wav=/anki/data/quietos/kfc/kfc_sound.wav
[ -f "$raw" ] && [ -f "$wav" ] || exit 0

anim_dir=/anki/data/assets/cozmo_resources/config/engine/animations
santek=$anim_dir/boot_anim.raw
midas=$anim_dir/boot_anim_20.raw

swap_in() {
  stock=$1
  clip=$2
  [ -f "$clip" ] || return 0
  [ -f "$stock" ] || return 0
  if [ ! -f "${stock}.quietos-stock" ]; then
    cp -f "$stock" "${stock}.quietos-stock"
  fi
  mv -f "$stock" "${stock}.quietos-playing"
  if ! ln "$clip" "$stock" 2>/dev/null; then
    cp -f "$clip" "$stock"
  fi
}

swap_out() {
  stock=$1
  rm -f "$stock"
  if [ -f "${stock}.quietos-playing" ]; then
    mv -f "${stock}.quietos-playing" "$stock"
  elif [ -f "${stock}.quietos-stock" ]; then
    if ! ln "${stock}.quietos-stock" "$stock" 2>/dev/null; then
      cp -f "${stock}.quietos-stock" "$stock"
    fi
  fi
}

restore_eyes() {
  systemctl reset-failed vic-anim.service >/dev/null 2>&1 || true
  systemctl start vic-anim.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 25 ]; do
    if systemctl is-active --quiet vic-anim.service && pidof vic-anim >/dev/null 2>&1; then
      return 0
    fi
    i=$((i + 1))
    sleep 0.2
  done
  # Last resort: bring the robot face stack back up as a unit.
  systemctl start anki-robot.target >/dev/null 2>&1 || true
  systemctl start vic-anim.service >/dev/null 2>&1 || true
}

mount -o remount,rw / >/dev/null 2>&1 || true
# Swap while eyes are still up so the only cut is into the clip.
swap_in "$santek" "$raw"
swap_in "$midas" "$raw20"
rm -f /persist/boot_anim.raw

systemctl stop quietos-boot-sound >/dev/null 2>&1 || true
systemctl stop vic-bootAnim >/dev/null 2>&1 || true
systemctl stop vic-anim >/dev/null 2>&1 || true
systemctl start vic-bootAnim >/dev/null 2>&1 || true

amixer -c 0 cset name='RX3 MIX1 INP1' RX1 >/dev/null 2>&1 || true
amixer -c 0 cset name='SPK DAC Switch' 1 >/dev/null 2>&1 || true
amixer -c 0 cset name='RX3 Digital Volume' 74 >/dev/null 2>&1 || true
/usr/bin/aplay -q "$wav" || true

systemctl stop vic-bootAnim >/dev/null 2>&1 || true
swap_out "$santek"
swap_out "$midas"
sync
mount -o remount,ro / >/dev/null 2>&1 || true

restore_eyes
exit 0
