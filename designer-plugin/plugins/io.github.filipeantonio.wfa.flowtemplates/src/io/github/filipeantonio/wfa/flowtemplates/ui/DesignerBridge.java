package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.StructuredViewer;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;

import io.github.filipeantonio.wfa.flowtemplates.Activator;

/**
 * Everything that depends on the Designer's internal classes, accessed ONLY by reflection.
 * Every method degrades gracefully: it returns null/false instead of throwing.
 *
 * Names below come from the diagnostics plug-in on Designer 12.1 (Eclipse 4.39):
 * Package Navigator view {@code com.webmethods.sdev.ui.navigator.PackageNavigator}; nodes
 * {@code com.webmethods.sdev.ui.navigator.model.ISPackageNode} / {@code ISFolderNode} with
 * {@code isPackageNode()}, {@code isFolderNode()}, {@code isService()}, {@code getPackageName()},
 * {@code getFullNSName()}, {@code getServerName()}, {@code isLocalDevPackage()},
 * {@code refreshNode()}, {@code getChildFolderByName(String)}, {@code getChildLeafByName(String)},
 * {@code getPackageNode()}. Verify on 10.15 (spike items 2 and 3).
 */
public final class DesignerBridge {

    public static final String NAVIGATOR_VIEW_ID = "com.webmethods.sdev.ui.navigator.PackageNavigator";

    static final String[] PACKAGE_NAME = {"getPackageName"};
    static final String[] FULL_NS_NAME = {"getFullNSName", "getFullnameForNode"};
    static final String[] SERVER_NAME = {"getServerName"};
    static final String[] IS_PACKAGE = {"isPackageNode"};
    static final String[] IS_FOLDER = {"isFolderNode"};
    static final String[] IS_SERVICE = {"isService"};
    static final String[] IS_LOCAL_DEV = {"isLocalDevPackage"};
    static final String[] PACKAGE_NODE = {"getPackageNode"};
    static final String[] REFRESH = {"refreshNode"};
    static final String[] VIEWER = {"getCommonViewer", "getTreeViewer", "getViewer"};

    private static final AtomicBoolean LOGGED = new AtomicBoolean();

    private DesignerBridge() {
    }

    // ------------------------------------------------------------ selection

    /**
     * Resolves a Package Navigator node into a {@link SelectionContext}, or null if the element is
     * not an IS package or folder.
     */
    public static SelectionContext resolveRemote(Object element) {
        try {
            if (element == null || !isNavigatorNode(element)) {
                return null;
            }
            if (Boolean.TRUE.equals(call(element, IS_SERVICE))) {
                return null;
            }
            boolean isPackage = Boolean.TRUE.equals(call(element, IS_PACKAGE));
            boolean isFolder = Boolean.TRUE.equals(call(element, IS_FOLDER));
            if (!isPackage && !isFolder) {
                return null;
            }
            String pkg = string(element, PACKAGE_NAME);
            if (pkg == null || pkg.isEmpty()) {
                return null;
            }
            String folder = isFolder ? string(element, FULL_NS_NAME) : "";
            if (isFolder && (folder == null || folder.isEmpty() || folder.indexOf(':') >= 0)) {
                return null;
            }
            String server = string(element, SERVER_NAME);
            Object pkgNode = isPackage ? element : call(element, PACKAGE_NODE);
            boolean localDev = Boolean.TRUE.equals(call(pkgNode, IS_LOCAL_DEV));
            logOnce(element, pkg, folder, server, localDev);
            return new SelectionContext(server, pkg, folder, localDev, null, element);
        } catch (Throwable t) {
            Activator.warn("Could not resolve the selected Designer node " + element.getClass().getName(), t);
            return null;
        }
    }

    /** Designer navigator nodes expose isPackageNode()/isFolderNode(); vendor package prefixes vary by version. */
    static boolean isNavigatorNode(Object e) {
        String cls = e.getClass().getName();
        boolean vendor = cls.startsWith("com.webmethods.") || cls.startsWith("com.wm.") || cls.startsWith("com.softwareag.")
                || cls.startsWith("com.ibm.");
        return vendor && hasMethod(e, IS_PACKAGE[0]) && hasMethod(e, IS_FOLDER[0]);
    }

    // ------------------------------------------------------- refresh / show

    /** Navigator "Refresh" (F5) command; reloads the children of the selected node. Confirmed on 12.1. */
    static final String REFRESH_COMMAND = "org.eclipse.ui.file.refresh";

    /**
     * Refreshes the node the user right-clicked (package or folder) so the new service shows up.
     * Uses the Navigator's own Refresh command on that node (the same as F5); falls back to the
     * node's refreshNode(), which updates the node but not always its children. Call on the UI thread.
     */
    public static boolean refresh(Object node) {
        if (node == null) {
            return false;
        }
        try {
            IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            IWorkbenchPage page = w == null ? null : w.getActivePage();
            IViewPart view = page == null ? null : page.findView(NAVIGATOR_VIEW_ID);
            Object viewer = view == null ? null : call(view, VIEWER);
            if (view != null && viewer instanceof StructuredViewer) {
                page.activate(view);
                ((StructuredViewer) viewer).setSelection(new StructuredSelection(node), true);
                IHandlerService hs = view.getSite().getService(IHandlerService.class);
                if (hs != null) {
                    hs.executeCommand(REFRESH_COMMAND, null);
                    return true;
                }
            }
        } catch (Throwable t) {
            Activator.warn("Navigator Refresh command failed; falling back to refreshNode()", t);
        }
        try {
            Method m = node.getClass().getMethod(REFRESH[0]);
            m.invoke(node);
            return true;
        } catch (Throwable t) {
            Activator.warn("Navigator refresh failed", t);
            return false;
        }
    }

    /**
     * Selects the new service in the Package Navigator, starting from the refreshed node
     * (package or folder) and descending through the remaining folders. Returns false if it
     * could not (the user then finds it manually).
     */
    public static boolean reveal(Object startNode, String startFolder, String serviceName) {
        try {
            String folder = serviceName.substring(0, serviceName.indexOf(':'));
            String leaf = serviceName.substring(serviceName.indexOf(':') + 1);
            String rest = startFolder == null || startFolder.isEmpty() ? folder
                    : folder.startsWith(startFolder + ".") ? folder.substring(startFolder.length() + 1)
                    : folder.equals(startFolder) ? "" : null;
            if (rest == null) {
                return false;
            }
            Object node = startNode;
            if (!rest.isEmpty()) {
                for (String seg : rest.split("\\.")) {
                    node = callWith(node, "getChildFolderByName", seg);
                    if (node == null) {
                        return false;
                    }
                }
            }
            Object svc = callWith(node, "getChildLeafByName", leaf);
            if (svc == null) {
                return false;
            }
            IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            IWorkbenchPage page = w == null ? null : w.getActivePage();
            IViewPart view = page == null ? null : page.findView(NAVIGATOR_VIEW_ID);
            Object viewer = view == null ? null : call(view, VIEWER);
            if (viewer instanceof StructuredViewer) {
                ((StructuredViewer) viewer).setSelection(new StructuredSelection(svc), true);
                return true;
            }
        } catch (Throwable t) {
            Activator.warn("Could not select the new service in the Navigator", t);
        }
        return false;
    }

    // ------------------------------------------------------------- helpers

    static boolean hasMethod(Object target, String name) {
        try {
            target.getClass().getMethod(name);
            return true;
        } catch (NoSuchMethodException e) {
            return false;
        }
    }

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
                m.setAccessible(true);
                return m.invoke(target);
            } catch (NoSuchMethodException e) {
                // next candidate
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    static Object callWith(Object target, String name, String arg) {
        if (target == null) {
            return null;
        }
        try {
            return target.getClass().getMethod(name, String.class).invoke(target, arg);
        } catch (Throwable t) {
            return null;
        }
    }

    static String string(Object target, String[] names) {
        Object v = call(target, names);
        return v == null ? null : v.toString().trim();
    }

    private static void logOnce(Object e, String pkg, String folder, String server, boolean lsd) {
        if (LOGGED.compareAndSet(false, true)) {
            Activator.info("Designer node " + e.getClass().getName() + " resolved to package=" + pkg + ", folder=" + folder
                    + ", server=" + server + ", localDev=" + lsd);
        }
    }
}
