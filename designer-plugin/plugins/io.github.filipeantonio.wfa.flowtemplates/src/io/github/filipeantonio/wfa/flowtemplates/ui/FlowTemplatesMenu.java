package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.ActionContributionItem;
import org.eclipse.jface.action.IContributionItem;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.ui.actions.CompoundContributionItem;

import io.github.filipeantonio.wfa.flowtemplates.core.AdminApi;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateCache;
import io.github.filipeantonio.wfa.flowtemplates.core.TemplateInfo;
import io.github.filipeantonio.wfa.flowtemplates.prefs.Settings;

/**
 * Dynamic content of the "Flow Templates" context menu.
 *
 * The templates are shown immediately: the last known listing is cached (also across Designer
 * restarts) and refreshed in the background when older than 30 seconds; selecting a package or
 * folder in the Package Navigator already pre-loads it ({@link Prefetcher}). Only when nothing was
 * ever loaded for a server does the menu wait (at most 2.5 s) for the first answer.
 *
 * The submenus mirror the folders below the template root namespace.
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
        IsInvoker inv = Connections.forContext(ctx);

        if (!Settings.isConfigured()) {
            items.add(action("Configure Flow Templates...", Ui::openPreferences));
            return items.toArray(new IContributionItem[0]);
        }

        TemplateCache.Entry entry = TemplateLoader.get(inv, TemplateLoader.MENU_WAIT_MS);
        if (entry == null) {
            items.add(disabled("Loading templates from " + inv.describe() + "..."));
        } else if (entry.isError()) {
            addError(items, entry.error, inv);
        } else {
            addTemplates(items, entry.listing, ctx, inv);
        }

        items.add(new Separator());
        items.add(action("Refresh Templates", () -> TemplateLoader.refresh(inv)));
        return items.toArray(new IContributionItem[0]);
    }

    private static void addError(List<IContributionItem> items, Exception error, IsInvoker inv) {
        boolean missing = error instanceof IsClientException
                && ((IsClientException) error).getKind() == IsClientException.Kind.PACKAGE_NOT_INSTALLED;
        if (missing) {
            items.add(disabled("WfaFlowTemplates is not installed on this server"));
            items.add(action("Install...", Ui::openPreferences));
        } else if (error instanceof Ui.IncompatibleServerException) {
            items.add(disabled("WfaFlowTemplates on the server must be updated"));
            items.add(action("Update...", Ui::openPreferences));
        } else {
            items.add(disabled("Templates unavailable"));
            items.add(action("Show details...", () -> Ui.showError(error, inv)));
            items.add(action("Preferences...", Ui::openPreferences));
        }
    }

    /**
     * One submenu per folder below the root (nested as in the Navigator), folders first, then the
     * templates of that folder. With several template packages, one top-level submenu per package.
     */
    static void addTemplates(List<IContributionItem> items, AdminApi.Listing listing, SelectionContext ctx,
            IsInvoker inv) {
        Set<String> packages = new LinkedHashSet<>();
        for (TemplateInfo t : listing.templates) {
            packages.add(t.getSourcePackage());
        }
        boolean perPackage = packages.size() > 1;

        Node top = new Node(null);
        for (TemplateInfo t : listing.templates) {
            Node n = top;
            if (perPackage) {
                n = n.child(t.getSourcePackage());
            }
            for (String seg : t.getCategoryPath()) {
                n = n.child(seg);
            }
            Action a = new Action(t.getName()) {
                @Override
                public void run() {
                    CreateServiceDialog.openAndCreate(t, ctx, inv);
                }
            };
            a.setToolTipText(t.getDescription());
            n.actions.add(a);
        }
        if (listing.templates.isEmpty()) {
            items.add(disabled("No templates found under " + Settings.templateRoot()));
        }
        top.fill(items);
        if (!listing.warnings.isEmpty()) {
            items.add(new Separator());
            items.add(action(listing.warnings.size() + " warning(s)...", () -> MessageDialog.openWarning(Ui.shell(),
                    Ui.TITLE, String.join("\n", listing.warnings))));
        }
    }

    /** Folder tree of the menu. */
    private static final class Node {
        final String label;
        final Map<String, Node> children = new LinkedHashMap<>();
        final List<Action> actions = new ArrayList<>();

        Node(String label) {
            this.label = label;
        }

        Node child(String name) {
            return children.computeIfAbsent(name, Node::new);
        }

        void fill(List<IContributionItem> out) {
            for (Node c : children.values()) {
                MenuManager m = new MenuManager(c.label);
                List<IContributionItem> sub = new ArrayList<>();
                c.fill(sub);
                for (IContributionItem i : sub) {
                    m.add(i);
                }
                out.add(m);
            }
            for (Action a : actions) {
                out.add(new ActionContributionItem(a));
            }
        }
    }

    static IContributionItem disabled(String text) {
        Action a = new Action(text) {
        };
        a.setEnabled(false);
        return new ActionContributionItem(a);
    }

    static IContributionItem action(String text, Runnable r) {
        return new ActionContributionItem(new Action(text) {
            @Override
            public void run() {
                r.run();
            }
        });
    }
}
