package io.github.filipeantonio.wfa.flowtemplates.core;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Local Service Development: writes a new service from a template directly into the package's
 * {@code ns} directory in the workspace, applying the same transformation as the IS side.
 * Nothing is created on any server; Designer/VCS pick the files up after a workspace refresh.
 */
public final class LocalServiceWriter {

    private LocalServiceWriter() {
    }

    /**
     * @param nsDir         the package's ns directory inside the workspace project
     * @return files and directories created (deepest last)
     */
    public static List<File> write(File nsDir, TemplateInfo template, AdminApi.TemplateSource source,
            String targetPackage, String targetService, String comment) throws IOException {
        String reason = NameRules.validateServiceName(targetService);
        if (reason != null) {
            throw new IOException("Invalid service name: " + reason);
        }
        List<File> created = new ArrayList<>();
        try {
            if (!nsDir.isDirectory()) {
                mkdir(nsDir, created);
            }
            File dir = nsDir;
            StringBuilder folder = new StringBuilder();
            for (String seg : NameRules.folderOf(targetService).split("\\.")) {
                if (folder.length() > 0) {
                    folder.append('.');
                }
                folder.append(seg);
                dir = new File(dir, seg);
                File ndf = new File(dir, "node.ndf");
                if (dir.isDirectory() && ndf.isFile() && isService(ndf)) {
                    throw new IOException(folder + " is a service, not a folder");
                }
                if (!dir.isDirectory()) {
                    mkdir(dir, created);
                }
                if (!ndf.isFile() && !new File(dir, "node.idf").isFile()) {
                    Files.write(ndf.toPath(), NodeTransformer.folderNdf(folder.toString(), targetPackage));
                    created.add(ndf);
                }
            }
            File svc = new File(dir, NameRules.localNameOf(targetService));
            if (svc.exists()) {
                throw new IOException(targetService + " already exists in the workspace");
            }
            mkdir(svc, created);
            byte[] ndf;
            try {
                ndf = source.flowSource != null ? source.nodeNdf.getBytes(StandardCharsets.UTF_8) : NodeTransformer.transformServiceNdf(source.nodeNdf.getBytes(StandardCharsets.UTF_8),
                        template.getSourcePackage(), template.getTemplateService(), targetPackage, targetService, comment);
            } catch (Exception e) {
                throw new IOException("Could not transform node.ndf: " + e, e);
            }
            File ndfFile = new File(svc, "node.ndf");
            Files.write(ndfFile.toPath(), ndf);
            created.add(ndfFile);
            File flow = new File(svc, "flow.xml");
            Files.write(flow.toPath(), source.flowXml.getBytes(StandardCharsets.UTF_8));
            created.add(flow);
            if (source.flowSource != null) {
                File src = new File(svc, FlowSource.FILE);
                Files.write(src.toPath(), FlowSource.rename(source.flowSource, targetService).getBytes(StandardCharsets.UTF_8));
                created.add(src);
            }
            return created;
        } catch (IOException | RuntimeException e) {
            for (int i = created.size() - 1; i >= 0; i--) {
                created.get(i).delete();
            }
            throw e;
        }
    }

    private static boolean isService(File ndf) {
        try {
            return ValuesXml.parse(ndf).value("svc_type") != null;
        } catch (Exception e) {
            return false;
        }
    }

    private static void mkdir(File dir, List<File> created) throws IOException {
        if (!dir.mkdir()) {
            throw new IOException("Could not create " + dir);
        }
        created.add(dir);
    }
}
