package wfa.flowtemplates.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;

/**
 * Reads {@code config/wfaflowtemplates.properties} from the WfaFlowTemplates package.
 * The file is re-read on every call (it is tiny), so edits apply without a reload.
 * Missing file or keys fall back to the defaults below.
 */
public final class PackageConfig {

    public static final String FILE_NAME = "wfaflowtemplates.properties";

    private final Properties props;

    private PackageConfig(Properties props) {
        this.props = props;
    }

    public static PackageConfig load() {
        Properties p = new Properties();
        File f = new File(new File(ServerEnv.packageDir(ServerEnv.PACKAGE_NAME), "config"), FILE_NAME);
        if (f.isFile()) {
            InputStream in = null;
            try {
                in = new FileInputStream(f);
                Reader r = new InputStreamReader(in, StandardCharsets.UTF_8);
                p.load(r);
            } catch (Exception e) {
                ServerEnv.warn("Could not read " + f + ", using defaults: " + e);
            } finally {
                closeQuietly(in);
            }
        }
        return new PackageConfig(p);
    }

    /** For unit tests. */
    public static PackageConfig of(Properties p) {
        return new PackageConfig(p);
    }

    public String get(String key, String defaultValue) {
        String v = props.getProperty(key);
        return v == null || v.trim().isEmpty() ? defaultValue : v.trim();
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String v = props.getProperty(key);
        return v == null || v.trim().isEmpty() ? defaultValue : Boolean.parseBoolean(v.trim());
    }

    public List<String> getList(String key) {
        return splitList(props.getProperty(key));
    }

    // ------------------------------------------------------------ typed keys

    public List<String> blockedTargetPackages() {
        return getList("instantiate.blockedPackages");
    }

    /** Packages allowed to hold templates (empty = any enabled, non-Wm package). */
    public List<String> allowedTemplatePackages() {
        List<String> v = getList("templates.allowedPackages");
        return v.isEmpty() ? getList("custom.allowedPackages") : v;
    }

    public String cloneStrategy() {
        return get("clone.strategy", "file");
    }

    public String reloadService() {
        return get("clone.reloadService", "wm.server.packages:packageReload");
    }

    /** Built-in service that loads a package directory present on disk ("Activate Inactive Packages"). */
    public String activateService() {
        return get("package.activateService", "wm.server.packages:packageActivate");
    }

    // --------------------------------------------------------------- helpers

    public static List<String> splitList(String value) {
        if (value == null || value.trim().isEmpty()) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<String>();
        for (String part : value.split(",")) {
            String t = part.trim();
            if (!t.isEmpty() && !out.contains(t)) {
                out.add(t);
            }
        }
        return out;
    }

    static void closeQuietly(java.io.Closeable c) {
        if (c != null) {
            try {
                c.close();
            } catch (Exception ignore) {
                // ignore
            }
        }
    }
}
