package wfa.flowtemplates.core;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * File-system view of the IS packages directory. Reading the files directly works
 * identically across IS versions and needs no internal API.
 */
public final class Packages {

    private Packages() {
    }

    public static boolean exists(String packageName) {
        return NameRules.isValidPackageName(packageName)
                && new File(ServerEnv.packageDir(packageName), "manifest.v3").isFile();
    }

    /** A package is considered enabled unless its manifest says {@code enabled=no}. */
    public static boolean isEnabled(String packageName) {
        try {
            ValuesXml m = ValuesXml.parse(new File(ServerEnv.packageDir(packageName), "manifest.v3"));
            String enabled = m.value("enabled");
            return enabled == null || !"no".equalsIgnoreCase(enabled.trim());
        } catch (Exception e) {
            return false;
        }
    }

    public static String version(String packageName) {
        try {
            ValuesXml m = ValuesXml.parse(new File(ServerEnv.packageDir(packageName), "manifest.v3"));
            String v = m.value("version");
            return v == null ? "unknown" : v.trim();
        } catch (Exception e) {
            return "unknown";
        }
    }

    public static boolean isReserved(String packageName) {
        return packageName.startsWith("Wm") || ServerEnv.PACKAGE_NAME.equals(packageName);
    }

    public static List<String> all() {
        File[] dirs = ServerEnv.packagesDir().listFiles();
        List<String> out = new ArrayList<String>();
        if (dirs != null) {
            for (File d : dirs) {
                if (d.isDirectory() && new File(d, "manifest.v3").isFile()) {
                    out.add(d.getName());
                }
            }
        }
        Collections.sort(out);
        return out;
    }

    public static File nsDir(String packageName) {
        return new File(ServerEnv.packageDir(packageName), "ns");
    }

    /** The node directory (folder or service) for a namespace name inside a package. */
    public static File nodeDir(String packageName, String nsNameOrFolder) {
        return new File(nsDir(packageName), NameRules.toNsPath(nsNameOrFolder));
    }

    /** First package that contains a node (folder or service) with this name, or null. */
    public static String findNodeOwner(String nsName) {
        String rel = NameRules.toNsPath(nsName);
        for (String pkg : all()) {
            if (new File(new File(nsDir(pkg), rel), "node.ndf").isFile()) {
                return pkg;
            }
        }
        return null;
    }

    /** First package that has a service (not a folder) at this folder path, or null. */
    public static String findServiceAtFolderPath(String folderPath) {
        String rel = folderPath.replace('.', '/');
        for (String pkg : all()) {
            File ndf = new File(new File(nsDir(pkg), rel), "node.ndf");
            if (ndf.isFile() && isService(ndf)) {
                return pkg;
            }
        }
        return null;
    }

    static boolean isService(File nodeNdf) {
        try {
            ValuesXml x = ValuesXml.parse(nodeNdf);
            return x.value("svc_type") != null;
        } catch (Exception e) {
            return false;
        }
    }

    static String serviceType(File nodeNdf) {
        try {
            ValuesXml x = ValuesXml.parse(nodeNdf);
            String t = x.value("svc_type");
            return t == null ? null : t.trim();
        } catch (Exception e) {
            return null;
        }
    }
}
