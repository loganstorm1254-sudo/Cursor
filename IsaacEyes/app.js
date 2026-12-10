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
  // Near-edge travel: keep only a tiny margin so eyes use almost the whole screen.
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

window.addEventListener("resize", () => {
  look({ x: 0, y: 0 });
});

look({ x: 0, y: 0 });
scheduleGlance();
scheduleBlink();
