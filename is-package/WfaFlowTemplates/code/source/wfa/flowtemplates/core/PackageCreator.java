package wfa.flowtemplates.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Creates an empty IS package for the customer's templates: writes the package directory
 * (manifest.v3, ns/, code/, config/, pub/) and loads it with the built-in "activate" service,
 * the same mechanism as IS Admin "Activate Inactive Packages". Works on local and remote servers
 * because it runs inside the Integration Server.
 */
public final class PackageCreator {

    private PackageCreator() {
    }

    public static void create(String packageName, String description, PackageConfig cfg, List<String> warnings)
            throws FlowTemplatesException {
        if (!NameRules.isValidPackageName(packageName)) {
            throw new FlowTemplatesException(ErrorCode.INVALID_INPUT,
                    "Invalid package name '" + packageName + "': letters, digits and _ only, starting with a letter");
        }
        if (Packages.isReserved(packageName)) {
            throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_BLOCKED, "Package name " + packageName + " is reserved");
        }
        File dir = ServerEnv.packageDir(packageName);
        if (dir.exists()) {
            throw new FlowTemplatesException(ErrorCode.PACKAGE_EXISTS, "Package " + packageName + " already exists");
        }
        List<File> created = new ArrayList<File>();
        try {
            mkdirs(dir, created);
            for (String sub : new String[] {"ns", "config", "pub", "code/source", "code/classes", "code/jars"}) {
                mkdirs(new File(dir, sub), created);
            }
            File manifest = new File(dir, "manifest.v3");
            Files.write(manifest.toPath(), manifest(description).getBytes(StandardCharsets.UTF_8));
            created.add(manifest);
        } catch (Exception e) {
            FileTemplateCloner.rollback(created);
            throw new FlowTemplatesException(ErrorCode.PACKAGE_CREATE_FAILED, "Could not create package files: " + e, e);
        }
        try {
            ServerEnv.invoke(cfg.activateService(), Pipeline.doc("package", packageName));
        } catch (Exception e) {
            FileTemplateCloner.rollback(created);
            throw new FlowTemplatesException(ErrorCode.PACKAGE_CREATE_FAILED,
                    "Package files were written but activating " + packageName + " failed (rolled back): " + e, e);
        }
        if (!Packages.exists(packageName)) {
            warnings.add("Package " + packageName + " was created; if it is not listed yet, reload the package list");
        }
    }

    private static void mkdirs(File d, List<File> created) throws Exception {
        if (d.isDirectory()) {
            return;
        }
        File parent = d.getParentFile();
        if (parent != null && !parent.isDirectory()) {
            mkdirs(parent, created);
        }
        if (!d.mkdir()) {
            throw new Exception("Could not create " + d);
        }
        created.add(d);
    }

    static String manifest(String description) {
        String desc = description == null ? "Flow Service templates" : description;
        desc = desc.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\n"
                + "<Values version=\"2.0\">\n"
                + "  <value name=\"enabled\">yes</value>\n"
                + "  <value name=\"system_package\">no</value>\n"
                + "  <value name=\"version\">1.0</value>\n"
                + "  <value name=\"description\">" + desc + "</value>\n"
                + "  <value name=\"listACL\">Default</value>\n"
                + "  <value name=\"webappLoad\">yes</value>\n"
                + "  <record name=\"requires\" javaclass=\"com.wm.util.Values\">\n  </record>\n"
                + "  <record name=\"startup_services\" javaclass=\"com.wm.util.Values\">\n  </record>\n"
                + "  <record name=\"shutdown_services\" javaclass=\"com.wm.util.Values\">\n  </record>\n"
                + "  <record name=\"replication_services\" javaclass=\"com.wm.util.Values\">\n  </record>\n"
                + "</Values>\n";
    }
}
