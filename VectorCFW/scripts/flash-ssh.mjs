#!/usr/bin/env node
// Serves the QuietOS OTA, then runs only:
//   update-os http://THIS-PC:8010/quietos-3.0.1.898899d.ota
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const DEFAULT_IP = "192.168.0.103";
const DEFAULT_KEY = path.join(os.homedir(), "Downloads", "ssh_root_key");
const OTA_NAME = "quietos-3.0.1.898899d.ota";
const OTA_SIZE = 188682240;
const PORT = 8010;

function otaReady(filePath) {
  try {
    return fs.statSync(filePath).size === OTA_SIZE;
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
  throw new Error("QuietOS OTA is missing. Run join-ota.bat, then run this again.");
}

function lanIp(robotIp) {
  const prefix = robotIp.split(".").slice(0, 3).join(".");
  const found = [];
  for (const addrs of Object.values(os.networkInterfaces())) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4" && !addr.internal) {
        found.push(addr.address);
      }
    }
  }
  return found.find((ip) => ip.startsWith(`${prefix}.`)) || found[0] || "";
}

function allowFirewall() {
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
      "name=QuietOS OTA 8010",
      "dir=in",
      "action=allow",
      "protocol=TCP",
      `localport=${PORT}`,
    ],
    { stdio: "ignore" },
  );
}

function serveOta(otaPath) {
  const server = http.createServer((req, res) => {
    const url = new URL(req.url || "/", "http://127.0.0.1");
    if (url.pathname !== `/${OTA_NAME}`) {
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
    server.listen(PORT, "0.0.0.0", () => resolve(server));
  });
}

function sshArgs(keyPath, ip, remote) {
  const knownHosts = isWin() ? "NUL" : "/dev/null";
  return [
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
  const ip = process.argv[2] && !process.argv[2].startsWith("-") ? process.argv[2] : DEFAULT_IP;
  const keyPath = path.resolve(process.argv[3] || DEFAULT_KEY);
  if (!fs.existsSync(keyPath)) {
    throw new Error(`SSH key not found: ${keyPath}`);
  }

  const otaPath = ensureOta();
  const host = lanIp(ip);
  if (!host) {
    throw new Error("This PC has no LAN IPv4 address for Vector to download from.");
  }
  const otaUrl = `http://${host}:${PORT}/${OTA_NAME}`;
  const remote = `update-os ${otaUrl}`;

  allowFirewall();
  const server = await serveOta(otaPath);
  console.log(remote);
  console.log("");

  try {
    const result = await new Promise((resolve, reject) => {
      const child = spawn("ssh", sshArgs(keyPath, ip, remote), {
        stdio: ["ignore", "pipe", "pipe"],
      });
      let out = "";
      child.stdout.on("data", (chunk) => {
        out += chunk.toString();
        process.stdout.write(chunk);
      });
      child.stderr.on("data", (chunk) => {
        out += chunk.toString();
        process.stderr.write(chunk);
      });
      child.on("error", reject);
      child.on("close", (status) => resolve({ status: status ?? 1, out }));
    });

    if (!/Rebooting/i.test(result.out)) {
      throw new Error("update-os did not finish.");
    }
  } finally {
    server.close();
  }
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
