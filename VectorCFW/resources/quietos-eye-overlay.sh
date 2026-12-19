#!/bin/sh
# Turn custom eye pictures off. /data keeps the old swirl across an OTA.
INI=/data/data/com.anki.victor/cache/consoleVarsAnim.ini

rm -f /data/data/customFaceOverlay.jpg
mkdir -p /data/data/com.anki.victor/cache
touch "$INI"
tmp=/tmp/quietos-consoleVarsAnim.ini
grep -v -E '^(kProcFace_CustomEyes|kProcFace_FlavorOfGay|kProcFace_CustomEyeOpacity)[[:space:]]*=' "$INI" > "$tmp" || true
printf '%s\n' 'kProcFace_CustomEyes=0' >> "$tmp"
mv "$tmp" "$INI"
exit 0
