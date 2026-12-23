#!/usr/bin/env node
// Cross-platform DDL vector-web-setup server.
// Windows:  serve-websetup.bat
// Linux/mac: ./scripts/serve-websetup.sh
import fs from "node:fs";
import path from "node:path";
import {
  WEB,
  dropUnreachableLocalOtas,
  ensureConfigured,
  ensureQuietOsStack,
  installQuietOsOta,
  lanIp,
  requireNodeTools,
  runNpmInstall,
  runVws,
} from "./lib-websetup.mjs";

const port = process.argv[2] && /^\d+$/.test(process.argv[2]) ? process.argv[2] : "8000";

requireNodeTools();

if (!fs.existsSync(path.join(WEB, "node_modules"))) {
  runNpmInstall();
}

ensureConfigured();
ensureQuietOsStack();
dropUnreachableLocalOtas();

const copied = installQuietOsOta();
if (copied) {
  console.log(`==> QuietOS OTA served at /static/firmware/quietos/quietos-latest.ota`);
} else {
  console.log("==> No QuietOS OTA in VectorCFW/out yet. Web setup will still run.");
  console.log("    WireOS fallback remains available under the quietos stack.");
}

const host = lanIp();
console.log("==> Serving vector-web-setup");
console.log(`    Open Chrome -> http://localhost:${port}/`);
console.log(`    LAN IP (for robot OTA pulls): ${host}`);
console.log("    Pair: Vector on charger, double-tap backpack.");
console.log("    Recovery / custom OTA: hold backpack ~15s on charger.");

const status = runVws(["serve", "-p", port]);
process.exit(status);
