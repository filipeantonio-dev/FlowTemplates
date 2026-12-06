# {fa} WfaFlowTemplates

**Flow Service templates for IBM webMethods Integration Server, with a Designer plug-in to create new services from them in two clicks.**

> Community project by [filipeantonio-dev](https://github.com/filipeantonio-dev). Not affiliated with or endorsed by IBM or Software AG. The `Wfa` prefix stands for *webMethods {fa}*.

| Component | Status |
|---|---|
| IS package `WfaFlowTemplates` (templates + admin services) | Implemented and **validated on IS 12.1**; 10.15 pending |
| Designer plug-in `io.github.filipeantonio.wfa.flowtemplates` | Implemented and **validated end-to-end on Designer 12.1** (remote mode); 10.15 and LSD pending |
| Phase 0 spike tools (`spike/`) | Ready to run |

---

## What you get

**Base templates** (package `WfaFlowTemplates`, namespace `wfa.templates`):

| Template | Purpose |
|---|---|
| `wfa.templates.core:tryCatchFinally` | Standard try / catch / finally structure with `status`, `errorMessage` and `correlationId` |
| `wfa.templates.core:batchIterator` | LOOP with per-item error handling and a `summary` (total, successes, failures with positions) |
| `wfa.templates.api:restApiWrapper` | REST resource: payload validation (400), business logic, error mapping (500), HTTP status and Content-Type always set |
| `wfa.templates.messaging:publishableDocHandler` | Trigger handler: `_env` correlation, transient errors retried (`throwExceptionForRetry`), permanent errors rejected |

**Custom templates**: your team keeps its own templates in **its own packages** (e.g. `ClientA_Templates`), under a root namespace such as `templates.*`. Updating `WfaFlowTemplates` never touches them.

**Admin services** (`wfa.templates.admin`, used by the Designer plug-in, also callable over HTTP):

| Service | Execute ACL | Purpose |
|---|---|---|
| `getInfo` | Developers | Package/API/IS version, clone strategy, governance state |
| `listTemplates` | Developers | Base + custom templates with their input/output signature |
| `getTemplateSource` | Developers | `node.ndf` + `flow.xml` of a template (Local Service Development) |
| `instantiateTemplate` | Developers | Creates a new Flow service from a template |
| `applyGovernance` | Administrators | Applies/removes the Write ACL protection |
| `onStartup` | Internal | Startup service |

All admin services return `success`, `errorCode`, `message` and `warnings`. Business errors are never thrown as exceptions. Error codes: `INVALID_INPUT`, `TEMPLATE_NOT_FOUND`, `TARGET_EXISTS`, `TARGET_PACKAGE_BLOCKED`, `TARGET_PACKAGE_NOT_FOUND`, `PACKAGE_DISABLED`, `CLONE_FAILED`, `UNSUPPORTED_VERSION`, `INTERNAL_ERROR`.

---

## Installation

### IS package

1. Download `WfaFlowTemplates.zip` from [Releases](https://github.com/filipeantonio-dev/WfaFlowTemplates/releases) (check it against `SHA256SUMS.txt`).
2. Copy it to `<IS instance>/replicate/inbound/`.
3. IS Admin → **Packages → Management → Install Inbound Releases** → select it → Install.
4. Check the Server Log for lines starting with `[WfaFlowTemplates]`.

The ZIP has the package content at its root (`manifest.v3`, `ns/`, `code/`, …), as *Install Inbound Releases* expects.

### Designer plug-in

**From the update site (recommended)**

1. Designer → **Help → Install New Software… → Add…**
   Name `Flow Templates`, Location `https://filipeantonio-dev.github.io/WfaFlowTemplates/update/`.
2. Select **{fa} WfaFlowTemplates**, untick *Contact all update sites during install*, **Next → Next**, accept the licence, **Finish**.
3. The plug-in is not signed: choose **Install anyway**, then restart Designer.
4. New versions: **Help → Check for Updates**.

Offline: download `io.github.filipeantonio.wfa.flowtemplates.repository.zip` from [Releases](https://github.com/filipeantonio-dev/WfaFlowTemplates/releases) and use **Add… → Archive…** instead of the URL. The update site is registered automatically, so *Check for Updates* works afterwards too.

### First use

**Window → Preferences → Flow Templates → Templates**:

* **Server** shows the Integration Server of the last package you selected and whether WfaFlowTemplates is installed there. **Install / Update** installs the package embedded in the plug-in on an Integration Server running on this computer (remote servers: *Save package ZIP…* + *Install Inbound Releases*).
* **Template package**: pick one of your packages or type a new name (it is created on *Apply*).
* **Template folder**: root namespace of your templates (created if missing), e.g. `CustomTemplates`.

Every Flow service below the template folder is a template. Templates are ordinary services: create and edit them in Designer, version and deploy the package like any other.

### Using it

Right-click a **package** or **folder** in the Package Navigator → **Flow Templates**. The submenus mirror the folders below the template folder; pick a template, enter the service name (validated as you type) and press **Create**. The new service is created on the server and selected in the Navigator.

* The menu shows the last known list immediately and refreshes it in the background (every 30 s, or **Refresh Templates**).
* The menu is not shown in `WfaFlowTemplates` and `Wm*` packages.
* When something needs attention (not configured, package missing or outdated on the server, server unreachable) the menu offers the next step.

---

## Configuration

`WfaFlowTemplates/config/wfaflowtemplates.properties` (re-read on every call):

| Key | Default | Meaning |
|---|---|---|
| `governance.enabled` | `true` | Protect base templates with a Write ACL |
| `governance.maintainers` | *(empty)* | Users to **add** to `FlowTemplateMaintainers` (never created, never removed) |
| `governance.readAcl` | *(empty)* | Optional Read/List ACL for the base templates (empty = inherited) |
| `instantiate.blockedPackages` | `Default` | Packages where services can't be created (`WfaFlowTemplates` and `Wm*` always blocked) |
| `custom.allowedPackages` | *(empty)* | Packages allowed to provide custom templates (empty = any enabled non-`Wm` package) |
| `clone.strategy` | `file` | `file`, `internal` (experimental) or `auto` – see below |
| `clone.reloadService` | `wm.server.packages:packageReload` | Service used by the `file` strategy |

### Custom templates

1. Create a package, e.g. `ClientA_Templates`.
2. Put Flow services under a root folder, e.g. `templates.integration:myPattern`. The first subfolder is the category shown in the menu (`integration`).
3. The root **cannot** be `wfa.templates` or below it.
4. In the Designer plug-in preferences (*Custom templates*), or in the `customPackages` / `customRootNamespace` inputs of `listTemplates`, list your packages (comma separated) and the root (default `templates`).

Fill in the service *Comments*: they are shown as the template description.

---

## Security and governance

**Who can change the base templates?** By default **nobody**. On first start the package:

* creates group `FlowTemplateMaintainers` and ACL `FlowTemplateWriteACL` (allowing only that group);
* sets `FlowTemplateWriteACL` as the **Write ACL** of every folder and service under `wfa.templates` in this package;
* sets the Execute ACLs of the admin services (table above).

Developers can still list, open and **clone** the templates; services created from a template do **not** inherit the restricted Write ACL, so their creator can edit them freely.

To allow someone to edit the base templates on a server, add their **personal** user to `FlowTemplateMaintainers` (IS Admin → *Security → User Management → Groups*), or list it in `governance.maintainers` and run `applyGovernance`. The recommended model is to maintain base templates only in your own development environment (or in Git) and distribute them through new package releases, keeping the group empty on shared servers.

Governance is applied **once per package version** (marker `config/.governance-applied`), so manual ACL changes made by an administrator are kept across restarts. `applyGovernance` with `mode=apply` reapplies; `mode=remove` removes the Write ACL (group and ACL are kept).

**Limitations (by design):**

* Members of `Administrators` (or anyone logging in as `Administrator`) can change ACLs and therefore unlock the templates. This protection prevents accidental edits; it is not a hard security boundary. Use personal users in `Developers` for day-to-day work.
* In Local Service Development the IS Write ACL does not apply; protect the templates with branch protection in Git.
* Changes made directly on a server to the base templates are lost on the next package update.

**Manual fallback.** If the Server Log reports that the user/ACL API is not available on your IS version, create the group and ACL in IS Admin (*Security → User Management* and *Security → ACLs*) and set the Write ACL on folder `wfa.templates` in Designer (*Properties → Permissions*). Set the admin services' Execute ACLs as in the table above.

---

## How services are created (clone strategies)

| Strategy | How | Trade-off |
|---|---|---|
| `file` (default) | Writes `node.ndf`/`flow.xml` into the target package and reloads **that** package | Works on every IS version; the target package is reloaded briefly. Rolled back if the reload fails |
| `internal` | Registers only the new node, no reload | Experimental: enabled after the Phase 0 spike confirms the API |
| `auto` | `internal` if available, otherwise `file` | |

Every creation is logged: `[WfaFlowTemplates] <user> created <package>/<service> from <template>`.

---

## Designer plug-in details

**Connection profiles.** One per Integration Server: protocol, host, port, user, password, timeouts (connect 3 s, read 10 s, create 30 s). Fill in **Designer server alias** with the server name shown in the Package Navigator: that profile is then used for that server; otherwise the default profile is used. The dialog always shows which server a service will be created on. Passwords are stored in **Eclipse Secure Storage**, never in plain preferences.

**HTTPS with self-signed certificates.** Certificates trusted by Designer's JVM are always accepted. For an internal self-signed certificate, tick *Allow self-signed HTTPS certificate* in the profile and press *Test connection*: you are shown the certificate's SHA-256 fingerprint and asked to trust it. It is then **pinned**: if the certificate changes, the connection is refused until you clear the fingerprint (protects against man-in-the-middle).

**Compatibility.** The plug-in checks the admin API version of the server package (`getInfo`) and tells you whether to update the plug-in or the package.

**Local Service Development.** When the selected package/folder is part of a workspace project (a directory with `manifest.v3` and `ns/`), the new service is written **into the workspace** (and therefore into Git), not onto a server: the plug-in reads the template with `getTemplateSource` and applies the same transformation as the server. Commit it with your changes.

**After creation (remote mode)** the plug-in runs the Navigator's Refresh on the package/folder you right-clicked and selects the new service; double-click it to open it in the Flow editor.

**Installing the server package from Designer.** Not automated on purpose: the IS has no supported service to upload a package over HTTP, and a Designer button that installs packages (which change ACLs) would be a governance risk. Use *Save package ZIP…* and *Install Inbound Releases*.

---

## Tested on

| Integration Server | Designer | Result | Date |
|---|---|---|---|
| 12.1.0.0 (build 938) | 12.1 (Eclipse 4.39) | ✅ package, governance, admin services, 4 templates, create from Designer menu | 2026-12-06 |

Only versions listed here have been validated. Target: IS/Designer 10.15 and later.

---

## Building

Requirements: JDK 17+, Maven 3.9+, Python 3.8+, internet access to Maven Central and download.eclipse.org.

```bash
python3 tools/gen_is_metadata.py            # regenerate node.ndf/java.frag after changing admin.java or tools/templates.json
python3 tools/check_versions.py             # all versions aligned (manifest.v3, poms, MANIFEST.MF, feature, category)
mvn -f is-package/pom.xml install           # IS package: compile (Java 8 bytecode, public API stubs) + unit tests
python3 tools/package_is.py is-package/WfaFlowTemplates dist/WfaFlowTemplates.zip
cp dist/WfaFlowTemplates.zip designer-plugin/plugins/io.github.filipeantonio.wfa.flowtemplates/resources/
mvn -f designer-plugin/pom.xml verify       # plug-in (Java 11), feature, update site + core unit tests
```

Releases: push a tag `vX.Y.Z` equal to the version in `manifest.v3`; the `release` workflow publishes `WfaFlowTemplates.zip`, the update site ZIP and `SHA256SUMS.txt`.

Against a local IS installation instead of the stubs: `mvn -f is-package/pom.xml install -Plocal-is -Dwm.home=C:/SoftwareAG`.

Repository layout:

```text
is-package/
  WfaFlowTemplates/        IS package (manifest.v3, ns/, code/source, config/, pub/)
  stubs/                   compile-only stubs of the public IS Java API (never shipped)
  build/                   Maven module that compiles into code/classes + unit tests
designer-plugin/
  plugins/io.github.filipeantonio.wfa.flowtemplates/   the plug-in (core/ = plain Java, ui/ + prefs/ = Eclipse)
  features/ , repository/  Tycho feature and p2 update site
  core-tests/              plain-Java unit tests of the plug-in core
spike/                     Phase 0 tools (IS probe package + Designer diagnostics plug-in)
tools/                     metadata generator, template signatures, packaging
docs/                      spike guide/results, test plan
```

Notes for contributors:

* Admin service logic lives in `code/source/wfa/flowtemplates/core`; the IS Java services in `wfa/templates/admin.java` are one-line delegates. Signatures are declared in the standard `// [i]` / `// [o]` comments and turned into `node.ndf` by `tools/gen_is_metadata.py` (CI fails if they are out of date).
* Template `flow.xml` files must be validated in Designer. Whenever Designer saves a template differently, commit Designer's version.
* No IBM/Software AG JARs are committed or downloaded by the build.
* The plug-in's `core` package must not import Eclipse classes (it is unit-tested as plain Java). Everything that touches Designer internals lives in `ui/DesignerBridge.java` and uses reflection only.

---

## License

[MIT](LICENSE) © Filipe António ({fa})
