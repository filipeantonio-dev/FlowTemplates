package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.ui.actions.CompoundContributionItem;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClient;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.core.ServerInfo;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateCache;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateInfo;
import io.github.filipeantonio.wfa.flowtemplates.prefs.ConnectionProfiles;

/**
 * Dynamic content of the "Flow Templates" context menu.
 *
 * Never blocks the UI thread: when the template list is not cached it shows "Loading templates…"
 * and starts a background job; the next time the menu opens the list is there (cached for 60 s).
 */
public class FlowTemplatesMenu extends CompoundContributionItem {

    @Override
    protected IContributionItem[] getContributionItems() {
        List<IContributionItem> items = new ArrayList<>();
        SelectionContext ctx = SelectionContextResolver.resolveCurrent();
        if (ctx == null) {
            items.add(disabled("Select an IS package or folder"));
            return items.toArray(new IContributionItem[0]);
        }
        if (ctx.isBlockedTarget()) {
            items.add(disabled("Not available in package " + ctx.getPackageName()));
            return items.toArray(new IContributionItem[0]);
        }

        IsConnection conn = ConnectionProfiles.resolve(ctx.getServerAlias());
        String customPackages = ConnectionProfiles.customPackages();
        String customRoot = ConnectionProfiles.customRoot();
        TemplateCache cache = Activator.getDefault().getCache();
        String key = TemplateCache.key(conn, customPackages, customRoot);
        TemplateCache.Entry entry = cache.get(key);

        if (entry == null) {
            if (cache.tryStartLoading(key)) {
                load(conn, customPackages, customRoot, key);
            }
            items.add(disabled("Loading templates from " + conn.getName() + "..."));
        } else if (entry.isError()) {
            items.add(disabled("Templates unavailable (" + conn.getName() + ")"));
            items.add(action("Show details...", () -> Ui.showError(entry.error, conn)));
        } else {
            addTemplates(items, entry.listing, ctx, conn);
        }

        items.add(new Separator());
        items.add(action("Refresh Templates", () -> {
            cache.clear();
            if (cache.tryStartLoading(key)) {
                load(conn, customPackages, customRoot, key);
            }
        }));
        items.add(action("Preferences...", Ui::openPreferences));
        return items.toArray(new IContributionItem[0]);
    }

    private void addTemplates(List<IContributionItem> items, AdminApi.Listing listing, SelectionContext ctx,
            IsConnection conn) {
        // Base templates: one submenu per category, in server order (core, api, messaging, ...).
        Map<String, MenuManager> base = new LinkedHashMap<>();
        // Custom templates: one submenu per package, then per category.
        Map<String, Map<String, MenuManager>> custom = new LinkedHashMap<>();

        for (TemplateInfo t : listing.templates) {
            Action a = new Action(t.getName()) {
                @Override
                public void run() {
                    CreateServiceDialog.openAndCreate(t, ctx, conn);
                }
            };
            a.setToolTipText(t.getDescription());
            if (t.isBase()) {
                base.computeIfAbsent(t.getCategoryLabel(), MenuManager::new).add(a);
            } else {
                custom.computeIfAbsent(t.getSourcePackage(), k -> new LinkedHashMap<>())
                        .computeIfAbsent(t.getCategoryLabel(), MenuManager::new).add(a);
            }
        }
        if (base.isEmpty() && custom.isEmpty()) {
            items.add(disabled("No templates found"));
        }
        items.addAll(base.values());
        if (!custom.isEmpty()) {
            items.add(new Separator());
            for (Map.Entry<String, Map<String, MenuManager>> e : custom.entrySet()) {
                MenuManager pkg = new MenuManager(e.getKey());
                for (MenuManager cat : e.getValue().values()) {
                    pkg.add(cat);
                }
                items.add(pkg);
            }
        }
        if (!listing.warnings.isEmpty()) {
            items.add(action(listing.warnings.size() + " warning(s)...", () -> MessageDialog.openWarning(Ui.shell(),
                    Ui.TITLE, String.join("\n", listing.warnings))));
        }
    }

    /** Background load: getInfo (compatibility) then listTemplates; result goes to the cache. */
    private static void load(IsConnection conn, String customPackages, String customRoot, String key) {
        Job job = new Job("Loading Flow templates from " + conn.getName()) {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                TemplateCache cache = Activator.getDefault().getCache();
                try {
                    AdminApi api = new AdminApi(new IsClient(conn));
                    ServerInfo info = api.getInfo();
                    String problem = AdminApi.compatibilityProblem(info);
                    if (problem != null) {
                        cache.putError(key, new Ui.IncompatibleServerException(problem));
                    } else {
                        cache.putListing(key, api.listTemplates(customPackages, customRoot), info);
                    }
                } catch (Exception e) {
                    Activator.warn("Could not load templates from " + conn.describe() + ": " + e.getMessage(), e);
                    cache.putError(key, e);
                } catch (Throwable t) {
                    Activator.error("Unexpected failure loading templates from " + conn.describe(), t);
                    cache.putError(key, new Exception(t.toString(), t));
                } finally {
                    cache.finishLoading(key);
                }
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
    }

    private static IContributionItem disabled(String text) {
        Action a = new Action(text) {
        };
        a.setEnabled(false);
        return new ActionContributionItem(a);
    }

    private static IContributionItem action(String text, Runnable r) {
        return new ActionContributionItem(new Action(text) {
            @Override
            public void run() {
                r.run();
            }
        });
    }
}
