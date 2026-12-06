package io.github.filipeantonio.wfa.flowtemplates.prefs;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;

/** Add/edit one IS connection profile. */
public class ProfileDialog extends TitleAreaDialog {

    private final IsConnection initial;
    private IsConnection result;

    private Text name;
    private Text alias;
    private Combo protocol;
    private Text host;
    private Text port;
    private Text user;
    private Text password;
    private Button selfSigned;
    private Text fingerprint;
    private Text connectTimeout;
    private Text readTimeout;
    private Text instantiateTimeout;

    public ProfileDialog(Shell parent, IsConnection initial) {
        super(parent);
        this.initial = initial == null ? new IsConnection.Builder().build() : initial;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    public IsConnection getResult() {
        return result;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("WfaFlowTemplates - Connection profile");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        setTitle("Integration Server connection");
        setMessage("Used to list templates and create services. The password is kept in Eclipse Secure Storage.");
        Composite area = (Composite) super.createDialogArea(parent);
        Composite c = new Composite(area, SWT.NONE);
        c.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        c.setLayout(new GridLayout(2, false));

        name = text(c, "Profile name:", initial.getName());
        alias = text(c, "Designer server alias:", initial.getServerAlias());
        alias.setToolTipText("Name of the server in the Designer Package Navigator. When it matches, this profile is used for that server.");

        label(c, "Protocol:");
        protocol = new Combo(c, SWT.READ_ONLY);
        protocol.setItems(new String[] {"http", "https"});
        protocol.select(initial.isHttps() ? 1 : 0);

        host = text(c, "Host:", initial.getHost());
        port = text(c, "Port:", String.valueOf(initial.getPort()));
        user = text(c, "User:", initial.getUser());
        label(c, "Password:");
        password = new Text(c, SWT.BORDER | SWT.PASSWORD);
        password.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        password.setText(initial.getPassword());

        new Label(c, SWT.NONE);
        selfSigned = new Button(c, SWT.CHECK);
        selfSigned.setText("Allow self-signed HTTPS certificate (pinned by SHA-256 fingerprint)");
        selfSigned.setSelection(initial.isAllowSelfSigned());

        label(c, "Pinned fingerprint:");
        Composite fp = new Composite(c, SWT.NONE);
        fp.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        GridLayout fpl = new GridLayout(2, false);
        fpl.marginWidth = 0;
        fpl.marginHeight = 0;
        fp.setLayout(fpl);
        fingerprint = new Text(fp, SWT.BORDER | SWT.READ_ONLY);
        fingerprint.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        fingerprint.setText(initial.getPinnedFingerprint());
        fingerprint.setToolTipText("Set when you accept the server certificate on first connection.");
        Button clear = new Button(fp, SWT.PUSH);
        clear.setText("Clear");
        clear.addListener(SWT.Selection, e -> fingerprint.setText(""));

        connectTimeout = text(c, "Connect timeout (ms):", String.valueOf(initial.getConnectTimeoutMs()));
        readTimeout = text(c, "Read timeout (ms):", String.valueOf(initial.getReadTimeoutMs()));
        instantiateTimeout = text(c, "Create-service timeout (ms):", String.valueOf(initial.getInstantiateTimeoutMs()));

        for (Text t : new Text[] {name, host, port, user, connectTimeout, readTimeout, instantiateTimeout}) {
            t.addModifyListener(e -> validate());
        }
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        validate();
    }

    private void validate() {
        String err = null;
        if (host.getText().trim().isEmpty()) {
            err = "Host is required";
        } else if (port(port.getText()) <= 0 || port(port.getText()) > 65535) {
            err = "Port must be between 1 and 65535";
        } else if (user.getText().trim().isEmpty()) {
            err = "User is required";
        } else if (port(connectTimeout.getText()) < 500 || port(readTimeout.getText()) < 500
                || port(instantiateTimeout.getText()) < 1000) {
            err = "Timeouts are too small";
        }
        setErrorMessage(err);
        Button ok = getButton(IDialogConstants.OK_ID);
        if (ok != null) {
            ok.setEnabled(err == null);
        }
    }

    @Override
    protected void okPressed() {
        result = initial.toBuilder()
                .name(name.getText().trim())
                .serverAlias(alias.getText().trim())
                .https(protocol.getSelectionIndex() == 1)
                .host(host.getText().trim())
                .port(port(port.getText()))
                .user(user.getText().trim())
                .password(password.getText())
                .allowSelfSigned(selfSigned.getSelection())
                .pinnedFingerprint(fingerprint.getText().trim())
                .connectTimeoutMs(port(connectTimeout.getText()))
                .readTimeoutMs(port(readTimeout.getText()))
                .instantiateTimeoutMs(port(instantiateTimeout.getText()))
                .build();
        super.okPressed();
    }

    private static int port(String s) {
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Text text(Composite c, String label, String value) {
        label(c, label);
        Text t = new Text(c, SWT.BORDER);
        t.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        t.setText(value == null ? "" : value);
        return t;
    }

    private static void label(Composite c, String text) {
        Label l = new Label(c, SWT.NONE);
        l.setText(text);
    }
}
