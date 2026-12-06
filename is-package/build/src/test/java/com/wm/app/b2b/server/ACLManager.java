package com.wm.app.b2b.server;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** TEST DOUBLE ONLY: in-memory stand-in for com.wm.app.b2b.server.ACLManager (see UserManager). */
public class ACLManager {

    public static final Map<String, Group[]> ACLS = new HashMap<String, Group[]>();
    public static final Map<String, String> WRITE = new HashMap<String, String>();
    public static final Map<String, String> EXECUTE = new HashMap<String, String>();
    public static final List<String> SAVED = new ArrayList<String>();

    public static Object getGroup(String name) {
        return ACLS.get(name);
    }

    public static Object addGroup(String name, Group[] allowed, Group[] denied) {
        ACLS.put(name, allowed);
        return allowed;
    }

    public static boolean save() {
        SAVED.add("acls.cnf");
        return true;
    }

    public static String setWriteAclGroup(String node, String acl) {
        if (acl == null) {
            WRITE.remove(node);
        } else {
            WRITE.put(node, acl);
        }
        return acl;
    }

    public static String setAclGroup(String node, String acl) {
        EXECUTE.put(node, acl);
        return acl;
    }

    public static boolean saveWriteAcl(File f) {
        SAVED.add(f.getName());
        return true;
    }

    public static boolean saveReadAcl(File f) {
        SAVED.add(f.getName());
        return true;
    }

    public static boolean saveBrowseAcl(File f) {
        SAVED.add(f.getName());
        return true;
    }

    public static boolean saveAclMap(File f) {
        SAVED.add(f.getName());
        return true;
    }

    public static void reset() {
        ACLS.clear();
        WRITE.clear();
        EXECUTE.clear();
        SAVED.clear();
    }
}
