#!/usr/bin/env python3
"""
Checks that every version in the repository is aligned:

    manifest.v3 version         X.Y.Z
    Maven poms (non-spike)      X.Y.Z-SNAPSHOT
    MANIFEST.MF Bundle-Version  X.Y.Z.qualifier
    feature.xml / category.xml  X.Y.Z.qualifier

Usage:
    python3 tools/check_versions.py            # consistency only
    python3 tools/check_versions.py 1.0.0      # and equal to this version (release tag)
"""
import re
import sys
import xml.dom.minidom as minidom
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent


def manifest_v3_version():
    d = minidom.parse(str(ROOT / "is-package/WfaFlowTemplates/manifest.v3"))
    for v in d.getElementsByTagName("value"):
        if v.getAttribute("name") == "version":
            return v.firstChild.data.strip()
    sys.exit("manifest.v3 has no version")


def pom_version(path):
    d = minidom.parse(str(path))
    proj = d.documentElement
    for child in proj.childNodes:
        if child.nodeType == child.ELEMENT_NODE and child.tagName == "version":
            return child.firstChild.data.strip()
    for child in proj.childNodes:
        if child.nodeType == child.ELEMENT_NODE and child.tagName == "parent":
            return child.getElementsByTagName("version")[0].firstChild.data.strip()
    return None


def main():
    base = manifest_v3_version()
    expected = {"pom": base + "-SNAPSHOT", "osgi": base + ".qualifier"}
    problems = []

    if len(sys.argv) > 1 and sys.argv[1] != base:
        problems.append(f"tag {sys.argv[1]} != manifest.v3 {base}")

    for pom in list((ROOT / "is-package").rglob("pom.xml")) + list((ROOT / "designer-plugin").rglob("pom.xml")):
        if "target" in pom.parts:
            continue
        v = pom_version(pom)
        if v != expected["pom"]:
            problems.append(f"{pom.relative_to(ROOT)}: {v} (expected {expected['pom']})")

    mf = ROOT / "designer-plugin/plugins/io.github.filipeantonio.wfa.flowtemplates/META-INF/MANIFEST.MF"
    m = re.search(r"^Bundle-Version:\s*(\S+)", mf.read_text(encoding="utf-8"), re.M)
    if not m or m.group(1) != expected["osgi"]:
        problems.append(f"MANIFEST.MF Bundle-Version {m.group(1) if m else None} (expected {expected['osgi']})")

    feature = minidom.parse(str(ROOT / "designer-plugin/features/io.github.filipeantonio.wfa.flowtemplates.feature/feature.xml"))
    fv = feature.documentElement.getAttribute("version")
    if fv != expected["osgi"]:
        problems.append(f"feature.xml version {fv} (expected {expected['osgi']})")

    category = minidom.parse(str(ROOT / "designer-plugin/repository/category.xml"))
    for f in category.getElementsByTagName("feature"):
        if f.getAttribute("version") != expected["osgi"]:
            problems.append(f"category.xml feature version {f.getAttribute('version')} (expected {expected['osgi']})")

    if problems:
        print("Version mismatch:")
        for p in problems:
            print("  " + p)
        sys.exit(1)
    print(f"All versions aligned on {base}")


if __name__ == "__main__":
    main()
