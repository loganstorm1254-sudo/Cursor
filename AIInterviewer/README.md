# Claire — AI Interviewer (Windows)

Desktop AI interviewer with a **face** and a **voice**, powered by the OpenAI API (ChatGPT + TTS + Whisper).

## What you get

- Portrait of Claire on screen (animated while she speaks)
- Spoken interview questions via OpenAI text-to-speech
- Push-to-talk answers transcribed with Whisper
- ChatGPT-driven follow-ups and wrap-up feedback
- Double-click **Windows `.exe`** pack (embedded Python, no install)

## Quick start (Windows)

1. Download [`releases/AIInterviewer-Windows.zip`](../releases/AIInterviewer-Windows.zip).
2. **Unzip the whole folder** (don’t run files from inside the zip window).
3. Double-click **`START.bat`** (recommended) or `AIInterviewer.exe`.
4. If SmartScreen appears: **More info → Run anyway**.
5. Paste your OpenAI API key (`sk-...`) once — saved locally as `api_key.txt`.
6. Click **Start interview**, then **Hold to speak** (or type).

Leave the console window open while you interview. If it fails, open `claire_startup.log`.

## Run from source (any OS)

```bash
cd AIInterviewer/desktop
OPENAI_API_KEY=sk-... python3 interviewer_app.py
```

Browser opens to `http://127.0.0.1:8765/`.

## Rebuild the Windows zip

```bash
./AIInterviewer/desktop/build_windows.sh
```

Requires `x86_64-w64-mingw32-gcc`, `wget`, `unzip`, and `zip`.

## Privacy

- The API key is stored only on your PC (`api_key.txt` next to the app, or `~/.ai-interviewer/api_key.txt`).
- Audio and chat go to OpenAI over HTTPS. Nothing else is uploaded.
