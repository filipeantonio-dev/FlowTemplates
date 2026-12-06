# Phase 0 – Technical spike

**Goal:** settle, on real servers, every point that the implementation could not verify without an Integration Server and a Designer. Fill in the *Result* sections and commit this file. Phase 2 (Designer plugin) starts only after this document is complete.

**Run on:** IS/Designer **10.15** and **one 11.x or newer** version. Use **development servers only**.

| | Version A | Version B |
|---|---|---|
| Integration Server (version + fix level) | (10.15 – pending) | 12.1.0.0 build 938 |
| Designer (version) | (10.15 – pending) | 12.1 |
| Eclipse platform (`org.eclipse.platform`) | | 4.39.0.v20260226-0420 |
| Java (IS / Designer) | | 21 / 21.0.12 |
| Date / who | | 2026-12-06, Filipe + Claude (local IS/Designer) |

---

## Tools

| Tool | Location | Install | Remove after the spike |
|---|---|---|---|
| `WfaFlowTemplates` (the real package) | `is-package/WfaFlowTemplates` | ZIP from CI artifact → *Install Inbound Releases* | No |
| `WfaFlowTemplatesSpike` (read-only probes) | `spike/is-package/WfaFlowTemplatesSpike` | ZIP from CI artifact → *Install Inbound Releases* | **Yes** |
| Designer diagnostics plug-in | `spike/designer-diagnostics` | `mvn -f spike/designer-diagnostics/pom.xml package`, copy the jar to `<Designer>/dropins/`, restart Designer with `-clean` | **Yes** |

Spike services (all read-only, `wfaspike.tools`, Execute ACL: set to `Administrators`):

| Service | Inputs | What it gives you |
|---|---|---|
| `introspectClass` | `className` (optional) | Constructors/methods of an IS class. Empty = the default candidate list (Namespace, NSNode, PackageManager, UserManager, Group, ACLManager, InvokeState, Build…) |
| `listServices` | `packageName`, `folder` | Services below a folder, read from disk (e.g. `WmRoot` / `wm.server.access`, `wm.server.ns`, `wm.server.packages`) |
| `readNodeFiles` | `packageName`, `nsName` | Raw `node.ndf` / `flow.xml` / `java.frag` of any node |
| `aclProbe` | `nodeName` | Result of every `ACLManager.get*Acl*` getter for a node |

Example call:

```bash
curl -s -u Administrator:manage -H "Accept: application/json" -H "Content-Type: application/json" \
  -d '{"packageName":"WmRoot","folder":"wm.server.access"}' \
  http://localhost:5555/invoke/wfaspike.tools/listServices
```

---

## Item 0 – Generated file formats (do this first)

The admin services' `node.ndf`/`java.frag` and the 4 template `flow.xml` files were generated, not saved by Designer.

1. Install `WfaFlowTemplates`. Check the Server Log for load errors.
2. In Designer, open each of the 4 templates and each admin service. They must open without errors; the Flow steps, labels, comments and signatures must be as expected.
3. Create a small Flow service in Designer by hand (one MAP with a Set value, one INVOKE with input/output mapping, one BRANCH with labels, one LOOP) and read it with `readNodeFiles`. Compare with our `flow.xml` (element names, attributes such as `NAME`, `EXIT-ON`, `LABELEXPRESSIONS`, `MAPSET`/`MAPCOPY` paths like `/field;1;0`).
4. Compare a Designer-made Java service folder (`readNodeFiles` on its folder and on one service) with ours: is there a `shared.frag`? Is the signature in `node.ndf` the same shape?
5. **If Designer normalises anything on save:** open each template, make a trivial change, undo it, save, then copy the Designer-saved `flow.xml`/`node.ndf` back into the repository. For templates, also update `tools/templates.json` if the signature changed. *Designer output always wins over the generator.*

**Result:**

| Check | A | B | Notes / fixes made |
|---|---|---|---|
| Package loads without errors | | ✅ | Install Inbound Releases, activated |
| Templates open and render correctly | | ✅ | Clone of tryCatchFinally opened in the Flow editor: labels, EXIT-ON, comments correct |
| Admin services open (signature + source) | | – | not checked in the editor; services run correctly |
| `flow.xml` structure matches Designer | | ✅ | Compared with WmPublic `pub.client:soapHTTP` (grepFlows/readNodeFiles): same MAPSET/SEQUENCE NAME/BRANCH format |
| Java service metadata matches Designer (`shared.frag`?) | | – | not needed at runtime; check when editing admin.java in Designer |

**Runtime findings (fixed in the templates):**
- `MAPCOPY` from a document-reference path (`/lastError;4;0;pub.event:exceptionInfo/error;1;0`) is **not** resolved at runtime; `/lastError;2;0/error;1;0` works. Variable substitution (`%lastError/error%`, `VARIABLES="true"`) works.
- A failure signaled by an **EXIT** step (by label or `$parent`) does **not** populate `pub.flow:getLastError`; a service exception does.
- A failed `SEQUENCE` (exit on FAILURE) **rolls back** its pipeline changes: anything the `catch` or `finally` needs (correlationId, HTTP 400 decision) must be set before `try`.
- Inputs mapped into an INVOKE stay in the pipeline unless dropped in the OUTPUT map.

---

## Item 1 – Clone strategy

**1a. Strategy C (`file`, the current default).**

```bash
curl -s -u <dev-user>:<pwd> -H "Accept: application/json" -H "Content-Type: application/json" \
  -d '{"templateService":"wfa.templates.core:tryCatchFinally","targetPackage":"<YourDevPackage>","targetService":"spike.test:fromTemplate"}' \
  http://localhost:5555/invoke/wfa.templates.admin/instantiateTemplate
```

Check: `success=true`; the service is invocable immediately; after *Refresh* it appears in Designer; Comments start with `Created from template:`; it has no `FlowTemplateWriteACL`; the reload of the target package caused no side effects (triggers, adapter notifications, caches). Confirm `wm.server.packages:packageReload` and its input name (`package`) with `listServices`/`readNodeFiles` on `WmRoot`.

**1b. Strategy A (`internal`).** Run `introspectClass` with no input. Look for a way to (re)load **one** node from disk or to register a node in the namespace without reloading the package (e.g. methods on `Namespace`, `PackageManager`, `NSNode` such as `putNode`, `loadNode`, `reloadNode`, `addNode`). Record exact signatures for both versions.

**1c. Strategy B (built-in services).** `listServices` on `WmRoot` for `wm.server.ns` and `wm.server.packages`. Look for services Designer uses to create/copy/put nodes. Record names and signatures (`readNodeFiles` on each candidate).

**Result:**

| Strategy | Works on A? | Works on B? | Classes / services / signatures | Side effects |
|---|---|---|---|---|
| C – file + package reload | | ✅ 12.1 | `wm.server.packages:packageReload` (input `package`) | Target package reloaded; new service invocable immediately; Designer needs a Navigator refresh |
| A – internal API | | not investigated | | |
| B – built-in services | | not investigated | | |

**Decision:** default `clone.strategy` = **file** (validated on 12.1; re-check on 10.15). If A or B works on both versions, implement it in `InternalTemplateCloner.registerNode` (reflection only) and switch the default to `auto`.

---

## Item 2 – Package Navigator selection (diagnostics plug-in)

With the diagnostics plug-in installed, right-click → **WfaFlowTemplates: Diagnose selection** on:

1. a **package** in remote IS mode,
2. a **folder** in remote IS mode,
3. a **package** and a **folder** in Local Service Development (LSD) mode.

The report is copied to the clipboard; paste each one below (or attach as files under `docs/spike/`).

**Result:**

| | Package (remote) | Folder (remote) | Package (LSD) | Folder (LSD) |
|---|---|---|---|---|
| Active part ID (view ID) | `com.webmethods.sdev.ui.navigator.PackageNavigator` | same | – | – |
| Element class | `com.webmethods.sdev.ui.navigator.model.ISPackageNode` | `...model.ISFolderNode` | – | – |
| Adapts to `IResource`? (project/path) | no | no | – | – |
| Getter for server alias | `getServerName()` (`_local`) | same | | |
| Getter for package name | `getPackageName()` | same | | |
| Getter for folder full name | `getFullNSName()` (`""` for package) | `getFullNSName()` | | |
| How to tell LSD from remote | `isLocalDevPackage()` on the package node | `getPackageNode().isLocalDevPackage()` | | |

Also: `isPackageNode()`, `isFolderNode()`, `isService()`, `refreshNode()`, `getChildFolderByName(String)`, `getChildLeafByName(String)`. (Designer 12.1; LSD columns pending.)

`menuContribution` locationURI to use: `popup:com.webmethods.sdev.ui.navigator.popupmenu?after=additions`

---

## Item 3 – Refresh and open editor

From the diagnostics report (commands, views, editors sections):

| Need | Command ID / API found | Works on A? | Works on B? |
|---|---|---|---|
| Refresh a server / package in the Navigator | `org.eclipse.ui.file.refresh` (F5) with the node selected; `refreshNode()` alone does not reload children | | ✅ (F5) |
| Open a Flow service in its editor | double-click in the Navigator (not automated) | | – |
| Flow editor ID | `com.webmethods.sdev.floweditor.MultiPageFlowEditor` | | ✅ |

If nothing works, the plugin will show "Created … – press Refresh on the server" (graceful degradation, already planned).

---

## Item 4 – Local Service Development project layout

On an LSD project: workspace project name pattern, where `ns/` lives inside it, whether Designer picks up a new `ns/<folder>/<service>/node.ndf` + `flow.xml` written to disk after *Refresh* (F5), and whether it then syncs it to the local IS.

**Result:**

| Check | A | B |
|---|---|---|
| Project = package? (name) | | |
| Path of `ns/` inside the project | | |
| Files written to disk appear after F5 | | |
| Synced to the local IS automatically | | |

---

## Item 5 – Native TRY/CATCH/FINALLY steps

Does the Flow editor offer native TRY/CATCH/FINALLY steps on both versions? If yes, create one and save it with `readNodeFiles` output here, so `tryCatchFinallyNative` can be added.

**Result:** A: ___  B: **yes** – the 12.1 Flow palette has TRY-CATCH, TRY-FINALLY, CATCH and FINALLY (element names not captured yet). The classic SEQUENCE pattern is kept for 10.x compatibility.

---

## Item 6 – Eclipse version of each Designer

> **Known so far:** the local Designer (12.x) runs Eclipse **4.39** (2026-03) on Java 21; the plug-in and the diagnostics plug-in compile against its jars. The Tycho target stays on 2020-06 until the oldest supported Designer (10.15) is measured.

From the diagnostics report (`org.eclipse.platform`). The oldest one becomes the Tycho target platform of the plugin (`designer-plugin/target-platform`).

**Result:** A: ______  B: **4.39** (2026-03)  → target platform: 2020-06 until A is measured

---

## Item 7 – Groups, ACLs and Write ACL behaviour

1. `introspectClass` for `com.wm.app.b2b.server.UserManager`, `Group`, `ACLManager`. Compare with the candidate names in `Governance.java` (`getGroup`, `addGroup`, `getUser`, `addUserToGroup`/`addMember`/`addUser`, `getAclGroup`, `addAclGroup`, `setWriteAclGroup`, `setAclGroup`, `setReadAclGroup`, `setBrowseAclGroup`). Fix the arrays in `Governance.java` if needed.
2. After installing `WfaFlowTemplates`, check the Server Log (`[WfaFlowTemplates]` lines) and in IS Admin: group `FlowTemplateMaintainers`, ACL `FlowTemplateWriteACL`, Write ACL on `wfa.templates.*` (Designer → Properties → Permissions), Execute ACLs of `wfa.templates.admin:*`.
3. With a user that is only in `Developers`: open a base template, change it, save → **must fail**. Clone it with `instantiateTemplate` → **must work**, and the clone must be editable.
4. Add that user to `FlowTemplateMaintainers` → saving the template **must work**.
5. With a user in `Administrators` but not in `FlowTemplateMaintainers`: can it save the template directly? (documents the limitation).
6. Run `aclProbe` on `wfa.templates.core:tryCatchFinally` to record how ACLs are read back.
7. Restart the IS and confirm governance is **not** reapplied (marker `config/.governance-applied`), and that `applyGovernance` (`mode=apply` / `mode=remove`) works.

> **Pre-check done offline (IS 12.x jars, 2026-12-06):** the API names used by `Governance.java` were confirmed with `javap`: `UserManager.getGroup/addGroup/getUser/save`, `Group.hasMember(String)/add(User)`, `ACLManager.getGroup(String)` (ACL lookup), `ACLManager.addGroup(String, Group[], Group[])`, `ACLManager.save()`, `setWriteAclGroup/setReadAclGroup/setBrowseAclGroup/setAclGroup(String node, String acl)`, and `save*Acl(File)` / `saveAclMap(File)` with `Server.getConfDir()` (the `set*` methods only change memory). Still to verify on a running server: behaviour, persistence after restart, and the same names on 10.15.

**Result:**

| Check | A | B | Notes |
|---|---|---|---|
| Group/ACL created automatically | | ✅ | |
| Write ACL set on templates | | ✅ | `aclProbe`: `getWriteAclGroup = FlowTemplateWriteACL`, inherited down the tree |
| Execute ACLs set on admin services | | ✅ | `listTemplates` → Developers |
| `Developers`-only user cannot save template | | | |
| Clone works and is editable | | | |
| Maintainer can save template | | | |
| `Administrators` can save without being maintainer? | | | |
| Not reapplied after restart | | | |
| API method names confirmed (list) | | | |

---

## Where the results go in the code

| Spike item | Update |
|---|---|
| 0 | Designer-saved `flow.xml`/`node.ndf` for templates; `tools/gen_is_metadata.py` if Java service metadata differs |
| 1 | `InternalTemplateCloner.registerNode` and default `clone.strategy` in `config/wfaflowtemplates.properties` |
| 2 | `DesignerBridge` getter arrays; `plugin.xml` `locationURI` (narrow from `popup:org.eclipse.ui.popup.any`) |
| 3 | `DesignerBridge.REFRESH_COMMANDS` and `DesignerBridge.openService` |
| 4 | `SelectionContextResolver.resolveLocal` (package directory detection) |
| 6 | `eclipse.repo` in `designer-plugin/pom.xml` and `spike/designer-diagnostics/pom.xml` |
| 7 | Candidate method arrays in `Governance.java` |

## Conclusions

- Clone strategy: `file` (package reload) works on 12.1.
- Plugin selection/menu approach: Navigator popup `com.webmethods.sdev.ui.navigator.popupmenu`; nodes read by reflection with the getters above. End-to-end test on 12.1: menu → Core → tryCatchFinally → dialog (live validation) → Create → service created and opens in the Flow editor.
- Refresh/open editor: Navigator Refresh command on the node; opening stays manual (double-click).
- LSD approach: pending (no LSD project tested).
- Tycho target platform: 2020-06 until 10.15 is measured.
- Changes made to the code as a result of this spike: Governance API names and ACL persistence; lastError mapping; correlationId/validation before `try`; pipeline clean-up; DesignerBridge rewritten for `com.webmethods.sdev` nodes; Navigator popup; Refresh command; fixed default profile id.
