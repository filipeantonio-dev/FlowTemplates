package wfa.flowtemplates.core;

import java.io.File;
import java.lang.reflect.Method;

import com.wm.app.b2b.server.ServerAPI;
import com.wm.app.b2b.server.Service;
import com.wm.data.IData;

/**
 * Access to the running Integration Server: file locations, logging, invocation
 * of built-in services and best-effort environment detection.
 *
 * Only documented public API is referenced at compile time (ServerAPI, Service).
 * Anything else is looked up by reflection and degrades to a safe default.
 */
public final class ServerEnv {

    public static final String PACKAGE_NAME = "WfaFlowTemplates";
    public static final String LOG_FUNCTION = "WfaFlowTemplates";

    private ServerEnv() {
    }

    /** The IS "packages" directory (e.g. IntegrationServer/instances/default/packages). */
    public static File packagesDir() {
        try {
            File cfg = ServerAPI.getPackageConfigDir(PACKAGE_NAME);
            if (cfg != null && cfg.getParentFile() != null && cfg.getParentFile().getParentFile() != null) {
                return cfg.getParentFile().getParentFile();
            }
        } catch (Throwable t) {
            // NoSuchMethodError on an unexpected IS version: fall through
        }
        // The IS process runs with the instance directory as working directory.
        return new File("packages");
    }

    public static File packageDir(String packageName) {
        return new File(packagesDir(), packageName);
    }

    // ---------------------------------------------------------------- logging

    public static void info(String message) {
        log("Info", message);
    }

    public static void warn(String message) {
        log("Warn", message);
    }

    public static void error(String message, Throwable t) {
        log("Error", message + (t == null ? "" : " (" + t + ")"));
        if (t != null) {
            try {
                ServerAPI.logError(t);
            } catch (Throwable ignore) {
                // logging must never break a service
            }
        }
    }

    private static void log(String level, String message) {
        String text = "[" + LOG_FUNCTION + "] " + message;
        try {
            Service.doInvoke("pub.flow", "debugLog",
                    Pipeline.doc("message", text, "function", LOG_FUNCTION, "level", level));
        } catch (Throwable t) {
            System.out.println(level.toUpperCase() + " " + text);
        }
    }

    // ------------------------------------------------------------- invocation

    public static IData invoke(String fullServiceName, IData input) throws Exception {
        int idx = fullServiceName.indexOf(':');
        if (idx <= 0) {
            throw new IllegalArgumentException("Invalid service name: " + fullServiceName);
        }
        return Service.doInvoke(fullServiceName.substring(0, idx), fullServiceName.substring(idx + 1), input);
    }

    // -------------------------------------------------------------- detection

    /** Best-effort IS version string, "unknown" if it cannot be detected. */
    public static String isVersion() {
        String[] candidates = {"com.wm.app.b2b.server.Build"};
        for (String cls : candidates) {
            try {
                Class<?> c = Class.forName(cls);
                for (String m : new String[] {"getVersion", "getBuild"}) {
                    try {
                        Method method = c.getMethod(m);
                        Object v = method.invoke(null);
                        if (v != null) {
                            return v.toString();
                        }
                    } catch (NoSuchMethodException ignore) {
                        // try next
                    }
                }
            } catch (Throwable ignore) {
                // try next
            }
        }
        return "unknown";
    }

    /** Name of the user invoking the current service, "unknown" if not available (e.g. at startup). */
    public static String currentUser() {
        try {
            Class<?> c = Class.forName("com.wm.app.b2b.server.InvokeState");
            Object state = c.getMethod("getCurrentState").invoke(null);
            if (state == null) {
                return "unknown";
            }
            Object user = c.getMethod("getUser").invoke(state);
            if (user == null) {
                return "unknown";
            }
            Object name = user.getClass().getMethod("getName").invoke(user);
            return name == null ? "unknown" : name.toString();
        } catch (Throwable t) {
            return "unknown";
        }
    }
}
