# Testing

## Automated (CI, no Integration Server needed)

```bash
python3 tools/gen_is_metadata.py --check     # generated node.ndf / java.frag are up to date
mvn -f is-package/pom.xml install            # compiles (Java 8 bytecode) + unit tests
python3 tools/package_is.py is-package/WfaFlowTemplates dist/WfaFlowTemplates.zip
```

The unit tests (`is-package/build/src/test`) run the admin services against a temporary `packages` directory containing a copy of the real package, a target package, a disabled package, a `Wm*` package and a customer template package. User/ACL management is replaced by in-memory test doubles.

## Manual, on a real Integration Server (Phase 1 acceptance)

Run on IS 10.15 **and** one 11.x+ version. Record results in `docs/spike-results.md` (items 0, 1 and 7) and in the README "Tested on" table.

Set once:

```bash
IS=http://localhost:5555
AUTH=-u Developer1:secret          # a user in group Developers (not Administrators)
H='-H Accept:application/json -H Content-Type:application/json;charset=UTF-8'
```

| # | Call | Expected |
|---|---|---|
| 1 | `curl -s $AUTH $H -d '{}' $IS/invoke/wfa.templates.admin/getInfo` | `success=true`, `packageVersion=1.0.0`, `apiVersion=1`, `cloneStrategy=file` |
| 2 | `curl -s $AUTH $H -d '{}' $IS/invoke/wfa.templates.admin/listTemplates` | 4 templates, order core → api → messaging, no `admin` |
| 3 | `... -d '{"customPackages":"ClientA_Templates,Missing"}' .../listTemplates` | custom templates with `source=custom`; warning for `Missing` |
| 4 | `... -d '{"customPackages":"ClientA_Templates","customRootNamespace":"wfa.templates"}' .../listTemplates` | `INVALID_INPUT` |
| 5 | `... -d '{"templateService":"wfa.templates.core:tryCatchFinally"}' .../getTemplateSource` | `nodeNdf` and `flowXml` returned |
| 6 | `... -d '{"templateService":"wfa.templates.admin:getInfo"}' .../getTemplateSource` | `TEMPLATE_NOT_FOUND` |
| 7 | `... -d '{"templateService":"wfa.templates.core:tryCatchFinally","targetPackage":"MyDev","targetService":"test.wfa:fromTemplate"}' .../instantiateTemplate` | `success=true`; service invocable; visible after Refresh in Designer |
| 8 | repeat 7 | `TARGET_EXISTS` |
| 9 | 7 with `"targetPackage":"WfaFlowTemplates"` / `"WmPublic"` / `"Default"` | `TARGET_PACKAGE_BLOCKED` |
| 10 | 7 with `"targetService":"1bad:name"` | `INVALID_INPUT` |
| 11 | 7 with `"targetPackage":"DoesNotExist"` | `TARGET_PACKAGE_NOT_FOUND` |
| 12 | 7 with a disabled package | `PACKAGE_DISABLED` |
| 13 | Same calls with a user that is not in `Developers` | HTTP 401/403 |
| 14 | `curl -s -u Administrator:... $H -d '{"mode":"apply"}' $IS/invoke/wfa.templates.admin/applyGovernance` | `actions` list, no warnings |
| 15 | Designer, `Developers`-only user: edit and save `wfa.templates.core:tryCatchFinally` | **Save fails** (Write ACL) |
| 16 | Designer, same user: edit the service created in 7 | Save works |
| 17 | Add the user to `FlowTemplateMaintainers`, repeat 15 | Save works |
| 18 | Restart the IS | Server Log shows "not reapplied"; manual ACL changes are kept |

Server Log lines are prefixed with `[WfaFlowTemplates]`.
