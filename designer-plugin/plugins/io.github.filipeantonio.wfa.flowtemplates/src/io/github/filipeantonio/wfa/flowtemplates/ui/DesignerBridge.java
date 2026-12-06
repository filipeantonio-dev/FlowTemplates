package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;

import io.github.filipeantonio.wfa.flowtemplates.Activator;

/**
 * Everything that depends on the Designer's internal classes, accessed ONLY by reflection.
 * Every method degrades gracefully: it returns null/false instead of throwing.
 *
 * The candidate getter names below are best guesses until the Phase 0 spike (items 2 and 3)
 * records the real ones from the diagnostics plug-in; update them here only.
 */
public final class DesignerBridge {

    /** Getters that may return the IS package name, or a package object with getName(). */
    static final String[] PACKAGE_GETTERS = {"getPackageName", "getPkgName", "getPackage", "getISPackage"};
    /** Getters that may return the full namespace name of a node (folder "a.b" or service "a.b:c"). */
    static final String[] NSNAME_GETTERS = {"getNSName", "getNsName", "getFullName", "getNodeName", "getNamespaceName"};
    /** Getters that may return the server alias, or a server/connection object with getName()/getAlias(). */
    static final String[] SERVER_GETTERS = {"getServerAlias", "getServerName", "getAlias", "getServer",
            "getConnection", "getISConnection"};
    static final String[] NAME_GETTERS = {"getName", "getAlias", "getDisplayName", "getLabel"};
    static final String[] PARENT_GETTERS = {"getParent", "getParentNode", "getParentElement"};

    /** Command used to refresh the selected server/package in the Navigator. */
    static final String[] REFRESH_COMMANDS = {"org.eclipse.ui.file.refresh"};

    private static final AtomicBoolean LOGGED = new AtomicBoolean();

    private DesignerBridge() {
    }

    // ------------------------------------------------------------ selection

    /**
     * Tries to resolve a Package Navigator node (remote IS mode) into a {@link SelectionContext}.
     * Returns null when the element does not look like an IS package or folder.
     */
    public static SelectionContext resolveRemote(Object element) {
        try {
            if (element == null || !looksLikeIsNode(element)) {
                return null;
            }
            String kind = kindOf(element);
            if ("service".equals(kind)) {
                return null; // menu is only offered on packages and folders
            }
            String pkg = packageName(element);
            if (pkg == null || pkg.isEmpty()) {
                return null;
            }
            String folder = "";
            if (!"package".equals(kind)) {
                String ns = string(element, NSNAME_GETTERS);
                if (ns == null || ns.isEmpty() || ns.equals(pkg)) {
                    return null;
                }
                if (ns.indexOf(':') >= 0) {
                    return null; // a service
                }
                folder = ns;
            }
            String server = serverAlias(element);
            logOnce(element, pkg, folder, server);
            return new SelectionContext(server, pkg, folder, false, null);
        } catch (Throwable t) {
            Activator.warn("Could not resolve the selected Designer node " + element.getClass().getName(), t);
            return null;
        }
    }

    static boolean looksLikeIsNode(Object e) {
        String cls = e.getClass().getName().toLowerCase(Locale.ROOT);
        return (cls.startsWith("com.wm.") || cls.startsWith("com.softwareag.") || cls.startsWith("com.ibm."))
                && (cls.contains("package") || cls.contains("folder") || cls.contains("interface") || cls.contains("node")
                        || cls.contains("ns"));
    }

    /** "package", "folder", "service" or "unknown", from the class name. */
    static String kindOf(Object e) {
        String simple = e.getClass().getSimpleName().toLowerCase(Locale.ROOT);
        if (simple.contains("service") || simple.contains("flow")) {
            return "service";
        }
        if (simple.contains("package") || simple.contains("pkg")) {
            return "package";
        }
        if (simple.contains("folder") || simple.contains("interface")) {
            return "folder";
        }
        return "unknown";
    }

    static String packageName(Object element) {
        Object current = element;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if ("package".equals(kindOf(current))) {
                String n = string(current, NAME_GETTERS);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
            Object p = call(current, PACKAGE_GETTERS);
            if (p instanceof String && !((String) p).isEmpty()) {
                return (String) p;
            }
            if (p != null && !(p instanceof String)) {
                String n = string(p, NAME_GETTERS);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
            current = call(current, PARENT_GETTERS);
        }
        return null;
    }

    static String serverAlias(Object element) {
        Object current = element;
        for (int depth = 0; current != null && depth < 15; depth++) {
            Object s = call(current, SERVER_GETTERS);
            if (s instanceof String && !((String) s).isEmpty()) {
                return (String) s;
            }
            if (s != null && !(s instanceof String)) {
                String n = string(s, NAME_GETTERS);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
            if (current.getClass().getSimpleName().toLowerCase(Locale.ROOT).contains("server")) {
                String n = string(current, NAME_GETTERS);
                if (n != null && !n.isEmpty()) {
                    return n;
                }
            }
            current = call(current, PARENT_GETTERS);
        }
        return "";
    }

    // ------------------------------------------------------- refresh / open

    /** Asks the Designer to refresh the current selection. Returns false if it could not. */
    public static boolean refreshNavigator() {
        try {
            IHandlerService hs = PlatformUI.getWorkbench().getService(IHandlerService.class);
            if (hs == null) {
                return false;
            }
            for (String id : REFRESH_COMMANDS) {
                try {
                    hs.executeCommand(id, null);
                    return true;
                } catch (Exception e) {
                    // not handled in this context: try next
                }
            }
        } catch (Throwable t) {
            Activator.warn("Navigator refresh failed", t);
        }
        return false;
    }

    /**
     * Opens a service in the Designer editor. Not available until the spike (item 3) identifies the
     * Designer API/command; the caller shows a "open it from the Navigator" message instead.
     */
    public static boolean openService(String serverAlias, String serviceName) {
        return false;
    }

    // ------------------------------------------------------------- helpers

    /** Calls the first existing public no-arg getter among {@code names}; null if none or on error. */
    static Object call(Object target, String[] names) {
        if (target == null) {
            return null;
        }
        for (String n : names) {
            try {
                Method m = target.getClass().getMethod(n);
                if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() == void.class) {
                    continue;
                }
                return m.invoke(target);
            } catch (NoSuchMethodException e) {
                // next candidate
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    static String string(Object target, String[] names) {
        Object v = call(target, names);
        return v == null ? null : v.toString().trim();
    }

    private static void logOnce(Object e, String pkg, String folder, String server) {
        if (LOGGED.compareAndSet(false, true)) {
            Activator.info("Designer node " + e.getClass().getName() + " resolved to package=" + pkg + ", folder=" + folder
                    + ", server=" + server);
        }
    }
}
