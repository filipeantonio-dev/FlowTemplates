# {fa} FlowTemplates

**Create webMethods Flow services from your own templates, straight from the Designer Package Navigator.**

> Community project by [filipeantonio-dev](https://github.com/filipeantonio-dev). Not affiliated with or endorsed by IBM or Software AG.

| Component | Name | Status |
|---|---|---|
| Designer plug-in | **FlowTemplates** (`io.github.filipeantonio.wfa.flowtemplates`) | Validated on Designer 12.1 |
| IS package | `WfaFlowTemplates` (admin services only) | Validated on IS 12.1 |
| Example templates | `examples/WfaFlowTemplatesExamples` (optional) | Reference only |

Target: Designer / Integration Server 10.11 and later (Java 11 plug-in, Java 8 IS code). Only the versions in [Tested on](#tested-on) have been validated.

---

## How it works

* **Your templates live in your own package.** A *template package* (e.g. `CST_CustomTemplates`) holds ordinary Flow services below a *template folder* (e.g. `CustomTemplates`). Every Flow service below that folder is a template. You create, edit, version and deploy templates like any other service.
* **The menu mirrors your folders.** `CustomTemplates.integration.rest:callApi` appears as **Flow Templates › integration › rest › callApi**. Templates directly in the template folder appear at the top level of the menu.
* **The plug-in talks to the Integration Server of the package you right-click**, using the IS package `WfaFlowTemplates` installed there (a handful of admin services). The plug-in can install or update that package itself on an Integration Server running on the same computer.
* **A new service is a copy of the template** in the target package/folder you chose: all its files are copied (including Designer 12.1's `flow.flow`), the name is adjusted, ACLs are not copied, and the target package is reloaded so the service exists immediately. The plug-in then refreshes the Navigator and selects it.

---

## Installation

### 1. Designer plug-in (each developer)

1. Designer → **Help → Install New Software… → Add…**
   * Name: `FlowTemplates`
   * Location: `https://filipeantonio-dev.github.io/FlowTemplates/update/`
2. Tick **FlowTemplates**, untick *Contact all update sites during install to find required software*, **Next → Next**, accept the licence, **Finish**.
3. The plug-in is not signed: choose **Install anyway**, then restart Designer.

Updates: **Help → Check for Updates** (the update site is registered automatically).
Offline: download `io.github.filipeantonio.wfa.flowtemplates.repository.zip` from [Releases](https://github.com/filipeantonio-dev/FlowTemplates/releases) and use **Add… → Archive…** instead of the URL.

### 2. IS package `WfaFlowTemplates` (each Integration Server)

* **Integration Server on the same computer as Designer** (local development): nothing to download. In **Window → Preferences → Flow Templates** press **Install** (or **Update**) next to *Server*. The plug-in copies the package it embeds into the server's `packages` folder and activates it.
* **Remote Integration Server**: **Preferences → Flow Templates → Save package ZIP…** (or download `WfaFlowTemplates.zip` from [Releases](https://github.com/filipeantonio-dev/FlowTemplates/releases), checked against `SHA256SUMS.txt`), copy it to `<IS instance>/replicate/inbound/`, then IS Admin → **Packages → Management → Install Inbound Releases**.

On startup the package sets the Execute ACL of its admin services to `Developers` (once per version). Users of the plug-in must be in `Developers`.

### 3. Configuration (once per developer)

**Window → Preferences → Flow Templates**

| Field | Meaning |
|---|---|
| **Server** | The Integration Server of the last package you selected, and the state of `WfaFlowTemplates` there (*ready*, *not installed*, *must be updated*). **Install / Update** appears only when needed. |
| **Template package** | Pick one of your packages, or type a new name: it is created when you press **Apply**. |
| **Template folder** | Root folder of the templates, e.g. `CustomTemplates` (dotted names allowed). Created if missing. |
| **Use Designer's connection** | Recommended. The plug-in works on the server of the package you right-click. |
| **HTTP connection profiles** | Fallback when Designer's session cannot be used, and for Local Service Development. Passwords are kept in Eclipse Secure Storage. |

The first time you select a package after installing the plug-in, Designer offers to open this page.

---

## Using it

1. In the Package Navigator, right-click the **package or folder** where the new service must go → **Flow Templates**.
2. Open the submenus (they mirror your template folders) and pick a template.
3. Check the folder, enter the **service name** (validated as you type), optionally a comment, and press **Create**.

The service is created on the server and selected in the Navigator. Double-click it to open it.

* The menu shows the last known list immediately and refreshes it in the background (at most every 30 s). **Refresh Templates** reloads it at once, e.g. right after you add a template.
* The menu is not shown in `WfaFlowTemplates` and `Wm*` packages, and services can't be created in `Default`.
* When something needs attention the menu shows the next step: **Configure Flow Templates…**, **Install…**, **Update…** or **Preferences…**.
* **Comments**: for templates in the classic format the new service's *Comments* start with `Created from template: <package>/<template>`, followed by your comment and the template's description. For templates saved by Designer 12.1 (`flow.flow`), comments are not written yet (planned).

### Creating a template

Create a Flow service in the template package, below the template folder, in the subfolder that should become its menu group. Fill in its *Comments*: they are shown as the template description. Press **Refresh Templates** in the menu.

Good templates contain the structure every service should have (error handling, logging, standard inputs/outputs) and `TODO` comments where the developer fills in the business logic. `examples/WfaFlowTemplatesExamples` has four examples (`tryCatchFinally`, `batchIterator`, `restApiWrapper`, `publishableDocHandler`) you can install as a template package (template folder `templates`) or copy from.

---

## IS package reference

**Admin services** (`wfa.templates.admin`, Execute ACL `Developers` unless noted):

| Service | Purpose |
|---|---|
| `getInfo` | Package/API/IS version and clone strategy (plug-in detection) |
| `listTemplates` | Templates of `templatePackages` below `templateRoot`, with folder path and top-level signature. Services that are on disk but not loaded by the IS are reported as warnings |
| `getTemplateSource` | `node.ndf`, `flow.xml` and, for Designer 12.1 services, `flowSource` (`flow.flow`) of a template (Local Service Development) |
| `instantiateTemplate` | Creates a new Flow service from a template; checks that the IS loaded it, otherwise removes the files and returns `CLONE_FAILED` |
| `listPackages` | Enabled, non-`Wm` packages (template package candidates) |
| `createTemplatePackage` | Creates and activates an empty template package |
| `prepareTemplateRoot` | Creates the template folder in a template package when missing |
| `onStartup` | Startup service (Execute ACL `Internal`) |

All services return `success`, `errorCode`, `message` and `warnings`; business errors are never thrown. Error codes: `INVALID_INPUT`, `TEMPLATE_NOT_FOUND`, `TARGET_EXISTS`, `TARGET_PACKAGE_BLOCKED`, `TARGET_PACKAGE_NOT_FOUND`, `PACKAGE_DISABLED`, `PACKAGE_EXISTS`, `PACKAGE_CREATE_FAILED`, `CLONE_FAILED`, `UNSUPPORTED_VERSION`, `INTERNAL_ERROR`.

**Configuration** — `WfaFlowTemplates/config/wfaflowtemplates.properties` (re-read on every call, kept on package updates):

| Key | Default | Meaning |
|---|---|---|
| `instantiate.blockedPackages` | `Default` | Packages where services can't be created (`WfaFlowTemplates` and `Wm*` are always blocked) |
| `templates.allowedPackages` | *(empty)* | Packages allowed to hold templates (empty = any enabled non-`Wm` package) |
| `clone.strategy` | `file` | `file` (write files + reload the target package), `internal` (experimental, not implemented), `auto` |
| `clone.reloadService` | `wm.server.packages:packageReload` | Service used to reload the target package |
| `package.activateService` | `wm.server.packages:packageActivate` | Service used to activate a new package |

Every creation is logged: `[WfaFlowTemplates] <user> created <package>/<service> from <package>/<template>`.

**Designer 12.1 storage format.** Designer 12.1 saves Flow services as `flow.flow` (source) + a stub `flow.xml` + `node.ndf` (`svc_subtype=wmflow`), and new folders with only `node.idf`. Both this format and the classic one (`flow.xml` + `node.ndf`) are supported for templates and targets.

---

## Security notes

* Templates are ordinary services in your package: who may change them is decided by your ACLs, code reviews and deployment process, like any other code.
* The plug-in uses your Designer login. The admin services require `Developers`. Installing/updating the package from Preferences needs file access to the server's `packages` folder and a user allowed to activate packages.
* ACLs of a template are never copied to the new service: it inherits from its folder/package.
* HTTP profiles: certificates trusted by Designer's JVM are accepted; a self-signed certificate can be pinned by SHA-256 fingerprint, and a changed certificate is refused.

---

## Tested on

| Integration Server | Designer | Result | Date |
|---|---|---|---|
| 12.1.0.0 | 12.1 (Eclipse 4.39) | ✅ install/update from Preferences, template package and folder, nested menus, create from classic and Designer 12.1 templates | 2026-12-06 |

---

## Building

Requirements: JDK 17+, Maven 3.9+, Python 3.8+, internet access to Maven Central and download.eclipse.org.

```bash
python3 tools/gen_is_metadata.py            # regenerate node.ndf/java.frag after changing admin.java or tools/templates.json
python3 tools/check_versions.py             # all versions aligned (manifest.v3, poms, MANIFEST.MF, feature, category)
mvn -f is-package/pom.xml install           # IS package: compile (Java 8, public API stubs) + unit tests
python3 tools/package_is.py is-package/WfaFlowTemplates dist/WfaFlowTemplates.zip
cp dist/WfaFlowTemplates.zip designer-plugin/plugins/io.github.filipeantonio.wfa.flowtemplates/resources/
mvn -f designer-plugin/pom.xml verify       # plug-in (Java 11), feature, update site + core unit tests
```

**Releases**: push a tag `vX.Y.Z` equal to the version in `manifest.v3`. The `release` workflow publishes `WfaFlowTemplates.zip`, the update site ZIP and `SHA256SUMS.txt` to GitHub Releases, and the update site to GitHub Pages (`/update/` = latest, `/releases/vX.Y.Z/` = each version).

Repository layout:

```text
is-package/
  WfaFlowTemplates/        IS package (manifest.v3, ns/, code/source, config/)
  stubs/                   compile-only stubs of the public IS Java API (never shipped)
  build/                   Maven module that compiles into code/classes + unit tests
designer-plugin/
  plugins/io.github.filipeantonio.wfa.flowtemplates/   the plug-in (core/ = plain Java, ui/ + prefs/ = Eclipse)
  features/ , repository/  Tycho feature and p2 update site
  core-tests/              plain-Java unit tests of the plug-in core
examples/WfaFlowTemplatesExamples/   optional example template package
spike/                     Phase 0 tools (IS probe package + Designer diagnostics plug-in)
tools/                     metadata generator, example flows, packaging, version check
docs/                      spike results, test plan
```

Notes for contributors:

* Admin service logic lives in `code/source/wfa/flowtemplates/core`; the IS Java services in `wfa/templates/admin.java` are one-line delegates. Signatures are declared in `// [i]` / `// [o]` comments and turned into `node.ndf` by `tools/gen_is_metadata.py` (CI fails if they are out of date).
* No IBM/Software AG JARs are committed or downloaded by the build.
* The plug-in's `core` package must not import Eclipse classes. Everything that touches Designer internals lives in `ui/DesignerBridge.java` / `ui/DesignerConnection.java` and uses reflection only.

---

## License

[MIT](LICENSE) © Filipe António ({fa})
