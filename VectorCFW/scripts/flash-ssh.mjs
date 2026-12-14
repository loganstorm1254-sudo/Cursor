#!/usr/bin/env node
// Flash QuietOS over SSH.
// WireOS update-os prints a growing line of dots until update-engine can
// download the OTA. Copy the file onto the robot first so that wait loop
// does not depend on Windows Firewall letting the robot reach this PC.
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { OUT, isWin, resolveQuietOsOta } from "./lib-websetup.mjs";

const DEFAULT_IP = "192.168.0.103";
const PORT = 8010;
const OTA_NAME = "quietos-latest.ota";
const MIN_FREE_KB = 210 * 1024;

function usage() {
  console.log(`Usage: node scripts/flash-ssh.mjs [robot-ip] [--key path]

Default robot IP: ${DEFAULT_IP}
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

function downloadsDir() {
  return path.join(os.homedir(), "Downloads");
}

function findKey(explicit) {
  if (explicit) {
    if (!fs.existsSync(explicit)) {
      throw new Error(`SSH key not found: ${explicit}`);
    }
    return path.resolve(explicit);
  }

  const dir = downloadsDir();
  const preferred = ["ssh_root_key", "ssh_root_key.txt", "id_rsa", "id_rsa.txt"];
  for (const name of preferred) {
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

function lockDownKey(keyPath) {
  if (!isWin()) {
    try {
      fs.chmodSync(keyPath, 0o600);
    } catch {
      // Downloads may be on a filesystem that ignores chmod.
    }
    return;
  }
  spawnSync(
    "icacls",
    [keyPath, "/inheritance:r", "/grant:r", `${process.env.USERNAME}:R`],
    { stdio: "ignore" },
  );
}

function lanIps() {
  const ips = [];
  for (const addrs of Object.values(os.networkInterfaces())) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4" && !addr.internal) {
        ips.push(addr.address);
      }
    }
  }
  return ips;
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
    "ServerAliveCountMax=6",
  ];
}

function runSsh(keyPath, ip, remoteCmd, inherit = false) {
  const result = spawnSync(
    "ssh",
    [...sshBase(keyPath), `root@${ip}`, remoteCmd],
    inherit ? { stdio: "inherit" } : { encoding: "utf8" },
  );
  if (result.error) {
    throw result.error;
  }
  return result;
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
    console.log("Windows Firewall now allows inbound TCP 8010.");
  } else {
    console.log(
      "Could not add a firewall rule (often needs Administrator). SSH copy does not need that port.",
    );
  }
}

function serveOta(otaPath) {
  const size = fs.statSync(otaPath).size;
  const server = http.createServer((req, res) => {
    const url = req.url.split("?")[0];
    console.log(`HTTP ${req.method} ${url} from ${req.socket.remoteAddress}`);
    if (url !== `/${OTA_NAME}` && url !== "/") {
      res.writeHead(404);
      res.end("not found");
      return;
    }
    if (url === "/") {
      res.writeHead(200, { "Content-Type": "text/plain" });
      res.end(`QuietOS OTA: /${OTA_NAME}\n`);
      return;
    }

    const range = req.headers.range;
    if (range) {
      const match = /bytes=(\d*)-(\d*)/.exec(range);
      const start = match && match[1] ? Number(match[1]) : 0;
      const end = match && match[2] ? Number(match[2]) : size - 1;
      if (start >= size || end >= size || start > end) {
        res.writeHead(416, { "Content-Range": `bytes */${size}` });
        res.end();
        return;
      }
      res.writeHead(206, {
        "Content-Type": "application/octet-stream",
        "Accept-Ranges": "bytes",
        "Content-Range": `bytes ${start}-${end}/${size}`,
        "Content-Length": end - start + 1,
      });
      fs.createReadStream(otaPath, { start, end }).pipe(res);
      return;
    }

    res.writeHead(200, {
      "Content-Type": "application/octet-stream",
      "Accept-Ranges": "bytes",
      "Content-Length": size,
    });
    fs.createReadStream(otaPath).pipe(res);
  });

  return new Promise((resolve, reject) => {
    server.once("error", reject);
    server.listen(PORT, "0.0.0.0", () => resolve(server));
  });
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
  const preferred = ["/data", "/cache", "/run", "/tmp"];
  const mounts = parseDf(dfText);
  for (const mount of preferred) {
    const hit = mounts.find((entry) => entry.mount === mount);
    if (hit && hit.freeKb >= MIN_FREE_KB) {
      return `${mount}/${OTA_NAME}`;
    }
  }
  return null;
}

function localInstallCommand(destPath) {
  const dir = destPath.slice(0, destPath.lastIndexOf("/"));
  return [
    "set -e",
    `test -f ${destPath}`,
    "killall httpd 2>/dev/null || true",
    `if command -v httpd >/dev/null 2>&1; then httpd -p 127.0.0.1:18010 -h ${dir}; elif command -v busybox >/dev/null 2>&1; then busybox httpd -p 127.0.0.1:18010 -h ${dir}; else echo 'No local HTTP server on robot'; exit 1; fi`,
    "sleep 1",
    `echo Serving ${destPath} on the robot itself`,
    `update-os http://127.0.0.1:18010/${OTA_NAME}`,
  ].join(" && ");
}

function scpOta(keyPath, ip, otaPath, destPath) {
  console.log(`==> Copying OTA to root@${ip}:${destPath}`);
  console.log("This copies about 182 MB over Wi-Fi and can take a few minutes.");
  const args = ["-O", ...sshBase(keyPath), otaPath, `root@${ip}:${destPath}`];
  let result = spawnSync("scp", args, { stdio: "inherit" });
  if ((result.status ?? 1) !== 0) {
    console.log("Legacy scp failed, retrying with the default scp protocol.");
    result = spawnSync(
      "scp",
      [...sshBase(keyPath), otaPath, `root@${ip}:${destPath}`],
      { stdio: "inherit" },
    );
  }
  return result.status ?? 1;
}

function robotCanFetch(keyPath, ip, url) {
  const cmd = `if command -v curl >/dev/null 2>&1; then curl -fsSI --max-time 8 '${url}'; elif command -v wget >/dev/null 2>&1; then wget -S --spider -T 8 '${url}'; else echo NO_HTTP_CLIENT; exit 1; fi`;
  const result = runSsh(keyPath, ip, cmd);
  const text = `${result.stdout || ""}${result.stderr || ""}`;
  process.stdout.write(text);
  return result.status === 0 && /200|206|Content-Length|Accept-Ranges/i.test(text);
}

async function main() {
  const { ip, key: keyArg } = parseArgs(process.argv.slice(2));
  const sshCheck = spawnSync("ssh", ["-V"], { encoding: "utf8" });
  if (sshCheck.error) {
    throw new Error(
      "OpenSSH is required. On Windows, enable the OpenSSH Client optional feature.",
    );
  }
  const scpCheck = spawnSync("scp", ["-V"], { encoding: "utf8" });
  if (scpCheck.error) {
    throw new Error("OpenSSH scp is required.");
  }

  const otaPath = resolveQuietOsOta();
  if (!otaPath) {
    throw new Error(`QuietOS OTA missing under ${OUT}. Run join-ota.bat first.`);
  }

  const keyPath = findKey(keyArg);
  lockDownKey(keyPath);

  console.log(`Robot:   root@${ip}`);
  console.log(`Key:     ${keyPath}`);
  console.log(`OTA:     ${otaPath}`);
  console.log("Keep Vector on the charger. Leave this window open until the install finishes.");
  console.log("");

  console.log("==> SSH probe");
  const probe = runSsh(
    keyPath,
    ip,
    "echo SSH_OK; command -v update-os; command -v httpd; command -v busybox; df -k",
  );
  const probeText = `${probe.stdout || ""}${probe.stderr || ""}`;
  process.stdout.write(probeText);
  if (probe.status !== 0 || !probeText.includes("SSH_OK")) {
    throw new Error(
      `SSH to root@${ip} failed. Same Wi-Fi, unlocked bot, and the Downloads key are required.`,
    );
  }
  if (!/\bupdate-os\b/.test(probeText) && !probeText.includes("/usr/bin/update-os") && !probeText.includes("update-os")) {
    console.log("update-os was not listed. Continuing anyway; WireOS usually provides it.");
  }

  const destPath = pickDest(probeText);
  if (destPath) {
    const copyStatus = scpOta(keyPath, ip, otaPath, destPath);
    if (copyStatus !== 0) {
      throw new Error(`Could not copy the OTA to ${destPath}`);
    }
    console.log("==> Installing from the copy already on Vector");
    console.log("Dots during this step mean update-engine is starting. They should turn into a percent soon.");
    const install = runSsh(keyPath, ip, localInstallCommand(destPath), true);
    if ((install.status ?? 1) !== 0) {
      throw new Error("Local OTA install failed.");
    }
    console.log("Install command finished. Vector should reboot into QuietOS.");
    return;
  }

  console.log("Robot does not have ~210 MB free for a local copy. Trying HTTP from this PC.");
  allowFirewall();
  const server = await serveOta(otaPath);
  const candidates = lanIps();
  console.log(`PC addresses: ${candidates.join(", ") || "(none)"}`);

  let otaUrl = null;
  for (const hostIp of candidates) {
    const url = `http://${hostIp}:${PORT}/${OTA_NAME}`;
    console.log(`==> Asking Vector to fetch ${url}`);
    if (robotCanFetch(keyPath, ip, url)) {
      otaUrl = url;
      break;
    }
  }

  if (!otaUrl) {
    server.close();
    throw new Error(
      "Vector cannot download the OTA from this PC, and it does not have enough free space to receive a copy. Free space on the robot or allow Node.js through Windows Firewall on private networks, then retry.",
    );
  }

  console.log(`==> update-os ${otaUrl}`);
  const install = runSsh(keyPath, ip, `update-os ${otaUrl}`, true);
  server.close();
  if ((install.status ?? 1) !== 0) {
    throw new Error("OTA install command failed.");
  }
  console.log("Install command finished. Vector should reboot into QuietOS.");
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
