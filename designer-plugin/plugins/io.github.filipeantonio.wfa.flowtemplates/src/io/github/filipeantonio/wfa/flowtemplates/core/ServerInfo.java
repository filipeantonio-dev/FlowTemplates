package io.github.filipeantonio.wfa.flowtemplates.core;

/** Result of {@code wfa.templates.admin:getInfo}. */
public final class ServerInfo {

    private final String packageVersion;
    private final int apiVersion;
    private final String isVersion;
    private final String cloneStrategy;
    private final boolean governanceEnabled;

    public ServerInfo(String packageVersion, int apiVersion, String isVersion, String cloneStrategy,
            boolean governanceEnabled) {
        this.packageVersion = packageVersion;
        this.apiVersion = apiVersion;
        this.isVersion = isVersion;
        this.cloneStrategy = cloneStrategy;
        this.governanceEnabled = governanceEnabled;
    }

    public String getPackageVersion() { return packageVersion; }
    public int getApiVersion() { return apiVersion; }
    public String getIsVersion() { return isVersion; }
    public String getCloneStrategy() { return cloneStrategy; }
    public boolean isGovernanceEnabled() { return governanceEnabled; }

    @Override
    public String toString() {
        return "WfaFlowTemplates " + packageVersion + " (API " + apiVersion + "), IS " + isVersion
                + ", clone strategy " + cloneStrategy + ", governance " + (governanceEnabled ? "on" : "off");
    }
}
