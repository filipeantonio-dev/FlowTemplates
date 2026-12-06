package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.io.File;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import io.github.filipeantonio.wfa.flowtemplates.core.ValuesXml;

/**
 * Turns the current selection into a {@link SelectionContext}.
 *
 * <ol>
 * <li>Standard Eclipse resources first (Local Service Development): the selected container must be
 * an IS package directory (contains {@code manifest.v3} and {@code ns/}) or a folder below its
 * {@code ns/}.</li>
 * <li>Otherwise the Designer's own Package Navigator nodes, through {@link DesignerBridge}.</li>
 * </ol>
 * Returns null for anything else (the menu is then hidden/disabled).
 */
public final class SelectionContextResolver {

    private SelectionContextResolver() {
    }

    public static SelectionContext resolveCurrent() {
        IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        if (w == null) {
            return null;
        }
        return resolve(w.getSelectionService().getSelection());
    }

    public static SelectionContext resolve(ISelection selection) {
        if (!(selection instanceof IStructuredSelection) || ((IStructuredSelection) selection).size() != 1) {
            return null;
        }
        return resolveElement(((IStructuredSelection) selection).getFirstElement());
    }

    public static SelectionContext resolveElement(Object element) {
        if (element == null) {
            return null;
        }
        IResource res = Adapters.adapt(element, IResource.class);
        if (res instanceof IContainer) {
            SelectionContext lsd = resolveLocal((IContainer) res);
            if (lsd != null) {
                return lsd;
            }
        }
        SelectionContext ctx = DesignerBridge.resolveRemote(element);
        if (ctx != null && ctx.isLocalDev()) {
            // Designer marks LSD packages on the node; the files live in a workspace project.
            IContainer ns = findLocalNsDir(ctx.getPackageName());
            return ns != null ? ctx.withLocalNsDir(ns) : ctx.asRemote();
        }
        return ctx;
    }

    /** Workspace project (or project folder) holding package {@code pkg}: manifest.v3 + ns/. */
    static IContainer findLocalNsDir(String pkg) {
        org.eclipse.core.resources.IWorkspaceRoot root = org.eclipse.core.resources.ResourcesPlugin.getWorkspace().getRoot();
        for (org.eclipse.core.resources.IProject p : root.getProjects()) {
            if (!p.isOpen()) {
                continue;
            }
            for (IContainer c : new IContainer[] {p, p.getFolder(pkg)}) {
                if (!c.exists()) {
                    continue;
                }
                if ((c == p ? p.getName().equals(pkg) : true)
                        && c.getFile(new org.eclipse.core.runtime.Path("manifest.v3")).exists()
                        && c.getFolder(new org.eclipse.core.runtime.Path("ns")).exists()) {
                    return c.getFolder(new org.eclipse.core.runtime.Path("ns"));
                }
            }
        }
        return null;
    }

    /** LSD: find the enclosing package directory (manifest.v3 + ns/). */
    static SelectionContext resolveLocal(IContainer selected) {
        IContainer pkgDir = null;
        for (IContainer c = selected; c != null && c.getType() != IResource.ROOT; c = c.getParent()) {
            if (c.getFile(new org.eclipse.core.runtime.Path("manifest.v3")).exists()
                    && c.getFolder(new org.eclipse.core.runtime.Path("ns")).exists()) {
                pkgDir = c;
                break;
            }
        }
        if (pkgDir == null) {
            return null;
        }
        IFolder ns = pkgDir.getFolder(new org.eclipse.core.runtime.Path("ns"));
        String folder = "";
        if (!selected.equals(pkgDir) && !selected.equals(ns)) {
            if (!ns.getFullPath().isPrefixOf(selected.getFullPath())) {
                return null; // e.g. code/ or config/: not a namespace folder
            }
            if (isService(selected)) {
                return null;
            }
            folder = String.join(".", selected.getFullPath().makeRelativeTo(ns.getFullPath()).segments());
        }
        String pkgName = pkgDir.getName();
        return new SelectionContext("", pkgName, folder, true, ns, null);
    }

    private static boolean isService(IContainer c) {
        if (c.getLocation() == null) {
            return false;
        }
        File ndf = new File(c.getLocation().toFile(), "node.ndf");
        try {
            return ndf.isFile() && ValuesXml.parse(ndf).value("svc_type") != null;
        } catch (Exception e) {
            return false;
        }
    }
}
