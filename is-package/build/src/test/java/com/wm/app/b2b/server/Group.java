package com.wm.app.b2b.server;

import java.util.LinkedHashSet;
import java.util.Set;

/** TEST DOUBLE ONLY: mirrors the members of com.wm.app.b2b.server.Group/UGClass used by Governance. */
public class Group {

    public final Set<String> members = new LinkedHashSet<String>();
    private final String name;

    public Group(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public synchronized String add(String user) {
        members.add(user);
        return user;
    }

    public boolean hasMember(String user) {
        return members.contains(user);
    }
}
