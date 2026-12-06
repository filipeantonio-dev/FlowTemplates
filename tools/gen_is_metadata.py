#!/usr/bin/env python3
"""
Generates Integration Server namespace metadata for the packages listed in PACKAGES
(WfaFlowTemplates and the Phase 0 spike package).

* Java services: reads the package's Java service source (e.g. wfa/templates/admin.java) and,
  for every IS-START(<service>) block, writes ns/<folder>/<service>/node.ndf
  (signature taken from the standard "// [i]" / "// [o]" comment lines) and java.frag
  (method body, base64, as Designer stores it).
* Folders: writes node.ndf for every folder that contains generated services/templates.
* Flow templates: writes node.ndf (signature + comments) from tools/templates.json.
  flow.xml files are authored separately and are only checked for existence.

Usage:
    python3 tools/gen_is_metadata.py            # (re)generate
    python3 tools/gen_is_metadata.py --check    # CI: fail if generated files are out of date

Only the standard library is used.
"""
import base64
import json
import re
import sys
import tempfile
import filecmp
import shutil
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parent.parent
TEMPLATES_SPEC = ROOT / "tools" / "templates.json"

# Comments (shown in Designer and returned by listTemplates as "description").
ADMIN_COMMENTS = {
    "getInfo": "Returns package version, admin API version, IS version and clone strategy. Used by the Designer plugin to detect the package.",
    "listTemplates": "Lists the templates of the given template package(s) below the template root namespace, with their top-level input/output signature and folder path (category).",
    "getTemplateSource": "Returns node.ndf and flow.xml of a template (used by the Designer plugin in Local Service Development mode).",
    "instantiateTemplate": "Creates a new Flow service in a target package by cloning a template. ACLs are not copied.",
    "listPackages": "Lists enabled, non-Wm packages: candidates for the template package (setup wizard).",
    "createTemplatePackage": "Creates an empty package for the customer's templates and activates it (setup wizard).",
    "prepareTemplateRoot": "Creates the template root namespace folders in a template package when missing (setup wizard). Never creates services.",
    "onStartup": "Startup service: logs the package version and sets the Execute ACLs of the admin services once per version. Never blocks package loading.",
}

SPIKE_COMMENTS = {
    "introspectClass": "SPIKE: lists constructors/methods of an IS class (default: candidate namespace, user and ACL classes). Read-only.",
    "listServices": "SPIKE: lists services below a folder of any package by reading its ns directory (e.g. WmRoot / wm.server.access). Read-only.",
    "readNodeFiles": "SPIKE: returns the raw files (node.ndf, flow.xml, java.frag) of a node, to compare formats. Read-only.",
    "aclProbe": "SPIKE: calls the ACLManager getters for a node to discover how ACLs are read. Read-only.",
    "grepFlows": "SPIKE: searches flow.xml files of the other packages for a text and returns the matching lines. Read-only.",
}

PACKAGES = [
    {"name": "WfaFlowTemplates",
     "dir": ROOT / "is-package" / "WfaFlowTemplates",
     "java_source": Path("code/source/wfa/templates/admin.java"),
     "java_folder": "wfa.templates.admin",
     "comments": ADMIN_COMMENTS,
     "templates": None},
    {"name": "WfaFlowTemplatesExamples",
     "dir": ROOT / "examples" / "WfaFlowTemplatesExamples",
     "java_source": None,
     "java_folder": None,
     "comments": {},
     "templates": TEMPLATES_SPEC},
    {"name": "WfaFlowTemplatesSpike",
     "dir": ROOT / "spike" / "is-package" / "WfaFlowTemplatesSpike",
     "java_source": Path("code/source/wfaspike/tools.java"),
     "java_folder": "wfaspike.tools",
     "comments": SPIKE_COMMENTS,
     "templates": ROOT / "spike" / "experiments.json"},
]

SIG_LINE = re.compile(r"^\s*//\s*\[(i|o)\]\s*(-*)\s*(field|record|object|recref):(\d):(required|optional)\s+(\S+)(.*)$")
BLOCK = re.compile(r"// --- <<IS-START\((\w+)\)>> ---\n(.*?)\n\s*// --- <<IS-END>> ---", re.S)


# ---------------------------------------------------------------- model

class Field:
    def __init__(self, name, kind, dim, optional, children=None):
        self.name = name
        self.kind = kind          # field (string) | record | object | recref
        self.dim = dim
        self.optional = optional
        self.children = children or []


def parse_sig(lines, direction):
    """Builds a nested Field tree from IS signature comment lines."""
    root = Field("", "record", 0, False)
    stack = [(-1, root)]
    for line in lines:
        m = SIG_LINE.match(line)
        if not m or m.group(1) != direction:
            continue
        depth = len(m.group(2))
        f = Field(m.group(6), m.group(3), int(m.group(4)), m.group(5) == "optional")
        while stack[-1][0] >= depth:
            stack.pop()
        stack[-1][1].children.append(f)
        stack.append((depth, f))
    return root.children


def field_from_json(d):
    return Field(d["name"], d.get("type", "field"), int(d.get("dim", 0)), bool(d.get("optional", True)),
                 [field_from_json(c) for c in d.get("children", [])])


# ---------------------------------------------------------------- XML writers

def field_xml(f, indent):
    p = " " * indent
    ftype = {"field": "string", "record": "record", "object": "object", "recref": "recref"}[f.kind]
    out = [f'{p}<record javaclass="com.wm.util.Values">',
           f'{p}  <value name="node_type">unknown</value>',
           f'{p}  <value name="is_public">false</value>',
           f'{p}  <value name="field_name">{escape(f.name)}</value>',
           f'{p}  <value name="field_type">{ftype}</value>',
           f'{p}  <value name="field_dim">{f.dim}</value>',
           f'{p}  <value name="field_opt">{"true" if f.optional else "false"}</value>',
           f'{p}  <value name="nillable">true</value>',
           f'{p}  <value name="form_qualified">false</value>',
           f'{p}  <value name="is_global">false</value>']
    if f.kind == "record" and f.children:
        out.append(f'{p}  <array name="rec_fields" type="record" depth="1">')
        for c in f.children:
            out.extend(field_xml(c, indent + 4))
        out.append(f'{p}  </array>')
    out.append(f'{p}  <value name="modifiable">true</value>')
    out.append(f'{p}</record>')
    return out


def sig_xml(name, fields):
    out = [f'    <record name="{name}" javaclass="com.wm.util.Values">',
           '      <value name="node_type">record</value>',
           '      <value name="node_subtype">unknown</value>',
           '      <value name="is_public">false</value>',
           '      <value name="field_type">record</value>',
           '      <value name="field_dim">0</value>',
           '      <value name="nillable">true</value>',
           '      <value name="form_qualified">false</value>',
           '      <value name="is_global">false</value>']
    if fields:
        out.append('      <array name="rec_fields" type="record" depth="1">')
        for f in fields:
            out.extend(field_xml(f, 8))
        out.append('      </array>')
    out.append('      <value name="modifiable">true</value>')
    out.append('    </record>')
    return out


def service_ndf(pkg_name, ns_name, svc_type, inputs, outputs, comment):
    lines = ['<?xml version="1.0" encoding="UTF-8"?>', '', '<Values version="2.0">',
             f'  <value name="svc_type">{svc_type}</value>',
             '  <value name="svc_subtype">default</value>',
             '  <value name="svc_sigtype">java 3.5</value>',
             '  <value name="stateless">yes</value>',
             '  <value name="caching">no</value>',
             '  <value name="prefetch">no</value>',
             '  <value name="cache_ttl">15</value>',
             '  <value name="prefetch_level">1</value>',
             '  <value name="audit_level">off</value>',
             '  <value name="check_internal_acls">no</value>',
             '  <value name="icon_string"></value>',
             '  <record name="svc_sig" javaclass="com.wm.util.Values">']
    lines += sig_xml("sig_in", inputs)
    lines += sig_xml("sig_out", outputs)
    lines += ['  </record>',
              f'  <value name="node_comment">{escape(comment)}</value>',
              '  <value name="node_type">service</value>',
              '  <value name="node_subtype">unknown</value>',
              f'  <value name="node_nsName">{escape(ns_name)}</value>',
              f'  <value name="node_pkg">{pkg_name}</value>',
              '  <value name="is_public">false</value>',
              '</Values>', '']
    return "\n".join(lines)


def folder_ndf(pkg_name, ns_name):
    return "\n".join(['<?xml version="1.0" encoding="UTF-8"?>', '', '<Values version="2.0">',
                      '  <value name="node_type">interface</value>',
                      '  <value name="node_subtype">unknown</value>',
                      f'  <value name="node_nsName">{escape(ns_name)}</value>',
                      f'  <value name="node_pkg">{pkg_name}</value>',
                      '  <value name="is_public">false</value>',
                      '</Values>', ''])


def java_frag(name, body):
    b64 = base64.b64encode(body.encode("utf-8")).decode("ascii")
    return "\n".join(['<?xml version="1.0" encoding="UTF-8"?>', '', '<Values version="2.0">',
                      f'  <value name="name">{name}</value>',
                      '  <value name="encodeutf8">true</value>',
                      f'  <value name="body">{b64}</value>',
                      '</Values>', ''])


# ---------------------------------------------------------------- generation

def write(path, text, written):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")
    written.append(path)


def ns_dir(base, ns_name):
    return base / Path(*re.split(r"[.:]", ns_name))


def generate(pkg, out_dir):
    """Generates metadata for one package definition into out_dir (the package root)."""
    written = []
    ns = out_dir / "ns"
    folders = set()
    name = pkg["name"]

    # Java services
    services = []
    if pkg["java_source"]:
        java_source = pkg["dir"] / pkg["java_source"]
        services = BLOCK.findall(java_source.read_text(encoding="utf-8"))
        if not services:
            sys.exit("No IS-START blocks found in " + str(java_source))
    for svc, block in services:
        lines = block.split("\n")
        body_lines = [l for l in lines if not SIG_LINE.match(l) and "@sigtype" not in l]
        body = "\n".join(l[2:] if l.startswith("\t\t") else l.strip() for l in body_lines).strip() + "\n"
        ns_name = f"{pkg['java_folder']}:{svc}"
        d = ns_dir(ns, ns_name)
        write(d / "node.ndf", service_ndf(name, ns_name, "java", parse_sig(lines, "i"), parse_sig(lines, "o"),
                                          pkg["comments"].get(svc, "")), written)
        write(d / "java.frag", java_frag(svc, body), written)
        folders.add(pkg["java_folder"])

    # Flow templates
    spec = {}
    if pkg["templates"]:
        spec = json.loads(pkg["templates"].read_text(encoding="utf-8"))
        for ns_name, t in spec.items():
            d = ns_dir(ns, ns_name)
            write(d / "node.ndf", service_ndf(name, ns_name, "flow",
                                              [field_from_json(f) for f in t["inputs"]],
                                              [field_from_json(f) for f in t["outputs"]],
                                              t["comment"]), written)
            folders.add(ns_name.split(":")[0])

    # Folders (all prefixes)
    all_folders = set()
    for f in folders:
        parts = f.split(".")
        for i in range(1, len(parts) + 1):
            all_folders.add(".".join(parts[:i]))
    for f in sorted(all_folders):
        write(ns_dir(ns, f) / "node.ndf", folder_ndf(name, f), written)
    return written, spec


def main():
    check = "--check" in sys.argv
    stale = []
    for pkg in PACKAGES:
        if not check:
            written, spec = generate(pkg, pkg["dir"])
            missing = [n for n in spec if not (ns_dir(pkg["dir"] / "ns", n) / "flow.xml").is_file()]
            print(f"{pkg['name']}: generated {len(written)} files")
            if missing:
                sys.exit("Missing flow.xml for: " + ", ".join(missing))
            continue
        tmp = Path(tempfile.mkdtemp())
        try:
            written, _ = generate(pkg, tmp)
            for p in written:
                rel = p.relative_to(tmp)
                committed = pkg["dir"] / rel
                if not committed.is_file() or not filecmp.cmp(p, committed, shallow=False):
                    stale.append(f"{pkg['name']}/{rel}")
        finally:
            shutil.rmtree(tmp)
    if check:
        if stale:
            print("Out-of-date generated files (run tools/gen_is_metadata.py):")
            for s_ in stale:
                print("  " + s_)
            sys.exit(1)
        print("Generated metadata is up to date")


if __name__ == "__main__":
    main()
