package io.github.filipeantonio.wfa.flowtemplates.prefs;

import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Path;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.jface.viewers.ArrayContentProvider;
import org.eclipse.jface.viewers.ColumnLabelProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.TableViewer;
import org.eclipse.jface.viewers.TableViewerColumn;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminException;
import io.github.filipeantonio.wfa.flowtemplates.core.EmbeddedPackage;
import io.github.filipeantonio.wfa.flowtemplates.core.ErrorMessages;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClient;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.core.NameRules;
import io.github.filipeantonio.wfa.flowtemplates.core.ServerInfo;

/** Window → Preferences → WfaFlowTemplates. */
public class FlowTemplatesPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private final List<IsConnection> profiles = new ArrayList<>();
    private TableViewer viewer;
    private Text customPackages;
    private Text customRoot;

    @Override
    public void init(IWorkbench workbench) {
        setPreferenceStore(Activator.getDefault().getPreferenceStore());
        setDescription("{fa} WfaFlowTemplates - Flow Service templates for webMethods Designer.");
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        profilesGroup(page);
        customGroup(page);
        packageGroup(page);

        profiles.addAll(ConnectionProfiles.load());
        viewer.setInput(profiles);
        return page;
    }

    // ------------------------------------------------------------ profiles

    private void profilesGroup(Composite page) {
        Group g = group(page, "Integration Server connections", 2);
        Label hint = new Label(g, SWT.WRAP);
        hint.setText("The profile whose 'Designer server alias' matches the selected server is used; otherwise the default profile.");
        GridData hd = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        hd.widthHint = 500;
        hint.setLayoutData(hd);

        viewer = new TableViewer(g, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        viewer.getTable().setHeaderVisible(true);
        viewer.getTable().setLinesVisible(true);
        GridData td = new GridData(SWT.FILL, SWT.FILL, true, true);
        td.heightHint = 120;
        viewer.getTable().setLayoutData(td);
        viewer.setContentProvider(ArrayContentProvider.getInstance());
        column("Default", 60, c -> c.isDefault() ? "✓" : "");
        column("Name", 120, IsConnection::getName);
        column("Server alias", 110, IsConnection::getServerAlias);
        column("URL", 200, IsConnection::baseUrl);
        column("User", 100, IsConnection::getUser);
        viewer.addDoubleClickListener(e -> edit());

        Composite buttons = new Composite(g, SWT.NONE);
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        buttons.setLayout(new GridLayout(1, true));
        button(buttons, "Add...", this::add);
        button(buttons, "Edit...", this::edit);
        button(buttons, "Remove", this::remove);
        button(buttons, "Set default", this::setDefault);
        button(buttons, "Test connection", this::test);
    }

    private interface Text1 {
        String get(IsConnection c);
    }

    private void column(String title, int width, Text1 text) {
        TableViewerColumn col = new TableViewerColumn(viewer, SWT.NONE);
        col.getColumn().setText(title);
        col.getColumn().setWidth(width);
        col.setLabelProvider(new ColumnLabelProvider() {
            @Override
            public String getText(Object element) {
                return text.get((IsConnection) element);
            }
        });
    }

    private IsConnection selected() {
        Object o = ((IStructuredSelection) viewer.getSelection()).getFirstElement();
        return o instanceof IsConnection ? (IsConnection) o : null;
    }

    private void add() {
        ProfileDialog d = new ProfileDialog(getShell(), new IsConnection.Builder().isDefault(profiles.isEmpty()).build());
        if (d.open() == ProfileDialog.OK) {
            profiles.add(d.getResult());
            viewer.refresh();
        }
    }

    private void edit() {
        IsConnection c = selected();
        if (c == null) {
            return;
        }
        ProfileDialog d = new ProfileDialog(getShell(), c);
        if (d.open() == ProfileDialog.OK) {
            profiles.set(profiles.indexOf(c), d.getResult());
            viewer.refresh();
        }
    }

    private void remove() {
        IsConnection c = selected();
        if (c != null && profiles.size() > 1) {
            profiles.remove(c);
            if (c.isDefault()) {
                profiles.set(0, profiles.get(0).toBuilder().isDefault(true).build());
            }
            viewer.refresh();
        }
    }

    private void setDefault() {
        IsConnection c = selected();
        if (c == null) {
            return;
        }
        for (int i = 0; i < profiles.size(); i++) {
            IsConnection p = profiles.get(i);
            profiles.set(i, p.toBuilder().isDefault(p.getId().equals(c.getId())).build());
        }
        viewer.refresh();
    }

    private void test() {
        IsConnection c = selected();
        if (c == null) {
            return;
        }
        final Object[] result = new Object[1];
        try {
            new ProgressMonitorDialog(getShell()).run(true, false, monitor -> {
                monitor.beginTask("Connecting to " + c.baseUrl(), IProgressMonitor.UNKNOWN);
                try {
                    result[0] = new AdminApi(new IsClient(c)).getInfo();
                } catch (IsClientException | AdminException e) {
                    result[0] = e;
                }
                monitor.done();
            });
        } catch (InvocationTargetException | InterruptedException e) {
            result[0] = e;
        }
        if (result[0] instanceof ServerInfo) {
            ServerInfo info = (ServerInfo) result[0];
            String compat = AdminApi.compatibilityProblem(info);
            String embedded = embeddedVersion();
            String update = embedded != null && EmbeddedPackage.compare(embedded, info.getPackageVersion()) > 0
                    ? "\n\nThis plugin embeds a newer package (" + embedded + "). Use 'Save package ZIP...' and install it on the server."
                    : "";
            MessageDialog.openInformation(getShell(), "WfaFlowTemplates",
                    "Connected to " + c.describe() + "\n\n" + info + (compat == null ? "" : "\n\n" + compat) + update);
        } else if (result[0] instanceof IsClientException
                && ((IsClientException) result[0]).getKind() == IsClientException.Kind.SSL_UNTRUSTED
                && c.isAllowSelfSigned()) {
            IsClientException e = (IsClientException) result[0];
            if (MessageDialog.openQuestion(getShell(), "WfaFlowTemplates",
                    "The server presents an untrusted certificate.\n\nSHA-256: " + e.getFingerprint()
                            + "\n\nCompare it with the certificate configured on the IS. Trust (pin) this certificate?")) {
                IsConnection pinned = c.toBuilder().pinnedFingerprint(e.getFingerprint()).build();
                profiles.set(profiles.indexOf(c), pinned);
                viewer.refresh();
            }
        } else if (result[0] instanceof IsClientException) {
            MessageDialog.openError(getShell(), "WfaFlowTemplates",
                    ErrorMessages.forTransport((IsClientException) result[0], c.describe()));
        } else if (result[0] instanceof AdminException) {
            MessageDialog.openError(getShell(), "WfaFlowTemplates", ((AdminException) result[0]).getUserMessage());
        } else if (result[0] instanceof Exception) {
            MessageDialog.openError(getShell(), "WfaFlowTemplates", String.valueOf(result[0]));
        }
    }

    // -------------------------------------------------------------- custom

    private void customGroup(Composite page) {
        Group g = group(page, "Custom templates (your own template packages)", 2);
        IPreferenceStore store = getPreferenceStore();
        new Label(g, SWT.NONE).setText("Packages (comma separated):");
        customPackages = new Text(g, SWT.BORDER);
        customPackages.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        customPackages.setText(store.getString(PreferenceConstants.CUSTOM_PACKAGES));
        customPackages.setMessage("e.g. ClientA_Templates, ClientB_Templates");
        new Label(g, SWT.NONE).setText("Root namespace:");
        customRoot = new Text(g, SWT.BORDER);
        customRoot.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        customRoot.setText(store.getString(PreferenceConstants.CUSTOM_ROOT));
        customRoot.addModifyListener(e -> validate());
        customPackages.addModifyListener(e -> validate());
    }

    private void validate() {
        String err = null;
        if (!customPackages.getText().trim().isEmpty()) {
            String root = customRoot.getText().trim().isEmpty() ? PreferenceConstants.DEFAULT_CUSTOM_ROOT
                    : customRoot.getText().trim();
            err = NameRules.validateCustomRoot(root);
            if (err == null) {
                for (String p : customPackages.getText().split(",")) {
                    if (!p.trim().isEmpty() && !NameRules.isValidPackageName(p.trim())) {
                        err = "Invalid package name '" + p.trim() + "'";
                        break;
                    }
                }
            }
        }
        setErrorMessage(err);
        setValid(err == null);
    }

    // ------------------------------------------------------------- package

    private void packageGroup(Composite page) {
        Group g = group(page, "Server package", 3);
        String version = embeddedVersion();
        new Label(g, SWT.NONE).setText("Embedded WfaFlowTemplates package: " + (version == null ? "not available" : version));
        button(g, "Save package ZIP...", this::savePackage).setEnabled(version != null);
        button(g, "Installation instructions...", () -> MessageDialog.openInformation(getShell(), "WfaFlowTemplates",
                ErrorMessages.INSTALL_INSTRUCTIONS));
    }

    static URL embeddedUrl() {
        return FileLocator.find(Activator.getDefault().getBundle(), new Path(EmbeddedPackage.RESOURCE), null);
    }

    static String embeddedVersion() {
        URL url = embeddedUrl();
        if (url == null) {
            return null;
        }
        try (InputStream in = url.openStream()) {
            return EmbeddedPackage.version(in);
        } catch (Exception e) {
            Activator.warn("Could not read embedded package", e);
            return null;
        }
    }

    private void savePackage() {
        saveEmbeddedPackage(getShell());
    }

    /** Lets the user save the embedded WfaFlowTemplates.zip (for Install Inbound Releases). */
    public static void saveEmbeddedPackage(org.eclipse.swt.widgets.Shell shell) {
        if (embeddedUrl() == null) {
            MessageDialog.openError(shell, "WfaFlowTemplates", "This plugin build has no embedded package. Download it from GitHub Releases.");
            return;
        }
        FileDialog fd = new FileDialog(shell, SWT.SAVE);
        fd.setFileName("WfaFlowTemplates.zip");
        fd.setFilterExtensions(new String[] {"*.zip"});
        fd.setOverwrite(true);
        String path = fd.open();
        URL url = embeddedUrl();
        if (path == null || url == null) {
            return;
        }
        try (InputStream in = url.openStream()) {
            Files.copy(in, Paths.get(path), StandardCopyOption.REPLACE_EXISTING);
            MessageDialog.openInformation(shell, "WfaFlowTemplates", "Saved " + path + "\n\n" + ErrorMessages.INSTALL_INSTRUCTIONS);
        } catch (Exception e) {
            MessageDialog.openError(shell, "WfaFlowTemplates", "Could not save the package: " + e);
        }
    }

    // ---------------------------------------------------------------- save

    @Override
    public boolean performOk() {
        ConnectionProfiles.save(profiles);
        IPreferenceStore store = getPreferenceStore();
        store.setValue(PreferenceConstants.CUSTOM_PACKAGES, customPackages.getText().trim());
        store.setValue(PreferenceConstants.CUSTOM_ROOT, customRoot.getText().trim().isEmpty()
                ? PreferenceConstants.DEFAULT_CUSTOM_ROOT : customRoot.getText().trim());
        Activator.getDefault().getCache().clear();
        return true;
    }

    @Override
    protected void performDefaults() {
        customPackages.setText("");
        customRoot.setText(PreferenceConstants.DEFAULT_CUSTOM_ROOT);
        super.performDefaults();
    }

    // ------------------------------------------------------------- widgets

    private static Group group(Composite parent, String text, int columns) {
        Group g = new Group(parent, SWT.NONE);
        g.setText(text);
        g.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
        g.setLayout(new GridLayout(columns, false));
        return g;
    }

    private static Button button(Composite parent, String text, Runnable action) {
        Button b = new Button(parent, SWT.PUSH);
        b.setText(text);
        b.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        b.addListener(SWT.Selection, e -> action.run());
        return b;
    }
}
