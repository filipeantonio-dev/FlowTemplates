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
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.prefs.ConnectionProfiles;
import io.github.filipeantonio.wfa.flowtemplates.prefs.PreferenceConstants;

/** UI helpers. All methods must be called on the UI thread unless stated otherwise. */
public final class Ui {

    public static final String TITLE = "WfaFlowTemplates";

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
    public static void showError(Exception e, IsConnection conn) {
        String server = conn == null ? "the Integration Server" : conn.describe();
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
                        choice(text + "\n\nTo use a self-signed certificate, enable it in the connection profile.", false);
                    }
                    return;
                case PACKAGE_NOT_INSTALLED:
                    choice(text + "\n\n" + ErrorMessages.INSTALL_INSTRUCTIONS, true);
                    return;
                default:
                    choice(text, false);
                    return;
            }
        }
        if (e instanceof AdminException) {
            MessageDialog.openError(shell(), TITLE, ((AdminException) e).getUserMessage());
            return;
        }
        if (e instanceof IncompatibleServerException) {
            choice(e.getMessage() + "\n\n" + ErrorMessages.INSTALL_INSTRUCTIONS, true);
            return;
        }
        Activator.error("Unexpected error", e);
        MessageDialog.openError(shell(), TITLE, "Unexpected error: " + e);
    }

    /**
     * Error dialog with "Open Preferences" and, when the package is missing, "Save package ZIP".
     */
    private static void choice(String text, boolean install) {
        String[] buttons = install ? new String[] {"Open Preferences", "Save package ZIP...", "Close"}
                : new String[] {"Open Preferences", "Close"};
        MessageDialog d = new MessageDialog(shell(), TITLE, null, text, MessageDialog.ERROR, buttons, buttons.length - 1);
        int r = d.open();
        if (r == 0) {
            openPreferences();
        } else if (install && r == 1) {
            io.github.filipeantonio.wfa.flowtemplates.prefs.FlowTemplatesPreferencePage.saveEmbeddedPackage(shell());
        }
    }
}
