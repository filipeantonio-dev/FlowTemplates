package io.github.filipeantonio.wfa.flowtemplates.prefs;

/** Preference keys (instance scope of the plug-in). */
public final class PreferenceConstants {

    private PreferenceConstants() {
    }

    public static final String PAGE_ID = "io.github.filipeantonio.wfa.flowtemplates.preferences";

    /** JSON array of connection profiles, without passwords. */
    public static final String PROFILES = "connectionProfiles";

    /** Comma-separated customer template packages. */
    public static final String CUSTOM_PACKAGES = "customTemplatePackages";

    /** Root namespace of the custom templates. */
    public static final String CUSTOM_ROOT = "customRootNamespace";

    public static final String DEFAULT_CUSTOM_ROOT = "templates";

    /** Secure storage node; one child per profile id, key "password". */
    public static final String SECURE_NODE = "/io.github.filipeantonio.wfa.flowtemplates/profiles";
}
