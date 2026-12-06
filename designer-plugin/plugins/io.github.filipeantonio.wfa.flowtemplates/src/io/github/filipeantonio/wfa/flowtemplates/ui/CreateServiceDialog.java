package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.io.File;
import java.util.List;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.FieldInfo;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClient;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.core.LocalServiceWriter;
import io.github.filipeantonio.wfa.flowtemplates.core.NameRules;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateInfo;
import io.github.filipeantonio.wfa.flowtemplates.prefs.ConnectionProfiles;

/**
 * Shows a template (origin, description, signature) and asks for the new service name.
 * On OK the service is created in a background job, remotely or in the LSD workspace.
 */
public class CreateServiceDialog extends TitleAreaDialog {

    private final TemplateInfo template;
    private final SelectionContext ctx;
    private final IsConnection conn;

    private Text folder;
    private Text name;
    private Text comment;
    private String folderValue;
    private String nameValue;
    private String commentValue;

    public CreateServiceDialog(Shell parent, TemplateInfo template, SelectionContext ctx, IsConnection conn) {
        super(parent);
        this.template = template;
        this.ctx = ctx;
        this.conn = conn;
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    /** Entry point from the menu (UI thread). */
    public static void openAndCreate(TemplateInfo t, SelectionContext ctx, IsConnection conn) {
        CreateServiceDialog d = new CreateServiceDialog(Ui.shell(), t, ctx, conn);
        if (d.open() == OK) {
            String target = d.folderValue + ":" + d.nameValue;
            createInBackground(t, ctx, conn, target, d.commentValue);
        }
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("New Flow Service from template");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        setTitle(template.getName() + "  (" + template.getOriginLabel() + ")");
        setMessage(template.getTemplateService());
        Composite area = (Composite) super.createDialogArea(parent);
        Composite c = new Composite(area, SWT.NONE);
        c.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        c.setLayout(new GridLayout(2, false));

        if (template.getDescription() != null && !template.getDescription().isEmpty()) {
            Text desc = new Text(c, SWT.MULTI | SWT.WRAP | SWT.READ_ONLY | SWT.V_SCROLL | SWT.BORDER);
            GridData dd = new GridData(SWT.FILL, SWT.FILL, true, false, 2, 1);
            dd.heightHint = 70;
            dd.widthHint = 560;
            desc.setLayoutData(dd);
            desc.setText(template.getDescription());
        }

        Composite sig = new Composite(c, SWT.NONE);
        sig.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));
        GridLayout sl = new GridLayout(2, true);
        sl.marginWidth = 0;
        sig.setLayout(sl);
        signature(sig, "Inputs", template.getInputs());
        signature(sig, "Outputs", template.getOutputs());

        readOnly(c, "Server:", ctx.isLocalDev() ? "Local Service Development (workspace)" : conn.describe());
        readOnly(c, "Target package:", ctx.getPackageName());

        new Label(c, SWT.NONE).setText("Folder:");
        folder = new Text(c, SWT.BORDER);
        folder.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        folder.setText(ctx.getFolderPath());

        new Label(c, SWT.NONE).setText("Service name:");
        name = new Text(c, SWT.BORDER);
        name.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        name.setFocus();

        new Label(c, SWT.NONE).setText("Comment (optional):");
        comment = new Text(c, SWT.BORDER);
        comment.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        comment.setMessage("e.g. ticket or purpose; added to the service Comments");

        folder.addModifyListener(e -> validate());
        name.addModifyListener(e -> validate());
        return area;
    }

    private static void signature(Composite parent, String title, List<FieldInfo> fields) {
        Composite col = new Composite(parent, SWT.NONE);
        col.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout l = new GridLayout(1, false);
        l.marginWidth = 0;
        col.setLayout(l);
        new Label(col, SWT.NONE).setText(title);
        Table t = new Table(col, SWT.BORDER | SWT.FULL_SELECTION);
        t.setHeaderVisible(true);
        GridData gd = new GridData(SWT.FILL, SWT.FILL, true, true);
        gd.heightHint = 90;
        t.setLayoutData(gd);
        TableColumn n = new TableColumn(t, SWT.NONE);
        n.setText("Name");
        n.setWidth(140);
        TableColumn ty = new TableColumn(t, SWT.NONE);
        ty.setText("Type");
        ty.setWidth(120);
        for (FieldInfo f : fields) {
            TableItem i = new TableItem(t, SWT.NONE);
            i.setText(new String[] {f.getName(), f.getType()});
        }
    }

    private static void readOnly(Composite c, String label, String value) {
        new Label(c, SWT.NONE).setText(label);
        Text t = new Text(c, SWT.BORDER | SWT.READ_ONLY);
        t.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        t.setText(value == null ? "" : value);
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        super.createButtonsForButtonBar(parent);
        getButton(IDialogConstants.OK_ID).setText("Create");
        validate();
    }

    private void validate() {
        String f = folder.getText().trim();
        String n = name.getText().trim();
        String err = null;
        if (f.isEmpty()) {
            err = "Choose a folder: services cannot be created at package level";
        } else if (n.isEmpty()) {
            err = null; // no error yet, just not complete
        } else {
            err = NameRules.validateServiceName(f + ":" + n);
        }
        setErrorMessage(err);
        Button ok = getButton(IDialogConstants.OK_ID);
        if (ok != null) {
            ok.setEnabled(err == null && !n.isEmpty());
        }
    }

    @Override
    protected void okPressed() {
        folderValue = folder.getText().trim();
        nameValue = name.getText().trim();
        commentValue = comment.getText().trim();
        super.okPressed();
    }

    // ------------------------------------------------------------- creation

    static void createInBackground(TemplateInfo t, SelectionContext ctx, IsConnection conn, String target,
            String comment) {
        Job job = new Job("Creating " + target + " from " + t.getName()) {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    AdminApi api = new AdminApi(new IsClient(conn));
                    if (ctx.isLocalDev()) {
                        AdminApi.TemplateSource src = api.getTemplateSource(t, ConnectionProfiles.customRoot());
                        File ns = ctx.getNsDir().getLocation().toFile();
                        LocalServiceWriter.write(ns, t, src, ctx.getPackageName(), target, comment);
                        ctx.getNsDir().refreshLocal(IResource.DEPTH_INFINITE, monitor);
                        Ui.async(() -> MessageDialog.openInformation(Ui.shell(), Ui.TITLE, "Created " + target
                                + " in the workspace (package " + ctx.getPackageName()
                                + ").\n\nIt is now part of your Local Service Development project; commit it with your changes."));
                    } else {
                        AdminApi.Created created = api.instantiateTemplate(t, ctx.getPackageName(), target, comment);
                        Ui.async(() -> afterRemoteCreate(created, ctx));
                    }
                    Activator.info("Created " + target + " from " + t.getTemplateService() + " (" + ctx + ")");
                } catch (Exception e) {
                    Ui.async(() -> Ui.showError(e, conn));
                }
                return Status.OK_STATUS;
            }
        };
        job.setUser(true);
        job.schedule();
    }

    private static void afterRemoteCreate(AdminApi.Created created, SelectionContext ctx) {
        boolean refreshed = DesignerBridge.refresh(ctx.getNode());
        StringBuilder msg = new StringBuilder("Created " + created.createdService + " in package " + ctx.getPackageName() + ".");
        if (!refreshed) {
            msg.append("\n\nRefresh the package in the Package Navigator to see it.");
        }
        if (!created.warnings.isEmpty()) {
            msg.append("\n\nNotes:\n- ").append(String.join("\n- ", created.warnings));
        }
        MessageDialog.openInformation(Ui.shell(), Ui.TITLE, msg.toString());
        if (refreshed) {
            // refreshNode() reloads children lazily: select the new service a moment later.
            org.eclipse.swt.widgets.Display.getDefault().timerExec(800,
                    () -> DesignerBridge.reveal(ctx.getNode(), ctx.getFolderPath(), created.createdService));
        }
    }
}
