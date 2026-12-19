#!/usr/bin/env node
// update-os IP KEY LINK
// SSHs to the robot and runs: update-os LINK
// If LINK is this PC, the QuietOS OTA is served at that link until update-os exits.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import https from "node:https";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OTA_NAME = "quietos-3.0.1.898899d.ota";
// QuietOS images change size when the song clip changes. A fixed byte count
// made the flasher reuse an older image that was still sitting in out/.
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
  const parts = [];
  for (let i = 0; i < 100; i++) {
    const part = path.join(ROOT, "ota-parts", `${OTA_NAME}.part${String(i).padStart(2, "0")}`);
    if (!fs.existsSync(part)) break;
    parts.push(part);
  }
  if (parts.length === 0) {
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

function lanIp(robotIp) {
  const prefix = robotIp.split(".").slice(0, 3).join(".");
  const found = [];
  for (const addrs of Object.values(os.networkInterfaces())) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4" && !addr.internal) found.push(addr.address);
    }
  }
  return found.find((ip) => ip.startsWith(`${prefix}.`)) || found[0] || "";
}

function download(url, dest) {
  return new Promise((resolve, reject) => {
    const get = (current) => {
      const lib = current.startsWith("https:") ? https : http;
      lib.get(current, (res) => {
        if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) {
          res.resume();
          get(new URL(res.headers.location, current).href);
          return;
        }
        if (res.statusCode !== 200) {
          reject(new Error(`OTA download failed: HTTP ${res.statusCode}`));
          return;
        }
        const expected = Number(res.headers["content-length"] || 0);
        const file = fs.createWriteStream(dest);
        res.pipe(file);
        file.on("finish", () => file.close(() => resolve(expected)));
        file.on("error", reject);
      }).on("error", reject);
    };
    get(url);
  });
}

async function ensureRemoteOta(link) {
  const dest = path.join(ROOT, "out", OTA_NAME);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  const partial = `${dest}.download`;
  console.log(`Downloading ${link}`);
  const expected = await download(link, partial);
  const size = fs.statSync(partial).size;
  if (size < MIN_OTA_SIZE || (expected > 0 && size !== expected)) {
    fs.unlinkSync(partial);
    throw new Error(`Downloaded OTA is ${size} bytes, expected ${expected || "a full image"}.`);
  }
  fs.renameSync(partial, dest);
  console.log(`Using OTA ${size} bytes`);
  return dest;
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
  if (!localAddresses().has(parsed.hostname)) {
    await ensureRemoteOta(link);
  }
  const otaPath = ensureOta();
  const host = localAddresses().has(parsed.hostname) ? parsed.hostname : lanIp(ip);
  if (!host) {
    throw new Error("This PC has no LAN IPv4 address for Vector to download from.");
  }
  const port = localAddresses().has(parsed.hostname) && parsed.port ? Number(parsed.port) : 8010;
  const pathname = `/${OTA_NAME}`;
  const robotLink = `http://${host}:${port}${pathname}`;
  allowFirewall(port);
  server = await serveOta(otaPath, port, pathname);
  console.log(`Vector will download ${robotLink}`);
  console.log("Leave this window open until the percent line finishes.");

  const started = Date.now();
  try {
    const remote = `rm -f /run/update-engine/done /run/update-engine/error /persist/boot_anim.raw; update-os '${robotLink}'`;
    const status = await new Promise((resolve, reject) => {
      const child = spawn("ssh", sshArgs(keyPath, ip, remote), {
        stdio: "inherit",
      });
      child.on("error", reject);
      child.on("close", (code) => resolve(code ?? 1));
    });
    if (Date.now() - started < 20000) {
      console.error("Vector rebooted before the OS download could finish. The update did not install.");
      process.exitCode = 1;
    } else if (status !== 0) {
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
