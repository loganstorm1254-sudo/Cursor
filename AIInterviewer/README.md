# Claire — rude AI interviewer

Python script. Face + voice. Uses your OpenAI API key.

## Run

```bash
cd AIInterviewer
python claire.py
```

That’s it. Your browser opens. Paste an OpenAI key (`sk-...`) once, then **Start interview**.

Optional:

```bash
# instead of pasting in the UI
export OPENAI_API_KEY=sk-...
python claire.py
```

Or put the key in `api_key.txt` next to `claire.py`.

Needs **Python 3.9+** and internet. No pip packages.

## What you get

- Claire’s face on screen (moves while she talks)
- Rude / blunt interview questions via ChatGPT
- Spoken voice (OpenAI TTS)
- Hold-to-speak answers (Whisper) or type

## Windows zip (optional)

If you still want the double-click pack: [`../releases/AIInterviewer-Windows.zip`](../releases/AIInterviewer-Windows.zip) → unzip → **`START.bat`**.
