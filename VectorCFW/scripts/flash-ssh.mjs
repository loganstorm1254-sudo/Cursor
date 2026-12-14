#!/usr/bin/env node
// SSH in and run WireOS update-os against the GitHub-hosted QuietOS OTA.
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { isWin } from "./lib-websetup.mjs";

const DEFAULT_IP = "192.168.0.103";
const OTA_URL =
  process.env.QUIETOS_OTA_URL ||
  "https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-cfw-ignore-898-899-7b39/VectorCFW/hosted/quietos-3.0.1.898899d.ota";

function usage() {
  console.log(`Usage: node scripts/flash-ssh.mjs [robot-ip] [--key path]

Default robot IP: ${DEFAULT_IP}
OTA URL: ${OTA_URL}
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

function lockDownKey(keyPath) {
  if (!isWin()) {
    try {
      fs.chmodSync(keyPath, 0o600);
    } catch {
      // ignore
    }
    return;
  }
  spawnSync(
    "icacls",
    [keyPath, "/inheritance:r", "/grant:r", `${process.env.USERNAME}:R`],
    { stdio: "ignore" },
  );
}

function sshArgs(keyPath, ip, remoteCmd) {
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
    `root@${ip}`,
    remoteCmd,
  ];
}

function main() {
  const { ip, key: keyArg } = parseArgs(process.argv.slice(2));
  const keyPath = findKey(keyArg);
  lockDownKey(keyPath);

  console.log(`Robot: root@${ip}`);
  console.log(`Key:   ${keyPath}`);
  console.log(`OTA:   ${OTA_URL}`);
  console.log("Keep Vector on the charger.");
  console.log("");
  console.log(`update-os ${OTA_URL}`);

  const result = spawnSync("ssh", sshArgs(keyPath, ip, `update-os ${OTA_URL}`), {
    stdio: "inherit",
  });
  if (result.error) {
    throw result.error;
  }
  if ((result.status ?? 1) !== 0) {
    throw new Error("update-os failed");
  }
}

try {
  main();
} catch (err) {
  console.error(err.message || err);
  process.exit(1);
}
