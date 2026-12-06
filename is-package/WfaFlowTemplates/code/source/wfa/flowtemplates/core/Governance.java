package wfa.flowtemplates.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Write-ACL governance for the base templates (briefing, section 4.9).
 *
 * <ul>
 * <li>Creates group {@code FlowTemplateMaintainers} and ACL {@code FlowTemplateWriteACL}
 * (allowing only that group).</li>
 * <li>Adds the users listed in {@code governance.maintainers}; never removes members and
 * never creates users.</li>
 * <li>Sets the Write ACL on every folder/service of the WfaFlowTemplates package below
 * {@code wfa.templates}. Applied even if the group is empty: templates are then locked for
 * everyone until an administrator adds a member.</li>
 * <li>Runs once per package version (marker file), unless forced.</li>
 * </ul>
 *
 * The user/ACL management classes are reached by reflection (candidate method names are
 * listed below); the Phase 0 spike, item 7, confirms them per IS version. Every failure is
 * logged as WARN and never prevents the package from loading.
 */
public final class Governance {

    public static final String GROUP = "FlowTemplateMaintainers";
    public static final String ACL = "FlowTemplateWriteACL";
    static final String MARKER = ".governance-applied";

    // Candidate API (documented IS Java API names; confirmed by the spike).
    static final String USER_MANAGER = "com.wm.app.b2b.server.UserManager";
    static final String ACL_MANAGER = "com.wm.app.b2b.server.ACLManager";
    static final String[] GET_GROUP = {"getGroup"};
    static final String[] ADD_GROUP = {"addGroup"};
    static final String[] GET_USER = {"getUser"};
    static final String[] ADD_USER_TO_GROUP_STATIC = {"addUserToGroup", "addMember"};
    static final String[] GROUP_ADD_MEMBER = {"addUser", "addMember"};
    static final String[] GROUP_HAS_MEMBER = {"containsUser", "isMember", "hasUser"};
    static final String[] SAVE_GROUPS = {"saveGroups", "save"};
    static final String[] GET_ACL = {"getAclGroup", "getACLGroup"};
    static final String[] ADD_ACL = {"addAclGroup", "addACLGroup"};
    static final String[] SET_WRITE_ACL = {"setWriteAclGroup", "setWriteACLGroup", "setWriteAcl"};
    static final String[] SET_READ_ACL = {"setReadAclGroup", "setReadACLGroup", "setReadAcl"};
    static final String[] SET_LIST_ACL = {"setBrowseAclGroup", "setBrowseACLGroup", "setListAclGroup"};
    static final String[] SET_EXECUTE_ACL = {"setAclGroup", "setACLGroup", "setExecuteAclGroup"};
    static final String EXEC_MARKER = ".execute-acls-applied";

    /** Execute ACLs of the admin services (briefing, section 4.4). */
    static final String[][] EXECUTE_ACLS = {
        {"wfa.templates.admin:getInfo", "Developers"},
        {"wfa.templates.admin:listTemplates", "Developers"},
        {"wfa.templates.admin:getTemplateSource", "Developers"},
        {"wfa.templates.admin:instantiateTemplate", "Developers"},
        {"wfa.templates.admin:applyGovernance", "Administrators"},
        {"wfa.templates.admin:onStartup", "Internal"},
    };

    private Governance() {
    }

    /** Result of a governance run. */
    public static final class Report {
        public final List<String> actions = new ArrayList<String>();
        public final List<String> warnings = new ArrayList<String>();
        public boolean skipped;
    }

    /** Called from the startup service. Never throws. */
    public static Report onStartup(PackageConfig cfg) {
        Report r = new Report();
        try {
            if (!cfg.governanceEnabled()) {
                r.skipped = true;
                r.actions.add("Governance disabled (governance.enabled=false)");
                return r;
            }
            String version = Packages.version(ServerEnv.PACKAGE_NAME);
            if (version.equals(readMarker())) {
                r.skipped = true;
                r.actions.add("Governance already applied for version " + version + "; not reapplied");
                return r;
            }
            apply(cfg, r);
        } catch (Throwable t) {
            r.warnings.add("Governance failed: " + t);
        }
        return r;
    }

    /** Applies governance now, ignoring the marker. */
    public static Report apply(PackageConfig cfg, Report r) {
        boolean ok = true;
        try {
            ensureGroup(r);
            addMaintainers(cfg.governanceMaintainers(), r);
            ensureAcl(r);
        } catch (Reflect.NotFound e) {
            r.warnings.add("User/ACL API not available on this IS version: " + e.getMessage()
                    + ". Configure the group/ACL manually (see README).");
            return r;
        } catch (Exception e) {
            r.warnings.add("Could not create group/ACL: " + e);
            return r;
        }

        String readAcl = cfg.governanceReadAcl();
        for (String node : protectedNodes()) {
            ok &= setAcl(SET_WRITE_ACL, node, ACL, "Write", r);
            if (readAcl != null) {
                ok &= setAcl(SET_READ_ACL, node, readAcl, "Read", r);
                ok &= setAcl(SET_LIST_ACL, node, readAcl, "List", r);
            }
        }
        if (ok) {
            writeMarker(Packages.version(ServerEnv.PACKAGE_NAME), r);
        }
        return r;
    }

    /**
     * Sets the Execute ACLs of the admin services. Independent of governance.enabled.
     * Runs once per package version (so later manual changes by an administrator are kept),
     * unless {@code force} is true.
     */
    public static Report ensureExecuteAcls(boolean force) {
        Report r = new Report();
        String version = Packages.version(ServerEnv.PACKAGE_NAME);
        File marker = new File(markerFile().getParentFile(), EXEC_MARKER);
        if (!force && version.equals(readFile(marker))) {
            r.skipped = true;
            return r;
        }
        boolean ok = true;
        for (String[] e : EXECUTE_ACLS) {
            ok &= setAcl(SET_EXECUTE_ACL, e[0], e[1], "Execute", r);
        }
        if (ok) {
            writeFile(marker, version, r);
        } else {
            r.warnings.add("Set the Execute ACLs of wfa.templates.admin manually (see README, section Security)");
        }
        return r;
    }

    /** Removes the Write ACL from all protected nodes (they inherit again). Group/ACL are kept. */
    public static Report remove() {
        Report r = new Report();
        for (String node : protectedNodes()) {
            setAcl(SET_WRITE_ACL, node, null, "Write", r);
        }
        File marker = markerFile();
        if (marker.isFile() && !marker.delete()) {
            r.warnings.add("Could not delete " + marker);
        }
        r.actions.add("Group " + GROUP + " and ACL " + ACL + " were kept; delete them in the IS Admin console if no longer needed");
        return r;
    }

    // ---------------------------------------------------------------- steps

    private static void ensureGroup(Report r) throws Exception {
        Class<?> um = Reflect.cls(USER_MANAGER);
        Object group = Reflect.call(um, GET_GROUP, GROUP);
        if (group == null) {
            Reflect.call(um, ADD_GROUP, GROUP);
            r.actions.add("Created group " + GROUP);
        }
    }

    private static void addMaintainers(List<String> users, Report r) throws Exception {
        Class<?> um = Reflect.cls(USER_MANAGER);
        boolean changed = false;
        for (String u : users) {
            Object user = Reflect.call(um, GET_USER, u);
            if (user == null) {
                r.warnings.add("Maintainer user '" + u + "' does not exist; skipped (users are never created)");
                continue;
            }
            Object group = Reflect.call(um, GET_GROUP, GROUP);
            if (isMember(group, u, user)) {
                continue;
            }
            try {
                Reflect.call(um, ADD_USER_TO_GROUP_STATIC, u, GROUP);
            } catch (Reflect.NotFound e) {
                try {
                    Reflect.call(group, GROUP_ADD_MEMBER, user);
                } catch (Reflect.NotFound e2) {
                    Reflect.call(group, GROUP_ADD_MEMBER, u);
                }
            }
            changed = true;
            r.actions.add("Added user " + u + " to group " + GROUP);
        }
        if (changed) {
            try {
                Reflect.call(um, SAVE_GROUPS);
            } catch (Reflect.NotFound ignore) {
                // changes are persisted by the add call on this version
            }
        }
        if (users.isEmpty()) {
            ServerEnv.info("Group " + GROUP + " has no configured maintainers: base templates are read-only for everyone."
                    + " To allow edits, add a user to the group (IS Admin: Security > User Management > Groups)"
                    + " or set governance.maintainers and run wfa.templates.admin:applyGovernance.");
        }
    }

    private static boolean isMember(Object group, String userName, Object user) {
        for (Object arg : new Object[] {userName, user}) {
            try {
                Object v = Reflect.call(group, GROUP_HAS_MEMBER, arg);
                if (v instanceof Boolean) {
                    return (Boolean) v;
                }
            } catch (Exception ignore) {
                // try next form
            }
        }
        return false;
    }

    private static void ensureAcl(Report r) throws Exception {
        Class<?> am = Reflect.cls(ACL_MANAGER);
        Object acl = Reflect.call(am, GET_ACL, ACL);
        if (acl == null) {
            Reflect.call(am, ADD_ACL, ACL, new String[] {GROUP}, new String[0]);
            r.actions.add("Created ACL " + ACL + " (allow: " + GROUP + ")");
        }
    }

    private static boolean setAcl(String[] methods, String node, String acl, String kind, Report r) {
        try {
            Class<?> am = Reflect.cls(ACL_MANAGER);
            Reflect.call(am, methods, node, acl);
            r.actions.add(kind + " ACL of " + node + " = " + (acl == null ? "(inherited)" : acl));
            return true;
        } catch (Exception e) {
            r.warnings.add("Could not set " + kind + " ACL on " + node + ": " + e.getMessage());
            return false;
        }
    }

    // --------------------------------------------------------------- nodes

    /** All folders and services of this package at or below wfa.templates. */
    static List<String> protectedNodes() {
        List<String> out = new ArrayList<String>();
        File root = Packages.nodeDir(ServerEnv.PACKAGE_NAME, NameRules.BASE_ROOT);
        if (new File(root, "node.ndf").isFile()) {
            out.add(NameRules.BASE_ROOT);
            collect(root, NameRules.BASE_ROOT, out);
        }
        return out;
    }

    private static void collect(File dir, String folder, List<String> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children);
        for (File c : children) {
            File ndf = new File(c, "node.ndf");
            if (!c.isDirectory() || !ndf.isFile()) {
                continue;
            }
            if (Packages.serviceType(ndf) != null) {
                out.add(folder + ":" + c.getName());
            } else {
                String sub = folder + "." + c.getName();
                out.add(sub);
                collect(c, sub, out);
            }
        }
    }

    // -------------------------------------------------------------- marker

    static File markerFile() {
        return new File(new File(ServerEnv.packageDir(ServerEnv.PACKAGE_NAME), "config"), MARKER);
    }

    private static String readMarker() {
        return readFile(markerFile());
    }

    private static void writeMarker(String version, Report r) {
        writeFile(markerFile(), version, r);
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
