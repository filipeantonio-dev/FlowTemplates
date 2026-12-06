package io.github.filipeantonio.wfa.flowtemplates.ui;

import org.eclipse.core.resources.IContainer;

/**
 * Where a new service would be created: resolved from the Package Navigator selection.
 *
 * @param serverAlias Designer server alias (remote mode), may be empty
 * @param packageName IS package name
 * @param folderPath  folder full name (e.g. "orders.process"), empty when a package is selected
 * @param localDev    true in Local Service Development mode
 * @param nsDir       LSD only: the package's ns folder in the workspace
 * @param node        remote only: the Designer navigator node (for refresh), may be null
 */
public final class SelectionContext {

    private final String serverAlias;
    private final String packageName;
    private final String folderPath;
    private final boolean localDev;
    private final IContainer nsDir;
    private final Object node;

    public SelectionContext(String serverAlias, String packageName, String folderPath, boolean localDev,
            IContainer nsDir, Object node) {
        this.serverAlias = serverAlias == null ? "" : serverAlias;
        this.packageName = packageName;
        this.folderPath = folderPath == null ? "" : folderPath;
        this.localDev = localDev;
        this.nsDir = nsDir;
        this.node = node;
    }

    public String getServerAlias() { return serverAlias; }
    public String getPackageName() { return packageName; }
    public String getFolderPath() { return folderPath; }
    public boolean isLocalDev() { return localDev; }
    public IContainer getNsDir() { return nsDir; }
    public Object getNode() { return node; }

    /** Same context in Local Service Development mode, writing to the given ns folder. */
    public SelectionContext withLocalNsDir(IContainer ns) {
        return new SelectionContext(serverAlias, packageName, folderPath, true, ns, node);
    }

    /** Same context in remote mode (LSD project not found in the workspace). */
    public SelectionContext asRemote() {
        return new SelectionContext(serverAlias, packageName, folderPath, false, null, node);
    }

    /** WfaFlowTemplates itself and vendor (Wm*) packages never receive new services. */
    public boolean isBlockedTarget() {
        return packageName == null || packageName.isEmpty() || packageName.startsWith("Wm")
                || "WfaFlowTemplates".equals(packageName);
    }

    @Override
    public String toString() {
        return (localDev ? "LSD " : "IS " + serverAlias + " ") + packageName + (folderPath.isEmpty() ? "" : "/" + folderPath);
    }
}
