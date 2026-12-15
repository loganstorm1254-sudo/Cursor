#!/usr/bin/env node
// play-face IP KEY [raw] [wav]
// Plays a Vector face .raw + .wav on a booted robot over SSH.
// Stops vic-anim, runs vic-bootAnim with the clip, aplays the wav, then restores.
import { spawn, spawnSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isWin } from "./lib-websetup.mjs";

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const DEFAULT_RAW = path.join(ROOT, "media", "kfc-pigeon.raw");
const DEFAULT_WAV = path.join(ROOT, "media", "kfc-pigeon.wav");

function usage() {
  console.error("play-face IP KEY [raw] [wav]");
  console.error(
    "play-face 192.168.42.111 C:\\Users\\Logan\\Downloads\\ssh_root_key media\\kfc-pigeon.raw media\\kfc-pigeon.wav",
  );
  process.exit(1);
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

function scpArgs(keyPath, local, remote) {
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
    local,
    remote,
  ];
}

function run(cmd, args) {
  const result = spawnSync(cmd, args, { stdio: "inherit" });
  if (result.status !== 0) {
    process.exit(result.status ?? 1);
  }
}

async function main() {
  const [ip, keyArg, rawArg, wavArg] = process.argv.slice(2);
  if (!ip || !keyArg) usage();
  const keyPath = path.resolve(keyArg);
  const rawPath = path.resolve(rawArg || DEFAULT_RAW);
  const wavPath = path.resolve(wavArg || DEFAULT_WAV);
  if (!fs.existsSync(keyPath)) throw new Error(`SSH key not found: ${keyPath}`);
  if (!fs.existsSync(rawPath)) throw new Error(`Face raw not found: ${rawPath}`);
  if (!fs.existsSync(wavPath)) throw new Error(`Wav not found: ${wavPath}`);

  const remoteRaw = "/data/kfc-pigeon.raw";
  const remoteWav = "/data/kfc-pigeon.wav";
  const frames = Math.floor(fs.statSync(rawPath).size / (184 * 96 * 2));
  // vic-bootAnim plays at ~24fps
  const seconds = Math.ceil(frames / 24) + 2;

  console.log(`Copying ${path.basename(rawPath)} (${frames} frames) and audio to ${ip}...`);
  run("scp", scpArgs(keyPath, rawPath, `root@${ip}:${remoteRaw}`));
  run("scp", scpArgs(keyPath, wavPath, `root@${ip}:${remoteWav}`));

  const remote = [
    "set -e",
    "mount -o remount,rw / 2>/dev/null || true",
    "systemctl stop vic-anim || true",
    "systemctl stop vic-bootAnim || true",
    // Keep a backup if a custom persist anim already exists
    "if [ -f /persist/boot_anim.raw ]; then cp -f /persist/boot_anim.raw /persist/boot_anim.raw.quietos.bak; fi",
    `cp -f '${remoteRaw}' /persist/boot_anim.raw`,
    "systemctl start vic-bootAnim",
    // Give the face player a moment, then play audio
    "sleep 0.3",
    `aplay -q '${remoteWav}' || aplay '${remoteWav}'`,
    "systemctl stop vic-bootAnim || true",
    "rm -f /persist/boot_anim.raw",
    "if [ -f /persist/boot_anim.raw.quietos.bak ]; then mv /persist/boot_anim.raw.quietos.bak /persist/boot_anim.raw; fi",
    "systemctl start vic-anim || true",
    `rm -f '${remoteRaw}' '${remoteWav}'`,
    "echo PLAY_DONE",
  ].join("; ");

  console.log(`Playing on Vector for about ${seconds}s (video + sound)...`);
  await new Promise((resolve, reject) => {
    const child = spawn("ssh", sshArgs(keyPath, ip, remote), { stdio: "inherit" });
    child.on("error", reject);
    child.on("close", (code) => {
      if (code) process.exitCode = code;
      resolve();
    });
  });
}

main().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
