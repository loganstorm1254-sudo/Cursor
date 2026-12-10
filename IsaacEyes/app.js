const face = document.getElementById("face");
const eyes = [...document.querySelectorAll(".eye")];
const heardDot = document.getElementById("heardDot");

const COLORS = {
  blue: "#3aa0ff",
  red: "#ff3b3b",
  green: "#2fd67b",
  yellow: "#ffd400",
  purple: "#a855ff",
  orange: "#ff8a1f",
  white: "#eef3f8",
  cyan: "#22d3ee",
  pink: "#ff4f9a",
  teal: "#14b8a6",
  lime: "#a3e635",
  magenta: "#e879f9",
  gold: "#f5c518",
  navy: "#1e4fd6",
  sky: "#7dd3fc",
  violet: "#8b5cf6",
  coral: "#ff6f61",
  crimson: "#dc143c",
  amber: "#f59e0b",
  mint: "#5eead4",
};

// Common ASR mishears → canonical color
const COLOR_ALIASES = {
  blew: "blue",
  blu: "blue",
  read: "red",
  reed: "red",
  greene: "green",
  why: "white",
  yello: "yellow",
  "yellowish": "yellow",
  purpl: "purple",
  "purples": "purple",
  "orange-colored": "orange",
  "c i a n": "cyan",
  "sea and": "cyan",
  "c and": "cyan",
  "teel": "teal",
  "teale": "teal",
  "lim": "lime",
  "majenta": "magenta",
  "magento": "magenta",
  "navy blue": "navy",
  "sky blue": "sky",
  "violet colour": "violet",
};

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
let heardTimer = 0;

window
  .matchMedia("(prefers-reduced-motion: reduce)")
  .addEventListener("change", (e) => {
    reduceMotion = e.matches;
  });

function setListeningDot() {
  heardDot.classList.add("listening");
  heardDot.classList.remove("on");
}

function flashHeardDot() {
  heardDot.classList.remove("listening");
  heardDot.classList.add("on");
  window.clearTimeout(heardTimer);
  heardTimer = window.setTimeout(() => {
    heardDot.classList.remove("on");
    setListeningDot();
  }, 1600);
}

function setEyeColor(hex) {
  for (const eye of eyes) {
    eye.style.background = hex;
    eye.style.boxShadow = `0 0 40px ${hex}66`;
  }
}

function maxTravel() {
  const faceRect = face.getBoundingClientRect();
  const pad = 8;
  const maxX = Math.max(0, (window.innerWidth - faceRect.width) / 2 - pad);
  const maxY = Math.max(0, (window.innerHeight - faceRect.height) / 2 - pad);
  return { maxX, maxY };
}

function randomLook() {
  const { maxX, maxY } = maxTravel();
  if (Math.random() < 0.14) return { x: 0, y: 0 };
  return {
    x: (Math.random() * 2 - 1) * maxX,
    y: (Math.random() * 2 - 1) * maxY,
  };
}

function look(to) {
  if (reduceMotion) return;
  face.style.transform = `translate3d(${to.x}px, ${to.y}px, 0)`;
}

function blink() {
  if (reduceMotion) return;
  face.classList.remove("blink");
  void face.offsetWidth;
  face.classList.add("blink");
  window.setTimeout(() => face.classList.remove("blink"), 220);
}

function glance() {
  if (looking || reduceMotion) return;
  looking = true;
  look(randomLook());
  const hold = 900 + Math.random() * 2200;
  window.setTimeout(() => {
    if (Math.random() < 0.45) look({ x: 0, y: 0 });
    looking = false;
  }, hold);
}

function scheduleGlance() {
  const wait = 2200 + Math.random() * 4800;
  window.setTimeout(() => {
    if (Math.random() < 0.18) {
      blink();
      window.setTimeout(glance, 260);
    } else if (Math.random() < 0.12) {
      blink();
    } else {
      glance();
    }
    scheduleGlance();
  }, wait);
}

function scheduleBlink() {
  const wait = 4800 + Math.random() * 10000;
  window.setTimeout(() => {
    if (!looking && Math.random() < 0.65) blink();
    scheduleBlink();
  }, wait);
}

function normalizeSpeech(text) {
  let t = text.toLowerCase();
  t = t.replace(/[.,!?]/g, " ");
  t = t.replace(/\bhey\s+robert\b/g, "hey robot");
  t = t.replace(/\bhey\s+rowan\b/g, "hey robot");
  t = t.replace(/\ba\s+robot\b/g, "hey robot");
  t = t.replace(/\bhey\s+ro\s*bot\b/g, "hey robot");
  t = t.replace(/\bok\s+robot\b/g, "hey robot");
  t = t.replace(/\bokay\s+robot\b/g, "hey robot");
  t = t.replace(/\bhi\s+robot\b/g, "hey robot");
  t = t.replace(/\bice\s+/g, "eyes ");
  t = t.replace(/\beye\s+/g, "eyes ");
  t = t.replace(/\s+/g, " ").trim();
  return t;
}

function resolveColorName(raw) {
  const word = raw.toLowerCase().trim();
  if (COLORS[word]) return word;
  if (COLOR_ALIASES[word]) return COLOR_ALIASES[word];
  // fuzzy: color contained in phrase
  for (const name of Object.keys(COLORS)) {
    if (word.includes(name)) return name;
  }
  return null;
}

function parseEyeColorCommand(text) {
  const t = normalizeSpeech(text);

  // Prefer wake + eyes color, but also accept bare "eyes COLOR" to listen better.
  const hasWake = /\bhey robot\b/.test(t);
  const m = t.match(/\beyes?\s+(?:color\s+|colour\s+|to\s+)?([a-z]+)\b/);
  if (!m) {
    // "hey robot blue"
    if (hasWake) {
      const after = t.split("hey robot").pop() || "";
      const bits = after.trim().split(" ");
      for (const bit of bits) {
        const name = resolveColorName(bit);
        if (name) return { name, hex: COLORS[name], woke: true };
      }
    }
    return null;
  }

  const name = resolveColorName(m[1]);
  if (!name) return null;
  // Require wake OR explicit "eyes <color>"
  if (!hasWake && !/\beyes?\b/.test(t)) return null;
  return { name, hex: COLORS[name], woke: hasWake };
}

let lastApplied = "";
let lastAppliedAt = 0;

function handleTranscript(text, isFinal) {
  const hit = parseEyeColorCommand(text);
  if (!hit) return false;
  const key = hit.name;
  const now = Date.now();
  if (key === lastApplied && now - lastAppliedAt < 1500) return true;
  lastApplied = key;
  lastAppliedAt = now;
  setEyeColor(hit.hex);
  blink();
  flashHeardDot();
  return true;
}

function startVoice() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) {
    heardDot.classList.remove("listening", "on");
    return;
  }

  const rec = new SR();
  rec.continuous = true;
  rec.interimResults = true;
  rec.maxAlternatives = 5;
  rec.lang = "en-US";

  const kick = () => {
    setListeningDot();
    try {
      rec.start();
    } catch {
      window.setTimeout(kick, 500);
    }
  };

  rec.onstart = () => setListeningDot();

  rec.onresult = (event) => {
    for (let i = event.resultIndex; i < event.results.length; i += 1) {
      const result = event.results[i];
      for (let a = 0; a < result.length; a += 1) {
        const said = result[a].transcript;
        if (handleTranscript(said, result.isFinal)) return;
      }
    }
  };

  rec.onend = () => {
    window.setTimeout(kick, 200);
  };

  rec.onerror = (e) => {
    const delay = e.error === "not-allowed" ? 4000 : 600;
    window.setTimeout(kick, delay);
  };

  // Browsers often need a gesture; also try immediately.
  const unlock = () => {
    kick();
    window.removeEventListener("pointerdown", unlock);
    window.removeEventListener("keydown", unlock);
  };
  window.addEventListener("pointerdown", unlock, { once: true });
  window.addEventListener("keydown", unlock, { once: true });
  kick();
}

window.addEventListener("resize", () => {
  look({ x: 0, y: 0 });
});

setEyeColor(COLORS.blue);
look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
startVoice();
