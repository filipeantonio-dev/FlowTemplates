package io.github.filipeantonio.wfa.spike;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.Command;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IConfigurationElement;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IEditorDescriptor;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;
import org.eclipse.ui.handlers.HandlerUtil;
import org.osgi.framework.Bundle;

/**
 * Phase 0 spike: dumps everything the real plugin needs to know about the Designer
 * (part/view IDs, selection classes and getters, IResource adaptation, relevant command,
 * view and editor IDs, Eclipse version) into a dialog and the clipboard.
 *
 * Read-only. Getter calls are limited to cheap-looking names to avoid server round-trips.
 */
public class DiagnoseHandler extends AbstractHandler {

    private static final int MAX_VALUE = 200;
    private static final String[] RISKY = {"child", "content", "load", "fetch", "refresh", "lock", "save", "delete",
            "connect", "open", "stream", "resolve", "find"};
    private static final String[] INTERESTING = {"softwareag", "webmethods", "com.wm", ".wm.", "navigator", "flow",
            "refresh", "package", "service", "lsd", "local"};

    @Override
    public Object execute(ExecutionEvent event) {
        StringBuilder out = new StringBuilder();
        try {
            environment(out);
            part(HandlerUtil.getActivePart(event), out);
            selection(HandlerUtil.getCurrentSelection(event), out);
            registry(out);
        } catch (Throwable t) {
            out.append("\n!! Diagnostic failed: ").append(t).append('\n');
        }
        String report = out.toString();
        Shell shell = HandlerUtil.getActiveShell(event);
        Clipboard cb = new Clipboard(shell.getDisplay());
        try {
            cb.setContents(new Object[] {report}, new Transfer[] {TextTransfer.getInstance()});
        } finally {
            cb.dispose();
        }
        new ReportDialog(shell, report).open();
        return null;
    }

    // ------------------------------------------------------------------ parts

    private static void environment(StringBuilder out) {
        out.append("=== Environment ===\n");
        for (String id : new String[] {"org.eclipse.platform", "org.eclipse.ui.workbench", "org.eclipse.core.runtime",
                "org.eclipse.swt"}) {
            Bundle b = Platform.getBundle(id);
            out.append(id).append(" = ").append(b == null ? "(missing)" : b.getVersion()).append('\n');
        }
        out.append("java.version = ").append(System.getProperty("java.version")).append('\n');
        out.append("eclipse.product = ").append(System.getProperty("eclipse.product")).append('\n');
        int sag = 0;
        Bundle self = Platform.getBundle("io.github.filipeantonio.wfa.spike.diagnostics");
        if (self != null && self.getBundleContext() != null) {
            for (Bundle b : self.getBundleContext().getBundles()) {
                String n = b.getSymbolicName();
                if (n != null && (n.startsWith("com.softwareag") || n.startsWith("com.wm") || n.startsWith("com.ibm"))) {
                    sag++;
                }
            }
        }
        out.append("vendor bundles (com.softwareag/com.wm/com.ibm) = ").append(sag).append("\n\n");
    }

    private static void part(IWorkbenchPart part, StringBuilder out) {
        out.append("=== Active part ===\n");
        if (part == null) {
            out.append("(none)\n\n");
            return;
        }
        out.append("id = ").append(part.getSite().getId()).append('\n');
        out.append("class = ").append(part.getClass().getName()).append('\n');
        out.append("title = ").append(part.getTitle()).append("\n\n");
    }

    private static void selection(ISelection sel, StringBuilder out) {
        out.append("=== Selection ===\n");
        if (!(sel instanceof IStructuredSelection) || sel.isEmpty()) {
            out.append(sel == null ? "(null)" : sel.getClass().getName() + " (not structured or empty)").append("\n\n");
            return;
        }
        Object[] elements = ((IStructuredSelection) sel).toArray();
        out.append("size = ").append(elements.length).append('\n');
        for (int i = 0; i < Math.min(3, elements.length); i++) {
            element(elements[i], i, out);
        }
    }

    private static void element(Object e, int index, StringBuilder out) {
        out.append("\n--- element ").append(index).append(" ---\n");
        out.append("toString = ").append(trim(String.valueOf(e))).append('\n');
        out.append("hierarchy =");
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
            out.append(' ').append(c.getName());
        }
        out.append('\n');
        List<String> ifaces = new ArrayList<>();
        for (Class<?> c = e.getClass(); c != null; c = c.getSuperclass()) {
            for (Class<?> i : c.getInterfaces()) {
                ifaces.add(i.getName());
            }
        }
        out.append("interfaces = ").append(ifaces).append('\n');

        Object res = null;
        if (e instanceof IAdaptable) {
            res = ((IAdaptable) e).getAdapter(IResource.class);
        }
        if (res == null) {
            res = Platform.getAdapterManager().getAdapter(e, IResource.class);
        }
        out.append("adapts to IResource = ").append(res == null ? "no" : res.getClass().getName() + " " + ((IResource) res).getFullPath()).append('\n');
        if (res != null) {
            IResource r = (IResource) res;
            out.append("  project = ").append(r.getProject() == null ? "-" : r.getProject().getName()).append('\n');
            out.append("  location = ").append(r.getLocation()).append('\n');
        }

        out.append("getters:\n");
        Method[] methods = e.getClass().getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::getName));
        for (Method m : methods) {
            String n = m.getName();
            if (m.getParameterCount() != 0 || Modifier.isStatic(m.getModifiers()) || m.getReturnType() == void.class
                    || m.getDeclaringClass() == Object.class || !(n.startsWith("get") || n.startsWith("is") || n.startsWith("has"))
                    || isRisky(n)) {
                continue;
            }
            String value;
            try {
                Object v = m.invoke(e);
                value = v == null ? "null" : trim(v.getClass().getSimpleName() + ": " + v);
            } catch (Throwable t) {
                value = "!! " + (t.getCause() != null ? t.getCause() : t);
            }
            out.append("  ").append(m.getReturnType().getSimpleName()).append(' ').append(n).append("() = ")
                    .append(value).append('\n');
        }
        out.append("other public methods (not called):\n");
        for (Method m : methods) {
            if (m.getDeclaringClass() == Object.class || (m.getParameterCount() == 0 && !isRisky(m.getName())
                    && (m.getName().startsWith("get") || m.getName().startsWith("is") || m.getName().startsWith("has")))) {
                continue;
            }
            out.append("  ").append(m.getReturnType().getSimpleName()).append(' ').append(m.getName())
                    .append(Arrays.toString(Arrays.stream(m.getParameterTypes()).map(Class::getSimpleName).toArray()))
                    .append('\n');
        }
    }

    private static void registry(StringBuilder out) {
        out.append("\n=== Commands (filtered) ===\n");
        ICommandService cs = PlatformUI.getWorkbench().getService(ICommandService.class);
        List<String> ids = new ArrayList<>();
        for (Command c : cs.getDefinedCommands()) {
            if (interesting(c.getId())) {
                ids.add(c.getId());
            }
        }
        ids.sort(null);
        ids.forEach(id -> out.append(id).append('\n'));

        out.append("\n=== Views (filtered) ===\n");
        for (IConfigurationElement el : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.views")) {
            String id = el.getAttribute("id");
            if (id != null && interesting(id)) {
                out.append(id).append("  [").append(el.getAttribute("class")).append("]\n");
            }
        }

        out.append("\n=== Editors (filtered) ===\n");
        for (IConfigurationElement el : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.editors")) {
            String id = el.getAttribute("id");
            if (id != null && interesting(id)) {
                out.append(id).append("  [").append(el.getAttribute("class")).append("]\n");
            }
        }
        IEditorDescriptor def = PlatformUI.getWorkbench().getEditorRegistry().getDefaultEditor("flow.xml");
        out.append("default editor for flow.xml = ").append(def == null ? "-" : def.getId()).append('\n');

        out.append("\n=== Popup menu contributions (filtered) ===\n");
        for (IConfigurationElement el : Platform.getExtensionRegistry().getConfigurationElementsFor("org.eclipse.ui.menus")) {
            String uri = el.getAttribute("locationURI");
            if (uri != null && uri.startsWith("popup:") && interesting(uri)) {
                out.append(uri).append('\n');
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private static boolean isRisky(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        for (String r : RISKY) {
            if (n.contains(r)) {
                return true;
            }
        }
        return false;
    }

    private static boolean interesting(String id) {
        String n = id.toLowerCase(Locale.ROOT);
        for (String s : INTERESTING) {
            if (n.contains(s)) {
                return true;
            }
        }
        return false;
    }

    private static String trim(String s) {
        String one = s.replace('\n', ' ').replace('\r', ' ');
        return one.length() > MAX_VALUE ? one.substring(0, MAX_VALUE) + "..." : one;
    }

    /** Resizable read-only text dialog. */
    private static final class ReportDialog extends Dialog {
        private final String report;

        ReportDialog(Shell parent, String report) {
            super(parent);
            this.report = report;
            setShellStyle(getShellStyle() | SWT.RESIZE | SWT.MAX);
        }

        @Override
        protected void configureShell(Shell shell) {
            super.configureShell(shell);
            shell.setText("WfaFlowTemplates diagnostics (copied to clipboard)");
        }

        @Override
        protected Control createDialogArea(Composite parent) {
            Composite c = (Composite) super.createDialogArea(parent);
            Text t = new Text(c, SWT.MULTI | SWT.READ_ONLY | SWT.BORDER | SWT.V_SCROLL | SWT.H_SCROLL);
            t.setText(report);
            GridData gd = new GridData(SWT.FILL, SWT.FILL, true, true);
            gd.widthHint = 900;
            gd.heightHint = 600;
            t.setLayoutData(gd);
            return c;
        }

        @Override
        protected void createButtonsForButtonBar(Composite parent) {
            createButton(parent, IDialogConstants.OK_ID, IDialogConstants.CLOSE_LABEL, true);
        }
    }
}
