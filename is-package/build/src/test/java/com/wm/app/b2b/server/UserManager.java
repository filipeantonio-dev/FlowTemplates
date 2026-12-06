package com.wm.app.b2b.server;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * TEST DOUBLE ONLY: in-memory stand-in for the IS UserManager, using the candidate method
 * names that Governance looks up by reflection. Lets unit tests exercise the governance flow.
 */
public class UserManager {

    public static final Map<String, Group> GROUPS = new HashMap<String, Group>();
    public static final Set<String> USERS = new LinkedHashSet<String>();

    public static class Group {
        public final Set<String> members = new LinkedHashSet<String>();

        public void addMember(String user) {
            members.add(user);
        }

        public boolean containsUser(String user) {
            return members.contains(user);
        }
    }

    public static Group getGroup(String name) {
        return GROUPS.get(name);
    }

    public static Group addGroup(String name) {
        Group g = new Group();
        GROUPS.put(name, g);
        return g;
    }

    public static Object getUser(String name) {
        return USERS.contains(name) ? name : null;
    }

    public static void reset() {
        GROUPS.clear();
        USERS.clear();
    }
}
