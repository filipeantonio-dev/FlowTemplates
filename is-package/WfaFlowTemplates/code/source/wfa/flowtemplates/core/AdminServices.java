package wfa.flowtemplates.core;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import com.wm.data.IData;

/**
 * Implementation of the {@code wfa.templates.admin} services. The IS Java services in
 * {@code wfa/templates/admin.java} are one-line delegates to these methods, which keeps
 * the logic testable outside the Integration Server.
 *
 * Every service writes {@code success}, {@code errorCode} and {@code message}. Business
 * errors never surface as ServiceException (briefing, section 4.3).
 */
public final class AdminServices {

    /** Increment when inputs/outputs of the admin services change incompatibly. */
    public static final int API_VERSION = 1;

    public static final String DEFAULT_CUSTOM_ROOT = "templates";

    private AdminServices() {
    }

    private interface Body {
        void run(IData pipeline, List<String> warnings) throws Exception;
    }

    private static void execute(String service, IData pipeline, Body body) {
        List<String> warnings = new ArrayList<String>();
        try {
            body.run(pipeline, warnings);
            Pipeline.put(pipeline, "success", "true");
            Pipeline.put(pipeline, "errorCode", "");
            if (Pipeline.getString(pipeline, "message") == null) {
                Pipeline.put(pipeline, "message", "OK");
            }
        } catch (FlowTemplatesException e) {
            Pipeline.put(pipeline, "success", "false");
            Pipeline.put(pipeline, "errorCode", e.getCode().name());
            Pipeline.put(pipeline, "message", e.getMessage());
        } catch (Throwable t) {
            ServerEnv.error(service + " failed", t);
            Pipeline.put(pipeline, "success", "false");
            Pipeline.put(pipeline, "errorCode", ErrorCode.INTERNAL_ERROR.name());
            Pipeline.put(pipeline, "message", "Internal error: " + t);
        }
        Pipeline.put(pipeline, "warnings", Pipeline.stringList(warnings));
    }

    // ================================================================ getInfo

    public static void getInfo(IData pipeline) {
        execute("getInfo", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String strategy;
                try {
                    strategy = TemplateCloner.Factory.create(cfg).id();
                } catch (FlowTemplatesException e) {
                    strategy = "unavailable";
                    w.add(e.getMessage());
                }
                Pipeline.put(p, "packageVersion", Packages.version(ServerEnv.PACKAGE_NAME));
                Pipeline.put(p, "apiVersion", String.valueOf(API_VERSION));
                Pipeline.put(p, "isVersion", ServerEnv.isVersion());
                Pipeline.put(p, "cloneStrategy", strategy);
                Pipeline.put(p, "governanceEnabled", String.valueOf(cfg.governanceEnabled()));
            }
        });
    }

    // ========================================================== listTemplates

    public static void listTemplates(IData pipeline) {
        execute("listTemplates", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String root = Pipeline.getString(p, "customRootNamespace", DEFAULT_CUSTOM_ROOT);
                List<String> customPackages = PackageConfig.splitList(Pipeline.getString(p, "customPackages"));

                List<IData> out = new ArrayList<IData>();
                for (TemplateCatalog.Template t : TemplateCatalog.listBase()) {
                    out.add(t.toIData());
                }

                if (!customPackages.isEmpty()) {
                    String reason = NameRules.validateCustomRoot(root);
                    if (reason != null) {
                        throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "customRootNamespace: " + reason);
                    }
                    List<String> allowed = cfg.allowedCustomPackages();
                    for (String pkg : customPackages) {
                        if (!NameRules.isValidPackageName(pkg) || !Packages.exists(pkg)) {
                            w.add("Custom package '" + pkg + "' does not exist; skipped");
                        } else if (Packages.isReserved(pkg)) {
                            w.add("Package '" + pkg + "' cannot hold custom templates; skipped");
                        } else if (!Packages.isEnabled(pkg)) {
                            w.add("Custom package '" + pkg + "' is disabled; skipped");
                        } else if (!allowed.isEmpty() && !allowed.contains(pkg)) {
                            w.add("Custom package '" + pkg + "' is not in custom.allowedPackages; skipped");
                        } else {
                            List<TemplateCatalog.Template> found = TemplateCatalog.listCustom(pkg, root);
                            if (found.isEmpty()) {
                                w.add("No Flow services found under " + root + " in package " + pkg);
                            }
                            for (TemplateCatalog.Template t : found) {
                                out.add(t.toIData());
                            }
                        }
                    }
                }
                Pipeline.put(p, "templates", Pipeline.docList(out));
                Pipeline.put(p, "message", out.size() + " template(s) found");
            }
        });
    }

    // ====================================================== getTemplateSource

    public static void getTemplateSource(IData pipeline) {
        execute("getTemplateSource", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String svc = required(p, "templateService");
                String reason = NameRules.validateServiceName(svc);
                if (reason != null) {
                    throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "templateService: " + reason);
                }
                TemplateCatalog.Template t = TemplateCatalog.find(Pipeline.getString(p, "sourcePackage"), svc);
                TemplateCatalog.assertListable(t, cfg);
                if (TemplateCatalog.SOURCE_CUSTOM.equals(t.source)) {
                    String root = Pipeline.getString(p, "customRootNamespace", DEFAULT_CUSTOM_ROOT);
                    if (!svc.startsWith(root + ".") && !svc.startsWith(root + ":")) {
                        throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                                svc + " is not below the custom root namespace " + root);
                    }
                }
                File ndf = safeFile(t, "node.ndf");
                File flow = safeFile(t, "flow.xml");
                Pipeline.put(p, "sourcePackage", t.sourcePackage);
                Pipeline.put(p, "nodeNdf", new String(Files.readAllBytes(ndf.toPath()), StandardCharsets.UTF_8));
                Pipeline.put(p, "flowXml", new String(Files.readAllBytes(flow.toPath()), StandardCharsets.UTF_8));
                Pipeline.put(p, "encoding", "UTF-8");
            }
        });
    }

    /** Resolves a template file and checks it stays inside packages/<pkg>/ns (path traversal guard). */
    private static File safeFile(TemplateCatalog.Template t, String name) throws Exception {
        File nsRoot = Packages.nsDir(t.sourcePackage).getCanonicalFile();
        File f = new File(t.dir, name).getCanonicalFile();
        if (!f.getPath().startsWith(nsRoot.getPath() + File.separator)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Invalid template path");
        }
        if (!f.isFile()) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Template file " + name + " is missing");
        }
        return f;
    }

    // ==================================================== instantiateTemplate

    public static void instantiateTemplate(IData pipeline) {
        execute("instantiateTemplate", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String templateService = required(p, "templateService");
                String targetPackage = required(p, "targetPackage");
                String targetService = required(p, "targetService");
                String sourcePackage = Pipeline.getString(p, "sourcePackage");
                String comment = Pipeline.getString(p, "comment");

                // 1. Format of the new name.
                String reason = NameRules.validateServiceName(targetService);
                if (reason != null) {
                    throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "targetService: " + reason);
                }
                // 2. Target package exists and is enabled.
                if (!Packages.exists(targetPackage)) {
                    throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_NOT_FOUND,
                            "Package " + targetPackage + " does not exist");
                }
                if (!Packages.isEnabled(targetPackage)) {
                    throw new FlowTemplatesException(ErrorCode.PACKAGE_DISABLED,
                            "Package " + targetPackage + " is disabled");
                }
                // 3. Target package is not protected.
                if (Packages.isReserved(targetPackage) || cfg.blockedTargetPackages().contains(targetPackage)) {
                    throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_BLOCKED,
                            "Services cannot be created in package " + targetPackage);
                }
                // 4. Template exists and is a listable Flow service.
                TemplateCatalog.Template t = TemplateCatalog.find(sourcePackage, templateService);
                TemplateCatalog.assertListable(t, cfg);
                // 5. Name not used anywhere in the namespace.
                String owner = Packages.findNodeOwner(targetService);
                if (owner != null) {
                    throw new FlowTemplatesException(ErrorCode.TARGET_EXISTS,
                            targetService + " already exists (package " + owner + ")");
                }
                // 6. No intermediate folder is actually a service.
                String folder = NameRules.folderOf(targetService);
                StringBuilder prefix = new StringBuilder();
                for (String seg : folder.split("\\.")) {
                    if (prefix.length() > 0) {
                        prefix.append('.');
                    }
                    prefix.append(seg);
                    String svcOwner = Packages.findServiceAtFolderPath(prefix.toString());
                    if (svcOwner != null) {
                        throw new FlowTemplatesException(ErrorCode.TARGET_EXISTS,
                                prefix + " is a service (package " + svcOwner + "), not a folder");
                    }
                }

                TemplateCloner cloner = TemplateCloner.Factory.create(cfg);
                cloner.cloneTemplate(t, targetPackage, targetService, comment, w);

                ServerEnv.info(ServerEnv.currentUser() + " created " + targetPackage + "/" + targetService
                        + " from " + t.sourcePackage + "/" + t.templateService + " (strategy " + cloner.id() + ")");
                Pipeline.put(p, "createdService", targetService);
                Pipeline.put(p, "cloneStrategy", cloner.id());
                Pipeline.put(p, "message", "Created " + targetService + " in package " + targetPackage);
            }
        });
    }

    // ====================================================== startup/governance

    /** Startup service. Never throws, never blocks package loading. */
    public static void onStartup(IData pipeline) {
        try {
            ServerEnv.info("Loading WfaFlowTemplates " + Packages.version(ServerEnv.PACKAGE_NAME)
                    + " (API " + API_VERSION + ")");
            for (Governance.Report r : new Governance.Report[] {
                    Governance.ensureExecuteAcls(false), Governance.onStartup(PackageConfig.load())}) {
                for (String a : r.actions) {
                    ServerEnv.info(a);
                }
                for (String warn : r.warnings) {
                    ServerEnv.warn(warn);
                }
            }
        } catch (Throwable t) {
            ServerEnv.error("Startup service failed (package loading continues)", t);
        }
    }

    public static void applyGovernance(IData pipeline) {
        execute("applyGovernance", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                String mode = Pipeline.getString(p, "mode", "apply");
                Governance.Report r;
                if ("apply".equalsIgnoreCase(mode)) {
                    Governance.Report exec = Governance.ensureExecuteAcls(true);
                    r = Governance.apply(PackageConfig.load(), new Governance.Report());
                    r.actions.addAll(0, exec.actions);
                    r.warnings.addAll(0, exec.warnings);
                } else if ("remove".equalsIgnoreCase(mode)) {
                    r = Governance.remove();
                } else {
                    throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "mode must be 'apply' or 'remove'");
                }
                w.addAll(r.warnings);
                for (String warn : r.warnings) {
                    ServerEnv.warn(warn);
                }
                Pipeline.put(p, "actions", Pipeline.stringList(r.actions));
                Pipeline.put(p, "message", "Governance " + mode.toLowerCase() + ": " + r.actions.size()
                        + " action(s), " + r.warnings.size() + " warning(s)");
            }
        });
    }

    // ---------------------------------------------------------------- helpers

    private static String required(IData p, String key) throws FlowTemplatesException {
        String v = Pipeline.getString(p, key);
        if (v == null) {
            throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, key + " is required");
        }
        return v;
    }
}
