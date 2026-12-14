#!/usr/bin/env node
// Cross-platform DDL vector-web-setup bootstrap.
// Windows:  setup-websetup.bat
// Linux/mac: ./scripts/setup-websetup.sh
import {
  WEB,
  dropUnreachableLocalOtas,
  ensureConfigured,
  ensureQuietOsStack,
  installQuietOsOta,
  lanIp,
  nextServeCmd,
  requireNodeTools,
  resolveQuietOsOta,
  runNpmInstall,
  runVws,
} from "./lib-websetup.mjs";

const args = process.argv.slice(2);
if (args.includes("-h") || args.includes("--help")) {
  console.log("Usage: setup-websetup [--add-quietos-ota]");
  process.exit(0);
}

const addQuietOs = args.includes("--add-quietos-ota");

requireNodeTools();
runNpmInstall();

console.log("==> vector-web-setup configure");
runVws(["configure"]);
ensureQuietOsStack();
dropUnreachableLocalOtas();

console.log("==> Register firmware sources");
runVws([
  "ota-add",
  "-f",
  "-n",
  "1.6.0.3331.ota",
  "https://github.com/GooeyChickenman/victor/raw/master/firmware/prod/1.6.0.3331.ota",
]);
runVws([
  "ota-add",
  "-f",
  "-n",
  "wireos-latest-dev.ota",
  "-e",
  "quietos",
  "http://ota.pvic.xyz/vic/latest/dev.ota",
]);

const dest = installQuietOsOta();
if (addQuietOs && !dest) {
  console.error(
    "No QuietOS OTA found in VectorCFW/out. Copy quietos-3.0.1.898899d.ota there, then re-run."
  );
  process.exit(1);
}
if (dest) {
  console.log(`==> Installed QuietOS OTA for Chrome: ${dest}`);
}

console.log("==> vector-web-setup ota-sync");
const syncStatus = runVws(["ota-sync"]);
if (syncStatus !== 0) {
  console.log("ota-sync reported errors (some official Anki URLs are offline). Continuing.");
}

ensureConfigured();
ensureQuietOsStack();
dropUnreachableLocalOtas();
installQuietOsOta();

console.log("");
console.log("DDL vector-web-setup is configured.");
console.log(`  Start:   ${nextServeCmd()}`);
console.log("  Open:    Chrome  http://localhost:8000/");
console.log(`  Files:   ${WEB}`);
