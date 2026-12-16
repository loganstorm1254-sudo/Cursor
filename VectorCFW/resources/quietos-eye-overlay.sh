#!/bin/sh
# Put the orange swirl on Vector's eyes before vic-anim draws the face.
SRC=/anki/data/assets/cozmo_resources/assets/faceOverlays/quietos-eyes.jpg
INI=/data/data/com.anki.victor/cache/consoleVarsAnim.ini

mkdir -p /data/data /data/data/com.anki.victor/cache
cp -f "$SRC" /data/data/customFaceOverlay.jpg

touch "$INI"
tmp=/tmp/quietos-consoleVarsAnim.ini
grep -v -E '^(kProcFace_CustomEyes|kProcFace_FlavorOfGay|kProcFace_CustomEyeOpacity)[[:space:]]*=' "$INI" > "$tmp" || true
cat >> "$tmp" << 'EOF'
kProcFace_CustomEyes=1
kProcFace_FlavorOfGay=8
kProcFace_CustomEyeOpacity=1
EOF
mv "$tmp" "$INI"
exit 0
