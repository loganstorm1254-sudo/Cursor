const APPLE_VENDOR = 0x05ac;

/** Apple IR receivers / classic remote HID product IDs. */
const APPLE_REMOTE_PIDS = new Set([
  0x8240, 0x8241, 0x8242, 0x8243, 0x8260, 0x8261, 0x8262,
]);

/** Classic aluminum Apple Remote: Menu, circle (↑↓←→ + Select), Play/Pause. */
const BUTTONS = {
  menu: { label: "Menu", freq: 392, wave: "triangle" },
  up: { label: "Up", freq: 523.25, wave: "sine" },
  down: { label: "Down", freq: 349.23, wave: "sine" },
  left: { label: "Left", freq: 440, wave: "sine" },
  right: { label: "Right", freq: 493.88, wave: "sine" },
  select: { label: "Select", freq: 659.25, wave: "square" },
  play: { label: "Play / Pause", freq: 587.33, wave: "triangle" },
  unknown: { label: "Unknown", freq: 220, wave: "square" },
};

const CLASSIC_IDS = new Set(Object.keys(BUTTONS).filter((id) => id !== "unknown"));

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
  MediaPlayPause: "play",
  MediaPlay: "play",
  MediaPause: "play",
  MediaTrackNext: "right",
  MediaTrackPrevious: "left",
  // White remotes often map +/- as volume; treat as Up/Down.
  AudioVolumeUp: "up",
  AudioVolumeDown: "down",
  VolumeUp: "up",
  VolumeDown: "down",
};

/**
 * Classic Apple Remote HID mappings.
 * Cookie / usage values vary by receiver firmware; cover common sets.
 */
const CLASSIC_USAGE = {
  // HIDRemote-style cookies
  1: "up",
  2: "down",
  3: "menu",
  4: "play",
  5: "right",
  6: "left",
  7: "select",
  // Alternate numbering seen on some Mac IR stacks
  8: "select",
  9: "menu",
  10: "play",
  // Consumer Control usages
  0x30: "up",
  0x31: "down",
  0x32: "right",
  0x33: "left",
  0x40: "menu",
  0x41: "select",
  0xcd: "play",
  0xb0: "play",
  0xb1: "play",
  0xb3: "play",
  0xb4: "play",
  0xe9: "up",
  0xea: "down",
  0xb5: "right",
  0xb6: "left",
  0x221: "menu",
};

/** Bitfield layout used by some Apple IR HID reports. */
const BIT_BUTTONS = [
  [0x01, "menu"],
  [0x02, "play"],
  [0x04, "right"],
  [0x08, "left"],
  [0x10, "up"],
  [0x20, "down"],
  [0x40, "select"],
];

const connectBtn = document.getElementById("connectBtn");
const listenBtn = document.getElementById("listenBtn");
const muteBtn = document.getElementById("muteBtn");
const statusEl = document.getElementById("status");
const lastPressEl = document.getElementById("lastPress");
const logEl = document.getElementById("log");
const clearLogBtn = document.getElementById("clearLog");
const remoteEl = document.getElementById("remote");
const checklistEl = document.getElementById("checklist");

let audioCtx = null;
let muted = false;
let listenKeys = true;
let hidDevice = null;
const lastFire = new Map();
const heard = new Set();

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
  void pad.offsetWidth;
  pad.classList.add("lit");
  window.setTimeout(() => pad.classList.remove("lit"), 180);
}

function markHeard(buttonId) {
  if (!CLASSIC_IDS.has(buttonId) || heard.has(buttonId)) return;
  heard.add(buttonId);
  const row = checklistEl.querySelector(`[data-check="${buttonId}"]`);
  if (row) row.classList.add("heard");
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
  const mapped = CLASSIC_IDS.has(buttonId) ? buttonId : "unknown";
  const key = `${mapped}:${source}`;
  const now = performance.now();
  if ((lastFire.get(key) || 0) + 90 > now) return;
  lastFire.set(key, now);

  const meta = BUTTONS[mapped];
  lastPressEl.textContent = meta.label;
  if (mapped !== "unknown") {
    lightPad(mapped);
    markHeard(mapped);
  }
  playTone(mapped);
  addLog(mapped, source, detail);
}

function decodeHidReport(data) {
  const bytes = [...data];
  if (bytes.length === 0) return [];

  const hits = [];

  // Cookie-style: first non-zero byte is the button id (common for Apple IR).
  if (bytes.length <= 4) {
    const cookie = bytes.find((b) => b !== 0);
    if (cookie != null && CLASSIC_USAGE[cookie]) {
      hits.push(CLASSIC_USAGE[cookie]);
    }
    for (const [bit, id] of BIT_BUTTONS) {
      if (bytes[0] & bit) hits.push(id);
    }
  }

  for (const b of bytes) {
    if (CLASSIC_USAGE[b]) hits.push(CLASSIC_USAGE[b]);
  }

  for (let i = 0; i < bytes.length - 1; i += 1) {
    const usage = bytes[i] | (bytes[i + 1] << 8);
    if (CLASSIC_USAGE[usage]) hits.push(CLASSIC_USAGE[usage]);
  }

  return [...new Set(hits)].filter((id) => CLASSIC_IDS.has(id));
}

function onHidInput(event) {
  const report = new Uint8Array(event.data.buffer);
  const hex = [...report].map((b) => b.toString(16).padStart(2, "0")).join(" ");
  if (report.every((b) => b === 0)) return;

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
    setStatus(
      "WebHID unavailable. Keep Listen for keys on — some IR stacks still inject arrow / media keys.",
    );
    return;
  }

  try {
    const devices = await navigator.hid.requestDevice({
      filters: [
        { vendorId: APPLE_VENDOR },
        { usagePage: 0x0c },
        { usagePage: 0x01, usage: 0x06 },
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
    const known = APPLE_REMOTE_PIDS.has(pid) ? "Apple IR receiver" : "HID device";
    setStatus(
      `Connected: ${hidDevice.productName || known} (0x${pid
        .toString(16)
        .padStart(4, "0")}). Point the classic remote at the receiver and press buttons.`,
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
    const apple =
      devices.find((d) => d.vendorId === APPLE_VENDOR) ||
      devices.find((d) => APPLE_REMOTE_PIDS.has(d.productId)) ||
      devices[0];
    if (!apple) return;
    try {
      if (!apple.opened) await apple.open();
      hidDevice = apple;
      hidDevice.addEventListener("inputreport", onHidInput);
      setStatus(
        `Reconnected: ${apple.productName || "IR receiver"}. Listening for classic remote presses.`,
      );
    } catch {
      // Need a fresh user gesture for permission.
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
  listenBtn.classList.toggle("primary", listenKeys);
  listenBtn.classList.toggle("ghost", !listenKeys);
  setStatus(
    listenKeys
      ? "Listening for keys from a Flirc-style USB IR dongle (Esc, arrows, Enter, media play)."
      : "Keyboard listening paused. Use Connect raw HID only if you have a native IR HID receiver.",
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
  heard.clear();
  checklistEl.querySelectorAll("[data-check]").forEach((el) => el.classList.remove("heard"));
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
    "Listening for keys. Plug in a USB IR dongle (Flirc), map the seven buttons, then press the remote.",
  );
} else {
  restoreHid();
  navigator.hid.addEventListener("disconnect", (event) => {
    if (event.device === hidDevice) {
      hidDevice = null;
      setStatus("Raw HID receiver disconnected. Flirc key listening still works if Listen for keys is on.");
    }
  });
}
