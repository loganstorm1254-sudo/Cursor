#!/usr/bin/env node
// Serves the QuietOS OTA on this PC and runs the normal WireOS command:
//   ssh -i KEY root@IP "update-os http://THIS-PC:8010/quietos-3.0.1.898899d.ota"
// Done is printed only after update-os prints Rebooting and the robot comes
// back with the triple-click mute build in /anki/bin/vic-anim.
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
const MUTE_MARK = "TRIPLE_PRESS";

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
  throw new Error(
    `QuietOS OTA is missing or the wrong size. Run join-ota.bat, then flash again.`,
  );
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
    console.log(`HTTP ${req.method} ${url.pathname} from ${req.socket.remoteAddress}`);
    if (url.pathname !== `/${OTA_NAME}`) {
      res.writeHead(404);
      res.end();
      return;
    }
    const size = fs.statSync(otaPath).size;
    if (req.method === "HEAD") {
      res.writeHead(200, {
        "Content-Type": "application/octet-stream",
        "Content-Length": size,
        "Accept-Ranges": "bytes",
      });
      res.end();
      return;
    }
    res.writeHead(200, {
      "Content-Type": "application/octet-stream",
      "Content-Length": size,
      "Accept-Ranges": "bytes",
    });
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
    "-o",
    "ConnectTimeout=15",
    `root@${ip}`,
    remote,
  ];
}

function ssh(keyPath, ip, remote) {
  console.log(`ssh -i ${keyPath} root@${ip} "${remote}"`);
  return new Promise((resolve, reject) => {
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
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function waitForMuteBuild(keyPath, ip) {
  const remote = `grep -a -q ${MUTE_MARK} /anki/bin/vic-anim && echo QUIETOS_MUTE_BUILD && getprop ro.anki.version`;
  for (let attempt = 1; attempt <= 36; attempt += 1) {
    console.log(`Checking the robot after reboot (${attempt}/36)...`);
    const result = await ssh(keyPath, ip, remote);
    if (result.out.includes("QUIETOS_MUTE_BUILD")) {
      return result.out;
    }
    await sleep(5000);
  }
  throw new Error(
    "update-os did not put the new QuietOS build on Vector. The mute build is not in /anki/bin/vic-anim.",
  );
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

  allowFirewall();
  const server = await serveOta(otaPath);
  console.log(`Robot: ${ip}`);
  console.log(`Key:   ${keyPath}`);
  console.log(`OTA:   ${otaUrl}`);
  console.log(`Running: update-os ${otaUrl}`);
  console.log("Keep Vector on the charger. Leave this window open.");
  console.log("");

  try {
    const probe = await ssh(
      keyPath,
      ip,
      "echo SSH_OK && command -v update-os && getprop ro.anki.version",
    );
    if (probe.status !== 0 || !probe.out.includes("SSH_OK") || !probe.out.includes("update-os")) {
      throw new Error("SSH did not reach update-os on the robot. Nothing was installed.");
    }

    const result = await ssh(
      keyPath,
      ip,
      `rm -f /run/update-engine/done /run/update-engine/error; update-os ${otaUrl}`,
    );
    const rebooted = /Rebooting/i.test(result.out);
    if (!rebooted) {
      spawnSync("ssh", sshArgs(keyPath, ip, "systemctl start anki-robot.target"), {
        stdio: "inherit",
      });
      throw new Error(
        "update-os did not finish. Vector was not updated. The robot output is above.",
      );
    }

    console.log("update-os printed Rebooting. Waiting for Vector to come back...");
    await waitForMuteBuild(keyPath, ip);
    console.log("update-os finished. The triple-click mute build is on Vector.");
  } finally {
    server.close();
  }
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
