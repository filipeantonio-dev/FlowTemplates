package io.github.filipeantonio.wfa.flowtemplates.prefs;

import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;

import io.github.filipeantonio.wfa.flowtemplates.Activator;

/** Designer-level settings of the plug-in (template package(s), root namespace, connection mode). */
public final class Settings {

    private Settings() {
    }

    private static IPreferenceStore store() {
        return Activator.getDefault().getPreferenceStore();
    }

    /** Comma-separated template packages chosen in the setup wizard / preferences. */
    public static String templatePackages() {
        return store().getString(PreferenceConstants.CUSTOM_PACKAGES).trim();
    }

    public static String templateRoot() {
        String r = store().getString(PreferenceConstants.CUSTOM_ROOT).trim();
        return r.isEmpty() ? PreferenceConstants.DEFAULT_CUSTOM_ROOT : r;
    }

    /** True once a template package has been chosen. */
    public static boolean isConfigured() {
        return !templatePackages().isEmpty();
    }

    public static boolean useDesignerConnection() {
        return store().getBoolean(PreferenceConstants.USE_DESIGNER_CONNECTION);
    }

    public static boolean setupOffered() {
        return store().getBoolean(PreferenceConstants.SETUP_OFFERED);
    }

    public static void markSetupOffered() {
        store().setValue(PreferenceConstants.SETUP_OFFERED, true);
        flush();
    }

    public static void saveTemplates(String packages, String root) {
        store().setValue(PreferenceConstants.CUSTOM_PACKAGES, packages == null ? "" : packages.trim());
        store().setValue(PreferenceConstants.CUSTOM_ROOT,
                root == null || root.trim().isEmpty() ? PreferenceConstants.DEFAULT_CUSTOM_ROOT : root.trim());
        store().setValue(PreferenceConstants.SETUP_OFFERED, true);
        flush();
        Activator.getDefault().getCache().clear();
    }

    static void flush() {
        IPreferenceStore s = store();
        if (s instanceof IPersistentPreferenceStore) {
            try {
                ((IPersistentPreferenceStore) s).save();
            } catch (java.io.IOException e) {
                Activator.error("Could not save Flow Templates preferences", e);
            }
        }
    }
}
