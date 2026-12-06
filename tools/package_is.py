#!/usr/bin/env python3
"""
Zips an Integration Server package for "Install Inbound Releases".

The CONTENT of the package directory goes to the root of the ZIP (manifest.v3, ns/, code/, ...),
without an enclosing folder. Runtime/marker files are excluded.

Usage:
    python3 tools/package_is.py is-package/WfaFlowTemplates dist/WfaFlowTemplates.zip
"""
import hashlib
import sys
import zipfile
from pathlib import Path

EXCLUDED_NAMES = {".gitkeep", ".governance-applied", ".execute-acls-applied", ".DS_Store", "Thumbs.db"}
EXCLUDED_SUFFIXES = (".bak", ".tmp", ".swp")


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    src = Path(sys.argv[1]).resolve()
    dst = Path(sys.argv[2]).resolve()
    if not (src / "manifest.v3").is_file():
        sys.exit(f"{src} is not an IS package (manifest.v3 missing)")
    classes = list((src / "code" / "classes").rglob("*.class"))
    if not classes:
        sys.exit(f"{src}/code/classes has no compiled classes: run the Maven build first")

    dst.parent.mkdir(parents=True, exist_ok=True)
    count = 0
    with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
        for f in sorted(src.rglob("*")):
            if f.is_dir() or f.name in EXCLUDED_NAMES or f.name.endswith(EXCLUDED_SUFFIXES):
                continue
            z.write(f, f.relative_to(src).as_posix())
            count += 1
    digest = hashlib.sha256(dst.read_bytes()).hexdigest()
    print(f"{dst.name}: {count} files, {len(classes)} classes, sha256 {digest}")


if __name__ == "__main__":
    main()
