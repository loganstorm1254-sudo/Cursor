#!/usr/bin/env node
// SSH in and run update-os. Vector has no room to store the OTA, so the
// robot downloads it. GitHub is tried first. If Vector curl cannot fetch
// that HTTPS URL, this PC serves the same GitHub file over HTTP.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const OUT = path.join(ROOT, "out");
const DEFAULT_IP = "192.168.0.103";
const OTA_NAME = "quietos-3.0.1.898899d.ota";
const OTA_SIZE = 190638080;
const PORT = 8010;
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
  console.log("==> Downloading QuietOS from GitHub");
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
    throw new Error("Could not download the QuietOS OTA from GitHub.");
  }
  fs.renameSync(tmp, destPath);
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

function lanIps(robotIp) {
  const prefix = robotIp.split(".").slice(0, 3).join(".");
  const same = [];
  const other = [];
  for (const addrs of Object.values(os.networkInterfaces())) {
    for (const addr of addrs || []) {
      if (addr.family !== "IPv4" || addr.internal) {
        continue;
      }
      if (addr.address.startsWith(`${prefix}.`)) {
        same.push(addr.address);
      } else {
        other.push(addr.address);
      }
    }
  }
  return [...same, ...other];
}

function allowFirewall() {
  if (!isWin()) {
    return;
  }
  const result = spawnSync(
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
    { encoding: "utf8" },
  );
  if (result.status === 0) {
    console.log("Windows Firewall allows inbound TCP 8010.");
  } else {
    console.log("Could not add a firewall rule. If Vector cannot fetch the file, allow Node.js on private networks.");
  }
}

function serveOta(otaPath) {
  const server = http.createServer((req, res) => {
    const url = new URL(req.url || "/", "http://127.0.0.1");
    if (url.pathname !== `/${OTA_NAME}` && url.pathname !== "/quietos-latest.ota") {
      res.writeHead(404);
      res.end();
      return;
    }
    const size = fs.statSync(otaPath).size;
    const range = req.headers.range;
    if (req.method === "HEAD") {
      res.writeHead(200, {
        "Content-Type": "application/octet-stream",
        "Content-Length": size,
        "Accept-Ranges": "bytes",
      });
      res.end();
      return;
    }
    if (range) {
      const match = /^bytes=(\d*)-(\d*)$/.exec(range);
      if (!match) {
        res.writeHead(416, { "Content-Range": `bytes */${size}` });
        res.end();
        return;
      }
      const start = match[1] ? Number(match[1]) : 0;
      const end = match[2] ? Number(match[2]) : size - 1;
      if (start >= size || end >= size || start > end) {
        res.writeHead(416, { "Content-Range": `bytes */${size}` });
        res.end();
        return;
      }
      res.writeHead(206, {
        "Content-Type": "application/octet-stream",
        "Content-Length": end - start + 1,
        "Content-Range": `bytes ${start}-${end}/${size}`,
        "Accept-Ranges": "bytes",
      });
      fs.createReadStream(otaPath, { start, end }).pipe(res);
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

function robotCanFetch(keyPath, ip, url) {
  // update-os opens the URL with Python urllib, so the check uses that same downloader.
  const cmd = [
    "if command -v python >/dev/null 2>&1; then PY=python; elif command -v python3 >/dev/null 2>&1; then PY=python3; else echo NO_PYTHON; exit 1; fi",
    "$PY - <<'PY'",
    "import sys",
    "try:",
    "    from urllib.request import urlopen",
    "except ImportError:",
    "    from urllib2 import urlopen",
    `data = urlopen(${JSON.stringify(url)}, timeout=20).read(12)`,
    "sys.stdout.write(data if isinstance(data, str) else data.decode('latin1'))",
    "PY",
  ].join("\n");
  const result = runSsh(keyPath, ip, cmd);
  const text = `${result.stdout || ""}${result.stderr || ""}`;
  if (result.status !== 0) {
    process.stdout.write(text);
    return false;
  }
  const ok = text.includes("manifest.ini");
  console.log(ok ? "Vector downloaded the start of the OTA." : "Vector did not receive the OTA header.");
  return ok;
}

function printRobotUpdateError(keyPath, ip) {
  const result = runSsh(
    keyPath,
    ip,
    "echo '--- update-engine error ---'; cat /run/update-engine/error 2>/dev/null; echo; curl -V 2>/dev/null | head -n 3",
  );
  const text = `${result.stdout || ""}${result.stderr || ""}`.trim();
  if (text) {
    console.log(text);
  }
}

async function runUpdateOs(keyPath, ip, url) {
  console.log(`==> update-os ${url}`);
  console.log("A percent means the download started. Vector reboots when it finishes.");
  const started = Date.now();
  const install = await runSshLive(keyPath, ip, `update-os ${url}`);
  const elapsedMs = Date.now() - started;

  if (install.status === 0 || /Rebooting/i.test(install.out)) {
    console.log("Install finished. Vector should reboot into QuietOS.");
    return;
  }
  if (/Error updating OS/i.test(install.out)) {
    printRobotUpdateError(keyPath, ip);
    throw new Error("update-os reported an error. The robot message is above.");
  }
  if (elapsedMs > 60000 && !robotStillUp(keyPath, ip)) {
    console.log("Vector dropped SSH after the install ran. It is rebooting into QuietOS.");
    return;
  }
  printRobotUpdateError(keyPath, ip);
  throw new Error(
    `update-os exited with code ${install.status}. The SSH and update-engine messages are above.`,
  );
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
  console.log("Keep Vector on the charger. Leave this window open.");
  console.log("");

  console.log("==> SSH probe");
  const probe = runSsh(keyPath, ip, "echo SSH_OK; command -v update-os; command -v curl");
  const probeText = `${probe.stdout || ""}${probe.stderr || ""}`;
  process.stdout.write(probeText);
  if (probe.status !== 0 || !probeText.includes("SSH_OK")) {
    throw new Error(
      `SSH to root@${ip} failed.\n${probeText.trim() || "No reply from ssh."}`,
    );
  }

  // Vector curl can reach GitHub, but update-os uses Python urllib and fails
  // GitHub certificate verification. Serve the GitHub file over HTTP instead.
  console.log("Serving the GitHub OTA over HTTP, then running update-os.");
  const otaPath = ensureLocalOta();
  allowFirewall();
  const server = await serveOta(otaPath);
  try {
    const hosts = lanIps(ip);
    console.log(`PC addresses: ${hosts.join(", ") || "(none)"}`);
    let otaUrl = "";
    for (const host of hosts) {
      const url = `http://${host}:${PORT}/${OTA_NAME}`;
      console.log(`==> Asking Vector to fetch ${url}`);
      if (robotCanFetch(keyPath, ip, url)) {
        otaUrl = url;
        break;
      }
    }
    if (!otaUrl) {
      throw new Error(
        "Vector cannot download the OTA from this PC. Allow Node.js through Windows Firewall on the private network, then rerun flash-ssh.bat.",
      );
    }
    await runUpdateOs(keyPath, ip, otaUrl);
  } finally {
    server.close();
  }
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
