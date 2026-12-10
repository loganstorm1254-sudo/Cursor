const face = document.getElementById("face");

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

window
  .matchMedia("(prefers-reduced-motion: reduce)")
  .addEventListener("change", (e) => {
    reduceMotion = e.matches;
  });

function maxTravel() {
  const faceRect = face.getBoundingClientRect();
  const pad = 24;
  const maxX = Math.max(0, (window.innerWidth - faceRect.width) / 2 - pad);
  const maxY = Math.max(0, (window.innerHeight - faceRect.height) / 2 - pad);
  return { maxX, maxY };
}

function randomLook() {
  const { maxX, maxY } = maxTravel();
  // Bias toward interesting screen positions, including center.
  if (Math.random() < 0.18) return { x: 0, y: 0 };
  const x = (Math.random() * 2 - 1) * maxX;
  const y = (Math.random() * 2 - 1) * maxY;
  return { x, y };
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
    // Sometimes settle center, sometimes drift elsewhere.
    if (Math.random() < 0.55) look({ x: 0, y: 0 });
    looking = false;
  }, hold);
}

function scheduleGlance() {
  const wait = 2400 + Math.random() * 5200;
  window.setTimeout(() => {
    if (Math.random() < 0.2) {
      blink();
      window.setTimeout(glance, 260);
    } else if (Math.random() < 0.15) {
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

window.addEventListener("resize", () => {
  // Keep eyes on-screen after resize.
  look({ x: 0, y: 0 });
});

look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
