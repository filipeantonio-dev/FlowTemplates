package com.wm.app.b2b.server;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * TEST DOUBLE ONLY: in-memory stand-in for com.wm.app.b2b.server.UserManager, with the same
 * static method names Governance calls by reflection (confirmed against IS 12.x).
 */
public class UserManager {

    public static final Map<String, Group> GROUPS = new HashMap<String, Group>();
    public static final Set<String> USERS = new LinkedHashSet<String>();
    public static int saves;

    public static Group getGroup(String name) {
        return GROUPS.get(name);
    }

    public static Group addGroup(String name) {
        Group g = new Group(name);
        GROUPS.put(name, g);
        return g;
    }

    /** The real method returns a User; the double returns the name, accepted by Group.add(String). */
    public static String getUser(String name) {
        return USERS.contains(name) ? name : null;
    }

    public static boolean save() {
        saves++;
        return true;
    }

    public static void reset() {
        GROUPS.clear();
        USERS.clear();
        saves = 0;
    }
}
