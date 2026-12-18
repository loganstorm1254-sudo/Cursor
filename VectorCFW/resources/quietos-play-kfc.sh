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
santek_bak=/run/quietos-kfc-boot_anim.raw.bak
midas_bak=/run/quietos-kfc-boot_anim_20.raw.bak

# Put the clip where vic-bootAnim already looks. /persist was leaving him on
# the boot photo when that copy did not stick.
mount -o remount,rw / >/dev/null 2>&1 || true
cp -f "$santek" "$santek_bak"
cp -f "$raw" "$santek"
if [ -f "$midas" ] && [ -f "$raw20" ]; then
  cp -f "$midas" "$midas_bak"
  cp -f "$raw20" "$midas"
fi
# Prefer the anki paths with the right face size.
rm -f /persist/boot_anim.raw

systemctl stop quietos-boot-sound >/dev/null 2>&1 || true
systemctl stop vic-bootAnim >/dev/null 2>&1 || true
systemctl stop vic-anim >/dev/null 2>&1 || true

systemctl start vic-bootAnim >/dev/null 2>&1 || true
sleep 0.5

amixer -c 0 cset name='RX3 MIX1 INP1' RX1 >/dev/null 2>&1 || true
amixer -c 0 cset name='SPK DAC Switch' 1 >/dev/null 2>&1 || true
amixer -c 0 cset name='RX3 Digital Volume' 74 >/dev/null 2>&1 || true
/usr/bin/aplay -q "$wav" || true

systemctl stop vic-bootAnim >/dev/null 2>&1 || true
if [ -f "$santek_bak" ]; then
  mv -f "$santek_bak" "$santek"
fi
if [ -f "$midas_bak" ]; then
  mv -f "$midas_bak" "$midas"
fi
sync
mount -o remount,ro / >/dev/null 2>&1 || true

# Give the face stack a moment to take the panel again after lcd_shutdown.
systemctl start vic-anim >/dev/null 2>&1 || true
sleep 1
systemctl is-active --quiet vic-anim || systemctl restart vic-anim >/dev/null 2>&1 || true
exit 0
