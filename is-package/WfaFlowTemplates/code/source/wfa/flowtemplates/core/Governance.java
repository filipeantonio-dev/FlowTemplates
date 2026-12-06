package wfa.flowtemplates.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Execute ACLs of the admin services (the only ACLs WfaFlowTemplates manages).
 *
 * Templates live in the customer's own template package, so the package no longer protects
 * any template with a Write ACL: the customer's package ACLs and Git apply.
 *
 * ACL API (confirmed with javap on IS 12.1, reached by reflection):
 * {@code ACLManager.setAclGroup(String node, String acl)} changes memory only; the map is then
 * persisted with {@code ACLManager.saveAclMap(File)} in {@code Server.getConfDir()}.
 * Applied once per package version (marker file), so later manual changes are kept.
 */
public final class Governance {

    static final String ACL_MANAGER = "com.wm.app.b2b.server.ACLManager";
    static final String SERVER = "com.wm.app.b2b.server.Server";
    static final String[] SET_EXECUTE_ACL = {"setAclGroup"};
    static final String[] SAVE_ACL_MAP = {"saveAclMap"};
    static final String ACL_MAP_FILE = "aclmap_sm.cnf";
    static final String EXEC_MARKER = ".execute-acls-applied";

    /** Execute ACLs of the admin services. */
    static final String[][] EXECUTE_ACLS = {
        {"wfa.templates.admin:getInfo", "Developers"},
        {"wfa.templates.admin:listTemplates", "Developers"},
        {"wfa.templates.admin:getTemplateSource", "Developers"},
        {"wfa.templates.admin:instantiateTemplate", "Developers"},
        {"wfa.templates.admin:listPackages", "Developers"},
        {"wfa.templates.admin:createTemplatePackage", "Developers"},
        {"wfa.templates.admin:prepareTemplateRoot", "Developers"},
        {"wfa.templates.admin:onStartup", "Internal"},
    };

    private Governance() {
    }

    /** Result of a run. */
    public static final class Report {
        public final List<String> actions = new ArrayList<String>();
        public final List<String> warnings = new ArrayList<String>();
        public boolean skipped;
    }

    /** Sets the Execute ACLs once per package version (or always when {@code force}). Never throws. */
    public static Report ensureExecuteAcls(boolean force) {
        Report r = new Report();
        try {
            String version = Packages.version(ServerEnv.PACKAGE_NAME);
            File marker = markerFile();
            if (!force && version.equals(readFile(marker))) {
                r.skipped = true;
                return r;
            }
            boolean ok = true;
            Class<?> am = Reflect.cls(ACL_MANAGER);
            for (String[] e : EXECUTE_ACLS) {
                try {
                    Reflect.call(am, SET_EXECUTE_ACL, e[0], e[1]);
                    r.actions.add("Execute ACL of " + e[0] + " = " + e[1]);
                } catch (Exception ex) {
                    ok = false;
                    r.warnings.add("Could not set Execute ACL on " + e[0] + ": " + ex.getMessage());
                }
            }
            try {
                Object confDir = Reflect.call(Reflect.cls(SERVER), new String[] {"getConfDir"});
                if (confDir instanceof File) {
                    Reflect.call(am, SAVE_ACL_MAP, new File((File) confDir, ACL_MAP_FILE));
                } else {
                    r.warnings.add("IS config directory not found; Execute ACLs are not persisted across restarts");
                }
            } catch (Exception ex) {
                r.warnings.add("Could not persist the ACL map: " + ex);
            }
            if (ok) {
                writeFile(marker, version, r);
            } else {
                r.warnings.add("Set the Execute ACLs of wfa.templates.admin manually (see README, section Security)");
            }
        } catch (Throwable t) {
            r.warnings.add("Execute ACL setup failed: " + t);
        }
        return r;
    }

    static File markerFile() {
        return new File(new File(ServerEnv.packageDir(ServerEnv.PACKAGE_NAME), "config"), EXEC_MARKER);
    }

    private static String readFile(File f) {
        try {
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static void writeFile(File f, String content, Report r) {
        try {
            f.getParentFile().mkdirs();
            Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            r.warnings.add("Could not write marker " + f.getName() + ": " + e);
        }
    }
}
