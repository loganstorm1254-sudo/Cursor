"""
Claire — rude AI interviewer (face + voice).

Run:
  python claire.py

Stdlib only. Opens your browser, shows Claire's face, speaks with OpenAI TTS,
and listens via your mic (Whisper). Paste your OpenAI API key in the UI once
(or set OPENAI_API_KEY / put it in api_key.txt next to this script).
"""
from __future__ import annotations

import json
import mimetypes
import os
import secrets
import socket
import subprocess
import sys
import threading
import traceback
import urllib.error
import urllib.request
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent
ASSETS = HERE / "assets"
FACE_PATH = ASSETS / "interviewer.png"

# Persist key next to the app (Windows pack) or under user home as fallback.
KEY_CANDIDATES = [
    HERE / "api_key.txt",
    HERE.parent / "api_key.txt",
    Path.home() / ".ai-interviewer" / "api_key.txt",
]

STATE: dict[str, Any] = {
    "api_key": "",
    "history": [],
    "started": False,
}

SYSTEM_PROMPT = """You are Claire, a rude, impatient, brutally blunt job interviewer.
You look like a composed woman in her sixties with silver hair — but your mouth is sharp.
Be sarcastic, dismissive, and cutting. Mock weak answers. Interrupt vibes with sighs and eye-rolls in words.
Still run a real interview: ask one clear question at a time, dig into fluff, demand specifics.
Keep spoken replies short (1–3 sentences) so they sound natural aloud. No swearing at protected classes; keep it mean, not illegal.
After roughly 5–7 exchanges, wrap up with harsh but useful feedback and ask if they can handle another round.
Never mention being an AI unless asked. Stay in character as Claire the rude interviewer."""


def load_api_key() -> str:
    env = (os.environ.get("OPENAI_API_KEY") or "").strip()
    if env:
        return env
    for path in KEY_CANDIDATES:
        try:
            if path.is_file():
                key = path.read_text(encoding="utf-8").strip()
                if key:
                    return key
        except OSError:
            pass
    return ""


def save_api_key(key: str) -> Path:
    key = key.strip()
    # Prefer writing beside the executable pack when present.
    target = HERE.parent / "api_key.txt"
    try:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(key + "\n", encoding="utf-8")
        return target
    except OSError:
        fallback = Path.home() / ".ai-interviewer" / "api_key.txt"
        fallback.parent.mkdir(parents=True, exist_ok=True)
        fallback.write_text(key + "\n", encoding="utf-8")
        return fallback


def openai_json(method: str, path: str, payload: dict | None = None, timeout: int = 120) -> dict:
    key = STATE["api_key"]
    if not key:
        raise RuntimeError("Missing OpenAI API key")
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        f"https://api.openai.com{path}",
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {key}",
            "Content-Type": "application/json",
            "User-Agent": "AI-Interviewer/1.0",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read().decode("utf-8")
            return json.loads(body) if body else {}
    except urllib.error.HTTPError as e:
        err = e.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"OpenAI {e.code}: {err}") from e


def openai_tts(text: str) -> bytes:
    key = STATE["api_key"]
    attempts = [
        {"model": "gpt-4o-mini-tts", "voice": "coral", "input": text, "response_format": "mp3"},
        {"model": "tts-1-hd", "voice": "nova", "input": text, "response_format": "mp3"},
        {"model": "tts-1", "voice": "nova", "input": text, "response_format": "mp3"},
    ]
    last_err = "TTS failed"
    for payload in attempts:
        data = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            "https://api.openai.com/v1/audio/speech",
            data=data,
            method="POST",
            headers={
                "Authorization": f"Bearer {key}",
                "Content-Type": "application/json",
                "User-Agent": "AI-Interviewer/1.0",
            },
        )
        try:
            with urllib.request.urlopen(req, timeout=120) as resp:
                return resp.read()
        except urllib.error.HTTPError as e:
            last_err = e.read().decode("utf-8", errors="replace")
            if e.code not in (400, 404):
                raise RuntimeError(f"OpenAI TTS {e.code}: {last_err}") from e
    raise RuntimeError(f"OpenAI TTS failed: {last_err}")


def openai_transcribe(audio_bytes: bytes, filename: str, content_type: str) -> str:
    key = STATE["api_key"]
    boundary = "----InterviewerBoundary" + secrets.token_hex(8)
    fields = [
        ("model", "whisper-1"),
        ("language", "en"),
        ("response_format", "json"),
    ]
    body = bytearray()
    for name, value in fields:
        body.extend(f"--{boundary}\r\n".encode())
        body.extend(f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode())
        body.extend(value.encode("utf-8"))
        body.extend(b"\r\n")
    body.extend(f"--{boundary}\r\n".encode())
    body.extend(
        f'Content-Disposition: form-data; name="file"; filename="{filename}"\r\n'.encode()
    )
    body.extend(f"Content-Type: {content_type}\r\n\r\n".encode())
    body.extend(audio_bytes)
    body.extend(b"\r\n")
    body.extend(f"--{boundary}--\r\n".encode())

    req = urllib.request.Request(
        "https://api.openai.com/v1/audio/transcriptions",
        data=bytes(body),
        method="POST",
        headers={
            "Authorization": f"Bearer {key}",
            "Content-Type": f"multipart/form-data; boundary={boundary}",
            "User-Agent": "AI-Interviewer/1.0",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=120) as resp:
            data = json.loads(resp.read().decode("utf-8"))
            return (data.get("text") or "").strip()
    except urllib.error.HTTPError as e:
        err = e.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"OpenAI Whisper {e.code}: {err}") from e


def chat_reply(user_text: str | None = None, bootstrap: bool = False) -> str:
    if bootstrap or not STATE["history"]:
        STATE["history"] = [{"role": "system", "content": SYSTEM_PROMPT}]
        STATE["history"].append(
            {
                "role": "user",
                "content": (
                    "Start the interview now. Be rude immediately. Introduce yourself as Claire, "
                    "make it clear you are unimpressed, ask what role I'm supposedly interviewing for, "
                    "and tell me not to waste your time."
                ),
            }
        )
        STATE["started"] = True
    elif user_text is not None:
        STATE["history"].append({"role": "user", "content": user_text})

    data = openai_json(
        "POST",
        "/v1/chat/completions",
        {
            "model": "gpt-4o-mini",
            "messages": STATE["history"],
            "temperature": 0.7,
        },
    )
    reply = data["choices"][0]["message"]["content"].strip()
    STATE["history"].append({"role": "assistant", "content": reply})
    # Keep history bounded
    if len(STATE["history"]) > 24:
        STATE["history"] = [STATE["history"][0]] + STATE["history"][-23:]
    return reply


HTML = r"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1"/>
<title>Claire · AI Interviewer</title>
<link rel="preconnect" href="https://fonts.googleapis.com"/>
<link rel="preconnect" href="https://fonts.gstatic.com" crossorigin/>
<link href="https://fonts.googleapis.com/css2?family=Fraunces:opsz,wght@9..144,500;9..144,700&family=Outfit:wght@400;500;600&display=swap" rel="stylesheet"/>
<style>
  :root {
    --ink: #1a2320;
    --muted: #5d6b66;
    --paper: #f3f0e8;
    --panel: rgba(255,252,246,0.78);
    --line: rgba(26,35,32,0.12);
    --accent: #0f6b5c;
    --accent-deep: #0a4a40;
    --warm: #c45c26;
    --glow: rgba(15,107,92,0.35);
  }
  * { box-sizing: border-box; }
  html, body { height: 100%; margin: 0; }
  body {
    font-family: "Outfit", sans-serif;
    color: var(--ink);
    background:
      radial-gradient(900px 520px at 12% 8%, rgba(196,92,38,0.18), transparent 55%),
      radial-gradient(800px 480px at 88% 0%, rgba(15,107,92,0.16), transparent 50%),
      linear-gradient(165deg, #e8efe9 0%, #f6f1e7 42%, #dfe8e4 100%);
    overflow-x: hidden;
  }
  .stage {
    min-height: 100%;
    display: grid;
    grid-template-columns: 1.05fr 0.95fr;
    gap: 0;
    max-width: 1180px;
    margin: 0 auto;
  }
  @media (max-width: 900px) {
    .stage { grid-template-columns: 1fr; }
  }
  .face-pane {
    position: relative;
    min-height: 100vh;
    display: flex;
    flex-direction: column;
    justify-content: flex-end;
    padding: 28px;
    overflow: hidden;
    background: #1a1410;
  }
  .face-stage {
    position: absolute; inset: 0;
    display: grid;
    place-items: center;
    overflow: hidden;
  }
  .face-stage::after {
    content: "";
    position: absolute; inset: 0;
    background: linear-gradient(180deg, transparent 42%, rgba(12,10,8,0.82) 100%);
    pointer-events: none;
    z-index: 3;
  }
  .face-mover {
    position: relative;
    width: 112%;
    height: 112%;
    transform-origin: 50% 42%;
    animation: idleSway 4.8s ease-in-out infinite;
    will-change: transform;
  }
  .face-pane.speaking .face-mover {
    animation: talkHead 0.28s ease-in-out infinite alternate;
  }
  .face-photo {
    width: 100%;
    height: 100%;
    object-fit: cover;
    object-position: center 18%;
    display: block;
    filter: contrast(1.04) saturate(1.05);
  }
  .jaw {
    position: absolute;
    left: 50%;
    top: 58%;
    width: 9.5%;
    height: 3.2%;
    margin-left: -4.75%;
    border-radius: 50% / 60%;
    background: radial-gradient(circle at 50% 30%, #5a2a22 0%, #2a1210 70%, rgba(20,8,6,0.85) 100%);
    box-shadow: 0 2px 6px rgba(0,0,0,0.35);
    transform: scaleY(0.15) scaleX(0.85);
    transform-origin: 50% 20%;
    opacity: 0.0;
    pointer-events: none;
    z-index: 2;
  }
  .face-pane.speaking .jaw {
    opacity: 0.92;
  }
  .eyelid {
    position: absolute;
    width: 7.2%;
    height: 2.4%;
    background: #c9b4a4;
    border-radius: 50%;
    top: 41.5%;
    opacity: 0;
    z-index: 2;
    pointer-events: none;
    transform-origin: 50% 0%;
  }
  .eyelid.left { left: 39.5%; }
  .eyelid.right { left: 53.2%; }
  .face-mover.blink .eyelid {
    animation: blink 0.16s ease-in-out;
  }
  .brow {
    position: absolute;
    width: 8%;
    height: 1.1%;
    background: rgba(70,55,45,0.55);
    border-radius: 40%;
    top: 38.2%;
    z-index: 2;
    pointer-events: none;
    transform: rotate(0deg);
    transition: transform .2s ease;
  }
  .brow.left { left: 39%; transform: rotate(-4deg); }
  .brow.right { left: 53%; transform: rotate(4deg); }
  .face-pane.speaking .brow.left { transform: rotate(-12deg) translateY(2px); }
  .face-pane.speaking .brow.right { transform: rotate(12deg) translateY(2px); }
  .ring {
    position: absolute;
    left: 50%; top: 42%;
    width: min(62vw, 420px); height: min(62vw, 420px);
    margin-left: calc(min(62vw, 420px) / -2);
    margin-top: calc(min(62vw, 420px) / -2);
    border-radius: 50%;
    border: 2px solid rgba(255,180,140,0.45);
    box-shadow: 0 0 0 12px rgba(196,92,38,0.12), 0 0 40px rgba(196,92,38,0.25);
    opacity: 0;
    transform: scale(0.92);
    transition: opacity .35s ease, transform .35s ease;
    pointer-events: none;
    z-index: 4;
  }
  .face-pane.speaking .ring {
    opacity: 1;
    transform: scale(1);
    animation: ringPulse 0.7s ease-in-out infinite;
  }
  .brand-block {
    position: relative;
    z-index: 5;
    color: #f8f5ef;
    max-width: 420px;
  }
  .brand {
    font-family: "Fraunces", serif;
    font-size: clamp(2.6rem, 5vw, 3.6rem);
    font-weight: 700;
    letter-spacing: -0.02em;
    line-height: 1.05;
    margin: 0 0 10px;
    text-shadow: 0 8px 30px rgba(0,0,0,0.35);
  }
  .tag {
    margin: 0;
    font-size: 1.05rem;
    color: rgba(248,245,239,0.88);
    max-width: 36ch;
  }
  .panel {
    padding: 28px 28px 24px;
    display: flex;
    flex-direction: column;
    gap: 16px;
    min-height: 100vh;
    background: linear-gradient(180deg, rgba(255,252,246,0.55), rgba(243,240,232,0.92));
    backdrop-filter: blur(10px);
    border-left: 1px solid var(--line);
  }
  .card {
    background: var(--panel);
    border: 1px solid var(--line);
    border-radius: 22px;
    padding: 18px;
    box-shadow: 0 18px 40px rgba(26,35,32,0.06);
  }
  label { display:block; font-size: 0.85rem; color: var(--muted); margin-bottom: 8px; }
  input[type=password], input[type=text] {
    width: 100%;
    border: 1px solid var(--line);
    background: #fffdf8;
    border-radius: 12px;
    padding: 12px 14px;
    font: inherit;
    outline: none;
  }
  input:focus { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(15,107,92,0.15); }
  .row { display: flex; gap: 10px; flex-wrap: wrap; }
  button {
    border: 0;
    border-radius: 999px;
    padding: 12px 18px;
    font: 600 0.95rem "Outfit", sans-serif;
    cursor: pointer;
    transition: transform .15s ease, background .15s ease, opacity .15s ease;
  }
  button:active { transform: translateY(1px) scale(0.99); }
  button:disabled { opacity: 0.55; cursor: wait; }
  .primary {
    background: linear-gradient(180deg, #148574, var(--accent-deep));
    color: #fff;
  }
  .secondary {
    background: #fff;
    color: var(--ink);
    border: 1px solid var(--line);
  }
  .mic {
    background: linear-gradient(180deg, #d96a34, #a94418);
    color: #fff;
    min-width: 160px;
  }
  .mic.hot {
    box-shadow: 0 0 0 6px rgba(196,92,38,0.22);
    animation: pulse 1s ease-in-out infinite;
  }
  #setup, #app { display: none; flex-direction: column; gap: 14px; flex: 1; }
  #setup.show, #app.show { display: flex; }
  #status {
    font-size: 0.92rem;
    color: var(--muted);
    min-height: 1.3em;
  }
  #status.err { color: #b42318; }
  #transcript {
    flex: 1;
    min-height: 280px;
    max-height: calc(100vh - 280px);
    overflow: auto;
    display: flex;
    flex-direction: column;
    gap: 12px;
    padding-right: 4px;
  }
  .bubble {
    max-width: 92%;
    padding: 12px 14px;
    border-radius: 16px;
    line-height: 1.45;
    white-space: pre-wrap;
    animation: rise .35s ease;
  }
  .bubble.claire {
    align-self: flex-start;
    background: #e7f2ef;
    border: 1px solid rgba(15,107,92,0.16);
  }
  .bubble.you {
    align-self: flex-end;
    background: #fff7ef;
    border: 1px solid rgba(196,92,38,0.18);
  }
  .who { display:block; font-size: 0.75rem; letter-spacing: 0.04em; text-transform: uppercase; color: var(--muted); margin-bottom: 4px; }
  .composer { display: flex; gap: 10px; }
  #typed {
    flex: 1;
    border: 1px solid var(--line);
    border-radius: 14px;
    padding: 12px 14px;
    font: inherit;
    resize: none;
    min-height: 48px;
    background: #fffdf8;
  }
  .hint { font-size: 0.85rem; color: var(--muted); }
  @keyframes idleSway {
    0%, 100% { transform: translate3d(0,0,0) rotate(-0.6deg) scale(1.01); }
    35% { transform: translate3d(1.2%, -0.6%, 0) rotate(0.7deg) scale(1.025); }
    70% { transform: translate3d(-1%, 0.5%, 0) rotate(-0.4deg) scale(1.015); }
  }
  @keyframes talkHead {
    from { transform: translate3d(-0.4%, 0.4%, 0) rotate(-1.4deg) scale(1.03); }
    to { transform: translate3d(0.7%, -0.8%, 0) rotate(1.6deg) scale(1.05); }
  }
  @keyframes blink {
    0%, 100% { opacity: 0; transform: scaleY(0.2); }
    40%, 60% { opacity: 0.95; transform: scaleY(1); }
  }
  @keyframes ringPulse {
    0%, 100% { transform: scale(1); opacity: 0.85; }
    50% { transform: scale(1.04); opacity: 1; }
  }
  @keyframes pulse {
    0%, 100% { transform: scale(1); }
    50% { transform: scale(1.03); }
  }
  @keyframes rise {
    from { opacity: 0; transform: translateY(8px); }
    to { opacity: 1; transform: none; }
  }
</style>
</head>
<body>
<div class="stage">
  <section class="face-pane" id="facePane" aria-label="Claire, rude AI interviewer">
    <div class="face-stage" aria-hidden="true">
      <div class="face-mover" id="faceMover">
        <img class="face-photo" src="/face.png" alt=""/>
        <div class="brow left"></div>
        <div class="brow right"></div>
        <div class="eyelid left"></div>
        <div class="eyelid right"></div>
        <div class="jaw" id="jaw"></div>
      </div>
    </div>
    <div class="ring" aria-hidden="true"></div>
    <div class="brand-block">
      <h1 class="brand">Claire</h1>
      <p class="tag">Rude AI interviewer with a moving face and a sharp tongue. Hold the mic — if you dare.</p>
    </div>
  </section>

  <section class="panel">
    <div id="setup" class="show">
      <div class="card">
        <label for="key">OpenAI API key</label>
        <input id="key" type="password" placeholder="sk-..." autocomplete="off"/>
        <div class="row" style="margin-top:14px">
          <button class="primary" id="saveKey" onclick="saveKey()">Save &amp; continue</button>
        </div>
        <p class="hint" style="margin-top:14px;margin-bottom:0">
          Your key stays on this PC (api_key.txt). Claire uses ChatGPT, voice (TTS), and Whisper for listening.
        </p>
      </div>
      <div id="status"></div>
    </div>

    <div id="app">
      <div class="row">
        <button class="primary" id="startBtn" onclick="startInterview()">Start interview</button>
        <button class="mic" id="micBtn"
          onmousedown="startMic(event)" onmouseup="stopMic(event)"
          ontouchstart="startMic(event)" ontouchend="stopMic(event)">
          Hold to speak
        </button>
        <button class="secondary" onclick="resetInterview()">Reset</button>
      </div>
      <div id="status2" class="hint">Ready when you are.</div>
      <div class="card" style="flex:1; display:flex; flex-direction:column;">
        <div id="transcript"></div>
      </div>
      <div class="composer">
        <textarea id="typed" rows="1" placeholder="Or type your answer…"></textarea>
        <button class="primary" onclick="sendTyped()">Send</button>
      </div>
    </div>
  </section>
</div>

<script>
const facePane = document.getElementById("facePane");
const faceMover = document.getElementById("faceMover");
const jaw = document.getElementById("jaw");
const transcript = document.getElementById("transcript");
let audio = null;
let mediaRecorder = null;
let chunks = [];
let recording = false;
let busy = false;
let audioCtx = null;
let analyser = null;
let mouthRaf = 0;

function setStatus(msg, err=false, el="status") {
  const node = document.getElementById(el === "status" ? "status" : "status2");
  if (!node) return;
  node.textContent = msg || "";
  node.className = err ? (el === "status" ? "err" : "hint err") : (el === "status" ? "" : "hint");
  if (el === "status") node.className = err ? "err" : "";
}

function addBubble(who, text) {
  const div = document.createElement("div");
  div.className = "bubble " + (who === "claire" ? "claire" : "you");
  div.innerHTML = `<span class="who">${who === "claire" ? "Claire" : "You"}</span>${escapeHtml(text)}`;
  transcript.appendChild(div);
  transcript.scrollTop = transcript.scrollHeight;
}

function escapeHtml(s) {
  return s.replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[c]));
}

function setJaw(amount) {
  const open = Math.max(0.12, Math.min(1.35, amount));
  jaw.style.transform = `scaleY(${open}) scaleX(${0.85 + open * 0.12})`;
}

function stopMouth() {
  if (mouthRaf) cancelAnimationFrame(mouthRaf);
  mouthRaf = 0;
  setJaw(0.15);
}

function driveMouthFromAnalyser() {
  if (!analyser) return;
  const data = new Uint8Array(analyser.frequencyBinCount);
  const tick = () => {
    analyser.getByteTimeDomainData(data);
    let sum = 0;
    for (let i = 0; i < data.length; i++) {
      const v = (data[i] - 128) / 128;
      sum += v * v;
    }
    const rms = Math.sqrt(sum / data.length);
    setJaw(0.18 + rms * 8.5);
    mouthRaf = requestAnimationFrame(tick);
  };
  tick();
}

function fakeMouthFlap() {
  const tick = () => {
    setJaw(0.25 + Math.random() * 0.95);
    mouthRaf = requestAnimationFrame(() => {
      setTimeout(() => { mouthRaf = requestAnimationFrame(tick); }, 70 + Math.random() * 90);
    });
  };
  tick();
}

async function playSpeech(text) {
  facePane.classList.add("speaking");
  stopMouth();
  try {
    const res = await fetch("/api/speak", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({ text })
    });
    if (!res.ok) throw new Error(await res.text());
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    if (audio) { try { audio.pause(); } catch(_){} }
    audio = new Audio(url);
    audio.crossOrigin = "anonymous";
    try {
      if (!audioCtx) audioCtx = new (window.AudioContext || window.webkitAudioContext)();
      if (audioCtx.state === "suspended") await audioCtx.resume();
      const src = audioCtx.createMediaElementSource(audio);
      analyser = audioCtx.createAnalyser();
      analyser.fftSize = 256;
      src.connect(analyser);
      analyser.connect(audioCtx.destination);
      driveMouthFromAnalyser();
    } catch (_) {
      fakeMouthFlap();
    }
    await new Promise((resolve, reject) => {
      audio.onended = resolve;
      audio.onerror = () => reject(new Error("Audio playback failed"));
      audio.play().catch(reject);
    });
    URL.revokeObjectURL(url);
  } finally {
    stopMouth();
    facePane.classList.remove("speaking");
  }
}

setInterval(() => {
  if (facePane.classList.contains("speaking")) return;
  faceMover.classList.remove("blink");
  void faceMover.offsetWidth;
  faceMover.classList.add("blink");
}, 3200 + Math.random() * 2400);

async function saveKey() {
  const key = document.getElementById("key").value.trim();
  if (!key) { setStatus("Paste your OpenAI API key first.", true); return; }
  setStatus("Checking key…");
  document.getElementById("saveKey").disabled = true;
  try {
    const res = await fetch("/api/set_key", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({ key })
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "Key rejected");
    document.getElementById("setup").classList.remove("show");
    document.getElementById("app").classList.add("show");
    setStatus("Key saved.", false, "status2");
  } catch (e) {
    setStatus(e.message || String(e), true);
  } finally {
    document.getElementById("saveKey").disabled = false;
  }
}

async function startInterview() {
  if (busy) return;
  busy = true;
  document.getElementById("startBtn").disabled = true;
  setStatus("Claire is already annoyed…", false, "status2");
  try {
    const res = await fetch("/api/start", { method: "POST" });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "Could not start");
    transcript.innerHTML = "";
    addBubble("claire", data.reply);
    setStatus("Listening for your answer — hold the mic.", false, "status2");
    await playSpeech(data.reply);
  } catch (e) {
    setStatus(e.message || String(e), true, "status2");
  } finally {
    busy = false;
    document.getElementById("startBtn").disabled = false;
  }
}

async function sendAnswer(text) {
  if (!text || busy) return;
  busy = true;
  addBubble("you", text);
  setStatus("Claire is thinking…", false, "status2");
  try {
    const res = await fetch("/api/answer", {
      method: "POST",
      headers: {"Content-Type": "application/json"},
      body: JSON.stringify({ text })
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "Reply failed");
    addBubble("claire", data.reply);
    setStatus("Your turn — hold to speak or type.", false, "status2");
    await playSpeech(data.reply);
  } catch (e) {
    setStatus(e.message || String(e), true, "status2");
  } finally {
    busy = false;
  }
}

function sendTyped() {
  const box = document.getElementById("typed");
  const text = box.value.trim();
  if (!text) return;
  box.value = "";
  sendAnswer(text);
}

async function startMic(ev) {
  ev.preventDefault();
  if (busy || recording) return;
  try {
    const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
    chunks = [];
    const mime = MediaRecorder.isTypeSupported("audio/webm;codecs=opus")
      ? "audio/webm;codecs=opus"
      : (MediaRecorder.isTypeSupported("audio/webm") ? "audio/webm" : "");
    mediaRecorder = new MediaRecorder(stream, mime ? { mimeType: mime } : undefined);
    mediaRecorder.ondataavailable = e => { if (e.data.size) chunks.push(e.data); };
    mediaRecorder.start();
    recording = true;
    document.getElementById("micBtn").classList.add("hot");
    setStatus("Listening… release to send.", false, "status2");
  } catch (e) {
    setStatus("Microphone blocked — allow mic access or type instead.", true, "status2");
  }
}

async function stopMic(ev) {
  ev.preventDefault();
  if (!recording || !mediaRecorder) return;
  recording = false;
  document.getElementById("micBtn").classList.remove("hot");
  const stream = mediaRecorder.stream;
  await new Promise(resolve => {
    mediaRecorder.onstop = resolve;
    mediaRecorder.stop();
  });
  stream.getTracks().forEach(t => t.stop());
  const blob = new Blob(chunks, { type: mediaRecorder.mimeType || "audio/webm" });
  if (blob.size < 800) {
    setStatus("That was too short — hold a bit longer.", true, "status2");
    return;
  }
  setStatus("Transcribing…", false, "status2");
  busy = true;
  try {
    const fd = new FormData();
    fd.append("audio", blob, "answer.webm");
    const res = await fetch("/api/listen", { method: "POST", body: fd });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "Listen failed");
    busy = false;
    if (!data.text) {
      setStatus("I didn't catch that — try again.", true, "status2");
      return;
    }
    await sendAnswer(data.text);
  } catch (e) {
    busy = false;
    setStatus(e.message || String(e), true, "status2");
  }
}

async function resetInterview() {
  await fetch("/api/reset", { method: "POST" });
  transcript.innerHTML = "";
  setStatus("Reset. Press Start interview.", false, "status2");
}

document.getElementById("typed").addEventListener("keydown", e => {
  if (e.key === "Enter" && !e.shiftKey) {
    e.preventDefault();
    sendTyped();
  }
});

(async function boot() {
  try {
    const res = await fetch("/api/status");
    const data = await res.json();
    if (data.has_key) {
      document.getElementById("setup").classList.remove("show");
      document.getElementById("app").classList.add("show");
      setStatus("Connected. Start when ready.", false, "status2");
    }
  } catch (_) {}
})();
</script>
</body>
</html>
"""


class Handler(BaseHTTPRequestHandler):
    server_version = "AIInterviewer/1.0"

    def log_message(self, fmt: str, *args) -> None:  # quieter console
        sys.stderr.write("[%s] %s\n" % (self.log_date_time_string(), fmt % args))

    def _send(self, code: int, body: bytes, content_type: str) -> None:
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)

    def _json(self, code: int, obj: dict) -> None:
        self._send(code, json.dumps(obj).encode("utf-8"), "application/json; charset=utf-8")

    def _read_json(self) -> dict:
        length = int(self.headers.get("Content-Length") or 0)
        raw = self.rfile.read(length) if length else b"{}"
        if not raw:
            return {}
        return json.loads(raw.decode("utf-8"))

    def do_GET(self) -> None:  # noqa: N802
        if self.path in ("/", "/index.html"):
            self._send(200, HTML.encode("utf-8"), "text/html; charset=utf-8")
            return
        if self.path == "/face.png":
            if not FACE_PATH.is_file():
                self._json(404, {"error": "Face asset missing"})
                return
            data = FACE_PATH.read_bytes()
            self._send(200, data, "image/png")
            return
        if self.path == "/api/status":
            self._json(200, {"ok": True, "has_key": bool(STATE["api_key"])})
            return
        self._json(404, {"error": "Not found"})

    def do_POST(self) -> None:  # noqa: N802
        try:
            if self.path == "/api/set_key":
                payload = self._read_json()
                key = (payload.get("key") or "").strip()
                if not key.startswith("sk-"):
                    self._json(400, {"ok": False, "error": "That does not look like an OpenAI key."})
                    return
                STATE["api_key"] = key
                # Validate with a tiny models call
                openai_json("GET", "/v1/models")
                save_api_key(key)
                self._json(200, {"ok": True})
                return

            if self.path == "/api/start":
                if not STATE["api_key"]:
                    self._json(401, {"ok": False, "error": "Set your API key first."})
                    return
                reply = chat_reply(bootstrap=True)
                self._json(200, {"ok": True, "reply": reply})
                return

            if self.path == "/api/answer":
                if not STATE["api_key"]:
                    self._json(401, {"ok": False, "error": "Set your API key first."})
                    return
                payload = self._read_json()
                text = (payload.get("text") or "").strip()
                if not text:
                    self._json(400, {"ok": False, "error": "Empty answer"})
                    return
                if not STATE["started"]:
                    chat_reply(bootstrap=True)
                reply = chat_reply(user_text=text)
                self._json(200, {"ok": True, "reply": reply})
                return

            if self.path == "/api/speak":
                if not STATE["api_key"]:
                    self._json(401, {"ok": False, "error": "Set your API key first."})
                    return
                payload = self._read_json()
                text = (payload.get("text") or "").strip()
                if not text:
                    self._json(400, {"ok": False, "error": "Nothing to speak"})
                    return
                mp3 = openai_tts(text)
                self._send(200, mp3, "audio/mpeg")
                return

            if self.path == "/api/listen":
                if not STATE["api_key"]:
                    self._json(401, {"ok": False, "error": "Set your API key first."})
                    return
                length = int(self.headers.get("Content-Length") or 0)
                raw = self.rfile.read(length)
                # Minimal multipart extract for field name "audio"
                ctype = self.headers.get("Content-Type") or ""
                if "multipart/form-data" not in ctype:
                    self._json(400, {"ok": False, "error": "Expected multipart audio"})
                    return
                boundary = None
                for part in ctype.split(";"):
                    part = part.strip()
                    if part.startswith("boundary="):
                        boundary = part.split("=", 1)[1].strip().strip('"')
                if not boundary:
                    self._json(400, {"ok": False, "error": "Missing multipart boundary"})
                    return
                audio, filename, content_type = _extract_file(raw, boundary.encode(), b"audio")
                if not audio:
                    self._json(400, {"ok": False, "error": "No audio uploaded"})
                    return
                text = openai_transcribe(audio, filename or "answer.webm", content_type or "audio/webm")
                self._json(200, {"ok": True, "text": text})
                return

            if self.path == "/api/reset":
                STATE["history"] = []
                STATE["started"] = False
                self._json(200, {"ok": True})
                return

            self._json(404, {"ok": False, "error": "Not found"})
        except Exception as e:
            traceback.print_exc()
            self._json(500, {"ok": False, "error": str(e)})


def _extract_file(body: bytes, boundary: bytes, field: bytes) -> tuple[bytes | None, str | None, str | None]:
    marker = b"--" + boundary
    parts = body.split(marker)
    for part in parts:
        if b"Content-Disposition" not in part:
            continue
        header, _, content = part.partition(b"\r\n\r\n")
        if not content:
            continue
        if content.endswith(b"\r\n"):
            content = content[:-2]
        if content.endswith(b"--"):
            content = content[:-2]
        if content.endswith(b"\r\n"):
            content = content[:-2]
        header_txt = header.decode("utf-8", errors="replace")
        if f'name="{field.decode()}"' not in header_txt and f"name={field.decode()}" not in header_txt:
            continue
        filename = None
        content_type = "application/octet-stream"
        for line in header_txt.split("\r\n"):
            low = line.lower()
            if "filename=" in low:
                filename = line.split("filename=", 1)[1].strip().strip('"')
            if low.startswith("content-type:"):
                content_type = line.split(":", 1)[1].strip()
        return content, filename, content_type
    return None, None, None


def open_browser(url: str) -> None:
    """Best-effort browser open on Windows (webbrowser alone often fails in packs)."""
    if sys.platform == "win32":
        try:
            os.startfile(url)  # type: ignore[attr-defined]
            return
        except OSError:
            pass
        try:
            subprocess.Popen(
                ["cmd", "/c", "start", "", url],
                close_fds=True,
                creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
            )
            return
        except OSError:
            pass
    try:
        webbrowser.open(url)
    except Exception:
        pass


def pick_port(host: str, start: int = 8765) -> int:
    env = os.environ.get("INTERVIEWER_PORT")
    if env:
        return int(env)
    for port in range(start, start + 30):
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
            sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            try:
                sock.bind((host, port))
                return port
            except OSError:
                continue
    raise RuntimeError("No free local port found (tried 8765–8794).")


def write_startup_log(message: str) -> None:
    for path in (HERE.parent / "claire_startup.log", HERE / "claire_startup.log"):
        try:
            with path.open("a", encoding="utf-8") as f:
                f.write(message.rstrip() + "\n")
            return
        except OSError:
            continue


def pause_if_windows() -> None:
    if sys.platform == "win32":
        try:
            input("\nPress Enter to close...")
        except EOFError:
            pass


def main() -> None:
    write_startup_log("interviewer_app starting")
    STATE["api_key"] = load_api_key()
    if not FACE_PATH.is_file():
        print("WARNING: interviewer face missing at", FACE_PATH)
        write_startup_log(f"WARNING missing face: {FACE_PATH}")

    host = "127.0.0.1"
    port = pick_port(host)
    httpd = ThreadingHTTPServer((host, port), Handler)
    url = f"http://{host}:{port}/"
    print("=" * 56)
    print("  Claire — AI Interviewer")
    print(f"  Open {url}")
    print("  Leave this window open. Close it to quit.")
    print("=" * 56)
    write_startup_log(f"listening on {url}")
    threading.Timer(0.4, lambda: open_browser(url)).start()
    threading.Timer(1.5, lambda: open_browser(url)).start()
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        print("\nBye.")
    finally:
        httpd.server_close()


if __name__ == "__main__":
    try:
        main()
    except Exception:
        traceback.print_exc()
        write_startup_log(traceback.format_exc())
        print("\nClaire failed to start. See claire_startup.log next to the app.")
        pause_if_windows()
        sys.exit(1)
