#!/usr/bin/env node
// Flash QuietOS over SSH. The robot downloads the OTA from this PC over HTTP.
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import http from "node:http";
import os from "node:os";
import path from "node:path";
import { OUT, ROOT, isWin, resolveQuietOsOta } from "./lib-websetup.mjs";

const DEFAULT_IP = "192.168.0.103";
const PORT = 8010;
const OTA_NAME = "quietos-latest.ota";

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
  const preferred = [
    "ssh_root_key",
    "ssh_root_key.txt",
    "id_rsa",
    "id_rsa.txt",
  ];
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

function lanIpFor(robotIp) {
  const robotPrefix = robotIp.split(".").slice(0, 3).join(".");
  const nets = os.networkInterfaces();
  const candidates = [];
  for (const addrs of Object.values(nets)) {
    for (const addr of addrs || []) {
      if (addr.family === "IPv4" && !addr.internal) {
        candidates.push(addr.address);
      }
    }
  }
  return (
    candidates.find((ip) => ip.startsWith(`${robotPrefix}.`)) ||
    candidates[0] ||
    "127.0.0.1"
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
    "StrictHostKeyChecking=no",
    "-o",
    `UserKnownHostsFile=${knownHosts}`,
    "-o",
    "PubkeyAcceptedAlgorithms=+ssh-rsa",
    "-o",
    "HostKeyAlgorithms=+ssh-rsa",
    "-o",
    "ConnectTimeout=12",
  ];
}

function runSsh(keyPath, ip, remoteCmd) {
  const result = spawnSync(
    "ssh",
    [...sshBase(keyPath), `root@${ip}`, remoteCmd],
    { encoding: "utf8" },
  );
  if (result.error) {
    throw result.error;
  }
  return result;
}

function serveOta(otaPath) {
  const size = fs.statSync(otaPath).size;
  const server = http.createServer((req, res) => {
    const url = req.url.split("?")[0];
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

function installCommand(otaUrl, probe) {
  const url = otaUrl.replace(/'/g, "");
  if (/\bupdate-os\b/.test(probe)) {
    return `update-os ${url}`;
  }
  if (/\/anki\/bin\/update-engine/.test(probe) && /wireos|wire-os|quietos/i.test(probe)) {
    return `/anki/bin/update-engine ${url} -v`;
  }
  return [
    "systemctl stop anki-robot.target",
    "mount -o rw,remount,exec /data",
    "curl -fL -o /data/update-engine http://ota.pvic.xyz/update-engine",
    "chmod +rwx /data/update-engine",
    `/data/update-engine ${url} -v`,
  ].join(" && ");
}

async function main() {
  const { ip, key: keyArg } = parseArgs(process.argv.slice(2));
  const sshCheck = spawnSync("ssh", ["-V"], { encoding: "utf8" });
  if (sshCheck.error) {
    throw new Error(
      "OpenSSH is required. On Windows, enable the OpenSSH Client optional feature.",
    );
  }

  let otaPath = resolveQuietOsOta();
  if (!otaPath) {
    throw new Error(
      `QuietOS OTA missing under ${OUT}. Run join-ota.bat first.`,
    );
  }

  const keyPath = findKey(keyArg);
  lockDownKey(keyPath);
  const hostIp = lanIpFor(ip);
  const otaUrl = `http://${hostIp}:${PORT}/${OTA_NAME}`;

  console.log(`Robot:   root@${ip}`);
  console.log(`Key:     ${keyPath}`);
  console.log(`OTA:     ${otaPath}`);
  console.log(`Host IP: ${hostIp}`);
  console.log(`URL:     ${otaUrl}`);
  console.log("Keep Vector on the charger. Leave this window open until the install finishes.");
  console.log("");

  console.log("==> SSH probe");
  const probe = runSsh(
    keyPath,
    ip,
    "echo SSH_OK; command -v update-os; ls -l /anki/bin/update-engine 2>/dev/null; cat /etc/os-release 2>/dev/null; cat /build.prop 2>/dev/null | head -n 20",
  );
  const probeText = `${probe.stdout || ""}${probe.stderr || ""}`;
  process.stdout.write(probeText);
  if (probe.status !== 0 || !probeText.includes("SSH_OK")) {
    throw new Error(
      `SSH to root@${ip} failed. Same Wi-Fi, unlocked bot, and the Downloads key are required.`,
    );
  }

  const server = await serveOta(otaPath);
  console.log(`==> Serving OTA on ${otaUrl}`);

  const remote = installCommand(otaUrl, probeText);
  console.log(`==> ${remote}`);
  const install = spawnSync(
    "ssh",
    [...sshBase(keyPath), `root@${ip}`, remote],
    { stdio: "inherit" },
  );

  server.close();
  if ((install.status ?? 1) !== 0) {
    throw new Error("OTA install command failed. Vector should stay on the previous slot if the write did not finish.");
  }
  console.log("Install command finished. Vector should reboot into QuietOS.");
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
