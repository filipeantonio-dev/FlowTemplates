# {fa} WfaFlowTemplates

**Flow Service templates for IBM webMethods Integration Server, with a Designer plug-in to create new services from them in two clicks.**

> Community project by [filipeantonio-dev](https://github.com/filipeantonio-dev). Not affiliated with or endorsed by IBM or Software AG. The `Wfa` prefix stands for *webMethods {fa}*.

| Component | Status |
|---|---|
| IS package `WfaFlowTemplates` (templates + admin services) | **Phase 1 – implemented, pending validation on a real IS** |
| Phase 0 spike tools (`spike/`) | Ready to run |
| Designer plug-in `io.github.filipeantonio.wfa.flowtemplates` | Phase 2 – not started |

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

Phase 2. Will be installed from an update site (*Help → Install New Software*).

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
4. In the Designer plug-in preferences (Phase 2), or in the `customPackages` / `customRootNamespace` inputs of `listTemplates`, list your packages (comma separated) and the root (default `templates`).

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

## Local Service Development

`getTemplateSource` returns a template's files so the Designer plug-in (Phase 2) can write the new service straight into your LSD project (and therefore into Git) instead of creating it on a server.

---

## Tested on

| Integration Server | Designer | Result | Date |
|---|---|---|---|
| | | | |

Only versions listed here have been validated. Target: IS/Designer 10.15 and later.

---

## Building

Requirements: JDK 17+, Maven 3.9+, Python 3.8+.

```bash
python3 tools/gen_is_metadata.py            # regenerate node.ndf/java.frag after changing admin.java or tools/templates.json
mvn -f is-package/pom.xml install           # compile (Java 8 bytecode, public API stubs) + unit tests
python3 tools/package_is.py is-package/WfaFlowTemplates dist/WfaFlowTemplates.zip
```

Against a local IS installation instead of the stubs: `mvn -f is-package/pom.xml install -Plocal-is -Dwm.home=C:/SoftwareAG`.

Repository layout:

```text
is-package/
  WfaFlowTemplates/        IS package (manifest.v3, ns/, code/source, config/, pub/)
  stubs/                   compile-only stubs of the public IS Java API (never shipped)
  build/                   Maven module that compiles into code/classes + unit tests
spike/                     Phase 0 tools (IS probe package + Designer diagnostics plug-in)
tools/                     metadata generator, template signatures, packaging
docs/                      spike guide/results, test plan
```

Notes for contributors:

* Admin service logic lives in `code/source/wfa/flowtemplates/core`; the IS Java services in `wfa/templates/admin.java` are one-line delegates. Signatures are declared in the standard `// [i]` / `// [o]` comments and turned into `node.ndf` by `tools/gen_is_metadata.py` (CI fails if they are out of date).
* Template `flow.xml` files must be validated in Designer. Whenever Designer saves a template differently, commit Designer's version.
* No IBM/Software AG JARs are committed or downloaded by the build.

---

## License

[MIT](LICENSE) © Filipe António ({fa})
