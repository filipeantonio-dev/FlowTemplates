/* COMPILE-TIME STUB ONLY (see com/wm/data/IData.java). */
package com.wm.app.b2b.server;

import java.io.File;

public class ServerAPI {

    /** Test hook: root "packages" directory used by local unit tests. Not part of the real API. */
    public static File stubPackagesDir = new File("packages");

    public static File getPackageConfigDir(String packageName) {
        return new File(new File(stubPackagesDir, packageName), "config");
    }

    public static void logError(Throwable t) {
        t.printStackTrace();
    }
}
