package io.github.filipeantonio.wfa.flowtemplates.prefs;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.jface.preference.IPreferenceStore;

import io.github.filipeantonio.wfa.flowtemplates.Activator;

/** Defaults: Designer session, no template package yet (setup wizard), root "templates", no profiles (a localhost one is created on first use). */
public class PreferenceInitializer extends AbstractPreferenceInitializer {

    @Override
    public void initializeDefaultPreferences() {
        IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        store.setDefault(PreferenceConstants.PROFILES, "[]");
        store.setDefault(PreferenceConstants.CUSTOM_PACKAGES, "");
        store.setDefault(PreferenceConstants.CUSTOM_ROOT, PreferenceConstants.DEFAULT_CUSTOM_ROOT);
        store.setDefault(PreferenceConstants.USE_DESIGNER_CONNECTION, true);
        store.setDefault(PreferenceConstants.SETUP_OFFERED, false);
    }
}
