# QuietOS — Vector CFW that kills faults 898 & 899

**QuietOS** is a WireOS-based custom firmware for Anki / DDL Vector that
**completely ignores and stops** face errors:

| Code | Name | Meaning |
|------|------|---------|
| **898** | `SPINE_SELECT_TIMEOUT` | Head↔body spine UART select timeout |
| **899** | `NO_BODY` | No / invalid syscon (body board) response |

Stock firmware paints these on the face and often leaves the bot stuck.
QuietOS:

1. Drops 898/899 in `DisplayFaultCode` (never written to `/run/fault_code`)
2. Makes HAL keep retrying spine I/O instead of hard-failing
3. Falls back to stub body data instead of raising `NO_BODY`
4. Makes `vic-faultCodeDisplay`, rescue face draw, cloud face-error writer,
   and `vic-on-exit` no-op those codes if they somehow still appear
5. Triple-click the backpack button to turn speaker sound off, and triple-click
   again to turn it back on. A small sound-off icon shows for 3 seconds, then
   goes away. He stays muted.
6. Stays on if gyro calibration stalls. Taking him off the charger leaves
   him running like a stock Vector. A shutdown flag during the undock, or
   while the battery voltage is still at least 3.62 V, does not stop the
   face. Holding the backpack button for 3 seconds still powers the robot
   off.

> **Hardware note:** if the head↔body cable is actually disconnected, motors
> and body sensors still cannot work. QuietOS stops the *error screen /
> reboot loop* so the bot stays alive for recovery, SSH, and OTA. Reseat the
> spine cable if motion never returns.

## What's in this folder

```
VectorCFW/
  patches/0001-quietos-ignore-fault-898-899.patch   # source patch on WireOS victor
  scripts/bootstrap-victor.sh                       # clone + apply patch
  scripts/build-anki.sh                             # build /anki (needs Docker)
  scripts/build-ota.sh                              # full QuietOS .ota (needs Docker)
  scripts/setup-websetup.sh                         # Linux/macOS DDL bootstrap
  scripts/serve-websetup.sh                         # Linux/macOS local web setup
  setup-websetup.bat                                # Windows Command Prompt bootstrap
  serve-websetup.bat                                # Windows Command Prompt server
  WINDOWS.txt                                       # copy-paste Windows steps
  websetup/                                         # vendored digital-dream-labs/vector-web-setup
  out/                                              # built OTAs land here
```

## SSH flash

If the robot already has SSH and you have the root key, flash QuietOS over the network:

```bat
cd /d C:\Users\Logan\Cursor\VectorCFW
update-os.bat 192.168.42.111 C:\Users\Logan\Downloads\ssh_root_key "https://media.githubusercontent.com/media/loganstorm1254-sudo/Cursor/cursor/vector-dvt-info-eyes-7b39/VectorCFW/hosted/quietos-3.0.1.898899.ota?v=dcefae8"
```

That one command serves the OTA and runs `update-os` on the robot.
The window shows the normal `update-os` output, including the percent line.

Linux:

```bash
./scripts/flash-ssh.sh
```

## Windows Command Prompt

Install [Node.js LTS](https://nodejs.org/) and [Git for Windows](https://git-scm.com/download/win), then open a **new** Command Prompt.

Clone the repo first. `C:\Users\Logan` does not already contain `VectorCFW`.

```bat
cd /d C:\Users\Logan
git clone https://github.com/loganstorm1254-sudo/Cursor.git
cd Cursor
git checkout cursor/vector-cfw-ignore-898-899-7b39
cd VectorCFW
join-ota.bat
setup-websetup.bat --add-quietos-ota
serve-websetup.bat
```

Or, after those files exist, run `START-QUIETOS.bat`.

`join-ota.bat` only rebuilds the `.ota` file. `http://localhost:8000/` starts after `serve-websetup.bat`, and that Command Prompt window must stay open.

Then open Google Chrome at `http://localhost:8000/`.
Choose the **quietos** stack, then `quietos-latest.ota`.

Windows Command Prompt runs `.bat` files. Use the exact commands above.

Put Vector on the charger. Double-click the backpack button to open the pairing screen, then move the lift up and down to open the customer care screens. Triple-click the backpack button to turn speaker sound off or on. A small sound-off icon appears on the right of the face while the speaker is off. For recovery / custom OTA, hold the backpack button about 15 seconds.

Chrome is required because Vector Web Setup uses Web Bluetooth.

## Linux / macOS: Vector Web Setup (DDL guide)

Same flow as https://github.com/digital-dream-labs/vector-web-setup

```bash
cd VectorCFW
./scripts/setup-websetup.sh
./scripts/serve-websetup.sh
```

Chrome is required (Web Bluetooth). Pair Vector, then pick an OTA from the UI.

After you build QuietOS, the setup script registers
`out/quietos-latest.ota` (or a remote URL) with:

```bash
./scripts/setup-websetup.sh --add-quietos-ota
```

## Fast pack (inject /anki into existing WireOS OTA)

After `./scripts/build-anki.sh` finishes:

```bash
./scripts/pack-ota-from-base.sh \
  --base /path/to/wireos-dev.ota \
  --anki "$QUIETOS_WORK/wire-os-victor/_build/staging/Release/anki" \
  -v 3.0.1.898899
```

(Exact `--anki` path may be `_build/staging/Release` — the script expects the tree that becomes `/anki` on the robot.)

## Build QuietOS OTA

Requirements (from WireOS): Linux x86_64, Docker usable as your user,
~100 GB free for a full OTA, ~8+ GB RAM.

```bash
# 1) Clone WireOS victor + apply QuietOS patch
./scripts/bootstrap-victor.sh

# 2a) Fast path — build /anki only (deploy to an unlocked bot already on WireOS)
./scripts/build-anki.sh

# 2b) Full OTA (recommended for flashing via web setup / recovery)
./scripts/build-ota.sh -v 898899
# → VectorCFW/out/quietos-3.0.1.898899.ota
# → VectorCFW/out/quietos-latest.ota  (symlink)
```

Flash with web setup: recovery mode (hold backpack button ~15s on charger) →
Chrome → localhost:8000 → select QuietOS OTA.

## Built artifact (this workspace)

After a successful pack, the flashable image is:

`VectorCFW/out/quietos-3.0.1.898899.ota` (also `quietos-latest.ota`)

On boot, the face shows the engineering Vector screen, PROPERTY OF ANKI, and boot is silent. After boot, the eyes are the plain cyan squares from the DVT1 face, with the red square in the top-left corner. The customer care screens use DVT1 test-unit text and show that same red square. The sound-off icon shows for 3 seconds after mute, then goes away, and he stays muted. On the charger, the backpack lights use the original green charging climb and stop when the battery is full. A printable front number is in `print/front-number-sticker-sheet.pdf`. Drive speeds are the original Anki ones. Charger search and map memory match the other QuietOS robots. The controller dashboard is at `http://192.168.42.111:8214`, or `http://ROBOT-IP:8214` if his address is different. Plug the Xbox controller into the computer with USB. Right trigger drives, left trigger reverses, right stick turns, and left stick adds some steering. The speed slider starts at max, and Stop gives him back to his normal behavior. Go to sleep, fist bump, and go home are heard on the robot. Go home drives him onto the charger. On the charger, a double-click of the backpack button opens the pairing screen, and moving the lift opens the customer care screens. Four backpack clicks play the song clip on his face with sound, then his eyes and voice come back. Triple-click speaker mute is restored after reboot.

The finished `.ota` is gitignored. The same image is stored as 40 MB parts in
`ota-parts/` so a Windows clone can rebuild it with `join-ota.bat`.
Rebuild anytime with the scripts above.

## Unlock / base firmware

QuietOS OTAs are **dev**-signed WireOS images. Your Vector must already be
unlocked (e.g. `unlock-prod` / OSKR). Production locked bots cannot install
custom OTAs. Use https://websetup.froggitti.net/ or wire-pod if you still need
to unlock.

## Patch summary

Applied on top of `os-vector/wire-os-victor` commit in `patches/BASE_COMMIT.txt`:

- `faultCodes.h` — `ShouldIgnoreFaultCode()` + early return in `DisplayFaultCode`
- `hal.cpp` — no 898 hard-stop; no 899 on missing body; stub body fallback
- `faultCodeDisplay.cpp` / `miniFaceDisplay.cpp` — refuse to draw 898/899
- `cloud/.../error.go` / `vic-on-exit` — refuse to enqueue 898/899
- `faceInfoScreenManager.cpp` — DVT1 test-unit text on the info screens; double-click on the charger opens pairing and customer care; triple backpack click turns speaker sound off or on; four clicks play the song
- `animProcessMessages.cpp` — speaker mute uses the robot volume state and restores the previous volume
- `faceDisplay.cpp` — red square on the eyes and on the customer care screens; small sound-off icon on the right of the face while the speaker is off
- `proceduralFaceDrawer.cpp` — plain cyan square eyes like the DVT1 face, still able to blink and look
- `cozmoBot.cpp` — keep the robot on after a stalled gyro calibration, and cancel a transient battery shutdown flag
- `lightsConfig.h` — always use the original Vector backpack lights, including the green charging climb
- `animBackpackLightComponent.cpp` — show those charging lights while he is on the charger and not full
