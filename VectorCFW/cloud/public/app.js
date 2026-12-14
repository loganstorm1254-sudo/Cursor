const unlock = document.getElementById("unlock");
const panel = document.getElementById("panel");
const unlockStatus = document.getElementById("unlock-status");
const saveStatus = document.getElementById("save-status");
const form = document.getElementById("settings");
const pinInput = document.getElementById("pin");
const openButton = document.getElementById("open");
const bluetoothButton = document.getElementById("bluetooth");
let pinUnblurred = false;
let ble = null;

function setPinReady(ready) {
  pinUnblurred = ready;
  pinInput.disabled = !ready;
  openButton.disabled = !ready;
}

function showPanel(data) {
  unlock.classList.add("hidden");
  panel.classList.remove("hidden");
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
  setPinReady(false);
  await fetch("/api/lock", { method: "POST", cache: "no-store" });
}

bluetoothButton.addEventListener("click", async () => {
  setPinReady(false);
  bluetoothButton.disabled = true;
  try {
    ble = new PanelBluetooth((text, ready) => {
      unlockStatus.textContent = text;
      setPinReady(ready);
      if (!ready) bluetoothButton.disabled = false;
    });
    await ble.connect();
  } catch (error) {
    bluetoothButton.disabled = false;
    setPinReady(false);
    unlockStatus.textContent = error && error.message ? error.message : "Bluetooth connect failed.";
  }
});

openButton.addEventListener("click", async () => {
  if (!pinUnblurred) {
    unlockStatus.textContent = "Connect over Bluetooth first. The face has to change from ###### to the PIN.";
    return;
  }
  const code = pinInput.value.trim();
  unlockStatus.textContent = "Checking Vector…";
  const started = await fetch("/api/unlock", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ code }),
  });
  const body = await started.json();
  if (!started.ok) {
    unlockStatus.textContent = body.error || "Could not start unlock.";
    return;
  }
  unlockStatus.textContent = "Waiting for Vector to accept the PIN…";
  for (let i = 0; i < 20; i++) {
    await new Promise((resolve) => setTimeout(resolve, 1000));
    const wait = await fetch(`/api/unlock/wait?ticket=${encodeURIComponent(body.ticket)}`);
    const result = await wait.json();
    if (result.ok) {
      unlockStatus.textContent = "";
      await loadPanel();
      return;
    }
  }
  unlockStatus.textContent = "Vector did not accept that PIN. Check the face and the arm-lift menu, then try again.";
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
    const panelRes = await fetch("/api/panel");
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
