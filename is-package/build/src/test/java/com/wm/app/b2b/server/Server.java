package com.wm.app.b2b.server;

import java.io.File;

/** TEST DOUBLE ONLY: provides getConfDir() like com.wm.app.b2b.server.Server. */
public class Server {

    public static File confDir = new File("config");

    public static File getConfDir() {
        return confDir;
    }
}
