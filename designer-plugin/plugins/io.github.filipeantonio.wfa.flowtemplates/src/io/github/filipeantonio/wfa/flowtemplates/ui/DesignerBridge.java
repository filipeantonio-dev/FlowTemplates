package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.jface.viewers.AbstractTreeViewer;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.StructuredViewer;
import org.eclipse.swt.widgets.Display;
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
     * After a service was created on the server: refreshes the right-clicked node and selects the new
     * service, retrying for a few seconds while the Navigator reloads its children in the background
     * (each retry expands the path, which forces the children to load; later retries refresh the node
     * again, then the whole package). Call on the UI thread; never blocks it.
     */
    public static void refreshAndReveal(Object node, String pkg, String startFolder, String service) {
        boolean refreshed = refresh(node);
        Display d = Display.getCurrent() != null ? Display.getCurrent() : Display.getDefault();
        int[] attempt = {0};
        Runnable[] step = new Runnable[1];
        step[0] = () -> {
            attempt[0]++;
            Object start = currentStart(node, pkg, startFolder);
            if (reveal(start, startFolder, service)) {
                Activator.info("Selected " + service + " in the Package Navigator (attempt " + attempt[0] + ")");
                return;
            }
            if (attempt[0] == 4) {
                refreshChildren(start);
            } else if (attempt[0] == 8) {
                Object pkgNode = call(start, PACKAGE_NODE);
                refresh(pkgNode != null ? pkgNode : start);
            }
            if (attempt[0] < 14) {
                d.timerExec(500, step[0]);
            } else {
                Activator.warn("Could not select " + service + " in the Navigator (refresh command "
                        + (refreshed ? "ran" : "unavailable") + ")", null);
            }
        };
        d.timerExec(400, step[0]);
    }

    /** The node to start from: the current Navigator selection if it is still the same package/folder. */
    private static Object currentStart(Object original, String pkg, String folder) {
        try {
            StructuredViewer v = viewer();
            if (v != null && v.getSelection() instanceof IStructuredSelection) {
                Object sel = ((IStructuredSelection) v.getSelection()).getFirstElement();
                if (sel != null && sel != original && isNavigatorNode(sel)) {
                    String p = string(sel, PACKAGE_NAME);
                    boolean isFolder = Boolean.TRUE.equals(call(sel, IS_FOLDER));
                    String f = isFolder ? string(sel, FULL_NS_NAME) : "";
                    if (pkg.equals(p) && (folder == null ? "" : folder).equals(f == null ? "" : f)) {
                        return sel;
                    }
                }
            }
        } catch (Throwable t) {
            // keep the original node
        }
        return original;
    }

    /** refreshNode() on the node plus a viewer refresh of its subtree. */
    private static void refreshChildren(Object node) {
        try {
            Method m = node.getClass().getMethod(REFRESH[0]);
            m.invoke(node);
        } catch (Throwable t) {
            // ignore
        }
        StructuredViewer v = viewer();
        if (v != null) {
            try {
                v.refresh(node, true);
            } catch (Throwable t) {
                // ignore
            }
        }
    }

    private static StructuredViewer viewer() {
        IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        IWorkbenchPage page = w == null ? null : w.getActivePage();
        IViewPart view = page == null ? null : page.findView(NAVIGATOR_VIEW_ID);
        Object viewer = view == null ? null : call(view, VIEWER);
        return viewer instanceof StructuredViewer ? (StructuredViewer) viewer : null;
    }

    /**
     * Selects the new service in the Package Navigator, starting from the refreshed node
     * (package or folder) and descending through the remaining folders. Returns false if it
     * could not (yet).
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
            StructuredViewer viewer = viewer();
            Object node = startNode;
            expand(viewer, node);
            if (!rest.isEmpty()) {
                for (String seg : rest.split("\\.")) {
                    node = callWith(node, "getChildFolderByName", seg);
                    if (node == null) {
                        return false;
                    }
                    expand(viewer, node);
                }
            }
            Object svc = callWith(node, "getChildLeafByName", leaf);
            if (svc == null || viewer == null) {
                return false;
            }
            viewer.setSelection(new StructuredSelection(svc), true);
            return !viewer.getSelection().isEmpty();
        } catch (Throwable t) {
            Activator.warn("Could not select the new service in the Navigator", t);
        }
        return false;
    }

    /** Expanding a tree node makes the Navigator load its children. */
    private static void expand(StructuredViewer viewer, Object node) {
        if (viewer instanceof AbstractTreeViewer && node != null) {
            try {
                ((AbstractTreeViewer) viewer).expandToLevel(node, 1);
            } catch (Throwable t) {
                // ignore
            }
        }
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
