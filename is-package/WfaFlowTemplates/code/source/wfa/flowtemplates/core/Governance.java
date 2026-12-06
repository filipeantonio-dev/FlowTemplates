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
 * The user/ACL management classes are reached by reflection. Method names below were confirmed
 * against the IS 12.x jars (com.wm.app.b2b.server.UserManager / Group(UGClass) / ACLManager /
 * Server); the Phase 0 spike, item 7, confirms them on 10.15 and that the changes survive a
 * restart. Every failure is logged as WARN and never prevents the package from loading.
 */
public final class Governance {

    public static final String GROUP = "FlowTemplateMaintainers";
    public static final String ACL = "FlowTemplateWriteACL";
    static final String MARKER = ".governance-applied";

    // Candidate API (documented IS Java API names; confirmed by the spike).
    static final String USER_MANAGER = "com.wm.app.b2b.server.UserManager";
    static final String ACL_MANAGER = "com.wm.app.b2b.server.ACLManager";
    static final String SERVER = "com.wm.app.b2b.server.Server";
    static final String GROUP_CLASS = "com.wm.app.b2b.server.Group";

    // UserManager (static): Group getGroup(String), Group addGroup(String), User getUser(String), boolean save()
    static final String[] GET_GROUP = {"getGroup"};
    static final String[] ADD_GROUP = {"addGroup"};
    static final String[] GET_USER = {"getUser"};
    static final String[] SAVE_USERS = {"save"};
    // Group (UGClass): boolean hasMember(String), add(User) / add(String)
    static final String[] GROUP_HAS_MEMBER = {"hasMember"};
    static final String[] GROUP_ADD_MEMBER = {"add"};
    // ACLManager (static): ACLGroup getGroup(String), ACLGroup addGroup(String, Group[], Group[]), boolean save()
    static final String[] GET_ACL = {"getGroup"};
    static final String[] ADD_ACL = {"addGroup"};
    static final String[] SAVE_ACLS = {"save"};
    // ACLManager (static) per-node ACLs: String set*(String nodeName, String aclName); null = inherited
    static final String[] SET_WRITE_ACL = {"setWriteAclGroup"};
    static final String[] SET_READ_ACL = {"setReadAclGroup"};
    static final String[] SET_LIST_ACL = {"setBrowseAclGroup"};
    static final String[] SET_EXECUTE_ACL = {"setAclGroup"};
    // set*AclGroup only change memory: these persist each map to <IS config dir>/<file>
    static final String[][] SAVE_MAPS = {
        {"saveWriteAcl", "aclwrite.cnf"},
        {"saveReadAcl", "aclread.cnf"},
        {"saveBrowseAcl", "acllist.cnf"},
        {"saveAclMap", "aclmap_sm.cnf"},
    };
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
        saveAclMaps(r);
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
        saveAclMaps(r);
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
        saveAclMaps(r);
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
            Reflect.call(um, SAVE_USERS);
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
            if (isMember(group, u)) {
                continue;
            }
            Reflect.call(group, GROUP_ADD_MEMBER, user);
            changed = true;
            r.actions.add("Added user " + u + " to group " + GROUP);
        }
        if (changed) {
            Reflect.call(um, SAVE_USERS);
        }
        if (users.isEmpty()) {
            ServerEnv.info("Group " + GROUP + " has no configured maintainers: base templates are read-only for everyone."
                    + " To allow edits, add a user to the group (IS Admin: Security > User Management > Groups)"
                    + " or set governance.maintainers and run wfa.templates.admin:applyGovernance.");
        }
    }

    private static boolean isMember(Object group, String userName) {
        try {
            Object v = Reflect.call(group, GROUP_HAS_MEMBER, userName);
            return v instanceof Boolean && (Boolean) v;
        } catch (Exception e) {
            return false;
        }
    }

    private static void ensureAcl(Report r) throws Exception {
        Class<?> am = Reflect.cls(ACL_MANAGER);
        Object acl = Reflect.call(am, GET_ACL, ACL);
        if (acl == null) {
            Class<?> groupClass = Reflect.cls(GROUP_CLASS);
            Object group = Reflect.call(Reflect.cls(USER_MANAGER), GET_GROUP, GROUP);
            Object allow = java.lang.reflect.Array.newInstance(groupClass, 1);
            java.lang.reflect.Array.set(allow, 0, group);
            Object deny = java.lang.reflect.Array.newInstance(groupClass, 0);
            Reflect.call(am, ADD_ACL, ACL, allow, deny);
            Reflect.call(am, SAVE_ACLS);
            r.actions.add("Created ACL " + ACL + " (allow: " + GROUP + ")");
        }
    }

    /** Persists the node ACL maps (they are only changed in memory by set*AclGroup). */
    static void saveAclMaps(Report r) {
        try {
            Object confDir = Reflect.call(Reflect.cls(SERVER), new String[] {"getConfDir"});
            if (!(confDir instanceof File)) {
                r.warnings.add("IS config directory not found; ACL changes are not persisted across restarts");
                return;
            }
            Class<?> am = Reflect.cls(ACL_MANAGER);
            for (String[] m : SAVE_MAPS) {
                Reflect.call(am, new String[] {m[0]}, new File((File) confDir, m[1]));
            }
        } catch (Exception e) {
            r.warnings.add("Could not persist ACL maps (changes may be lost on restart): " + e);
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
