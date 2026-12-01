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
ROOT_APP="$(cd "$DESK/.." && pwd)"
cp "$ROOT_APP/claire.py" "$OUT/app/claire.py"
cp "$DESK/interviewer_app.py" "$OUT/app/interviewer_app.py"
cp "$ROOT_APP/assets/interviewer.png" "$OUT/app/assets/interviewer.png"
# Also keep assets next to claire.py path resolution (HERE/assets)
cp "$DESK/START.bat" "$OUT/START.bat"

# CRLF line endings matter for cmd.exe
if command -v unix2dos >/dev/null 2>&1; then
  unix2dos -q "$OUT/START.bat" || true
else
  python3 - "$OUT/START.bat" <<'PY'
import pathlib, sys
p = pathlib.Path(sys.argv[1])
p.write_bytes(p.read_text(encoding="utf-8").replace("\r\n", "\n").replace("\n", "\r\n").encode("utf-8"))
PY
fi

cat > "$OUT/README.txt" <<'EOF'
Claire — AI Interviewer for Windows
===================================

IMPORTANT: Unzip the WHOLE folder first. Do not run files from inside the .zip.

1. Unzip AIInterviewer-Windows.zip to Desktop (or anywhere).
2. Open the unzipped folder.
3. Double-click START.bat   (recommended — most reliable)
   or AIInterviewer.exe

If Windows says "Windows protected your PC":
  → click "More info" → "Run anyway"

4. Your browser opens Claire's interview room.
5. Paste your OpenAI API key (sk-...) once — saved as api_key.txt next to the app.
6. Click Start interview. Hold "Hold to speak" (or type).

Leave the black console window open while you interview. Close it to quit.

If nothing opens, check claire_startup.log in this folder.

Needs internet for ChatGPT, voice (TTS), and Whisper listening.
EOF

# Never ship secrets in the zip.
rm -f "$OUT/api_key.txt" "$OUT/app/api_key.txt" "$OUT/claire_startup.log"

echo "==> Zipping"
(cd "$ROOT/releases" && zip -qr AIInterviewer-Windows.zip AIInterviewer-Windows)
ls -lh "$OUT/AIInterviewer.exe" "$ZIP"
echo "DONE: $ZIP"
