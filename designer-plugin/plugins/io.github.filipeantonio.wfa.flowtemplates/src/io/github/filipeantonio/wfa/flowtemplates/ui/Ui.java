package io.github.filipeantonio.wfa.flowtemplates.ui;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminException;
import io.github.filipeantonio.wfa.flowtemplates.core.ErrorMessages;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClient;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.prefs.ConnectionProfiles;
import io.github.filipeantonio.wfa.flowtemplates.prefs.PreferenceConstants;

/** UI helpers. All methods must be called on the UI thread unless stated otherwise. */
public final class Ui {

    public static final String TITLE = "Flow Templates";

    private Ui() {
    }

    public static Shell shell() {
        IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
        return w != null ? w.getShell() : Display.getDefault().getActiveShell();
    }

    /** Runs on the UI thread asynchronously (safe from any thread). */
    public static void async(Runnable r) {
        Display d = Display.getDefault();
        if (!d.isDisposed()) {
            d.asyncExec(r);
        }
    }

    public static void openPreferences() {
        PreferencesUtil.createPreferenceDialogOn(shell(), PreferenceConstants.PAGE_ID,
                new String[] {PreferenceConstants.PAGE_ID}, null).open();
    }

    /** Version/API mismatch between plugin and server package. */
    public static final class IncompatibleServerException extends Exception {
        private static final long serialVersionUID = 1L;

        public IncompatibleServerException(String message) {
            super(message);
        }
    }

    /**
     * Shows an error with the relevant follow-up actions: open preferences, installation
     * instructions, or pin an untrusted self-signed certificate.
     */
    public static void showError(Exception e, IsInvoker inv) {
        IsConnection conn = inv instanceof IsClient ? ((IsClient) inv).getConnection() : null;
        String server = inv == null ? "the Integration Server" : inv.describe();
        if (e instanceof IsClientException) {
            IsClientException ce = (IsClientException) e;
            String text = ErrorMessages.forTransport(ce, server);
            switch (ce.getKind()) {
                case SSL_UNTRUSTED:
                    if (conn != null && conn.isAllowSelfSigned()) {
                        if (MessageDialog.openQuestion(shell(), TITLE, text
                                + "\n\nCompare this fingerprint with the IS certificate. Trust (pin) it for this profile?")) {
                            ConnectionProfiles.update(conn.toBuilder().pinnedFingerprint(ce.getFingerprint()).build());
                            Activator.getDefault().getCache().clear();
                            MessageDialog.openInformation(shell(), TITLE, "Certificate pinned. Open the menu again.");
                        }
                    } else {
                        choice(text + "\n\nTo use a self-signed certificate, enable it in the connection profile.", false, inv);
                    }
                    return;
                case PACKAGE_NOT_INSTALLED:
                    choice(text + "\n\n" + ErrorMessages.INSTALL_INSTRUCTIONS, true, inv);
                    return;
                default:
                    choice(text, false, inv);
                    return;
            }
        }
        if (e instanceof AdminException) {
            MessageDialog.openError(shell(), TITLE, ((AdminException) e).getUserMessage());
            return;
        }
        if (e instanceof IncompatibleServerException) {
            choice(e.getMessage(), true, inv);
            return;
        }
        Activator.error("Unexpected error", e);
        MessageDialog.openError(shell(), TITLE, "Unexpected error: " + e);
    }

    /**
     * Error dialog with "Open Preferences" and, when the package is missing/outdated, "Set up...".
     */
    private static void choice(String text, boolean install, IsInvoker inv) {
        String[] buttons = {"Open Preferences", "Close"};
        MessageDialog d = new MessageDialog(shell(), TITLE, null, text, MessageDialog.ERROR, buttons, 1);
        if (d.open() == 0) {
            openPreferences();
        }
    }
}
