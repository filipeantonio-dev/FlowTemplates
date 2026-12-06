package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.io.File;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.DirectoryDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminException;
import io.github.filipeantonio.wfa.flowtemplates.core.EmbeddedPackage;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.core.NameRules;
import io.github.filipeantonio.wfa.flowtemplates.core.PackageInstaller;
import io.github.filipeantonio.wfa.flowtemplates.core.ServerInfo;
import io.github.filipeantonio.wfa.flowtemplates.prefs.FlowTemplatesPreferencePage;
import io.github.filipeantonio.wfa.flowtemplates.prefs.Settings;

/**
 * "Templates" section of Preferences > Flow Templates: server status (install/update only when
 * needed), template package (pick an existing one or type a new name) and template folder.
 * {@link #apply()} creates what is missing and saves the settings.
 */
public class TemplatesSection {

    /** Receives the validation result (null = valid). */
    public interface Listener {
        void validated(String error, String info);
    }

    private final Composite parentForShell;
    private final Listener listener;

    private final IsInvoker inv;
    private ServerInfo info;
    private boolean serverOk;
    private final List<String> packages = new ArrayList<>();

    private Label serverStatus;
    private Button installButton;
    private Combo packageCombo;
    private Text rootText;

    public TemplatesSection(Composite c, IsInvoker inv, Listener listener) {
        this.inv = inv;
        this.parentForShell = c;
        this.listener = listener;
        create(c);
        c.getDisplay().asyncExec(this::check);
    }

    private Shell getShell() {
        return parentForShell.getShell();
    }

    /** Builds the controls in a 3-column composite. */
    private void create(Composite c) {

        label(c, "Server:");
        serverStatus = new Label(c, SWT.NONE);
        serverStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        serverStatus.setText(inv.describe() + "  -  checking...");
        serverStatus.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        installButton = new Button(c, SWT.PUSH);
        installButton.setText("Install");
        installButton.setVisible(false);
        installButton.addListener(SWT.Selection, e -> install());

        label(c, "Template package:");
        packageCombo = new Combo(c, SWT.DROP_DOWN);
        GridData pd = new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1);
        pd.widthHint = 360;
        packageCombo.setLayoutData(pd);
        packageCombo.setText(Settings.templatePackages().split(",")[0].trim());

        label(c, "Template folder:");
        rootText = new Text(c, SWT.BORDER);
        rootText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
        rootText.setText(Settings.templateRoot());

        Label hint = new Label(c, SWT.WRAP);
        GridData hd = new GridData(SWT.FILL, SWT.TOP, true, false, 3, 1);
        hd.widthHint = 460;
        hd.verticalIndent = 8;
        hint.setLayoutData(hd);
        hint.setText("Pick a package or type a new name to create it. Every Flow service below the template folder "
                + "is a template; the menu mirrors its subfolders.");

        packageCombo.addModifyListener(e -> validate());
        rootText.addModifyListener(e -> validate());
        validate();
    }

    // ------------------------------------------------------------ server

    /** Asks the server in the background (no progress dialog), then updates the controls. */
    private void check() {
        if (serverStatus.isDisposed()) {
            return;
        }
        serverStatus.setText(inv.describe() + "  -  checking...");
        Thread t = new Thread(() -> {
            Object[] result = new Object[1];
            List<String> pkgs = new ArrayList<>();
            try {
                result[0] = new AdminApi(inv).getInfo();
                pkgs.addAll(new AdminApi(inv).listPackages());
            } catch (Exception e) {
                result[0] = e;
            }
            if (!serverStatus.isDisposed()) {
                serverStatus.getDisplay().asyncExec(() -> show(result[0], pkgs));
            }
        }, "Flow Templates server check");
        t.setDaemon(true);
        t.start();
    }

    private void show(Object result0, List<String> pkgs) {
        if (serverStatus.isDisposed()) {
            return;
        }
        Object[] result = {result0};
        String embedded = FlowTemplatesPreferencePage.embeddedVersion();
        installButton.setVisible(false);
        serverOk = false;
        if (result[0] instanceof ServerInfo) {
            info = (ServerInfo) result[0];
            String problem = AdminApi.compatibilityProblem(info);
            boolean older = embedded != null && EmbeddedPackage.compare(embedded, info.getPackageVersion()) > 0;
            serverOk = problem == null;
            serverStatus.setText(inv.describe() + "  -  " + (serverOk ? "ready (" + info.getPackageVersion() + ")"
                    : "WfaFlowTemplates must be updated"));
            if (older || !serverOk) {
                installButton.setText("Update");
                installButton.setVisible(embedded != null);
            }
            packages.clear();
            packages.addAll(pkgs);
            String current = packageCombo.getText();
            packageCombo.setItems(pkgs.toArray(new String[0]));
            packageCombo.setText(current);
        } else {
            boolean missing = result[0] instanceof IsClientException
                    && ((IsClientException) result[0]).getKind() == IsClientException.Kind.PACKAGE_NOT_INSTALLED;
            serverStatus.setText(inv.describe() + "  -  " + (missing ? "WfaFlowTemplates is not installed"
                    : "not reachable (" + message((Throwable) result[0]) + ")"));
            installButton.setText("Install");
            installButton.setVisible(missing && embedded != null);
        }
        serverStatus.getParent().layout(true, true);
        validate();
    }

    private void install() {
        URL url = FlowTemplatesPreferencePage.embeddedUrl();
        if (url == null) {
            return;
        }
        File dir = packagesDir();
        if (dir == null) {
            return;
        }
        boolean[] ok = {false};
        String[] error = {null};
        run("Installing WfaFlowTemplates", () -> {
            try (InputStream in = url.openStream()) {
                boolean update = PackageInstaller.extract(in, dir, AdminApi.PACKAGE_NAME);
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("package", AdminApi.PACKAGE_NAME);
                inv.invoke(update ? "wm.server.packages:packageReload" : AdminApi.ACTIVATE_SERVICE, p,
                        inv.longTimeoutMs());
                Activator.info((update ? "Updated" : "Installed") + " WfaFlowTemplates in " + dir);
                ok[0] = true;
            } catch (Exception e) {
                error[0] = message(e);
            }
        });
        if (!ok[0]) {
            MessageDialog.openError(getShell(), Ui.TITLE, "Installation failed: " + error[0]);
        }
        check();
    }

    /** The IS packages folder: used directly when exactly one is found next to Designer, else asked. */
    private File packagesDir() {
        List<File> guesses = new ArrayList<>();
        try {
            URL loc = Platform.getInstallLocation() == null ? null : Platform.getInstallLocation().getURL();
            if (loc != null) {
                guesses.addAll(PackageInstaller.guessPackagesDirs(new File(loc.getPath())));
            }
        } catch (Exception e) {
            Activator.warn("Could not guess the IS packages folder", e);
        }
        if (guesses.size() == 1 && PackageInstaller.isLocalHost(inv.host())) {
            return guesses.get(0);
        }
        DirectoryDialog dd = new DirectoryDialog(getShell());
        dd.setText("Integration Server packages folder");
        dd.setMessage("Select the 'packages' folder of the Integration Server instance.");
        if (!guesses.isEmpty()) {
            dd.setFilterPath(guesses.get(0).getAbsolutePath());
        }
        String chosen = dd.open();
        if (chosen == null) {
            return null;
        }
        File dir = new File(chosen);
        if (!PackageInstaller.looksLikePackagesDir(dir)) {
            MessageDialog.openError(getShell(), Ui.TITLE, chosen + " is not an Integration Server 'packages' folder.");
            return null;
        }
        return dir;
    }

    // ---------------------------------------------------------- validation

    private void validate() {
        if (packageCombo == null || packageCombo.isDisposed()) {
            return;
        }
        String pkg = packageCombo.getText().trim();
        String root = rootText.getText().trim();
        String err = null;
        if (!pkg.isEmpty() && !NameRules.isValidPackageName(pkg)) {
            err = "Invalid package name: letters, digits and _ only, starting with a letter";
        } else if (pkg.startsWith("Wm") || AdminApi.PACKAGE_NAME.equals(pkg)) {
            err = "Choose a package of your own (not Wm* or WfaFlowTemplates)";
        } else if (!root.isEmpty()) {
            err = NameRules.validateCustomRoot(root);
        }
        listener.validated(err, err == null && !pkg.isEmpty() && serverOk && !packages.contains(pkg)
                ? "Package " + pkg + " will be created when you apply." : null);
    }

    /** True when nothing changed compared with the saved settings. */
    public boolean unchanged() {
        return packageCombo.getText().trim().equals(Settings.templatePackages())
                && rootText.getText().trim().equals(Settings.templateRoot());
    }

    /**
     * Creates the package (if new) and the template folder (if missing) on the server, then saves.
     * Returns an error message, or null on success.
     */
    public String apply() {
        String pkg = packageCombo.getText().trim();
        String root = rootText.getText().trim();
        if (pkg.isEmpty()) {
            Settings.saveTemplates("", root);
            return null;
        }
        if (unchanged() && Settings.isConfigured()) {
            return null;
        }
        if (!serverOk) {
            return "The server is not ready: install or update WfaFlowTemplates first";
        }
        boolean create = !packages.contains(pkg);
        String[] error = {null};
        run("Setting up Flow Templates", () -> {
            try {
                AdminApi api = new AdminApi(inv);
                if (create) {
                    api.createTemplatePackage(pkg);
                }
                api.prepareTemplateRoot(pkg, root);
            } catch (Exception e) {
                error[0] = message(e);
            }
        });
        if (error[0] != null) {
            return error[0];
        }
        Settings.saveTemplates(pkg, root);
        if (create) {
            packages.add(pkg);
        }
        TemplateLoader.loadAsync(inv);
        return null;
    }

    public void setDefaults() {
        rootText.setText(io.github.filipeantonio.wfa.flowtemplates.prefs.PreferenceConstants.DEFAULT_CUSTOM_ROOT);
    }

    // -------------------------------------------------------------- helpers

    private void run(String task, Runnable r) {
        try {
            new ProgressMonitorDialog(getShell()).run(true, false, (IRunnableWithProgress) m -> {
                m.beginTask(task, IProgressMonitor.UNKNOWN);
                try {
                    r.run();
                } finally {
                    m.done();
                }
            });
        } catch (InvocationTargetException | InterruptedException e) {
            Activator.warn(task + " failed", e);
        }
    }

    static String message(Throwable t) {
        if (t instanceof AdminException) {
            return ((AdminException) t).getUserMessage().replace('\n', ' ');
        }
        return t == null ? "" : String.valueOf(t.getMessage() == null ? t : t.getMessage());
    }

    private static void label(Composite c, String text) {
        new Label(c, SWT.NONE).setText(text);
    }
}
