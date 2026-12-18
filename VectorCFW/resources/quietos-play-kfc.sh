#!/bin/sh
# Play the KFC clip on the face with sound, then hand the screen back.
# Spoken as "hey vector" then "kfc" or "music". Only one play at a time.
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
bound_santek=
bound_midas=

cleanup_binds() {
  [ -n "$bound_santek" ] && umount "$santek" >/dev/null 2>&1 || true
  [ -n "$bound_midas" ] && umount "$midas" >/dev/null 2>&1 || true
  bound_santek=
  bound_midas=
}

# Stopping only vic-anim leaves vic-engine holding a dead face socket, so the
# screen stays black. Bring both back in order after the clip.
restore_eyes() {
  systemctl stop vic-bootAnim >/dev/null 2>&1 || true
  systemctl reset-failed vic-anim.service vic-engine.service >/dev/null 2>&1 || true
  systemctl stop vic-engine.service >/dev/null 2>&1 || true
  systemctl stop vic-anim.service >/dev/null 2>&1 || true
  systemctl start vic-anim.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 30 ]; do
    if systemctl is-active --quiet vic-anim.service && pidof vic-anim >/dev/null 2>&1; then
      break
    fi
    i=$((i + 1))
    sleep 0.1
  done
  systemctl start vic-engine.service >/dev/null 2>&1 || true
  i=0
  while [ "$i" -lt 40 ]; do
    if systemctl is-active --quiet vic-anim.service && systemctl is-active --quiet vic-engine.service; then
      return 0
    fi
    i=$((i + 1))
    sleep 0.1
  done
  systemctl start anki-robot.target >/dev/null 2>&1 || true
}

mount -o remount,rw / >/dev/null 2>&1 || true
rm -f /persist/boot_anim.raw

# Bind the clip over the boot frames. Instant, no multi-megabyte copy.
if mount --bind "$raw" "$santek" >/dev/null 2>&1; then
  bound_santek=1
else
  # Fall back to a hardlink swap if bind mounts are blocked.
  if [ ! -f "${santek}.quietos-stock" ]; then
    cp -f "$santek" "${santek}.quietos-stock"
  fi
  mv -f "$santek" "${santek}.quietos-playing"
  ln "$raw" "$santek" 2>/dev/null || cp -f "$raw" "$santek"
fi
if [ -f "$raw20" ] && [ -f "$midas" ]; then
  if mount --bind "$raw20" "$midas" >/dev/null 2>&1; then
    bound_midas=1
  else
    if [ ! -f "${midas}.quietos-stock" ]; then
      cp -f "$midas" "${midas}.quietos-stock"
    fi
    mv -f "$midas" "${midas}.quietos-playing"
    ln "$raw20" "$midas" 2>/dev/null || cp -f "$raw20" "$midas"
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
cleanup_binds
if [ -f "${santek}.quietos-playing" ]; then
  rm -f "$santek"
  mv -f "${santek}.quietos-playing" "$santek"
fi
if [ -f "${midas}.quietos-playing" ]; then
  rm -f "$midas"
  mv -f "${midas}.quietos-playing" "$midas"
fi
sync
mount -o remount,ro / >/dev/null 2>&1 || true

restore_eyes
exit 0
