(() => {
  const link = document.getElementById("link");
  const hostInput = document.getElementById("host");
  const dome = document.querySelector(".dome");
  const face = document.getElementById("face");
  const hud = document.getElementById("hud");

  let ws = null;
  let yaw = 0;
  let pitch = 0;
  let dragging = false;
  let lastSend = 0;
  let hideTimer = null;

  const saved = localStorage.getItem("isaacHost");
  if (saved) hostInput.value = saved;

  function setLink(ok, text) {
    link.classList.toggle("on", ok);
    link.classList.toggle("off", !ok);
    link.textContent = text;
  }

  function send(obj) {
    if (!ws || ws.readyState !== WebSocket.OPEN) return;
    ws.send(JSON.stringify(obj));
  }

  function connect() {
    const host = (hostInput.value || "192.168.4.1").trim();
    localStorage.setItem("isaacHost", host);
    if (ws) {
      try { ws.close(); } catch (_) {}
    }
    setLink(false, "Connecting…");
    // ESP32 WebSocketsServer listens on port 81
    const wsUrl = host.includes(":") ? `ws://${host}/` : `ws://${host}:81/`;
    ws = new WebSocket(wsUrl);
    ws.onopen = () => setLink(true, "ESP32 linked");
    ws.onclose = () => {
      setLink(false, "ESP32 offline");
      setTimeout(connect, 2000);
    };
    ws.onerror = () => setLink(false, "ESP32 error");
    ws.onmessage = (ev) => {
      try {
        const msg = JSON.parse(ev.data);
        if (msg.t === "hello" || msg.t === "ack") {
          if (typeof msg.yaw === "number") yaw = msg.yaw;
          if (typeof msg.pitch === "number") pitch = msg.pitch;
          paintHead();
        }
      } catch (_) {}
    };
  }

  function paintHead() {
    dome.style.setProperty("--ry", `${yaw * 0.35}deg`);
    dome.style.setProperty("--rx", `${-pitch * 0.35}deg`);
    dome.style.setProperty("--tx", `${yaw * 0.4}px`);
    dome.style.setProperty("--ty", `${-pitch * 0.35}px`);
  }

  function lookTo(y, p, force) {
    yaw = Math.max(-90, Math.min(90, y));
    pitch = Math.max(-45, Math.min(45, p));
    paintHead();
    const now = performance.now();
    if (force || now - lastSend > 40) {
      lastSend = now;
      send({ t: "look", yaw: Math.round(yaw), pitch: Math.round(pitch) });
    }
  }

  function pointerToLook(clientX, clientY) {
    const r = face.getBoundingClientRect();
    const nx = (clientX - r.left) / r.width * 2 - 1;
    const ny = (clientY - r.top) / r.height * 2 - 1;
    lookTo(nx * 55, -ny * 30);
  }

  face.addEventListener("pointerdown", (e) => {
    dragging = true;
    face.setPointerCapture(e.pointerId);
    pointerToLook(e.clientX, e.clientY);
    bumpHud();
  });
  face.addEventListener("pointermove", (e) => {
    if (!dragging) return;
    pointerToLook(e.clientX, e.clientY);
  });
  face.addEventListener("pointerup", () => { dragging = false; });
  face.addEventListener("pointercancel", () => { dragging = false; });

  document.querySelectorAll("[data-cmd]").forEach((btn) => {
    btn.addEventListener("click", () => {
      const t = btn.getAttribute("data-cmd");
      send({ t });
      if (t === "center") lookTo(0, 0, true);
      bumpHud();
    });
  });

  hostInput.addEventListener("change", connect);
  document.getElementById("btnFs").addEventListener("click", () => {
    const el = document.documentElement;
    if (!document.fullscreenElement) el.requestFullscreen?.();
    else document.exitFullscreen?.();
  });

  function bumpHud() {
    document.body.classList.remove("clean");
    clearTimeout(hideTimer);
    hideTimer = setTimeout(() => document.body.classList.add("clean"), 4000);
  }
  bumpHud();
  window.addEventListener("pointerdown", bumpHud);

  // Device tilt → look (optional; works when permission granted)
  if (window.DeviceOrientationEvent) {
    window.addEventListener("deviceorientation", (e) => {
      if (dragging || e.beta == null || e.gamma == null) return;
      // gentler mapping so phone-in-hand is usable
      const y = Math.max(-90, Math.min(90, e.gamma));
      const p = Math.max(-45, Math.min(45, (e.beta - 45)));
      lookTo(y * 0.6, p * 0.5);
    });
  }

  connect();
})();
