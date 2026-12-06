package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * One connection profile to an Integration Server. Immutable; use {@link Builder}.
 *
 * The password is never serialized by {@link #toJson()}: the plugin keeps it in Eclipse
 * Secure Storage, keyed by {@link #getId()}.
 */
public final class IsConnection {

    private final String id;
    private final String name;
    private final String serverAlias;
    private final boolean https;
    private final String host;
    private final int port;
    private final String user;
    private final String password;
    private final boolean allowSelfSigned;
    private final String pinnedFingerprint;
    private final int connectTimeoutMs;
    private final int readTimeoutMs;
    private final int instantiateTimeoutMs;
    private final boolean isDefault;

    private IsConnection(Builder b) {
        this.id = b.id == null || b.id.isEmpty() ? UUID.randomUUID().toString() : b.id;
        this.name = b.name;
        this.serverAlias = b.serverAlias == null ? "" : b.serverAlias.trim();
        this.https = b.https;
        this.host = b.host == null ? "localhost" : b.host.trim();
        this.port = b.port;
        this.user = b.user == null ? "" : b.user;
        this.password = b.password == null ? "" : b.password;
        this.allowSelfSigned = b.allowSelfSigned;
        this.pinnedFingerprint = b.pinnedFingerprint == null ? "" : b.pinnedFingerprint;
        this.connectTimeoutMs = b.connectTimeoutMs;
        this.readTimeoutMs = b.readTimeoutMs;
        this.instantiateTimeoutMs = b.instantiateTimeoutMs;
        this.isDefault = b.isDefault;
    }

    public String getId() { return id; }
    public String getName() { return name == null || name.isEmpty() ? host + ":" + port : name; }
    public String getServerAlias() { return serverAlias; }
    public boolean isHttps() { return https; }
    public String getHost() { return host; }
    public int getPort() { return port; }
    public String getUser() { return user; }
    public String getPassword() { return password; }
    public boolean isAllowSelfSigned() { return allowSelfSigned; }
    public String getPinnedFingerprint() { return pinnedFingerprint; }
    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public int getReadTimeoutMs() { return readTimeoutMs; }
    public int getInstantiateTimeoutMs() { return instantiateTimeoutMs; }
    public boolean isDefault() { return isDefault; }

    public String baseUrl() {
        return (https ? "https" : "http") + "://" + host + ":" + port;
    }

    /** Short label for dialogs, e.g. "DEV (https://dev-is:5543)". */
    public String describe() {
        return getName() + " (" + baseUrl() + ")";
    }

    public Builder toBuilder() {
        return new Builder().id(id).name(name).serverAlias(serverAlias).https(https).host(host).port(port)
                .user(user).password(password).allowSelfSigned(allowSelfSigned).pinnedFingerprint(pinnedFingerprint)
                .connectTimeoutMs(connectTimeoutMs).readTimeoutMs(readTimeoutMs)
                .instantiateTimeoutMs(instantiateTimeoutMs).isDefault(isDefault);
    }

    /** Serializes everything except the password. */
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name == null ? "" : name);
        m.put("serverAlias", serverAlias);
        m.put("protocol", https ? "https" : "http");
        m.put("host", host);
        m.put("port", (long) port);
        m.put("user", user);
        m.put("allowSelfSigned", allowSelfSigned);
        m.put("pinnedFingerprint", pinnedFingerprint);
        m.put("connectTimeoutMs", (long) connectTimeoutMs);
        m.put("readTimeoutMs", (long) readTimeoutMs);
        m.put("instantiateTimeoutMs", (long) instantiateTimeoutMs);
        m.put("default", isDefault);
        return m;
    }

    public static IsConnection fromJson(Map<String, Object> m, String password) {
        return new Builder()
                .id(Json.str(m, "id"))
                .name(Json.str(m, "name"))
                .serverAlias(Json.str(m, "serverAlias"))
                .https("https".equalsIgnoreCase(Json.str(m, "protocol")))
                .host(Json.str(m, "host"))
                .port(toInt(m.get("port"), 5555))
                .user(Json.str(m, "user"))
                .password(password)
                .allowSelfSigned(Boolean.TRUE.equals(m.get("allowSelfSigned")))
                .pinnedFingerprint(Json.str(m, "pinnedFingerprint"))
                .connectTimeoutMs(toInt(m.get("connectTimeoutMs"), Builder.DEFAULT_CONNECT_TIMEOUT))
                .readTimeoutMs(toInt(m.get("readTimeoutMs"), Builder.DEFAULT_READ_TIMEOUT))
                .instantiateTimeoutMs(toInt(m.get("instantiateTimeoutMs"), Builder.DEFAULT_INSTANTIATE_TIMEOUT))
                .isDefault(Boolean.TRUE.equals(m.get("default")))
                .build();
    }

    private static int toInt(Object v, int def) {
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        try {
            return v == null ? def : Integer.parseInt(v.toString().trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }

    /** Builder with the defaults of the briefing (section 5.2). */
    public static final class Builder {
        public static final int DEFAULT_CONNECT_TIMEOUT = 3000;
        public static final int DEFAULT_READ_TIMEOUT = 10000;
        public static final int DEFAULT_INSTANTIATE_TIMEOUT = 30000;

        private String id;
        private String name;
        private String serverAlias;
        private boolean https;
        private String host = "localhost";
        private int port = 5555;
        private String user = "Administrator";
        private String password;
        private boolean allowSelfSigned;
        private String pinnedFingerprint;
        private int connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT;
        private int readTimeoutMs = DEFAULT_READ_TIMEOUT;
        private int instantiateTimeoutMs = DEFAULT_INSTANTIATE_TIMEOUT;
        private boolean isDefault;

        public Builder id(String v) { id = v; return this; }
        public Builder name(String v) { name = v; return this; }
        public Builder serverAlias(String v) { serverAlias = v; return this; }
        public Builder https(boolean v) { https = v; return this; }
        public Builder host(String v) { host = v; return this; }
        public Builder port(int v) { port = v; return this; }
        public Builder user(String v) { user = v; return this; }
        public Builder password(String v) { password = v; return this; }
        public Builder allowSelfSigned(boolean v) { allowSelfSigned = v; return this; }
        public Builder pinnedFingerprint(String v) { pinnedFingerprint = v; return this; }
        public Builder connectTimeoutMs(int v) { connectTimeoutMs = v; return this; }
        public Builder readTimeoutMs(int v) { readTimeoutMs = v; return this; }
        public Builder instantiateTimeoutMs(int v) { instantiateTimeoutMs = v; return this; }
        public Builder isDefault(boolean v) { isDefault = v; return this; }

        public IsConnection build() {
            return new IsConnection(this);
        }
    }
}
