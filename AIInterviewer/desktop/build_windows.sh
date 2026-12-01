#!/usr/bin/env bash
# Build releases/AIInterviewer-Windows.zip with AIInterviewer.exe + embeddable CPython.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
DESK="$(cd "$(dirname "$0")" && pwd)"
OUT="$ROOT/releases/AIInterviewer-Windows"
ZIP="$ROOT/releases/AIInterviewer-Windows.zip"
PYVER="3.12.8"
PYURL="https://www.python.org/ftp/python/${PYVER}/python-${PYVER}-embed-amd64.zip"
WORK="$DESK/_build"
rm -rf "$WORK" "$OUT" "$ZIP"
mkdir -p "$WORK" "$OUT/python" "$OUT/app/assets"

echo "==> Compiling AIInterviewer.exe"
x86_64-w64-mingw32-gcc -O2 -s -o "$OUT/AIInterviewer.exe" "$DESK/launcher.c" \
  -mconsole -luser32

echo "==> Downloading Windows embeddable CPython ${PYVER}"
wget -q -O "$WORK/python-embed.zip" "$PYURL"
unzip -q "$WORK/python-embed.zip" -d "$OUT/python"

PTH=$(echo "$OUT"/python/python*._pth)
cat > "$PTH" <<EOF
python312.zip
.
import site
EOF

echo "==> Copying app files"
cp "$DESK/interviewer_app.py" "$OUT/app/interviewer_app.py"
cp "$DESK/assets/interviewer.png" "$OUT/app/assets/interviewer.png"

cat > "$OUT/README.txt" <<'EOF'
Claire — AI Interviewer for Windows
===================================

1. Unzip this folder anywhere (keep the files together).
2. Double-click AIInterviewer.exe
3. Your browser opens Claire's interview room.
4. Paste your OpenAI API key (sk-...) once — it is saved as api_key.txt next to the app.
5. Click Start interview. Hold "Hold to speak" to answer with your mic (or type).

Leave the black console window open while you interview. Close it to quit.

Needs internet for ChatGPT chat, voice (TTS), and Whisper listening.
EOF

# Never ship secrets in the zip.
rm -f "$OUT/api_key.txt" "$OUT/app/api_key.txt"

echo "==> Zipping"
(cd "$ROOT/releases" && zip -qr AIInterviewer-Windows.zip AIInterviewer-Windows)
ls -lh "$OUT/AIInterviewer.exe" "$ZIP"
echo "DONE: $ZIP"
