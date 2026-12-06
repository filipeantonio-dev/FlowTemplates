package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Typed client for the {@code wfa.templates.admin} services (API version 2).
 * All calls block: run them in a background job, never on the UI thread.
 */
public class AdminApi {

    /** Admin API version this plugin was written for. */
    public static final int SUPPORTED_API_VERSION = 2;

    public static final String PACKAGE_NAME = "WfaFlowTemplates";

    static final String FOLDER = "wfa.templates.admin:";

    /** Built-in service that loads a package directory copied into packages/ (IS Admin "Activate"). */
    public static final String ACTIVATE_SERVICE = "wm.server.packages:packageActivate";

    private final IsInvoker invoker;

    public AdminApi(IsInvoker invoker) {
        this.invoker = invoker;
    }

    public IsInvoker getInvoker() {
        return invoker;
    }

    // ------------------------------------------------------------- results

    /** Templates plus non-fatal warnings (e.g. a template package that does not exist). */
    public static final class Listing {
        public final List<TemplateInfo> templates;
        public final List<String> warnings;
        /** The response as received, kept so the listing can be persisted and restored. */
        public final Map<String, Object> raw;

        Listing(List<TemplateInfo> templates, List<String> warnings, Map<String, Object> raw) {
            this.templates = Collections.unmodifiableList(templates);
            this.warnings = Collections.unmodifiableList(warnings);
            this.raw = raw;
        }

        /** Rebuilds a listing from a (persisted) listTemplates response. */
        public static Listing fromResponse(Map<String, Object> r) {
            List<TemplateInfo> list = new ArrayList<>();
            for (Map<String, Object> t : Json.objects(r, "templates")) {
                list.add(new TemplateInfo(Json.str(t, "sourcePackage"), Json.str(t, "templateService"),
                        Json.str(t, "category"), Json.str(t, "name"), Json.str(t, "description"),
                        fields(t, "inputs"), fields(t, "outputs")));
            }
            Map<String, Object> keep = new LinkedHashMap<>();
            keep.put("templates", r.get("templates") == null ? new ArrayList<Object>() : r.get("templates"));
            keep.put("warnings", r.get("warnings") == null ? new ArrayList<Object>() : r.get("warnings"));
            return new Listing(list, Json.strings(r, "warnings"), keep);
        }
    }

    public static final class TemplateSource {
        public final String sourcePackage;
        public final String nodeNdf;
        public final String flowXml;
        /** Designer 12.1 flow.flow source, or null for templates in the classic format. */
        public final String flowSource;

        TemplateSource(String sourcePackage, String nodeNdf, String flowXml) {
            this(sourcePackage, nodeNdf, flowXml, null);
        }

        TemplateSource(String sourcePackage, String nodeNdf, String flowXml, String flowSource) {
            this.sourcePackage = sourcePackage;
            this.nodeNdf = nodeNdf;
            this.flowXml = flowXml;
            this.flowSource = flowSource == null || flowSource.isEmpty() ? null : flowSource;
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
        Map<String, Object> r = call("getInfo", new LinkedHashMap<String, Object>(), invoker.readTimeoutMs());
        return new ServerInfo(Json.str(r, "packageVersion"), integer(Json.str(r, "apiVersion")),
                Json.str(r, "isVersion"), Json.str(r, "cloneStrategy"));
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
                    + "). Use 'Set up...' to update it.";
        }
        return null;
    }

    public Listing listTemplates(String templatePackages, String templateRoot) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("templatePackages", templatePackages == null ? "" : templatePackages.trim());
        putIfSet(in, "templateRoot", templateRoot);
        return Listing.fromResponse(call("listTemplates", in, invoker.readTimeoutMs()));
    }

    public TemplateSource getTemplateSource(TemplateInfo t, String templateRoot) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("sourcePackage", t.getSourcePackage());
        in.put("templateService", t.getTemplateService());
        putIfSet(in, "templateRoot", templateRoot);
        Map<String, Object> r = call("getTemplateSource", in, invoker.readTimeoutMs());
        return new TemplateSource(Json.str(r, "sourcePackage"), Json.str(r, "nodeNdf"), Json.str(r, "flowXml"),
                Json.str(r, "flowSource"));
    }

    public Created instantiateTemplate(TemplateInfo t, String templateRoot, String targetPackage, String targetService,
            String comment) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("sourcePackage", t.getSourcePackage());
        in.put("templateService", t.getTemplateService());
        putIfSet(in, "templateRoot", templateRoot);
        in.put("targetPackage", targetPackage);
        in.put("targetService", targetService);
        putIfSet(in, "comment", comment);
        Map<String, Object> r = call("instantiateTemplate", in, invoker.longTimeoutMs());
        return new Created(Json.str(r, "createdService"), Json.str(r, "cloneStrategy"), Json.str(r, "message"),
                Json.strings(r, "warnings"));
    }

    /** Enabled, non-Wm packages that can hold templates. */
    public List<String> listPackages() throws IsClientException, AdminException {
        return Json.strings(call("listPackages", new LinkedHashMap<String, Object>(), invoker.readTimeoutMs()), "packages");
    }

    public String createTemplatePackage(String packageName) throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("packageName", packageName);
        return Json.str(call("createTemplatePackage", in, invoker.longTimeoutMs()), "message");
    }

    /** Creates the root namespace folders in the template package when missing; returns those created. */
    public List<String> prepareTemplateRoot(String targetPackage, String templateRoot)
            throws IsClientException, AdminException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("targetPackage", targetPackage);
        putIfSet(in, "templateRoot", templateRoot);
        return Json.strings(call("prepareTemplateRoot", in, invoker.longTimeoutMs()), "created");
    }

    /** Loads a package directory that was copied into the server's packages folder. */
    public void activatePackage(String packageName) throws IsClientException {
        Map<String, Object> in = new LinkedHashMap<>();
        in.put("package", packageName);
        invoker.invoke(ACTIVATE_SERVICE, in, invoker.longTimeoutMs());
    }

    // ------------------------------------------------------------- helpers

    private static void putIfSet(Map<String, Object> in, String key, String value) {
        if (value != null && !value.trim().isEmpty()) {
            in.put(key, value.trim());
        }
    }

    private Map<String, Object> call(String service, Map<String, Object> in, int timeout)
            throws IsClientException, AdminException {
        Map<String, Object> r = invoker.invoke(FOLDER + service, in, timeout);
        if (!r.containsKey("success")) {
            throw new IsClientException(IsClientException.Kind.PROTOCOL,
                    "Response of " + service + " has no 'success' field: is this the WfaFlowTemplates package?");
        }
        if (!"true".equalsIgnoreCase(Json.str(r, "success"))) {
            throw new AdminException(Json.str(r, "errorCode"), Json.str(r, "message"));
        }
        return r;
    }

    private static int integer(String s) {
        try {
            return Integer.parseInt(s == null ? "" : s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<FieldInfo> fields(Map<String, Object> t, String key) {
        List<FieldInfo> out = new ArrayList<>();
        for (Map<String, Object> f : Json.objects(t, key)) {
            out.add(new FieldInfo(Json.str(f, "name"), Json.str(f, "type"), integer(Json.str(f, "dimension"))));
        }
        return out;
    }
}
