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

/** Window → Preferences → Flow Templates. */
public class FlowTemplatesPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private final List<IsConnection> profiles = new ArrayList<>();
    private TableViewer viewer;
    private io.github.filipeantonio.wfa.flowtemplates.ui.TemplatesSection templates;
    private String templatesError;
    private String templatesInfo;
    private Button useDesigner;

    @Override
    public void init(IWorkbench workbench) {
        setPreferenceStore(Activator.getDefault().getPreferenceStore());
        setDescription("Create Flow services from your templates ({fa} WfaFlowTemplates).");
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite page = new Composite(parent, SWT.NONE);
        page.setLayout(new GridLayout(1, false));

        customGroup(page);
        connectionGroup(page);
        profilesGroup(page);
        packageGroup(page);

        profiles.addAll(ConnectionProfiles.load());
        viewer.setInput(profiles);
        return page;
    }

    // ------------------------------------------------------------ profiles

    private void profilesGroup(Composite page) {
        Group g = group(page, "HTTP connection profiles (fallback and Local Service Development)", 2);
        Label hint = new Label(g, SWT.WRAP);
        hint.setText("Used when Designer's connection cannot be used. The profile whose 'Designer server alias' matches the selected server is used; otherwise the default profile.");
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
            MessageDialog.openInformation(getShell(), "Flow Templates",
                    "Connected to " + c.describe() + "\n\n" + info + (compat == null ? "" : "\n\n" + compat) + update);
        } else if (result[0] instanceof IsClientException
                && ((IsClientException) result[0]).getKind() == IsClientException.Kind.SSL_UNTRUSTED
                && c.isAllowSelfSigned()) {
            IsClientException e = (IsClientException) result[0];
            if (MessageDialog.openQuestion(getShell(), "Flow Templates",
                    "The server presents an untrusted certificate.\n\nSHA-256: " + e.getFingerprint()
                            + "\n\nCompare it with the certificate configured on the IS. Trust (pin) this certificate?")) {
                IsConnection pinned = c.toBuilder().pinnedFingerprint(e.getFingerprint()).build();
                profiles.set(profiles.indexOf(c), pinned);
                viewer.refresh();
            }
        } else if (result[0] instanceof IsClientException) {
            MessageDialog.openError(getShell(), "Flow Templates",
                    ErrorMessages.forTransport((IsClientException) result[0], c.describe()));
        } else if (result[0] instanceof AdminException) {
            MessageDialog.openError(getShell(), "Flow Templates", ((AdminException) result[0]).getUserMessage());
        } else if (result[0] instanceof Exception) {
            MessageDialog.openError(getShell(), "Flow Templates", String.valueOf(result[0]));
        }
    }

    // -------------------------------------------------------------- custom

    private void customGroup(Composite page) {
        Group g = group(page, "Templates", 3);
        templates = new io.github.filipeantonio.wfa.flowtemplates.ui.TemplatesSection(g,
                io.github.filipeantonio.wfa.flowtemplates.ui.Connections.lastUsed(), (err, info) -> {
                    templatesError = err;
                    templatesInfo = info;
                    validate();
                });
    }

    private void connectionGroup(Composite page) {
        Group g = group(page, "Connection", 1);
        useDesigner = new Button(g, SWT.CHECK);
        useDesigner.setText("Use Designer's connection to the selected Integration Server (recommended)");
        useDesigner.setSelection(getPreferenceStore().getBoolean(PreferenceConstants.USE_DESIGNER_CONNECTION));
    }

    private void validate() {
        setErrorMessage(templatesError);
        setMessage(templatesInfo, INFORMATION);
        setValid(templatesError == null);
    }

    // ------------------------------------------------------------- package

    private void packageGroup(Composite page) {
        Group g = group(page, "Server package", 3);
        String version = embeddedVersion();
        new Label(g, SWT.NONE).setText("Embedded WfaFlowTemplates package: " + (version == null ? "not available" : version));
        button(g, "Save package ZIP...", this::savePackage).setEnabled(version != null);
        button(g, "Installation instructions...", () -> MessageDialog.openInformation(getShell(), "Flow Templates",
                ErrorMessages.INSTALL_INSTRUCTIONS));
    }

    public static URL embeddedUrl() {
        return FileLocator.find(Activator.getDefault().getBundle(), new Path(EmbeddedPackage.RESOURCE), null);
    }

    public static String embeddedVersion() {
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
            MessageDialog.openError(shell, "Flow Templates", "This plugin build has no embedded package. Download it from GitHub Releases.");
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
            MessageDialog.openInformation(shell, "Flow Templates", "Saved " + path + "\n\n" + ErrorMessages.INSTALL_INSTRUCTIONS);
        } catch (Exception e) {
            MessageDialog.openError(shell, "Flow Templates", "Could not save the package: " + e);
        }
    }

    // ---------------------------------------------------------------- save

    @Override
    public boolean performOk() {
        ConnectionProfiles.save(profiles);
        IPreferenceStore store = getPreferenceStore();
        store.setValue(PreferenceConstants.USE_DESIGNER_CONNECTION, useDesigner.getSelection());
        String err = templates.apply();
        if (err != null) {
            setErrorMessage(err);
            return false;
        }
        Activator.getDefault().getCache().clear();
        return true;
    }

    @Override
    protected void performDefaults() {
        templates.setDefaults();
        useDesigner.setSelection(true);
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
