package io.github.filipeantonio.wfa.flowtemplates;

import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import io.github.filipeantonio.wfa.flowtemplates.core.TemplateCache;

/** Plug-in activator: shared template cache and logging. */
public class Activator extends AbstractUIPlugin {

    public static final String PLUGIN_ID = "io.github.filipeantonio.wfa.flowtemplates";

    private static Activator plugin;

    private final TemplateCache cache = new TemplateCache();

    @Override
    public void start(BundleContext context) throws Exception {
        super.start(context);
        plugin = this;
        restoreCache();
    }

    private java.io.File cacheFile() {
        try {
            return getStateLocation().append("templates-cache.json").toFile();
        } catch (Exception e) {
            return null;
        }
    }

    /** The last listings are kept between Designer sessions, so the menu is filled from the first click. */
    private void restoreCache() {
        java.io.File f = cacheFile();
        try {
            if (f != null && f.isFile()) {
                int n = cache.restore(new String(java.nio.file.Files.readAllBytes(f.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8));
                info("Restored " + n + " cached template listing(s)");
            }
        } catch (Exception e) {
            warn("Could not read the template cache " + f, e);
        }
        cache.setOnChange(this::saveCache);
    }

    private synchronized void saveCache() {
        java.io.File f = cacheFile();
        if (f == null) {
            return;
        }
        try {
            java.nio.file.Path tmp = f.toPath().resolveSibling(f.getName() + ".tmp");
            java.nio.file.Files.write(tmp, cache.toJson().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            java.nio.file.Files.move(tmp, f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            warn("Could not save the template cache " + f, e);
        }
    }

    @Override
    public void stop(BundleContext context) throws Exception {
        plugin = null;
        super.stop(context);
    }

    public static Activator getDefault() {
        return plugin;
    }

    public TemplateCache getCache() {
        return cache;
    }

    public static void info(String message) {
        log(IStatus.INFO, message, null);
    }

    public static void warn(String message, Throwable t) {
        log(IStatus.WARNING, message, t);
    }

    public static void error(String message, Throwable t) {
        log(IStatus.ERROR, message, t);
    }

    private static void log(int severity, String message, Throwable t) {
        Activator a = plugin;
        if (a != null) {
            a.getLog().log(new Status(severity, PLUGIN_ID, message, t));
        }
    }
}
