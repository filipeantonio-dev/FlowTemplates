package io.github.filipeantonio.wfa.flowtemplates.ui;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.ui.ISelectionListener;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IWindowListener;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.prefs.Settings;

/**
 * Started with the workbench (org.eclipse.ui.startup). When the user selects a package or folder in
 * the Package Navigator it pre-loads the templates of that server in the background, so the
 * "Flow Templates" menu is already filled when it is opened.
 *
 * On the first selection after installing the plug-in (no template package yet) it offers the
 * setup wizard once.
 */
public class Prefetcher implements IStartup {

    private static final ISelectionListener LISTENER = new ISelectionListener() {
        @Override
        public void selectionChanged(IWorkbenchPart part, ISelection selection) {
            try {
                onSelection(selection);
            } catch (Throwable t) {
                Activator.warn("Flow Templates pre-load failed", t);
            }
        }
    };

    @Override
    public void earlyStartup() {
        PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
            for (IWorkbenchWindow w : PlatformUI.getWorkbench().getWorkbenchWindows()) {
                hook(w);
            }
            PlatformUI.getWorkbench().addWindowListener(new IWindowListener() {
                @Override
                public void windowOpened(IWorkbenchWindow window) {
                    hook(window);
                }

                @Override
                public void windowActivated(IWorkbenchWindow window) {
                }

                @Override
                public void windowDeactivated(IWorkbenchWindow window) {
                }

                @Override
                public void windowClosed(IWorkbenchWindow window) {
                }
            });
        });
    }

    private static void hook(IWorkbenchWindow w) {
        w.getSelectionService().addPostSelectionListener(DesignerBridge.NAVIGATOR_VIEW_ID, LISTENER);
        w.getSelectionService().addPostSelectionListener("org.eclipse.ui.navigator.ProjectExplorer", LISTENER);
    }

    static void onSelection(ISelection selection) {
        SelectionContext ctx = SelectionContextResolver.resolve(selection);
        if (ctx == null || ctx.isBlockedTarget()) {
            return;
        }
        IsInvoker inv = Connections.forContext(ctx);
        if (Settings.isConfigured()) {
            TemplateLoader.get(inv, 0);
        } else if (!Settings.setupOffered()) {
            Settings.markSetupOffered();
            Ui.async(() -> {
                if (MessageDialog.openQuestion(Ui.shell(), Ui.TITLE, "Flow Templates is installed but not configured yet.\n\n"
                        + "Choose (or create) the package that holds your Flow Service templates now?\n\n"
                        + "You can do it later in Window > Preferences > Flow Templates.")) {
                    Ui.openPreferences();
                }
            });
        }
    }
}
