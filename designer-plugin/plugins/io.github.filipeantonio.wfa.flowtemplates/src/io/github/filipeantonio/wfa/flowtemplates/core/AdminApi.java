package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Typed client for the {@code wfa.templates.admin} services (API version 1).
 * All calls block: run them in a background job, never on the UI thread.
 */
public class AdminApi {

    /** Admin API version this plugin was written for. */
    public static final int SUPPORTED_API_VERSION = 1;

    static final String FOLDER = "wfa.templates.admin:";

    private final IsClient client;

    public AdminApi(IsClient client) {
        this.client = client;
    }

    public IsConnection getConnection() {
        return client.getConnection();
    }

    // ------------------------------------------------------------- results

    /** Templates plus non-fatal warnings (e.g. a custom package that does not exist). */
    public static final class Listing {
        public final List<TemplateInfo> templates;
        public final List<String> warnings;

        Listing(List<TemplateInfo> templates, List<String> warnings) {
            this.templates = Collections.unmodifiableList(templates);
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    public static final class TemplateSource {
        public final String sourcePackage;
        public final String nodeNdf;
        public final String flowXml;

        TemplateSource(String sourcePackage, String nodeNdf, String flowXml) {
            this.sourcePackage = sourcePackage;
            this.nodeNdf = nodeNdf;
            this.flowXml = flowXml;
        }
    }

    public static final class Created {
        public final String createdService;
        public final String cloneStrategy;
        public final String message;
        public final List<String> warnings;

        Created(String createdService, String cloneStrategy, String message, List<String> warnings) {
            this.createdService = createdService;
            this.cloneStrategy = cloneStrategy;
            this.message = message;
            this.warnings = Collections.unmodifiableList(warnings);
        }
    }

    // ------------------------------------------------------------- calls

    public ServerInfo getInfo() throws IsClientException, AdminException {
        Map<String, Object> r = call("getInfo", new LinkedHashMap<String, Object>(),
                client.getConnection().getReadTimeoutMs());
        int api;
        try {
            api = Integer.parseInt(Json.str(r, "apiVersion").trim());
        } catch (NumberFormatException e) {
            api = 0;
        }
        return new ServerInfo(Json.str(r, "packageVersion"), api, Json.str(r, "isVersion"),
                Json.str(r, "cloneStrategy"), "true".equalsIgnoreCase(Json.str(r, "governanceEnabled")));
    }

    /**
     * Returns a message when the server's admin API is not compatible with this plugin, or null.
     */
    public static String compatibilityProblem(ServerInfo info) {
        if (info.getApiVersion() > SUPPORTED_API_VERSION) {
            return "The server has WfaFlowTemplates " + info.getPackageVersion() + " (API " + info.getApiVersion()
                    + "), newer than this plugin supports (API " + SUPPORTED_API_VERSION + "). Update the Designer plugin.";
        }
        if (info.getApiVersion() < SUPPORTED_API_VERSION) {
            return "The server has an older WfaFlowTemplates package (" + info.getPackageVersion()
                    + "). Update the package on the Integration Server.";
        }
        return null;
    }

    public Listing listTemplates(String customPackages, String customRoot) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        if (customPackages != null && !customPackages.trim().isEmpty()) {
            in.put("customPackages", customPackages.trim());
            if (customRoot != null && !customRoot.trim().isEmpty()) {
                in.put("customRootNamespace", customRoot.trim());
            }
        }
        Map<String, Object> r = call("listTemplates", in, client.getConnection().getReadTimeoutMs());
        List<TemplateInfo> list = new ArrayList<>();
        for (Map<String, Object> t : Json.objects(r, "templates")) {
            list.add(new TemplateInfo(Json.str(t, "source"), Json.str(t, "sourcePackage"),
                    Json.str(t, "templateService"), Json.str(t, "category"), Json.str(t, "name"),
                    Json.str(t, "description"), fields(t, "inputs"), fields(t, "outputs")));
        }
        return new Listing(list, Json.strings(r, "warnings"));
    }

    public TemplateSource getTemplateSource(TemplateInfo t, String customRoot) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("sourcePackage", t.getSourcePackage());
        in.put("templateService", t.getTemplateService());
        if (customRoot != null && !customRoot.trim().isEmpty()) {
            in.put("customRootNamespace", customRoot.trim());
        }
        Map<String, Object> r = call("getTemplateSource", in, client.getConnection().getReadTimeoutMs());
        return new TemplateSource(Json.str(r, "sourcePackage"), Json.str(r, "nodeNdf"), Json.str(r, "flowXml"));
    }

    public Created instantiateTemplate(TemplateInfo t, String targetPackage, String targetService, String comment)
            throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("sourcePackage", t.getSourcePackage());
        in.put("templateService", t.getTemplateService());
        in.put("targetPackage", targetPackage);
        in.put("targetService", targetService);
        if (comment != null && !comment.trim().isEmpty()) {
            in.put("comment", comment.trim());
        }
        Map<String, Object> r = call("instantiateTemplate", in, client.getConnection().getInstantiateTimeoutMs());
        return new Created(Json.str(r, "createdService"), Json.str(r, "cloneStrategy"), Json.str(r, "message"),
                Json.strings(r, "warnings"));
    }

    // ------------------------------------------------------------- helpers

    private Map<String, Object> call(String service, Map<String, Object> in, int timeout)
            throws IsClientException, AdminException {
        Map<String, Object> r = client.invoke(FOLDER + service, in, timeout);
        if (!r.containsKey("success")) {
            throw new IsClientException(IsClientException.Kind.PROTOCOL,
                    "Response of " + service + " has no 'success' field: is this the WfaFlowTemplates package?");
        }
        if (!"true".equalsIgnoreCase(Json.str(r, "success"))) {
            throw new AdminException(Json.str(r, "errorCode"), Json.str(r, "message"));
        }
        return r;
    }

    private static List<FieldInfo> fields(Map<String, Object> t, String key) {
        List<FieldInfo> out = new ArrayList<>();
        for (Map<String, Object> f : Json.objects(t, key)) {
            int dim;
            try {
                dim = Integer.parseInt(Json.str(f, "dimension").trim());
            } catch (NumberFormatException e) {
                dim = 0;
            }
            out.add(new FieldInfo(Json.str(f, "name"), Json.str(f, "type"), dim));
        }
        return out;
    }
}
