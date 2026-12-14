import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";

export const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
export const WEB = path.join(ROOT, "websetup", "vector-web-setup");
export const OUT = path.join(ROOT, "out");
export const CLI = path.join(WEB, "vector-web-setup.js");

export function isWin() {
  return process.platform === "win32";
}

export function nextSetupCmd(addOta = false) {
  if (isWin()) {
    return addOta ? "setup-websetup.bat --add-quietos-ota" : "setup-websetup.bat";
  }
  return addOta
    ? "./scripts/setup-websetup.sh --add-quietos-ota"
    : "./scripts/setup-websetup.sh";
}

export function nextServeCmd() {
  return isWin() ? "serve-websetup.bat" : "./scripts/serve-websetup.sh";
}

export function requireNodeTools() {
  const node = spawnSync(process.execPath, ["-v"], { encoding: "utf8" });
  if (node.status !== 0) {
    throw new Error("Node.js is required. Install it from https://nodejs.org/");
  }
}

function quoteWindowsArg(value) {
  const text = String(value);
  if (text.length === 0) {
    return '""';
  }
  if (!/[\s"]/u.test(text)) {
    return text;
  }
  return `"${text.replace(/"/g, '\\"')}"`;
}

export function run(cmd, args, cwd) {
  // Windows Node is usually C:\Program Files\nodejs\node.exe. With shell:true,
  // spawnSync passes that path to cmd.exe, which splits on the space unless
  // the executable and args are quoted as one command line.
  const result = isWin()
    ? spawnSync([cmd, ...args].map(quoteWindowsArg).join(" "), {
        cwd,
        stdio: "inherit",
        shell: true,
        windowsVerbatimArguments: true,
      })
    : spawnSync(cmd, args, {
        cwd,
        stdio: "inherit",
        shell: false,
      });
  if (result.error) {
    throw result.error;
  }
  return result.status ?? 1;
}

export function runNpmInstall() {
  console.log("==> npm install (vendored digital-dream-labs/vector-web-setup)");
  const status = run("npm", ["install"], WEB);
  if (status !== 0) {
    throw new Error("npm install failed");
  }
}

export function runVws(args) {
  return run(process.execPath, [CLI, ...args], WEB);
}

export function lanIp() {
  const nets = os.networkInterfaces();
  for (const addrs of Object.values(nets)) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4" && !addr.internal) {
        return addr.address;
      }
    }
  }
  return "127.0.0.1";
}

export function fileIsUsableOta(filePath) {
  try {
    const st = fs.statSync(filePath);
    return st.isFile() && st.size > 1024;
  } catch {
    return false;
  }
}

export function resolveQuietOsOta() {
  const candidates = [
    path.join(OUT, "quietos-latest.ota"),
    path.join(OUT, "quietos-3.0.1.898899d.ota"),
  ];
  for (const candidate of candidates) {
    if (fileIsUsableOta(candidate)) {
      return fs.realpathSync(candidate);
    }
  }
  if (fs.existsSync(OUT)) {
    const found = fs
      .readdirSync(OUT)
      .filter((name) => name.endsWith(".ota"))
      .map((name) => path.join(OUT, name))
      .filter(fileIsUsableOta);
    if (found[0]) {
      return found[0];
    }
  }
  return null;
}

export function ensureQuietOsStack() {
  const settingsPath = path.join(WEB, "site", "data", "settings.json");
  if (!fs.existsSync(settingsPath)) {
    return;
  }
  const settings = JSON.parse(fs.readFileSync(settingsPath, "utf8"));
  settings.stacks = settings.stacks || {};
  const prod = settings.stacks.prod || {
    accountEndpoints: "https://accounts.api.anki.com",
    apiKeys: "luyain9ep5phahP8aph8xa",
  };
  if (!settings.stacks.quietos) {
    settings.stacks.quietos = {
      accountEndpoints: prod.accountEndpoints,
      apiKeys: prod.apiKeys,
    };
    fs.writeFileSync(settingsPath, JSON.stringify(settings, null, 2) + "\n");
  }
}

export function dropUnreachableLocalOtas() {
  const inventoryPath = path.join(WEB, "site", "data", "inventory.json");
  if (!fs.existsSync(inventoryPath)) {
    return;
  }
  const inventory = JSON.parse(fs.readFileSync(inventoryPath, "utf8"));
  let changed = false;
  for (const env of Object.keys(inventory)) {
    if (!Array.isArray(inventory[env])) {
      continue;
    }
    const next = inventory[env].filter((entry) => {
      const url = String(entry.url || "");
      const local = url.includes("127.0.0.1:8000") || url.includes("localhost:8000");
      if (!local) {
        return true;
      }
      const dest = path.join(WEB, "site", "firmware", env, entry.name);
      if (fileIsUsableOta(dest)) {
        return true;
      }
      changed = true;
      return false;
    });
    inventory[env] = next;
  }
  if (changed) {
    fs.writeFileSync(inventoryPath, JSON.stringify(inventory, null, 2) + "\n");
  }
  const stale = path.join(WEB, "site", "firmware", "quietos", "quietos-latest.ota");
  if (fs.existsSync(stale) && !fileIsUsableOta(stale)) {
    fs.unlinkSync(stale);
  }
}


export function installQuietOsOta() {
  const src = resolveQuietOsOta();
  if (!src) {
    return null;
  }
  const destDir = path.join(WEB, "site", "firmware", "quietos");
  fs.mkdirSync(destDir, { recursive: true });
  const dest = path.join(destDir, "quietos-latest.ota");
  fs.copyFileSync(src, dest);
  return dest;
}

export function ensureConfigured() {
  const settings = path.join(WEB, "site", "data", "settings.json");
  const inventory = path.join(WEB, "site", "data", "inventory.json");
  if (!fs.existsSync(settings) || !fs.existsSync(inventory)) {
    runVws(["configure"]);
  }
}
