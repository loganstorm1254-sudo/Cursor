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
  rainbo: "rainbow",
  rainboe: "rainbow",
};

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
let heardTimer = 0;
let rainbow = false;
let rainbowHue = 200;
let rainbowRaf = 0;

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

function stopRainbow() {
  rainbow = false;
  if (rainbowRaf) {
    cancelAnimationFrame(rainbowRaf);
    rainbowRaf = 0;
  }
}

function tickRainbow() {
  if (!rainbow) return;
  rainbowHue = (rainbowHue + 2.4) % 360;
  const hex = `hsl(${rainbowHue} 85% 58%)`;
  applySolid(hex);
  rainbowRaf = requestAnimationFrame(tickRainbow);
}

function setEyeCommand(name) {
  if (name === "rainbow") {
    if (!rainbow) {
      rainbow = true;
      rainbowRaf = requestAnimationFrame(tickRainbow);
    }
  } else {
    stopRainbow();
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
  t = t.replace(/\bwhisk\s*e+\b/g, "whiskey");
  t = t.replace(/\bwisky\b/g, "whiskey");
  t = t.replace(/\bwiskey\b/g, "whiskey");
  t = t.replace(/\bice\s+/g, "eyes ");
  t = t.replace(/\beye\s+/g, "eyes ");
  t = t.replace(/\brain\s+bow\b/g, "rainbow");
  t = t.replace(/\s+/g, " ").trim();
  return t;
}

function resolveColorName(raw) {
  const word = raw.toLowerCase().trim();
  if (word === "rainbow") return "rainbow";
  if (COLORS[word]) return word;
  if (COLOR_ALIASES[word]) return COLOR_ALIASES[word];
  for (const name of [...Object.keys(COLORS), "rainbow"]) {
    if (word.includes(name)) return name;
  }
  return null;
}

/** Only command: whiskey eyes {color} */
function parseEyeColorCommand(text) {
  const t = normalizeSpeech(text);
  const m = t.match(/\bwhiskey\s+eyes\s+([a-z]+)\b/);
  if (!m) return null;
  return resolveColorName(m[1]);
}

let lastApplied = "";
let lastAppliedAt = 0;

function handleTranscript(text) {
  const name = parseEyeColorCommand(text);
  if (!name) return false;
  const now = Date.now();
  if (name === lastApplied && now - lastAppliedAt < 1500) return true;
  lastApplied = name;
  lastAppliedAt = now;
  setEyeCommand(name);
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

setEyeCommand("blue");
look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
startVoice();
