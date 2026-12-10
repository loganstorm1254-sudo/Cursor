(() => {
  const $ = (s, el = document) => el.querySelector(s);
  const $$ = (s, el = document) => [...el.querySelectorAll(s)];

  const clock = $("#clock");
  const log = $("#log");
  const pulseRead = $("#pulseRead");
  const schemTag = $("#schemTag");

  let alertMode = false;
  let boost = 1;
  let t0 = performance.now();

  function tickClock() {
    const d = new Date();
    clock.textContent = d.toTimeString().slice(0, 8);
  }
  setInterval(tickClock, 1000);
  tickClock();

  function say(msg) {
    log.textContent = msg;
  }

  // ---- matrix pad ----
  const pad = $("#pad");
  const keys = [
    "A1","A2","A3","A4","A5","A6",
    "B1","B2","B3","B4","B5","B6",
    "C1","C2","C3","C4","C5","C6",
    "D1","D2","D3","D4","D5","D6",
  ];
  keys.forEach((k) => {
    const b = document.createElement("button");
    b.textContent = k;
    b.addEventListener("click", () => {
      b.classList.toggle("lit");
      say(`matrix ${k} ${b.classList.contains("lit") ? "armed" : "clear"}`);
    });
    pad.appendChild(b);
  });

  // ---- sliders ----
  const sliders = $("#sliders");
  ["GAIN", "FOCUS", "GATE", "BIAS"].forEach((name, i) => {
    const row = document.createElement("div");
    row.className = "slider";
    const label = document.createElement("span");
    label.textContent = name;
    const input = document.createElement("input");
    input.type = "range";
    input.min = "0";
    input.max = "100";
    input.value = String(35 + i * 14);
    const val = document.createElement("span");
    val.textContent = input.value;
    input.addEventListener("input", () => {
      val.textContent = input.value;
      say(`${name.toLowerCase()} → ${input.value}`);
      if (name === "GAIN") boost = 0.7 + Number(input.value) / 100;
    });
    row.append(label, input, val);
    sliders.appendChild(row);
  });

  // ---- status rail ----
  const rail = $("#rail");
  ["α", "β", "γ", "δ", "ε", "ζ", "η", "θ"].forEach((label, i) => {
    const b = document.createElement("button");
    b.textContent = label;
    if (i % 3 === 0) b.classList.add("on");
    b.addEventListener("click", () => {
      b.classList.toggle("on");
      say(`rail ${label} ${b.classList.contains("on") ? "online" : "offline"}`);
    });
    rail.appendChild(b);
  });

  // ---- security cells ----
  $$(".cell").forEach((cell) => {
    cell.addEventListener("click", () => {
      $$(".cell").forEach((c) => c.classList.remove("active"));
      cell.classList.add("active");
      say(`monitor cell ${cell.dataset.cell} focused`);
    });
  });

  // ---- actions ----
  $$(".actions button").forEach((btn) => {
    btn.addEventListener("click", () => {
      btn.classList.add("flash");
      setTimeout(() => btn.classList.remove("flash"), 180);
      const act = btn.dataset.act;
      if (act === "alert") {
        alertMode = true;
        schemTag.textContent = "ALERT";
        schemTag.style.color = "#e07a2f";
        say("alert lattice raised");
      } else if (act === "calm" || act === "idle") {
        alertMode = false;
        schemTag.textContent = "TRACKING";
        schemTag.style.color = "";
        say(act === "idle" ? "array idle" : "alert cleared");
      } else if (act === "scan") {
        say("sector sweep running…");
      } else if (act === "lock") {
        say("soft lock engaged");
      } else if (act === "boost") {
        say("field boost engaged");
        boost = Math.min(1.8, boost + 0.15);
      }
    });
  });

  // ---- canvas helpers ----
  function sizeCanvas(c) {
    const r = c.getBoundingClientRect();
    const dpr = Math.min(window.devicePixelRatio || 1, 2);
    const w = Math.max(1, Math.floor(r.width * dpr));
    const h = Math.max(1, Math.floor(r.height * dpr));
    if (c.width !== w || c.height !== h) {
      c.width = w;
      c.height = h;
    }
    return { w, h, dpr };
  }

  function drawCore(c, t) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    const cx = w * 0.5;
    const cy = h * 0.52;
    const R = Math.min(w, h) * 0.38;
    for (let i = 5; i >= 1; i--) {
      ctx.beginPath();
      ctx.arc(cx, cy, R * (i / 5), 0, Math.PI * 2);
      ctx.strokeStyle = `rgba(61, 214, 140, ${0.08 + i * 0.05})`;
      ctx.lineWidth = 1;
      ctx.stroke();
    }
    ctx.beginPath();
    for (let a = 0; a < Math.PI * 2; a += 0.12) {
      const wobble = 1 + 0.08 * Math.sin(a * 3 + t * 0.002) * boost;
      const x = cx + Math.cos(a) * R * wobble;
      const y = cy + Math.sin(a) * R * wobble * 0.92;
      if (a === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.closePath();
    ctx.fillStyle = "rgba(61, 214, 140, 0.12)";
    ctx.fill();
    ctx.strokeStyle = "#3dd68c";
    ctx.lineWidth = 2;
    ctx.stroke();
    // inner nodes
    for (let i = 0; i < 18; i++) {
      const a = (i / 18) * Math.PI * 2 + t * 0.0007;
      const r = R * (0.25 + (i % 4) * 0.12);
      ctx.fillStyle = i % 3 === 0 ? "#f0b429" : "#5ec8ff";
      ctx.fillRect(cx + Math.cos(a) * r - 1.5, cy + Math.sin(a) * r - 1.5, 3, 3);
    }
  }

  function drawSchematic(c, t) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    const accent = alertMode ? "#e07a2f" : "#5ec8ff";
    ctx.strokeStyle = accent;
    ctx.fillStyle = accent;
    ctx.lineWidth = 1.5;

    // abstract orbital array — ring + spars + nodes (not a ship)
    const cx = w * 0.5;
    const cy = h * 0.55;
    const rx = w * 0.32;
    const ry = h * 0.28;

    ctx.beginPath();
    ctx.ellipse(cx, cy, rx, ry, 0, 0, Math.PI * 2);
    ctx.stroke();
    ctx.beginPath();
    ctx.ellipse(cx, cy, rx * 0.55, ry * 0.55, 0, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(94,200,255,0.35)";
    ctx.stroke();
    ctx.strokeStyle = accent;

    // cross spars
    ctx.beginPath();
    ctx.moveTo(cx - rx, cy);
    ctx.lineTo(cx + rx, cy);
    ctx.moveTo(cx, cy - ry);
    ctx.lineTo(cx, cy + ry);
    ctx.stroke();

    // nodes around ring
    for (let i = 0; i < 8; i++) {
      const a = (i / 8) * Math.PI * 2 + t * 0.0004;
      const x = cx + Math.cos(a) * rx;
      const y = cy + Math.sin(a) * ry;
      ctx.strokeRect(x - 8, y - 8, 16, 16);
      if (i % 2 === 0) {
        ctx.beginPath();
        ctx.moveTo(cx, cy);
        ctx.lineTo(x, y);
        ctx.strokeStyle = "rgba(94,200,255,0.25)";
        ctx.stroke();
        ctx.strokeStyle = accent;
      }
    }

    // central hub
    ctx.beginPath();
    ctx.arc(cx, cy, 14, 0, Math.PI * 2);
    ctx.stroke();
    ctx.fillStyle = alertMode ? "rgba(224,122,47,0.35)" : "rgba(94,200,255,0.25)";
    ctx.fill();

    // scan arm
    const scan = (t * 0.0012) % (Math.PI * 2);
    ctx.beginPath();
    ctx.moveTo(cx, cy);
    ctx.lineTo(cx + Math.cos(scan) * rx, cy + Math.sin(scan) * ry);
    ctx.strokeStyle = "#f0b429";
    ctx.stroke();

    // side readouts
    ctx.font = `${Math.max(10, w * 0.018)}px monospace`;
    ctx.fillStyle = "#2a6f96";
    ctx.fillText("ARRAY-07", 12, 18);
    ctx.fillText("VECTOR OK", w - 110, 18);
    pulseRead.textContent = `PULSE ${Math.floor(50 + 20 * Math.sin(t * 0.003) * boost)}`;
  }

  function drawWave(c, t) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    ctx.strokeStyle = "#1c3a52";
    for (let y = 0; y < h; y += 18) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(w, y);
      ctx.stroke();
    }
    ctx.beginPath();
    for (let x = 0; x < w; x++) {
      const n =
        Math.sin(x * 0.045 + t * 0.01 * boost) * 12 +
        Math.sin(x * 0.11 - t * 0.02) * 6 +
        (alertMode ? Math.sin(x * 0.2 + t * 0.04) * 8 : 0);
      const y = h * 0.55 + n;
      if (x === 0) ctx.moveTo(x, y);
      else ctx.lineTo(x, y);
    }
    ctx.strokeStyle = alertMode ? "#e07a2f" : "#5ec8ff";
    ctx.lineWidth = 2;
    ctx.stroke();
  }

  function drawHex(c, t) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    const s = 14;
    for (let y = 0; y < h + s; y += s * 1.5) {
      for (let x = 0; x < w + s; x += s * Math.sqrt(3)) {
        const ox = (Math.floor(y / (s * 1.5)) % 2) * ((s * Math.sqrt(3)) / 2);
        const px = x + ox;
        const on = Math.sin(px * 0.05 + y * 0.04 + t * 0.003) > 0.35;
        ctx.beginPath();
        for (let i = 0; i < 6; i++) {
          const a = (Math.PI / 3) * i + Math.PI / 6;
          const xx = px + Math.cos(a) * s * 0.55;
          const yy = y + Math.sin(a) * s * 0.55;
          if (i === 0) ctx.moveTo(xx, yy);
          else ctx.lineTo(xx, yy);
        }
        ctx.closePath();
        ctx.strokeStyle = on ? "#5ec8ff" : "#1c3a52";
        ctx.stroke();
      }
    }
  }

  function drawSpark(c, t) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    const bars = 16;
    const gap = 3;
    const bw = (w - gap * (bars - 1)) / bars;
    for (let i = 0; i < bars; i++) {
      const v =
        0.25 +
        0.75 *
          Math.abs(Math.sin(t * 0.004 + i * 0.55) * Math.cos(t * 0.002 + i));
      const bh = h * v * (0.7 + boost * 0.2);
      ctx.fillStyle = i > 12 && alertMode ? "#e07a2f" : i % 4 === 0 ? "#f0b429" : "#5ec8ff";
      ctx.fillRect(i * (bw + gap), h - bh, bw, bh);
    }
  }

  function drawRadar(c, t, idx) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    // floor plan
    ctx.strokeStyle = "#1c3a52";
    ctx.strokeRect(4, 4, w - 8, h - 8);
    ctx.strokeRect(w * 0.2, h * 0.25, w * 0.25, h * 0.4);
    ctx.strokeRect(w * 0.55, h * 0.2, w * 0.28, h * 0.28);
    ctx.beginPath();
    ctx.moveTo(w * 0.2, h * 0.8);
    ctx.lineTo(w * 0.8, h * 0.8);
    ctx.stroke();
    // blip
    const cx = w * (0.35 + 0.1 * Math.sin(t * 0.0015 + idx));
    const cy = h * (0.45 + 0.08 * Math.cos(t * 0.0018 + idx * 2));
    ctx.beginPath();
    ctx.arc(cx, cy, 5, 0, Math.PI * 2);
    ctx.fillStyle = "#5ec8ff";
    ctx.fill();
    ctx.beginPath();
    ctx.arc(cx, cy, 10 + (t * 0.02) % 12, 0, Math.PI * 2);
    ctx.strokeStyle = "rgba(94,200,255,0.35)";
    ctx.stroke();
  }

  function drawRing(c, t, phase, label) {
    const { w, h } = sizeCanvas(c);
    const ctx = c.getContext("2d");
    ctx.clearRect(0, 0, w, h);
    const cx = w / 2;
    const cy = h / 2;
    const R = Math.min(w, h) * 0.38;
    ctx.beginPath();
    ctx.arc(cx, cy, R, 0, Math.PI * 2);
    ctx.strokeStyle = "#1c3a52";
    ctx.lineWidth = 6;
    ctx.stroke();
    const a0 = -Math.PI / 2;
    const a1 = a0 + ((0.55 + 0.35 * Math.sin(t * 0.002 + phase)) % 1) * Math.PI * 2;
    ctx.beginPath();
    ctx.arc(cx, cy, R, a0, a1);
    ctx.strokeStyle = phase === 1 ? "#f0b429" : "#5ec8ff";
    ctx.lineWidth = 6;
    ctx.lineCap = "round";
    ctx.stroke();
    ctx.fillStyle = "#2a6f96";
    ctx.font = `${Math.max(9, w * 0.1)}px monospace`;
    ctx.textAlign = "center";
    ctx.fillText(label, cx, cy + 4);
  }

  const core = $("#core");
  const schematic = $("#schematic");
  const wave = $("#wave");
  const hex = $("#hex");
  const spark = $("#spark");
  const radars = $$("canvas.radar");
  const ringA = $("#ringA");
  const ringB = $("#ringB");
  const ringC = $("#ringC");

  function frame(now) {
    const t = now - t0;
    drawCore(core, t);
    drawSchematic(schematic, t);
    drawWave(wave, t);
    drawHex(hex, t);
    drawSpark(spark, t);
    radars.forEach((c, i) => drawRadar(c, t, i));
    drawRing(ringA, t, 0, "AZ");
    drawRing(ringB, t, 1, "EL");
    drawRing(ringC, t, 2, "THR");
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);

  window.addEventListener("resize", () => {
    // next frame resizes canvases
  });

  say("array node 7 online");
})();
