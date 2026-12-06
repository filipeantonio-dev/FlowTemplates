package io.github.filipeantonio.wfa.flowtemplates.ui;

import io.github.filipeantonio.wfa.flowtemplates.core.IsClient;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;
import io.github.filipeantonio.wfa.flowtemplates.prefs.ConnectionProfiles;
import io.github.filipeantonio.wfa.flowtemplates.prefs.Settings;

/**
 * Chooses how to reach the Integration Server of a selection: Designer's own session with the
 * selected node's server (default), otherwise the matching HTTP connection profile.
 */
public final class Connections {

    private static volatile IsInvoker last;

    private Connections() {
    }

    public static IsInvoker forContext(SelectionContext ctx) {
        IsInvoker inv = null;
        if (ctx != null && !ctx.isLocalDev() && Settings.useDesignerConnection()) {
            inv = DesignerConnection.forNode(ctx.getNode());
        }
        if (inv == null) {
            inv = new IsClient(ConnectionProfiles.resolve(ctx == null ? null : ctx.getServerAlias()));
        }
        last = inv;
        return inv;
    }

    /** Server used most recently (setup wizard opened from the preferences), else the default profile. */
    public static IsInvoker lastUsed() {
        IsInvoker l = last;
        return l != null ? l : new IsClient(ConnectionProfiles.resolve(null));
    }
}
