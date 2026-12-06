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
        List<Request> one = new ArrayList<Request>();
        one.add(new Request(template, targetService, comment));
        cloneBatch(one, targetPackage, warnings);
    }

    public void cloneBatch(List<Request> requests, String targetPackage, List<String> warnings)
            throws FlowTemplatesException {
        List<File> created = new ArrayList<File>();
        try {
            for (Request r : requests) {
                created.addAll(writeFiles(r.template, targetPackage, r.targetService, r.comment));
            }
        } catch (FlowTemplatesException e) {
            rollback(created);
            throw e;
        }
        try {
            IData out = ServerEnv.invoke(reloadService, Pipeline.doc("package", targetPackage));
            String msg = out == null ? null : Pipeline.getString(out, "message");
            warnings.add("Package " + targetPackage + " was reloaded to register the new service(s)"
                    + (msg == null ? "" : " (" + msg + ")"));
        } catch (Exception e) {
            rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                    "Files were written but reloading package " + targetPackage + " failed; changes rolled back: " + e,
                    e);
        }
    }

    /**
     * Creates the folder chain {@code folder} (node.ndf per level) in a package where missing and
     * reloads the package when anything was created. Returns the folders created.
     */
    static List<String> createFolders(String targetPackage, String folder, String reloadService, List<String> warnings)
            throws FlowTemplatesException {
        List<File> created = new ArrayList<File>();
        List<String> names = new ArrayList<String>();
        try {
            File dir = Packages.nsDir(targetPackage);
            if (!dir.isDirectory()) {
                mkdir(dir, created);
            }
            StringBuilder current = new StringBuilder();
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
                if (!ndf.isFile() && !new File(dir, "node.idf").isFile()) {
                    Files.write(ndf.toPath(), NodeTransformer.folderNdf(current.toString(), targetPackage));
                    created.add(ndf);
                    names.add(current.toString());
                }
            }
        } catch (FlowTemplatesException e) {
            rollback(created);
            throw e;
        } catch (Exception e) {
            rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED, "Could not create folder " + folder + ": " + e, e);
        }
        if (names.isEmpty()) {
            return names;
        }
        try {
            ServerEnv.invoke(reloadService, Pipeline.doc("package", targetPackage));
            warnings.add("Package " + targetPackage + " was reloaded to register the new folder(s)");
        } catch (Exception e) {
            rollback(created);
            throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                    "Folders were written but reloading package " + targetPackage + " failed; rolled back: " + e, e);
        }
        return names;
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
            boolean designerSource = new File(template.dir, FlowSource.FILE).isFile();
            if (!designerSource && !new File(template.dir, "flow.xml").isFile()) {
                throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                        "Template " + template.templateService + " has no flow.xml or flow.flow");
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
                if (!ndf.isFile() && !new File(dir, "node.idf").isFile()) {
                    Files.write(ndf.toPath(), NodeTransformer.folderNdf(current.toString(), targetPackage));
                    created.add(ndf);
                }
            }

            // The service itself: every file of the template directory (Designer 12.1 adds flow.flow).
            File svcDir = new File(dir, NameRules.localNameOf(targetService));
            if (svcDir.exists()) {
                throw new FlowTemplatesException(ErrorCode.TARGET_EXISTS,
                        "Directory already exists for " + targetService + " in package " + targetPackage);
            }
            mkdir(svcDir, created);
            File[] files = template.dir.listFiles();
            for (File f : files == null ? new File[0] : files) {
                if (!f.isFile()) {
                    continue;
                }
                File target = new File(svcDir, f.getName());
                byte[] content = Files.readAllBytes(f.toPath());
                if (f.getName().equals("node.ndf")) {
                    // Designer 12.1 (flow.flow) services: node.ndf is kept as is (comments live in flow.flow).
                    content = designerSource ? content
                            : NodeTransformer.transformServiceNdf(content, template.sourcePackage,
                                    template.templateService, targetPackage, targetService, comment);
                } else if (f.getName().equals(FlowSource.FILE)) {
                    content = FlowSource.rename(new String(content, java.nio.charset.StandardCharsets.UTF_8),
                            targetService).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                Files.write(target.toPath(), content);
                created.add(target);
            }
            if (!new File(svcDir, "node.ndf").isFile()) {
                throw new FlowTemplatesException(ErrorCode.CLONE_FAILED,
                        "Template " + template.templateService + " has no node.ndf");
            }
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
