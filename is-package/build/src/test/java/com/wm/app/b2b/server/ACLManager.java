package com.wm.app.b2b.server;

import java.util.HashMap;
import java.util.Map;

/** TEST DOUBLE ONLY: in-memory stand-in for the IS ACLManager (see UserManager). */
public class ACLManager {

    public static final Map<String, String[]> ACLS = new HashMap<String, String[]>();
    public static final Map<String, String> WRITE = new HashMap<String, String>();
    public static final Map<String, String> EXECUTE = new HashMap<String, String>();

    public static Object getAclGroup(String name) {
        return ACLS.get(name);
    }

    public static void addAclGroup(String name, String[] allowed, String[] denied) {
        ACLS.put(name, allowed);
    }

    public static void setWriteAclGroup(String node, String acl) {
        if (acl == null) {
            WRITE.remove(node);
        } else {
            WRITE.put(node, acl);
        }
    }

    public static void setAclGroup(String node, String acl) {
        EXECUTE.put(node, acl);
    }

    public static void reset() {
        ACLS.clear();
        WRITE.clear();
        EXECUTE.clear();
    }
}
