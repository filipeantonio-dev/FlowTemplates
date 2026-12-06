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
 * Every service writes {@code success}, {@code errorCode}, {@code message} and {@code warnings}.
 * Business errors never surface as ServiceException.
 *
 * Templates live in the customer's template package(s) below a root namespace; the Designer plugin
 * keeps that configuration and passes it as {@code templatePackages} / {@code templateRoot}.
 */
public final class AdminServices {

    /** Increment when inputs/outputs of the admin services change incompatibly. */
    public static final int API_VERSION = 2;

    public static final String DEFAULT_ROOT = "templates";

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

    /** templateRoot input (alias customRootNamespace), validated. */
    private static String root(IData p) throws FlowTemplatesException {
        String root = Pipeline.getString(p, "templateRoot", Pipeline.getString(p, "customRootNamespace", DEFAULT_ROOT));
        String reason = NameRules.validateCustomRoot(root);
        if (reason != null) {
            throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "templateRoot: " + reason);
        }
        return root;
    }

    /** Validates a template/target package: exists, enabled, not reserved. */
    private static void requireUsablePackage(String pkg) throws FlowTemplatesException {
        if (!Packages.exists(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_NOT_FOUND, "Package " + pkg + " does not exist");
        }
        if (!Packages.isEnabled(pkg)) {
            throw new FlowTemplatesException(ErrorCode.PACKAGE_DISABLED, "Package " + pkg + " is disabled");
        }
        if (Packages.isReserved(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_BLOCKED, "Package " + pkg + " cannot be used");
        }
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
            }
        });
    }

    // ========================================================== listTemplates

    public static void listTemplates(IData pipeline) {
        execute("listTemplates", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String root = root(p);
                List<String> packages = PackageConfig.splitList(
                        Pipeline.getString(p, "templatePackages", Pipeline.getString(p, "customPackages")));
                List<String> allowed = cfg.allowedTemplatePackages();
                List<IData> out = new ArrayList<IData>();
                for (String pkg : packages) {
                    if (!NameRules.isValidPackageName(pkg) || !Packages.exists(pkg)) {
                        w.add("Template package '" + pkg + "' does not exist on this server");
                    } else if (Packages.isReserved(pkg)) {
                        w.add("Package '" + pkg + "' cannot hold templates");
                    } else if (!Packages.isEnabled(pkg)) {
                        w.add("Template package '" + pkg + "' is disabled");
                    } else if (!allowed.isEmpty() && !allowed.contains(pkg)) {
                        w.add("Template package '" + pkg + "' is not in templates.allowedPackages");
                    } else {
                        List<TemplateCatalog.Template> found = TemplateCatalog.list(pkg, root);
                        java.util.Set<String> loaded = Packages.loadedServices(pkg);
                        int n = 0;
                        for (TemplateCatalog.Template t : found) {
                            if (loaded != null && !loaded.contains(t.templateService)) {
                                w.add(t.templateService + " exists in package " + pkg
                                        + " but is not loaded by the Integration Server (invalid node.ndf?): ignored");
                                continue;
                            }
                            out.add(t.toIData());
                            n++;
                        }
                        if (n == 0) {
                            w.add("No Flow services found under " + root + " in package " + pkg);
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
                TemplateCatalog.assertListable(t, root(p), cfg);
                File ndf = safeFile(t, "node.ndf");
                File flow = safeFile(t, "flow.xml");
                Pipeline.put(p, "sourcePackage", t.sourcePackage);
                Pipeline.put(p, "nodeNdf", new String(Files.readAllBytes(ndf.toPath()), StandardCharsets.UTF_8));
                Pipeline.put(p, "flowXml", new String(Files.readAllBytes(flow.toPath()), StandardCharsets.UTF_8));
                File source = new File(t.dir, FlowSource.FILE);
                if (source.isFile()) {
                    Pipeline.put(p, "flowSource", new String(Files.readAllBytes(source.toPath()), StandardCharsets.UTF_8));
                }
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

                String reason = NameRules.validateServiceName(targetService);
                if (reason != null) {
                    throw new FlowTemplatesException(ErrorCode.INVALID_INPUT, "targetService: " + reason);
                }
                requireUsablePackage(targetPackage);
                if (cfg.blockedTargetPackages().contains(targetPackage)) {
                    throw new FlowTemplatesException(ErrorCode.TARGET_PACKAGE_BLOCKED,
                            "Services cannot be created in package " + targetPackage);
                }
                TemplateCatalog.Template t = TemplateCatalog.find(sourcePackage, templateService);
                TemplateCatalog.assertListable(t, Pipeline.getString(p, "templateRoot") == null ? null : root(p), cfg);
                checkFreeName(targetService);

                TemplateCloner cloner = TemplateCloner.Factory.create(cfg);
                cloner.cloneTemplate(t, targetPackage, targetService, comment, w);
                java.util.Set<String> loaded = Packages.loadedServices(targetPackage);
                if (loaded != null && !loaded.contains(targetService)) {
                    File dir = new File(Packages.nsDir(targetPackage), NameRules.toNsPath(targetService));
                    List<File> files = new ArrayList<File>();
                    File[] children = dir.listFiles();
                    if (children != null) {
                        files.add(dir);
                        files.addAll(java.util.Arrays.asList(children));
                    }
                    FileTemplateCloner.rollback(files);
                    ServerEnv.invoke(cfg.reloadService(), Pipeline.doc("package", targetPackage));
                    throw new FlowTemplatesException(ErrorCode.CLONE_FAILED, "The Integration Server did not load "
                            + targetService + " after the package reload; the files were removed. Check the server log "
                            + "and the template's node.ndf (" + t.sourcePackage + "/" + t.templateService + ").");
                }

                ServerEnv.info(ServerEnv.currentUser() + " created " + targetPackage + "/" + targetService
                        + " from " + t.sourcePackage + "/" + t.templateService + " (strategy " + cloner.id() + ")");
                Pipeline.put(p, "createdService", targetService);
                Pipeline.put(p, "cloneStrategy", cloner.id());
                Pipeline.put(p, "message", "Created " + targetService + " in package " + targetPackage);
            }
        });
    }

    /** The name is unused in the whole namespace and no intermediate folder is a service. */
    private static void checkFreeName(String targetService) throws FlowTemplatesException {
        String owner = Packages.findNodeOwner(targetService);
        if (owner != null) {
            throw new FlowTemplatesException(ErrorCode.TARGET_EXISTS, targetService + " already exists (package " + owner + ")");
        }
        StringBuilder prefix = new StringBuilder();
        for (String seg : NameRules.folderOf(targetService).split("\\.")) {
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
    }

    // =========================================================== setup wizard

    /** Enabled, non-Wm packages (excluding WfaFlowTemplates): candidates for the template package. */
    public static void listPackages(IData pipeline) {
        execute("listPackages", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                List<String> out = new ArrayList<String>();
                for (String pkg : Packages.all()) {
                    if (!Packages.isReserved(pkg) && Packages.isEnabled(pkg)) {
                        out.add(pkg);
                    }
                }
                Pipeline.put(p, "packages", Pipeline.stringList(out));
            }
        });
    }

    /** Creates an empty package to hold the customer's templates. */
    public static void createTemplatePackage(IData pipeline) {
        execute("createTemplatePackage", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                String pkg = required(p, "packageName");
                PackageCreator.create(pkg, Pipeline.getString(p, "description", "Flow Service templates ({fa} WfaFlowTemplates)"),
                        PackageConfig.load(), w);
                ServerEnv.info(ServerEnv.currentUser() + " created template package " + pkg);
                Pipeline.put(p, "message", "Created package " + pkg);
            }
        });
    }

    /**
     * Creates the folders of the template root namespace (e.g. {@code CustomTemplates.Core}) in a
     * template package when they are missing, so the customer can add template folders and services
     * below it. Never creates services. One package reload when something was created.
     */
    public static void prepareTemplateRoot(IData pipeline) {
        execute("prepareTemplateRoot", pipeline, new Body() {
            public void run(IData p, List<String> w) throws Exception {
                PackageConfig cfg = PackageConfig.load();
                String pkg = required(p, "targetPackage");
                String root = root(p);
                requireUsablePackage(pkg);
                StringBuilder prefix = new StringBuilder();
                for (String seg : root.split("\\.")) {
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
                List<String> created = FileTemplateCloner.createFolders(pkg, root, cfg.reloadService(), w);
                if (created.isEmpty()) {
                    Pipeline.put(p, "message", root + " already exists in package " + pkg);
                } else {
                    ServerEnv.info(ServerEnv.currentUser() + " created template root " + root + " in " + pkg);
                    Pipeline.put(p, "message", "Created " + root + " in package " + pkg);
                }
                Pipeline.put(p, "created", Pipeline.stringList(created));
            }
        });
    }

    // ================================================================ startup

    /** Startup service. Never throws, never blocks package loading. */
    public static void onStartup(IData pipeline) {
        try {
            ServerEnv.info("Loading WfaFlowTemplates " + Packages.version(ServerEnv.PACKAGE_NAME)
                    + " (API " + API_VERSION + ")");
            Governance.Report r = Governance.ensureExecuteAcls(false);
            for (String a : r.actions) {
                ServerEnv.info(a);
            }
            for (String warn : r.warnings) {
                ServerEnv.warn(warn);
            }
        } catch (Throwable t) {
            ServerEnv.error("Startup service failed (package loading continues)", t);
        }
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
