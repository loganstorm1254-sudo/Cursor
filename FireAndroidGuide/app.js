const model = document.getElementById("model");
const pathA = document.getElementById("pathA");
const pathB = document.getElementById("pathB");
const lineageCopy = document.getElementById("lineageCopy");
const lineageNote = document.getElementById("lineageNote");

const copy = {
  raspite: {
    a: "active",
    b: "active",
    text:
      "Your HD 8 (2022/2024) / HD 8 Plus (2022) can run real Android via official LineageOS (codename raspite). Kids yellow shells are fine — same board. Use Path B if you want full Android; Path A if you only want Play Store quickly.",
    note:
      "If the OS file you already have is a Lineage raspite build, follow the official wiki install steps exactly. If it’s a random Android ZIP, don’t flash it.",
  },
  toolbox: {
    a: "active",
    b: "dim",
    text:
      "For this model (or if you’re unsure), full Lineage unlock usually isn’t available. Use Path A — Fire Toolbox — to get Play Store and a normal Android-style home screen while staying on Fire OS.",
    note:
      "An OS image that isn’t matched to an unlockable Fire codename won’t help. Prefer Fire Toolbox over flashing unknowns.",
  },
};

function apply() {
  const key = model.value === "raspite" ? "raspite" : model.value ? "toolbox" : null;
  pathA.classList.remove("active", "dim");
  pathB.classList.remove("active", "dim", "muted");

  if (!key) {
    pathB.classList.add("muted");
    lineageCopy.innerHTML =
      "Select your model above. Full Android (LineageOS) is officially supported for <strong>Fire HD 8 / HD 8 Plus 2022 and Fire HD 8 2024</strong> (codename <span class=\"mono\">raspite</span>). Other yellow Kids tablets usually cannot unlock the bootloader — use Path A.";
    lineageNote.innerHTML =
      "If you already downloaded “the OS,” check the filename/codename matches <span class=\"mono\">raspite</span> (or your exact XDA device thread). Wrong image = soft-brick risk.";
    return;
  }

  const cfg = copy[key];
  pathA.classList.add(cfg.a);
  pathB.classList.add(cfg.b);
  lineageCopy.textContent = cfg.text;
  lineageNote.textContent = cfg.note;
}

model.addEventListener("change", apply);
apply();
