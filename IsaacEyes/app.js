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

const COLOR_ALIASES = {
  blew: "blue",
  blu: "blue",
  read: "red",
  reed: "red",
  greene: "green",
  why: "white",
  yello: "yellow",
  purpl: "purple",
  teel: "teal",
  teale: "teal",
  majenta: "magenta",
  magento: "magenta",
  multicolor: "multi",
  multicolour: "multi",
  rainbow: "multi",
};

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
let heardTimer = 0;
let multiMode = false;
let multiHue = 200;
let multiRaf = 0;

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

function applySolid(hex) {
  for (const eye of eyes) {
    eye.style.background = hex;
    eye.style.boxShadow = `0 0 40px ${hex}66`;
  }
}

function stopMulti() {
  multiMode = false;
  if (multiRaf) {
    cancelAnimationFrame(multiRaf);
    multiRaf = 0;
  }
}

function tickMulti() {
  if (!multiMode) return;
  multiHue = (multiHue + 2.4) % 360;
  applySolid(`hsl(${multiHue} 85% 58%)`);
  multiRaf = requestAnimationFrame(tickMulti);
}

function setEyeCommand(name) {
  if (name === "multi") {
    if (!multiMode) {
      multiMode = true;
      multiRaf = requestAnimationFrame(tickMulti);
    }
  } else {
    stopMulti();
    const hex = COLORS[name];
    if (!hex) return;
    applySolid(hex);
  }
  blink();
  flashHeardDot();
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
  t = t.replace(/\bwhisky\b/g, "whiskey");
  t = t.replace(/\bwisky\b/g, "whiskey");
  t = t.replace(/\bwiskey\b/g, "whiskey");
  t = t.replace(/\bwhiskie\b/g, "whiskey");
  t = t.replace(/\bwhiskee\b/g, "whiskey");
  t = t.replace(/\bwhisk\s*e+\b/g, "whiskey");
  t = t.replace(/\bwhisk\s+ey\b/g, "whiskey");
  t = t.replace(/\bwhisk\s+key\b/g, "whiskey");
  t = t.replace(/\bwith\s+key\b/g, "whiskey");
  t = t.replace(/\bfrisky\b/g, "whiskey");
  t = t.replace(/\brisky\b/g, "whiskey");
  t = t.replace(/\bice\s+/g, "eyes ");
  t = t.replace(/\beye\s+/g, "eyes ");
  t = t.replace(/\smulti\s*colou?r\b/g, " multi ");
  t = t.replace(/\s+/g, " ").trim();
  return t;
}

function resolveColorName(raw) {
  const word = raw.toLowerCase().trim();
  if (word === "multi") return "multi";
  if (COLORS[word]) return word;
  if (COLOR_ALIASES[word]) return COLOR_ALIASES[word];
  return null;
}

/** Only command: whiskey eyes {color}. Bare "eyes blue" is ignored. */
function parseEyeColorCommand(text) {
  const t = normalizeSpeech(text);
  if (!/\bwhiskey\b/.test(t)) return null;
  const m = t.match(/\bwhiskey\s+eyes\s+([a-z]+)\b/);
  if (!m) return null;
  return resolveColorName(m[1]);
}

let lastApplied = "";
let lastAppliedAt = 0;

function speakEyesChanged(color) {
  const SR = window.speechSynthesis;
  if (!SR) return;
  SR.cancel();
  const u = new SpeechSynthesisUtterance(`eyes changed to ${color}`);
  u.lang = "en-US";
  u.pitch = 1.45;
  u.rate = 1.35;
  const voices = SR.getVoices();
  const en = voices.find((v) => /en[-_]?US/i.test(v.lang)) || voices[0];
  if (en) u.voice = en;
  SR.speak(u);
}

function handleTranscript(text) {
  const name = parseEyeColorCommand(text);
  if (!name) return false;
  const now = Date.now();
  if (name === lastApplied && now - lastAppliedAt < 1500) return true;
  lastApplied = name;
  lastAppliedAt = now;
  setEyeCommand(name);
  speakEyesChanged(name);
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
  rec.interimResults = false;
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
      if (!result.isFinal) continue;
      for (let a = 0; a < result.length; a += 1) {
        if (handleTranscript(result[a].transcript)) return;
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

// Touch / Echo Show palette (Alexa owns the mic — taps work better there)
const palette = document.getElementById("palette");
const hint = document.getElementById("hint");
const params = new URLSearchParams(location.search);
const forceDesk = params.get("desk") === "1";
const forceShow = params.get("show") === "1";
const ua = navigator.userAgent || "";
const looksLikeEcho =
  forceShow ||
  /Echo|Alexa|AFT[A-Z0-9]|Silk|AmazonWebAppPlatform/i.test(ua) ||
  (navigator.maxTouchPoints > 0 && window.matchMedia("(pointer: coarse)").matches);

if (forceDesk) {
  document.body.classList.add("desk");
}

if (palette) {
  palette.addEventListener("click", (e) => {
    const btn = e.target.closest("button[data-color]");
    if (!btn) return;
    const name = btn.getAttribute("data-color");
    if (!name) return;
    setEyeCommand(name);
    if (hint) hint.classList.add("hide");
  });
}

if (looksLikeEcho && hint) {
  window.setTimeout(() => hint.classList.add("hide"), 8000);
}

setEyeCommand("blue");
look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
// Voice is optional — Echo Show browsers usually block it.
if (!looksLikeEcho || params.get("voice") === "1") {
  startVoice();
} else {
  heardDot.classList.remove("listening", "on");
}
