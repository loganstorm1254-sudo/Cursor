const unlock = document.getElementById("unlock");
const panel = document.getElementById("panel");
const unlockStatus = document.getElementById("unlock-status");
const saveStatus = document.getElementById("save-status");
const form = document.getElementById("settings");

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
  const res = await fetch("/api/panel");
  if (!res.ok) return false;
  showPanel(await res.json());
  return true;
}

document.getElementById("open").addEventListener("click", async () => {
  const code = document.getElementById("pin").value.trim();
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
  saveStatus.textContent = body.ok ? "Vector has the new settings." : (body.error || "Save failed.");
  if (body.ok) setTimeout(loadPanel, 2500);
});

loadPanel();
