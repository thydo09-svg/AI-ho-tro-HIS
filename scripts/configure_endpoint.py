
#!/usr/bin/env python3
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

TARGET = (
    ROOT / "app" / "src" / "main" / "java"
    / "com" / "example" / "locktest" / "SheetSync.kt"
)

def main():
    url = os.environ.get("MTG_TEST_APPS_SCRIPT_URL", "").strip()

    if not re.fullmatch(
        r"https://script\.google\.com/macros/s/[^/\s]+/exec",
        url
    ):
        sys.exit(
            "ERROR: MTG_TEST_APPS_SCRIPT_URL is missing or invalid"
        )

    if not TARGET.exists():
        sys.exit(f"ERROR: File not found: {TARGET}")

    content = TARGET.read_text(encoding="utf-8")

    # Replace the ENDPOINT constant regardless of its old value.
    pattern = (
        r'(?m)^(\s*private\s+const\s+val\s+ENDPOINT\s*=\s*)'
        r'"[^"\r\n]*"'
    )

    matches = list(re.finditer(pattern, content))

    if len(matches) != 1:
        sys.exit(
            f"ERROR: Expected exactly one ENDPOINT constant, "
            f"found {len(matches)}"
        )

    updated = re.sub(
        pattern,
        lambda m: m.group(1) + '"' + url + '"',
        content,
        count=1
    )

    TARGET.write_text(updated, encoding="utf-8")

    print("Apps Script endpoint configured successfully")
    print("Target: SheetSync.kt")
    print("Endpoint value not printed for safety")

if __name__ == "__main__":
    main()
