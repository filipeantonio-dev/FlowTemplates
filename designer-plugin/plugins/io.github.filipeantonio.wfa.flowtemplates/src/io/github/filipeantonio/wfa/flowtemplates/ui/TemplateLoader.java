package io.github.filipeantonio.wfa.flowtemplates.ui;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.core.ServerInfo;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateCache;
import io.github.filipeantonio.wfa.flowtemplates.prefs.Settings;

/** Loads template listings into the shared cache, in background jobs. */
public final class TemplateLoader {

    /** How long the context menu may wait for a first load before showing "Loading...". */
    public static final long MENU_WAIT_MS = 2_500L;

    private TemplateLoader() {
    }

    public static String key(IsInvoker inv) {
        return TemplateCache.key(inv.id(), Settings.templatePackages(), Settings.templateRoot());
    }

    /**
     * Returns the cached entry, starting a background refresh when it is missing or stale.
     * If nothing is cached yet, waits up to {@code waitMs} for the first load.
     */
    public static TemplateCache.Entry get(IsInvoker inv, long waitMs) {
        TemplateCache cache = Activator.getDefault().getCache();
        String key = key(inv);
        TemplateCache.Entry e = cache.get(key);
        if (cache.isStale(e)) {
            loadAsync(inv);
        }
        if (e == null && waitMs > 0) {
            e = cache.await(key, waitMs);
        }
        return e;
    }

    /** Starts a background load unless one is already running for this server/settings. */
    public static void loadAsync(IsInvoker inv) {
        if (!Settings.isConfigured()) {
            return;
        }
        TemplateCache cache = Activator.getDefault().getCache();
        String key = key(inv);
        if (!cache.tryStartLoading(key)) {
            return;
        }
        String packages = Settings.templatePackages();
        String root = Settings.templateRoot();
        Job job = new Job("Loading Flow templates from " + inv.describe()) {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    AdminApi api = new AdminApi(inv);
                    ServerInfo info = api.getInfo();
                    String problem = AdminApi.compatibilityProblem(info);
                    if (problem != null) {
                        cache.putError(key, new Ui.IncompatibleServerException(problem), true);
                    } else {
                        cache.putListing(key, api.listTemplates(packages, root), info);
                    }
                } catch (IsClientException e) {
                    Activator.warn("Could not load templates from " + inv.describe() + ": " + e.getMessage(), null);
                    cache.putError(key, e, e.getKind() != IsClientException.Kind.UNREACHABLE);
                } catch (Exception e) {
                    Activator.warn("Could not load templates from " + inv.describe() + ": " + e.getMessage(), e);
                    cache.putError(key, e, true);
                } catch (Throwable t) {
                    Activator.error("Unexpected failure loading templates from " + inv.describe(), t);
                    cache.putError(key, new Exception(t.toString(), t), true);
                } finally {
                    cache.finishLoading(key);
                }
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
    }

    /** Forgets the listing of this server and reloads it. */
    public static void refresh(IsInvoker inv) {
        Activator.getDefault().getCache().invalidate(key(inv));
        loadAsync(inv);
    }
}
