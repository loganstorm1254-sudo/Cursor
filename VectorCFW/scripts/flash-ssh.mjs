#!/usr/bin/env node
// flash-ssh.mjs IP KEY_PATH OTA_URL
// Runs: ssh -i KEY root@IP "update-os OTA_URL"
import { spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { isWin } from "./lib-websetup.mjs";

function usage() {
  console.log(`Usage: flash-ssh.bat IP KEY_PATH OTA_URL

Example:
  flash-ssh.bat 192.168.0.103 C:\\Users\\Logan\\Downloads\\ssh_root_key http://HOST/quietos-3.0.1.898899d.ota

This only runs:
  ssh -i KEY_PATH root@IP "update-os OTA_URL"`);
}

const [ip, keyArg, otaUrl] = process.argv.slice(2);
if (!ip || !keyArg || !otaUrl || ip === "-h" || ip === "--help") {
  usage();
  process.exit(ip === "-h" || ip === "--help" ? 0 : 1);
}

const keyPath = path.resolve(keyArg);
if (!fs.existsSync(keyPath)) {
  console.error(`SSH key not found: ${keyPath}`);
  process.exit(1);
}

const knownHosts = isWin() ? "NUL" : "/dev/null";
const remote = `update-os ${otaUrl}`;
console.log(`ssh -i ${keyPath} root@${ip} "${remote}"`);

const result = spawnSync(
  "ssh",
  [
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
  ],
  { stdio: "inherit" },
);

if (result.error) {
  console.error(result.error.message);
  process.exit(1);
}

const status = result.status ?? 1;
if (status === 255) {
  console.log("SSH closed with code 255. Vector drops the session when update-os reboots it.");
}
process.exit(status === 255 ? 0 : status);
