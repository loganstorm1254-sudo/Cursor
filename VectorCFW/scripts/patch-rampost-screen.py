#!/usr/bin/env python3
"""Replace the static WireOS pre-boot splash inside rampost with the DVT2 screen.

WireOS stores that splash as one RGB565 face frame in rampost's .data section.
It is shown before vic-bootAnim plays boot_anim.raw.
"""

import sys
from pathlib import Path

FRAME_BYTES = 184 * 96 * 2
SIG_PATH = Path(__file__).resolve().parents[1] / "boot" / "wireos-rampost-splash.sig"


def find_screen(blob: bytes) -> int:
    sig = SIG_PATH.read_bytes()
    slice_at = int.from_bytes(sig[:4], "little")
    needle = sig[4:]
    at = blob.find(needle)
    if at < 0:
        raise SystemExit("Could not find the WireOS rampost splash.")
    if blob.find(needle, at + 1) >= 0:
        raise SystemExit("WireOS rampost splash signature matched more than once.")
    offset = at - slice_at
    if offset < 0 or offset + FRAME_BYTES > len(blob):
        raise SystemExit("WireOS rampost splash is outside the binary.")
    return offset


def main():
    if len(sys.argv) != 3:
        raise SystemExit("patch-rampost-screen.py RAMPOST boot_static.raw")
    rampost = Path(sys.argv[1])
    screen = Path(sys.argv[2]).read_bytes()
    if len(screen) != FRAME_BYTES:
        raise SystemExit(f"Static screen is {len(screen)} bytes, expected {FRAME_BYTES}.")
    blob = bytearray(rampost.read_bytes())
    offset = find_screen(bytes(blob))
    blob[offset : offset + FRAME_BYTES] = screen
    rampost.write_bytes(blob)
    print(f"patched WireOS splash in {rampost} at offset {offset}")


if __name__ == "__main__":
    main()
