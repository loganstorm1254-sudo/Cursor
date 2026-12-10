const face = document.getElementById("face");

const LOOKS = [
  { x: 0, y: 0 },
  { x: -18, y: 0 },
  { x: 18, y: 0 },
  { x: -12, y: -8 },
  { x: 12, y: -8 },
  { x: -10, y: 10 },
  { x: 10, y: 10 },
  { x: 0, y: -12 },
  { x: 0, y: 10 },
];

let looking = false;
let reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

window
  .matchMedia("(prefers-reduced-motion: reduce)")
  .addEventListener("change", (e) => {
    reduceMotion = e.matches;
  });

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
  const target = LOOKS[Math.floor(Math.random() * LOOKS.length)];
  look(target);

  const hold = 700 + Math.random() * 1600;
  window.setTimeout(() => {
    look(LOOKS[0]);
    looking = false;
  }, hold);
}

function scheduleGlance() {
  const wait = 2800 + Math.random() * 6500;
  window.setTimeout(() => {
    if (Math.random() < 0.22) {
      blink();
      window.setTimeout(glance, 260);
    } else if (Math.random() < 0.18) {
      blink();
    } else {
      glance();
    }
    scheduleGlance();
  }, wait);
}

function scheduleBlink() {
  const wait = 4200 + Math.random() * 9000;
  window.setTimeout(() => {
    if (!looking && Math.random() < 0.7) blink();
    scheduleBlink();
  }, wait);
}

document.addEventListener("click", () => {
  blink();
  window.setTimeout(glance, 200);
});

document.addEventListener("keydown", (e) => {
  if (e.key === " " || e.key === "Enter") {
    e.preventDefault();
    blink();
    window.setTimeout(glance, 200);
  }
});

look(LOOKS[0]);
scheduleGlance();
scheduleBlink();
