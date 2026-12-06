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
