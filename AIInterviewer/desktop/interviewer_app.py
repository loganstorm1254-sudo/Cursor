"""Windows pack entrypoint — runs the main claire.py script one folder up."""
from __future__ import annotations

import runpy
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
# In the Windows zip: app/claire.py sits next to this file.
# In the repo: ../claire.py is the source of truth.
candidates = [
    HERE / "claire.py",
    HERE.parent / "claire.py",
]
for path in candidates:
    if path.is_file():
        # Keep assets next to whichever claire.py we execute.
        sys.argv[0] = str(path)
        runpy.run_path(str(path), run_name="__main__")
        raise SystemExit(0)

print("Could not find claire.py next to interviewer_app.py", file=sys.stderr)
raise SystemExit(1)
