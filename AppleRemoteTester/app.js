const APPLE_VENDOR = 0x05ac;

/** Known Apple Remote / Siri Remote product IDs (best-effort). */
const APPLE_REMOTE_PIDS = new Set([
  0x8240, 0x8241, 0x8242, 0x8243, 0x8260, 0x8261, 0x8262,
  0x0267, 0x0269, 0x026b, 0x026c, 0x026d, 0x026e,
]);

const BUTTONS = {
  menu: { label: "Menu", freq: 392, wave: "triangle" },
  up: { label: "Up", freq: 523.25, wave: "sine" },
  down: { label: "Down", freq: 349.23, wave: "sine" },
  left: { label: "Left", freq: 440, wave: "sine" },
  right: { label: "Right", freq: 493.88, wave: "sine" },
  select: { label: "Select", freq: 659.25, wave: "square" },
  play: { label: "Play / Pause", freq: 587.33, wave: "triangle" },
  siri: { label: "Siri / Mic", freq: 783.99, wave: "sawtooth" },
  volUp: { label: "Volume Up", freq: 698.46, wave: "sine" },
  volDown: { label: "Volume Down", freq: 311.13, wave: "sine" },
  home: { label: "TV / Home", freq: 880, wave: "triangle" },
  unknown: { label: "Unknown", freq: 220, wave: "square" },
};

/** Keyboard / media-key fallback when the OS already owns the HID device. */
const KEY_MAP = {
  ArrowUp: "up",
  ArrowDown: "down",
  ArrowLeft: "left",
  ArrowRight: "right",
  Enter: "select",
  NumpadEnter: "select",
  " ": "select",
  Escape: "menu",
  Backspace: "menu",
  Home: "home",
  MediaPlayPause: "play",
  MediaTrackNext: "play",
  MediaTrackPrevious: "play",
  AudioVolumeUp: "volUp",
  AudioVolumeDown: "volDown",
  VolumeUp: "volUp",
  VolumeDown: "volDown",
  F4: "siri",
  ContextMenu: "siri",
};

/** Consumer Control usage IDs commonly emitted by Apple remotes. */
const CONSUMER_USAGE = {
  0x30: "up",
  0x31: "down",
  0x32: "right",
  0x33: "left",
  0x41: "select",
  0x40: "menu",
  0xcd: "play",
  0xb0: "play",
  0xb1: "play",
  0xb3: "play",
  0xb4: "play",
  0xe9: "volUp",
  0xea: "volDown",
  0x223: "home",
  0x224: "home",
  0x221: "menu",
  0x18a: "siri",
};

const connectBtn = document.getElementById("connectBtn");
const listenBtn = document.getElementById("listenBtn");
const muteBtn = document.getElementById("muteBtn");
const statusEl = document.getElementById("status");
const lastPressEl = document.getElementById("lastPress");
const logEl = document.getElementById("log");
const clearLogBtn = document.getElementById("clearLog");
const remoteEl = document.getElementById("remote");

let audioCtx = null;
let muted = false;
let listenKeys = true;
let hidDevice = null;
const lastFire = new Map();

function setStatus(text) {
  statusEl.textContent = text;
}

function ensureAudio() {
  if (!audioCtx) {
    audioCtx = new (window.AudioContext || window.webkitAudioContext)();
  }
  if (audioCtx.state === "suspended") {
    audioCtx.resume();
  }
  return audioCtx;
}

function playTone(buttonId) {
  if (muted) return;
  const meta = BUTTONS[buttonId] || BUTTONS.unknown;
  const ctx = ensureAudio();
  const now = ctx.currentTime;

  const osc = ctx.createOscillator();
  const gain = ctx.createGain();
  const filter = ctx.createBiquadFilter();

  osc.type = meta.wave;
  osc.frequency.setValueAtTime(meta.freq, now);
  filter.type = "lowpass";
  filter.frequency.setValueAtTime(2400, now);

  gain.gain.setValueAtTime(0.0001, now);
  gain.gain.exponentialRampToValueAtTime(0.22, now + 0.015);
  gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.18);

  osc.connect(filter);
  filter.connect(gain);
  gain.connect(ctx.destination);

  osc.start(now);
  osc.stop(now + 0.2);

  // Soft click layer so every press feels physical.
  const noiseBuf = ctx.createBuffer(1, ctx.sampleRate * 0.04, ctx.sampleRate);
  const data = noiseBuf.getChannelData(0);
  for (let i = 0; i < data.length; i += 1) {
    data[i] = (Math.random() * 2 - 1) * (1 - i / data.length);
  }
  const noise = ctx.createBufferSource();
  const nGain = ctx.createGain();
  noise.buffer = noiseBuf;
  nGain.gain.setValueAtTime(0.08, now);
  nGain.gain.exponentialRampToValueAtTime(0.0001, now + 0.04);
  noise.connect(nGain);
  nGain.connect(ctx.destination);
  noise.start(now);
}

function lightPad(buttonId) {
  const pad = remoteEl.querySelector(`[data-btn="${buttonId}"]`);
  if (!pad) return;
  pad.classList.remove("lit");
  // Force reflow so rapid repeats re-trigger animation.
  void pad.offsetWidth;
  pad.classList.add("lit");
  window.setTimeout(() => pad.classList.remove("lit"), 180);
}

function stamp() {
  return new Date().toLocaleTimeString("en-GB", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
    timeZone: "Europe/London",
  });
}

function addLog(buttonId, source, detail = "") {
  const meta = BUTTONS[buttonId] || BUTTONS.unknown;
  const li = document.createElement("li");
  li.innerHTML = `<span class="t">${stamp()}</span><span>${meta.label}${
    detail ? ` · ${detail}` : ""
  }</span><span class="src">${source}</span>`;
  logEl.prepend(li);
  while (logEl.children.length > 80) {
    logEl.lastElementChild.remove();
  }
}

function fire(buttonId, source, detail = "") {
  const key = `${buttonId}:${source}`;
  const now = performance.now();
  if ((lastFire.get(key) || 0) + 90 > now) return;
  lastFire.set(key, now);

  const meta = BUTTONS[buttonId] || BUTTONS.unknown;
  lastPressEl.textContent = meta.label;
  if (buttonId !== "unknown") lightPad(buttonId);
  playTone(buttonId);
  addLog(buttonId, source, detail);
}

function decodeHidReport(data) {
  const bytes = [...data];
  if (bytes.length === 0) return [];

  const hits = [];

  // Single-byte Apple IR-style bitfields (common on older remotes / receivers).
  if (bytes.length <= 2) {
    const v = bytes[0];
    if (v & 0x01) hits.push("menu");
    if (v & 0x02) hits.push("play");
    if (v & 0x04) hits.push("right");
    if (v & 0x08) hits.push("left");
    if (v & 0x10) hits.push("up");
    if (v & 0x20) hits.push("down");
    if (v & 0x40) hits.push("select");
    if (v & 0x80) hits.push("home");
  }

  // Consumer control: often usage low byte in report[1] or report[0].
  for (const b of bytes) {
    if (CONSUMER_USAGE[b]) hits.push(CONSUMER_USAGE[b]);
  }

  // Two-byte little-endian usage values.
  for (let i = 0; i < bytes.length - 1; i += 1) {
    const usage = bytes[i] | (bytes[i + 1] << 8);
    if (CONSUMER_USAGE[usage]) hits.push(CONSUMER_USAGE[usage]);
  }

  return [...new Set(hits)];
}

function onHidInput(event) {
  const report = new Uint8Array(event.data.buffer);
  const hex = [...report].map((b) => b.toString(16).padStart(2, "0")).join(" ");
  if (report.every((b) => b === 0)) return; // release report

  const buttons = decodeHidReport(report);
  if (buttons.length === 0) {
    fire("unknown", "hid", hex);
    return;
  }
  for (const id of buttons) {
    fire(id, "hid", hex);
  }
}

async function connectHid() {
  ensureAudio();
  if (!("hid" in navigator)) {
    setStatus("WebHID is unavailable here. Use Chrome/Edge on the computer with the remote, or rely on Listen for keys.");
    return;
  }

  try {
    const devices = await navigator.hid.requestDevice({
      filters: [
        { vendorId: APPLE_VENDOR },
        { usagePage: 0x0c }, // Consumer
        { usagePage: 0x01, usage: 0x06 }, // Keyboard
      ],
    });
    if (!devices.length) {
      setStatus("No device selected.");
      return;
    }

    hidDevice = devices[0];
    if (!hidDevice.opened) {
      await hidDevice.open();
    }
    hidDevice.addEventListener("inputreport", onHidInput);

    const pid = hidDevice.productId;
    const known = APPLE_REMOTE_PIDS.has(pid) ? "known Apple remote PID" : "generic HID";
    setStatus(
      `Connected: ${hidDevice.productName || "Apple device"} (0x${pid
        .toString(16)
        .padStart(4, "0")}, ${known}). Press buttons on the remote.`,
    );
  } catch (err) {
    setStatus(`Connect failed: ${err.message || err}`);
  }
}

function onKeyDown(event) {
  if (!listenKeys) return;
  if (event.metaKey || event.ctrlKey || event.altKey) return;
  const target = event.target;
  if (target && ["INPUT", "TEXTAREA", "SELECT", "BUTTON"].includes(target.tagName)) {
    // Still allow remote-driven keys when focus is on our pads.
    if (target.tagName === "BUTTON" && !target.dataset.btn) return;
    if (target.tagName !== "BUTTON") return;
  }

  const mapped = KEY_MAP[event.key] || KEY_MAP[event.code];
  if (!mapped) return;
  event.preventDefault();
  ensureAudio();
  fire(mapped, "key", event.key);
}

function restoreHid() {
  if (!("hid" in navigator)) return;
  navigator.hid.getDevices().then(async (devices) => {
    const apple = devices.find((d) => d.vendorId === APPLE_VENDOR) || devices[0];
    if (!apple) return;
    try {
      if (!apple.opened) await apple.open();
      hidDevice = apple;
      hidDevice.addEventListener("inputreport", onHidInput);
      setStatus(
        `Reconnected: ${apple.productName || "HID device"}. Listening for button reports.`,
      );
    } catch {
      // Permission may need a fresh user gesture.
    }
  });
}

connectBtn.addEventListener("click", () => {
  connectHid();
});

listenBtn.addEventListener("click", () => {
  listenKeys = !listenKeys;
  listenBtn.setAttribute("aria-pressed", String(listenKeys));
  listenBtn.textContent = listenKeys ? "Listen for keys" : "Keys paused";
  setStatus(
    listenKeys
      ? "Keyboard / media-key listening is on (works when the OS already paired the remote)."
      : "Keyboard listening paused. WebHID connection still works if connected.",
  );
});

muteBtn.addEventListener("click", () => {
  muted = !muted;
  muteBtn.setAttribute("aria-pressed", String(muted));
  muteBtn.textContent = muted ? "Sound off" : "Sound on";
  if (!muted) ensureAudio();
});

clearLogBtn.addEventListener("click", () => {
  logEl.innerHTML = "";
  lastPressEl.textContent = "—";
});

remoteEl.addEventListener("click", (event) => {
  const pad = event.target.closest("[data-btn]");
  if (!pad) return;
  ensureAudio();
  fire(pad.dataset.btn, "tap");
});

window.addEventListener("keydown", onKeyDown);

if (!("hid" in navigator)) {
  connectBtn.disabled = true;
  setStatus(
    "This browser has no WebHID. Pair the remote in system Bluetooth, keep Listen for keys on, and press buttons (arrows, Enter, Esc, media keys).",
  );
} else {
  restoreHid();
  navigator.hid.addEventListener("disconnect", (event) => {
    if (event.device === hidDevice) {
      hidDevice = null;
      setStatus("Remote disconnected. Click Connect remote to pair again.");
    }
  });
}
