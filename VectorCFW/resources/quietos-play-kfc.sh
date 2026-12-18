#!/bin/sh
# Play the KFC clip on the face with sound, then hand the screen back.
# Spoken as "hey vector" then "music". Only one play at a time.
lock=/run/quietos-play-kfc.lock
if ! mkdir "$lock" 2>/dev/null; then
  exit 0
fi
trap 'rmdir "$lock" 2>/dev/null || true' EXIT

raw=/anki/data/quietos/kfc/kfc_anim.raw
raw20=/anki/data/quietos/kfc/kfc_anim_20.raw
wav=/anki/data/quietos/kfc/kfc_sound.wav
[ -f "$raw" ] && [ -f "$wav" ] || exit 0

# Midas / xray hardware uses the 160x80 clip. Everyone else uses 184x96.
face=$raw
hw=0
if [ -r /factory/emr ]; then
  # HW_VER is a little-endian u32 at offset 0x18 in the EMR fields blob.
  hw=$(od -An -t u4 -N 4 -j 24 /factory/emr 2>/dev/null | tr -d ' ')
fi
if [ -n "$hw" ] && [ "$hw" -ge 32 ] 2>/dev/null; then
  [ -f "$raw20" ] && face=$raw20
fi

systemctl stop vic-anim >/dev/null 2>&1 || true
systemctl stop vic-bootAnim >/dev/null 2>&1 || true
systemctl stop quietos-boot-sound >/dev/null 2>&1 || true

bak=
if [ -f /persist/boot_anim.raw ]; then
  bak=/persist/boot_anim.raw.quietos.kfc.bak
  cp -f /persist/boot_anim.raw "$bak"
fi
cp -f "$face" /persist/boot_anim.raw
systemctl start vic-bootAnim >/dev/null 2>&1 || true
sleep 0.3

amixer -c 0 cset name='RX3 MIX1 INP1' RX1 >/dev/null 2>&1 || true
amixer -c 0 cset name='SPK DAC Switch' 1 >/dev/null 2>&1 || true
amixer -c 0 cset name='RX3 Digital Volume' 74 >/dev/null 2>&1 || true
/usr/bin/aplay -q "$wav" || true

systemctl stop vic-bootAnim >/dev/null 2>&1 || true
rm -f /persist/boot_anim.raw
if [ -n "$bak" ] && [ -f "$bak" ]; then
  mv "$bak" /persist/boot_anim.raw
fi
systemctl start vic-anim >/dev/null 2>&1 || true
exit 0
