const face = document.getElementById("face");
const eyes = [...document.querySelectorAll(".eye")];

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

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

window
  .matchMedia("(prefers-reduced-motion: reduce)")
  .addEventListener("change", (e) => {
    reduceMotion = e.matches;
  });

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
  return text
    .toLowerCase()
    .replace(/[.,!?]/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function parseEyeColorCommand(text) {
  const t = normalizeSpeech(text);
  const wake = /\b(hey|hi|okay|ok)\s+robot\b/.test(t);
  if (!wake) return null;

  // "hey robot eyes blue" / "hey robot, eyes red"
  const m = t.match(/\beyes?\s+(?:color\s+|to\s+)?([a-z]+)\b/);
  if (!m) return null;
  const name = m[1];
  if (!COLORS[name]) return null;
  return { name, hex: COLORS[name] };
}

function handleTranscript(text) {
  const hit = parseEyeColorCommand(text);
  if (!hit) return;
  setEyeColor(hit.hex);
  blink();
}

function startVoice() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) return;

  const rec = new SR();
  rec.continuous = true;
  rec.interimResults = true;
  rec.lang = "en-US";

  rec.onresult = (event) => {
    let chunk = "";
    for (let i = event.resultIndex; i < event.results.length; i += 1) {
      chunk += event.results[i][0].transcript;
      if (event.results[i].isFinal) {
        handleTranscript(chunk);
        chunk = "";
      } else {
        // Catch wake+command even on interim if clear enough.
        handleTranscript(chunk);
      }
    }
  };

  rec.onend = () => {
    // Keep listening.
    try {
      rec.start();
    } catch {
      window.setTimeout(() => {
        try {
          rec.start();
        } catch {
          /* ignore */
        }
      }, 400);
    }
  };

  rec.onerror = () => {
    window.setTimeout(() => {
      try {
        rec.start();
      } catch {
        /* ignore */
      }
    }, 800);
  };

  try {
    rec.start();
  } catch {
    /* needs gesture on some browsers — first user gesture not required for installed PWA/Android WebView */
  }
}

window.addEventListener("resize", () => {
  look({ x: 0, y: 0 });
});

setEyeColor(COLORS.blue);
look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
startVoice();
