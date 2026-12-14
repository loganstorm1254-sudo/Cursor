#!/usr/bin/env node
// Flash the GitHub-hosted QuietOS OTA.
// Vector update-os needs a plain HTTP URL, so the robot installs from
// http://127.0.0.1 after this PC downloads the file from GitHub and copies it over SSH.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OUT = path.join(ROOT, "out");
const DEFAULT_IP = "192.168.0.103";
const OTA_NAME = "quietos-3.0.1.898899d.ota";
const OTA_SIZE = 190638080;
const MIN_FREE_KB = 210 * 1024;
const GITHUB_OTA_URL =
  process.env.QUIETOS_OTA_URL ||
  "https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-cfw-ignore-898-899-7b39/VectorCFW/hosted/quietos-3.0.1.898899d.ota";

function usage() {
  console.log(`Usage: node scripts/flash-ssh.mjs [robot-ip] [--key path]

Default robot IP: ${DEFAULT_IP}
GitHub OTA: ${GITHUB_OTA_URL}
Looks for the root key in Downloads:
  ssh_root_key, id_rsa, id_rsa_Vector-*, id_rsa_Victor-*`);
}

function parseArgs(argv) {
  const args = { ip: DEFAULT_IP, key: process.env.VECTOR_SSH_KEY || "" };
  for (let i = 0; i < argv.length; i += 1) {
    const arg = argv[i];
    if (arg === "-h" || arg === "--help") {
      usage();
      process.exit(0);
    }
    if (arg === "--key") {
      args.key = argv[i + 1] || "";
      i += 1;
      continue;
    }
    if (!arg.startsWith("-")) {
      args.ip = arg;
    }
  }
  return args;
}

function findKey(explicit) {
  if (explicit) {
    if (!fs.existsSync(explicit)) {
      throw new Error(`SSH key not found: ${explicit}`);
    }
    return path.resolve(explicit);
  }

  const dir = path.join(os.homedir(), "Downloads");
  for (const name of ["ssh_root_key", "ssh_root_key.txt", "id_rsa", "id_rsa.txt"]) {
    const candidate = path.join(dir, name);
    if (fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
      return candidate;
    }
  }

  if (fs.existsSync(dir)) {
    const matches = fs
      .readdirSync(dir)
      .filter((name) => /^(id_rsa[_-].+|ssh_root_key.+)$/i.test(name))
      .map((name) => path.join(dir, name))
      .filter((file) => fs.statSync(file).isFile())
      .sort();
    if (matches.length === 1) {
      return matches[0];
    }
    if (matches.length > 1) {
      throw new Error(
        `Several possible keys in ${dir}:\n  ${matches.join("\n  ")}\nPass one with --key`,
      );
    }
  }

  throw new Error(
    `No Vector root key found in ${dir}. Save the key there, or pass --key path\\to\\key`,
  );
}

function sshBase(keyPath) {
  const knownHosts = isWin() ? "NUL" : "/dev/null";
  return [
    "-i",
    keyPath,
    "-o",
    "IdentitiesOnly=yes",
    "-o",
    "BatchMode=yes",
    "-o",
    "StrictHostKeyChecking=no",
    "-o",
    `UserKnownHostsFile=${knownHosts}`,
    "-o",
    "PubkeyAcceptedAlgorithms=+ssh-rsa",
    "-o",
    "HostKeyAlgorithms=+ssh-rsa",
    "-o",
    "ConnectTimeout=12",
    "-o",
    "ServerAliveInterval=5",
    "-o",
    "ServerAliveCountMax=12",
  ];
}

function runSsh(keyPath, ip, remoteCmd) {
  const result = spawnSync("ssh", [...sshBase(keyPath), `root@${ip}`, remoteCmd], {
    encoding: "utf8",
  });
  if (result.error) {
    throw result.error;
  }
  return result;
}

function runSshLive(keyPath, ip, remoteCmd) {
  return new Promise((resolve, reject) => {
    const child = spawn("ssh", [...sshBase(keyPath), `root@${ip}`, remoteCmd], {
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

function robotStillUp(keyPath, ip) {
  const probe = runSsh(keyPath, ip, "echo SSH_OK");
  return probe.status === 0 && String(probe.stdout || "").includes("SSH_OK");
}

function otaReady(filePath) {
  try {
    return fs.statSync(filePath).size === OTA_SIZE;
  } catch {
    return false;
  }
}

function downloadOta(destPath) {
  fs.mkdirSync(path.dirname(destPath), { recursive: true });
  const tmp = `${destPath}.download`;
  console.log(`==> Downloading QuietOS from GitHub`);
  console.log(GITHUB_OTA_URL);
  const curl = spawnSync(
    "curl",
    ["-L", "--fail", "--retry", "3", "--output", tmp, GITHUB_OTA_URL],
    { stdio: "inherit" },
  );
  if (curl.error || (curl.status ?? 1) !== 0 || !otaReady(tmp)) {
    try {
      fs.unlinkSync(tmp);
    } catch {
      // ignore
    }
    throw new Error(
      "Could not download the QuietOS OTA from GitHub. Check this PC's internet connection.",
    );
  }
  fs.renameSync(tmp, destPath);
  console.log(`Saved ${destPath} (${OTA_SIZE} bytes)`);
}

function ensureLocalOta() {
  const dest = path.join(OUT, OTA_NAME);
  if (otaReady(dest)) {
    return dest;
  }
  const hosted = path.join(ROOT, "hosted", OTA_NAME);
  if (otaReady(hosted)) {
    return hosted;
  }
  downloadOta(dest);
  return dest;
}

function parseDf(text) {
  const mounts = [];
  for (const line of text.split(/\r?\n/)) {
    const parts = line.trim().split(/\s+/);
    if (parts.length < 6 || parts[0] === "Filesystem") {
      continue;
    }
    const freeKb = Number(parts[3]);
    const mount = parts[parts.length - 1];
    if (Number.isFinite(freeKb)) {
      mounts.push({ mount, freeKb });
    }
  }
  return mounts;
}

function pickDest(dfText) {
  const mounts = parseDf(dfText);
  for (const mount of ["/data", "/cache", "/run", "/tmp"]) {
    const hit = mounts.find((entry) => entry.mount === mount);
    if (hit && hit.freeKb >= MIN_FREE_KB) {
      return `${mount}/${OTA_NAME}`;
    }
  }
  return null;
}

function scpOta(keyPath, ip, otaPath, destPath) {
  console.log(`==> Copying the GitHub OTA to root@${ip}:${destPath}`);
  console.log("About 182 MB over Wi-Fi. Leave this window open.");
  let result = spawnSync(
    "scp",
    ["-O", ...sshBase(keyPath), otaPath, `root@${ip}:${destPath}`],
    { stdio: "inherit" },
  );
  if ((result.status ?? 1) !== 0) {
    console.log("Retrying the copy with the default scp protocol.");
    result = spawnSync(
      "scp",
      [...sshBase(keyPath), otaPath, `root@${ip}:${destPath}`],
      { stdio: "inherit" },
    );
  }
  if ((result.status ?? 1) !== 0) {
    throw new Error(`Could not copy the OTA to ${destPath}`);
  }
}

function localUpdateCommand(destPath) {
  const dir = destPath.slice(0, destPath.lastIndexOf("/"));
  const url = `http://127.0.0.1:18010/${OTA_NAME}`;
  return [
    "set -e",
    `test -s ${destPath}`,
    "killall httpd 2>/dev/null || true",
    `if command -v httpd >/dev/null 2>&1; then httpd -p 127.0.0.1:18010 -h ${dir}; elif command -v busybox >/dev/null 2>&1; then busybox httpd -p 127.0.0.1:18010 -h ${dir}; else echo 'No HTTP server on Vector'; exit 1; fi`,
    "sleep 1",
    `echo update-os ${url}`,
    `update-os ${url}`,
  ].join(" && ");
}

function printRobotUpdateError(keyPath, ip) {
  const result = runSsh(
    keyPath,
    ip,
    "echo '--- update-engine error ---'; cat /run/update-engine/error 2>/dev/null; echo; echo '--- curl ---'; curl -V 2>/dev/null | head -n 2",
  );
  const text = `${result.stdout || ""}${result.stderr || ""}`.trim();
  if (text) {
    console.log(text);
  }
}

async function main() {
  const { ip, key: keyArg } = parseArgs(process.argv.slice(2));
  const sshCheck = spawnSync("ssh", ["-V"], { encoding: "utf8" });
  if (sshCheck.error) {
    throw new Error(
      "OpenSSH is required. On Windows, enable the OpenSSH Client optional feature.",
    );
  }

  const keyPath = findKey(keyArg);
  console.log(`Robot: root@${ip}`);
  console.log(`Key:   ${keyPath}`);
  console.log(`GitHub OTA: ${GITHUB_OTA_URL}`);
  console.log("Keep Vector on the charger. Leave this window open.");
  console.log("");

  console.log("==> SSH probe");
  const probe = runSsh(
    keyPath,
    ip,
    "echo SSH_OK; command -v update-os; command -v httpd; command -v busybox; command -v curl; df -k",
  );
  const probeText = `${probe.stdout || ""}${probe.stderr || ""}`;
  process.stdout.write(probeText);
  if (probe.status !== 0 || !probeText.includes("SSH_OK")) {
    throw new Error(
      `SSH to root@${ip} failed.\n${probeText.trim() || "No reply from ssh."}\nSame Wi-Fi, unlocked bot, and the Downloads key are required.`,
    );
  }

  const destPath = pickDest(probeText);
  if (!destPath) {
    throw new Error(
      "Vector does not have about 210 MB free on /data, /cache, /run, or /tmp for the OTA copy.",
    );
  }

  const otaPath = ensureLocalOta();
  scpOta(keyPath, ip, otaPath, destPath);

  const remoteUrl = `http://127.0.0.1:18010/${OTA_NAME}`;
  console.log("==> update-os");
  console.log(remoteUrl);
  console.log("A percent means the install started. Vector reboots when it finishes.");
  const started = Date.now();
  const install = await runSshLive(keyPath, ip, localUpdateCommand(destPath));
  const elapsedMs = Date.now() - started;

  if (install.status === 0 || /Rebooting/i.test(install.out)) {
    console.log("Install finished. Vector should reboot into QuietOS.");
    return;
  }

  if (/Error updating OS/i.test(install.out)) {
    printRobotUpdateError(keyPath, ip);
    throw new Error("update-os reported an error. The robot message is above.");
  }

  // A successful install reboots Vector and drops SSH, often with exit 255.
  if (elapsedMs > 60000 && !robotStillUp(keyPath, ip)) {
    console.log("Vector dropped SSH after the install ran. It is rebooting into QuietOS.");
    return;
  }

  printRobotUpdateError(keyPath, ip);
  throw new Error(
    `update-os exited with code ${install.status}. The SSH and update-engine messages are above.`,
  );
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
