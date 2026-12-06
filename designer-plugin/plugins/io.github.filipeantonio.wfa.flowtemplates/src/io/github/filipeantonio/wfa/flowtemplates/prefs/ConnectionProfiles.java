package io.github.filipeantonio.wfa.flowtemplates.prefs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.preference.IPersistentPreferenceStore;
import org.eclipse.jface.preference.IPreferenceStore;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.IsConnection;
import io.github.filipeantonio.wfa.flowtemplates.core.Json;

/**
 * Loads and saves connection profiles. Everything except the password goes to the preference
 * store (JSON); passwords go to Eclipse Secure Storage (encrypted), one node per profile id.
 */
public final class ConnectionProfiles {

    /** Id of the built-in profile used until the user saves profiles. */
    public static final String DEFAULT_PROFILE_ID = "default-local";

    private ConnectionProfiles() {
    }

    /** All profiles. If none is configured, returns a single default localhost profile (not saved). */
    @SuppressWarnings("unchecked")
    public static List<IsConnection> load() {
        IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        List<IsConnection> out = new ArrayList<>();
        try {
            Object parsed = Json.parse(store.getString(PreferenceConstants.PROFILES));
            if (parsed instanceof List) {
                for (Object o : (List<Object>) parsed) {
                    if (o instanceof Map) {
                        Map<String, Object> m = (Map<String, Object>) o;
                        out.add(IsConnection.fromJson(m, readPassword(Json.str(m, "id"))));
                    }
                }
            }
        } catch (IllegalArgumentException e) {
            Activator.warn("Invalid connection profiles in preferences; using defaults", e);
        }
        if (out.isEmpty()) {
            // Fixed id: the template cache is keyed by profile id, a random one would never hit.
            out.add(new IsConnection.Builder().id(DEFAULT_PROFILE_ID).name("Local IS").host("localhost").port(5555)
                    .user("Administrator").password(readPassword(DEFAULT_PROFILE_ID)).isDefault(true).build());
        }
        return out;
    }

    /** Saves all profiles, their passwords, and removes passwords of deleted profiles. */
    public static void save(List<IsConnection> profiles) {
        List<Object> json = new ArrayList<>();
        for (IsConnection c : profiles) {
            json.add(c.toJson());
        }
        IPreferenceStore store = Activator.getDefault().getPreferenceStore();
        store.setValue(PreferenceConstants.PROFILES, Json.write(json));
        if (store instanceof IPersistentPreferenceStore) {
            try {
                ((IPersistentPreferenceStore) store).save();
            } catch (java.io.IOException e) {
                Activator.error("Could not save WfaFlowTemplates preferences", e);
            }
        }

        ISecurePreferences root = secureRoot();
        if (root == null) {
            Activator.warn("Eclipse Secure Storage is not available: passwords were not saved", null);
            return;
        }
        try {
            List<String> ids = new ArrayList<>();
            for (IsConnection c : profiles) {
                ids.add(c.getId());
                root.node(c.getId()).put("password", c.getPassword(), true);
            }
            for (String child : root.childrenNames()) {
                if (!ids.contains(child)) {
                    root.node(child).removeNode();
                }
            }
            root.flush();
        } catch (StorageException | java.io.IOException e) {
            Activator.error("Could not save passwords to Secure Storage", e);
        }
    }

    /**
     * Profile to use for a Designer server alias: the one whose alias matches (case-insensitive),
     * otherwise the default profile, otherwise the first.
     */
    public static IsConnection resolve(String serverAlias) {
        List<IsConnection> all = load();
        if (serverAlias != null && !serverAlias.isEmpty()) {
            for (IsConnection c : all) {
                if (c.getServerAlias().equalsIgnoreCase(serverAlias)) {
                    return c;
                }
            }
        }
        for (IsConnection c : all) {
            if (c.isDefault()) {
                return c;
            }
        }
        return all.get(0);
    }

    /** Replaces one profile (same id) and saves. */
    public static void update(IsConnection changed) {
        List<IsConnection> all = load();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getId().equals(changed.getId())) {
                all.set(i, changed);
                save(all);
                return;
            }
        }
        all.add(changed);
        save(all);
    }

    public static String customPackages() {
        return Activator.getDefault().getPreferenceStore().getString(PreferenceConstants.CUSTOM_PACKAGES).trim();
    }

    public static String customRoot() {
        String r = Activator.getDefault().getPreferenceStore().getString(PreferenceConstants.CUSTOM_ROOT).trim();
        return r.isEmpty() ? PreferenceConstants.DEFAULT_CUSTOM_ROOT : r;
    }

    private static String readPassword(String id) {
        if (id == null || id.isEmpty()) {
            return "";
        }
        ISecurePreferences root = secureRoot();
        if (root == null) {
            return "";
        }
        try {
            return root.nodeExists(id) ? root.node(id).get("password", "") : "";
        } catch (StorageException e) {
            Activator.warn("Could not read password from Secure Storage", e);
            return "";
        }
    }

    private static ISecurePreferences secureRoot() {
        ISecurePreferences def = SecurePreferencesFactory.getDefault();
        return def == null ? null : def.node(PreferenceConstants.SECURE_NODE);
    }
}
