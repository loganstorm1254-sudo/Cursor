const model = document.getElementById("model");
const pathA = document.getElementById("pathA");
const pathB = document.getElementById("pathB");
const lineageTitle = document.getElementById("lineageTitle");
const lineageCopy = document.getElementById("lineageCopy");
const lineageSteps = document.getElementById("lineageSteps");
const lineageNote = document.getElementById("lineageNote");

const guides = {
  karnak: {
    a: "active",
    b: "active",
    title: "LineageOS on HD 8 8th gen (karnak)",
    text:
      "Fire HD 8 8th generation (2018) is codename karnak. Real Android is possible after an XDA unlock (amonet → TWRP), then a karnak Lineage zip. Kids yellow shell is fine — same board. This is advanced: Linux PC, USB, and brick risk on some later hardware revisions.",
    steps: [
      'Confirm About says Fire HD 8 (8th Generation) / 2018. Codename must be <span class="mono">karnak</span>.',
      'Read and follow the unlock thread exactly: <a href="https://xdaforums.com/t/unlock-root-twrp-unbrick-fire-hd-8-2018-karnak-amonet-3.3963496/" rel="noopener noreferrer" target="_blank">amonet-3 for karnak</a> (Linux).',
      "After TWRP is installed, wipe system/data/cache, then flash a <strong>karnak</strong> Lineage zip (e.g. Lineage 20 thread on XDA). Optional ARM GApps.",
      "Your OS file must say karnak. A raspite / 2022 / 2024 image will brick or refuse to boot.",
      "If you only want Play Store, stop and use Path A instead — much safer.",
    ],
    note:
      "Some karnak units got a hardware change that blocks bootrom unbrick. If unlock guides warn about your FireOS version, prefer Path A or the hardware-short method in the XDA thread — don’t improvise.",
  },
  raspite: {
    a: "active",
    b: "active",
    title: "LineageOS (official raspite)",
    text:
      "Your HD 8 (2022/2024) / HD 8 Plus (2022) can run official LineageOS (codename raspite). Kids yellow shells are fine — same board. Use Path B for full Android; Path A if you only want Play Store quickly.",
    steps: [
      "Confirm the device is raspite on the LineageOS device page.",
      'Follow the official install guide only: <a href="https://wiki.lineageos.org/devices/raspite/" rel="noopener noreferrer" target="_blank">wiki.lineageos.org/devices/raspite</a> — unlock, install recovery, sideload the ROM.',
      "Backup anything you care about first; this wipes the tablet.",
      "Do not flash a ROM meant for a different year/model (karnak ≠ raspite).",
    ],
    note:
      "If the OS file you already have is a Lineage raspite build, follow the official wiki install steps exactly. If it’s a random Android ZIP, don’t flash it.",
  },
  toolbox: {
    a: "active",
    b: "dim",
    title: "LineageOS usually not available",
    text:
      "For this model (or if you’re unsure), a reliable full Lineage unlock usually isn’t available. Use Path A — Fire Toolbox — to get Play Store and a normal Android-style home screen while staying on Fire OS.",
    steps: [
      "Stick with Fire Toolbox unless an XDA thread names your exact year/codename.",
      "Do not flash karnak or raspite images on the wrong tablet.",
    ],
    note:
      "An OS image that isn’t matched to an unlockable Fire codename won’t help. Prefer Fire Toolbox over flashing unknowns.",
  },
};

function setSteps(htmlItems) {
  lineageSteps.innerHTML = htmlItems.map((item) => `<li>${item}</li>`).join("");
}

function apply() {
  const key = model.value || null;
  pathA.classList.remove("active", "dim");
  pathB.classList.remove("active", "dim", "muted");

  if (!key) {
    pathB.classList.add("muted");
    lineageTitle.textContent = "LineageOS (only some models)";
    lineageCopy.innerHTML =
      "Select your model above. <strong>HD 8 8th gen (2018)</strong> = <span class=\"mono\">karnak</span> (XDA unlock + Lineage). <strong>HD 8 2022/2024</strong> = official <span class=\"mono\">raspite</span>. Many others should use Path A only.";
    setSteps([
      "Pick your model in the dropdown.",
      "Match any ROM zip to that codename before flashing.",
    ]);
    lineageNote.textContent =
      "Wrong image for the wrong year is the usual brick path.";
    return;
  }

  const cfg = guides[key] || guides.toolbox;
  pathA.classList.add(cfg.a);
  pathB.classList.add(cfg.b);
  lineageTitle.textContent = cfg.title;
  lineageCopy.textContent = cfg.text;
  setSteps(cfg.steps);
  lineageNote.textContent = cfg.note;
}

model.addEventListener("change", apply);
apply();
