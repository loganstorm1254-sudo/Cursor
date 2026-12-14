const unlock = document.getElementById("unlock");
const panel = document.getElementById("panel");
const unlockStatus = document.getElementById("unlock-status");
const saveStatus = document.getElementById("save-status");
const form = document.getElementById("settings");
const pinInput = document.getElementById("pin");
const openButton = document.getElementById("open");
const bluetoothButton = document.getElementById("bluetooth");
let ble = null;
let faceTimer = 0;
let faceBusy = false;
const faceCanvas = document.getElementById("face");
const faceStatus = document.getElementById("face-status");

function drawFace(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const width = view.getUint16(4, true);
  const height = view.getUint16(6, true);
  if (width !== faceCanvas.width || height !== faceCanvas.height) return;
  const ctx = faceCanvas.getContext("2d");
  const image = ctx.createImageData(width, height);
  let pixel = 8;
  for (let i = 0; i < image.data.length; i += 4) {
    const value = view.getUint16(pixel, true);
    pixel += 2;
    image.data[i] = ((value >> 11) & 31) * 255 / 31;
    image.data[i + 1] = ((value >> 5) & 63) * 255 / 63;
    image.data[i + 2] = (value & 31) * 255 / 31;
    image.data[i + 3] = 255;
  }
  ctx.putImageData(image, 0, 0);
}

async function refreshFace() {
  if (faceBusy || panel.classList.contains("hidden")) return;
  faceBusy = true;
  try {
    const res = await fetch("/api/frame", { cache: "no-store" });
    if (res.status === 401) {
      stopFace();
      startLocked();
      return;
    }
    if (!res.ok) {
      faceStatus.textContent = "Waiting for Vector's screen…";
      return;
    }
    const bytes = new Uint8Array(await res.arrayBuffer());
    if (bytes.byteLength < 8 || String.fromCharCode(bytes[0], bytes[1], bytes[2], bytes[3]) !== "VFCE") return;
    drawFace(bytes);
    faceStatus.textContent = "Live screen";
  } catch {
    faceStatus.textContent = "Waiting for Vector's screen…";
  } finally {
    faceBusy = false;
  }
}

function stopFace() {
  clearInterval(faceTimer);
  faceTimer = 0;
}

function startFace() {
  stopFace();
  refreshFace();
  faceTimer = setInterval(refreshFace, 300);
}

function showPanel(data) {
  unlock.classList.add("hidden");
  panel.classList.remove("hidden");
  startFace();
  document.getElementById("who").textContent = `Vector ${data.device} · screen ${data.screen || "unknown"}`;
  for (const [key, value] of Object.entries(data.settings || {})) {
    const field = form.elements.namedItem(key);
    if (field) field.value = value;
  }
}

async function loadPanel() {
  const res = await fetch("/api/panel", { cache: "no-store" });
  if (!res.ok) return false;
  showPanel(await res.json());
  return true;
}

async function startLocked() {
  unlock.classList.remove("hidden");
  panel.classList.add("hidden");
  stopFace();
  pinInput.disabled = false;
  openButton.disabled = false;
  await fetch("/api/lock", { method: "POST", cache: "no-store" });
}

bluetoothButton.addEventListener("click", async () => {
  bluetoothButton.disabled = true;
  try {
    ble = new PanelBluetooth((text) => {
      unlockStatus.textContent = text;
    });
    await ble.connect();
  } catch (error) {
    bluetoothButton.disabled = false;
    unlockStatus.textContent = error && error.message ? error.message : "Bluetooth connect failed.";
  }
});

openButton.addEventListener("click", async () => {
  const code = pinInput.value.trim();
  if (!code) {
    unlockStatus.textContent = "Type the PIN from the face, then click Connect.";
    return;
  }
  openButton.disabled = true;
  unlockStatus.textContent = "Connecting…";
  const started = await fetch("/api/unlock", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ code }),
  });
  const body = await started.json();
  if (!started.ok) {
    openButton.disabled = false;
    unlockStatus.textContent = body.error || "Could not start the connection.";
    return;
  }
  unlockStatus.textContent = "Waiting for Vector to accept the PIN…";
  for (let i = 0; i < 30; i++) {
    await new Promise((resolve) => setTimeout(resolve, 1000));
    const wait = await fetch(`/api/unlock/wait?ticket=${encodeURIComponent(body.ticket)}`, { cache: "no-store" });
    const result = await wait.json();
    if (result.ok) {
      unlockStatus.textContent = "";
      await loadPanel();
      return;
    }
  }
  openButton.disabled = false;
  unlockStatus.textContent = "Vector did not accept that PIN. Check the code on the face and click Connect again.";
});

pinInput.addEventListener("keydown", (event) => {
  if (event.key === "Enter") {
    event.preventDefault();
    openButton.click();
  }
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  const settings = {};
  for (const element of form.elements) {
    if (element.name) settings[element.name] = element.value;
  }
  saveStatus.textContent = "Sending settings to Vector…";
  const res = await fetch("/api/settings", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify(settings),
  });
  const body = await res.json();
  if (!body.ok) {
    saveStatus.textContent = body.error || "Save failed.";
    return;
  }
  saveStatus.textContent = "Waiting for Vector to apply the settings…";
  for (let i = 0; i < 12; i++) {
    await new Promise((resolve) => setTimeout(resolve, 1000));
    const panelRes = await fetch("/api/panel", { cache: "no-store" });
    if (!panelRes.ok) continue;
    const panelBody = await panelRes.json();
    if (!panelBody.pending) {
      showPanel(panelBody);
      saveStatus.textContent = "Vector applied every setting.";
      return;
    }
  }
  saveStatus.textContent = "Vector has not applied the settings yet. Leave the panel open and save again.";
});

startLocked();
