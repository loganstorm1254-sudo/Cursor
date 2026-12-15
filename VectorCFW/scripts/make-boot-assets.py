#!/usr/bin/env python3
"""Install the KFC pigeon boot animation + sound into boot/.

Source files live in media/. This just copies them into the boot/ paths
the packer expects. No DVT2 text. No Windows animation.
"""

import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BOOT = ROOT / "boot"
MEDIA = ROOT / "media"


def main():
    mapping = {
        MEDIA / "kfc-pigeon.raw": BOOT / "boot_anim.raw",
        MEDIA / "kfc-pigeon_20.raw": BOOT / "boot_anim_20.raw",
        MEDIA / "kfc-pigeon.wav": BOOT / "boot_sound.wav",
    }
    for src, dest in mapping.items():
        if not src.exists():
            raise SystemExit(f"Missing {src}")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dest)
        print(f"wrote {dest.name}: {dest.stat().st_size} bytes")


if __name__ == "__main__":
    main()
