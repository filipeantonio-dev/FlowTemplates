package wfa.flowtemplates.core;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import com.wm.data.IData;

/**
 * Clone strategy "file": writes the new service's files into the target package's
 * {@code ns} directory and reloads the target package so the IS picks them up.
 *
 * Portable across IS versions (only public API + a documented built-in service), at the
 * cost of a short reload of the target package. On reload failure everything that was
 * created is removed again.
 */
public class FileTemplateCloner implements TemplateCloner {

    private final String reloadService;

    public FileTemplateCloner(String reloadService) {
        this.reloadService = reloadService;
    }

    public String id() {
        return "file";
    }

    public boolean isAvailable() {
        return true;
    }

    public void cloneTemplate(TemplateCatalog.Template template, String targetPackage, String targetService,
            String comment, List<String> warnings) throws FlowTemplatesException {
        List<File> created = writeFiles(template, targetPackage, targetService, comment);
        try {
            IData out = ServerEnv.invoke(reloadService, Pipeline.doc("package", targetPackage));
            String msg = out == null ? null : Pipeline.getString(out, "message");
            warnings.add("Package " + targetPackage + " was reloaded to register the new service"
                    + (msg == null ? "" : " (" + msg + ")"));
        } catch (Exception e) {
            rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                    "Files were written but reloading package " + targetPackage + " failed; changes rolled back: " + e,
                    e);
        }
    }

    /**
     * Writes folder node.ndf files (where missing), the service node.ndf and flow.xml.
     *
     * @return created files/directories, deepest last, for rollback
     */
    List<File> writeFiles(TemplateCatalog.Template template, String targetPackage, String targetService,
            String comment) throws FlowTemplatesException {
        List<File> created = new ArrayList<File>();
        try {
            File templateNdf = new File(template.dir, "node.ndf");
            File templateFlow = new File(template.dir, "flow.xml");
            if (!templateFlow.isFile()) {
                throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                        "Template " + template.templateService + " has no flow.xml");
            }

            // Intermediate folders, created inside the target package only.
            File nsRoot = Packages.nsDir(targetPackage);
            if (!nsRoot.isDirectory()) {
                mkdir(nsRoot, created);
            }
            String folder = NameRules.folderOf(targetService);
            StringBuilder current = new StringBuilder();
            File dir = nsRoot;
            for (String seg : folder.split("\\.")) {
                if (current.length() > 0) {
                    current.append('.');
                }
                current.append(seg);
                dir = new File(dir, seg);
                if (!dir.isDirectory()) {
                    mkdir(dir, created);
                }
                File ndf = new File(dir, "node.ndf");
                if (!ndf.isFile()) {
                    Files.write(ndf.toPath(), NodeTransformer.folderNdf(current.toString(), targetPackage));
                    created.add(ndf);
                }
            }

            // The service itself.
            File svcDir = new File(dir, NameRules.localNameOf(targetService));
            if (svcDir.exists()) {
                throw new FlowTemplatesException(ErrorCode.TARGET_EXISTS,
                        "Directory already exists for " + targetService + " in package " + targetPackage);
            }
            mkdir(svcDir, created);
            byte[] ndf = NodeTransformer.transformServiceNdf(Files.readAllBytes(templateNdf.toPath()),
                    template.sourcePackage, template.templateService, targetPackage, targetService, comment);
            File newNdf = new File(svcDir, "node.ndf");
            Files.write(newNdf.toPath(), ndf);
            created.add(newNdf);
            File newFlow = new File(svcDir, "flow.xml");
            Files.copy(templateFlow.toPath(), newFlow.toPath());
            created.add(newFlow);
            return created;
        } catch (FlowTemplatesException e) {
            rollback(created);
            throw e;
        } catch (Exception e) {
            rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED, "Could not write service files: " + e, e);
        }
    }

    private static void mkdir(File dir, List<File> created) throws FlowTemplatesException {
        if (!dir.mkdir()) {
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED, "Could not create directory " + dir);
        }
        created.add(dir);
    }

    /** Deletes created entries in reverse order (files before their directories). */
    static void rollback(List<File> created) {
        for (int i = created.size() - 1; i >= 0; i--) {
            File f = created.get(i);
            if (!f.delete() && f.exists()) {
                ServerEnv.warn("Rollback could not delete " + f);
            }
        }
    }
}
