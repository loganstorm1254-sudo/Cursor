#!/usr/bin/env node
// update-os IP KEY LINK
// SSHs to the robot and runs: update-os LINK
// If LINK is this PC, the QuietOS OTA is served at that link until update-os exits.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OTA_NAME = "quietos-3.0.1.898899d.ota";
const MIN_OTA_SIZE = 1000000;

function usage() {
  console.error("update-os IP KEY LINK");
  process.exit(1);
}

function otaReady(filePath) {
  try {
    return fs.statSync(filePath).size >= MIN_OTA_SIZE;
  } catch {
    return false;
  }
}

function joinParts() {
  const parts = [0, 1, 2, 3, 4].map((i) =>
    path.join(ROOT, "ota-parts", `${OTA_NAME}.part0${i}`),
  );
  if (!parts.every((part) => fs.existsSync(part))) {
    return null;
  }
  const dest = path.join(ROOT, "out", OTA_NAME);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  const fd = fs.openSync(dest, "w");
  try {
    for (const part of parts) {
      fs.writeSync(fd, fs.readFileSync(part));
    }
  } finally {
    fs.closeSync(fd);
  }
  return otaReady(dest) ? dest : null;
}

function ensureOta() {
  const outPath = path.join(ROOT, "out", OTA_NAME);
  if (otaReady(outPath)) {
    return outPath;
  }
  const joined = joinParts();
  if (joined) {
    return joined;
  }
  throw new Error("QuietOS OTA is missing. Run join-ota.bat, then run update-os again.");
}

function localAddresses() {
  const found = new Set(["127.0.0.1", "localhost"]);
  for (const addrs of Object.values(os.networkInterfaces())) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4") {
        found.add(addr.address);
      }
    }
  }
  return found;
}

function allowFirewall(port) {
  if (!isWin()) {
    return;
  }
  spawnSync(
    "netsh",
    [
      "advfirewall",
      "firewall",
      "add",
      "rule",
      `name=QuietOS OTA ${port}`,
      "dir=in",
      "action=allow",
      "protocol=TCP",
      `localport=${port}`,
    ],
    { stdio: "ignore" },
  );
}

function serveOta(otaPath, port, pathname) {
  const server = http.createServer((req, res) => {
    const url = new URL(req.url || "/", "http://127.0.0.1");
    if (url.pathname !== pathname) {
      res.writeHead(404);
      res.end();
      return;
    }
    const size = fs.statSync(otaPath).size;
    res.writeHead(200, {
      "Content-Type": "application/octet-stream",
      "Content-Length": size,
    });
    if (req.method === "HEAD") {
      res.end();
      return;
    }
    fs.createReadStream(otaPath).pipe(res);
  });
  return new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(port, "0.0.0.0", () => resolve(server));
  });
}

function sshArgs(keyPath, ip, remote) {
  const knownHosts = isWin() ? "NUL" : "/dev/null";
  return [
    "-tt",
    "-i",
    keyPath,
    "-o",
    "IdentitiesOnly=yes",
    "-o",
    "StrictHostKeyChecking=no",
    "-o",
    `UserKnownHostsFile=${knownHosts}`,
    "-o",
    "PubkeyAcceptedAlgorithms=+ssh-rsa",
    "-o",
    "HostKeyAlgorithms=+ssh-rsa",
    `root@${ip}`,
    remote,
  ];
}

async function main() {
  const [ip, keyArg, link] = process.argv.slice(2);
  if (!ip || !keyArg || !link) {
    usage();
  }
  const keyPath = path.resolve(keyArg);
  if (!fs.existsSync(keyPath)) {
    throw new Error(`SSH key not found: ${keyPath}`);
  }

  let parsed;
  try {
    parsed = new URL(link);
  } catch {
    throw new Error(`OTA link is not a URL: ${link}`);
  }

  let server = null;
  if (localAddresses().has(parsed.hostname)) {
    const otaPath = ensureOta();
    const port = parsed.port ? Number(parsed.port) : parsed.protocol === "https:" ? 443 : 80;
    allowFirewall(port);
    server = await serveOta(otaPath, port, parsed.pathname);
  }

  try {
    const status = await new Promise((resolve, reject) => {
      const child = spawn("ssh", sshArgs(keyPath, ip, `update-os ${link}`), {
        stdio: "inherit",
      });
      child.on("error", reject);
      child.on("close", (code) => resolve(code ?? 1));
    });
    if (status !== 0) {
      process.exitCode = status;
    }
  } finally {
    if (server) {
      server.close();
    }
  }
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
