package wfa.flowtemplates.core;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.w3c.dom.Element;

import com.wm.data.IData;

/**
 * Discovers Flow Service templates by walking a package's {@code ns} directory.
 *
 * <ul>
 * <li>Base templates: package WfaFlowTemplates, root {@code wfa.templates}, excluding
 * {@code wfa.templates.admin}.</li>
 * <li>Custom templates: any number of customer packages, under a configurable root.</li>
 * </ul>
 * Only Flow services ({@code svc_type=flow}) are templates.
 */
public final class TemplateCatalog {

    public static final String SOURCE_BASE = "base";
    public static final String SOURCE_CUSTOM = "custom";
    public static final String ADMIN_FOLDER = NameRules.BASE_ROOT + ".admin";

    private static final List<String> BASE_CATEGORY_ORDER = Arrays.asList("core", "api", "messaging");

    private TemplateCatalog() {
    }

    /** One template signature field (top level only). */
    public static final class Field {
        public final String name;
        public final String type;
        public final int dimension;

        Field(String name, String type, int dimension) {
            this.name = name;
            this.type = type;
            this.dimension = dimension;
        }

        IData toIData() {
            return Pipeline.doc("name", name, "type", type, "dimension", String.valueOf(dimension));
        }
    }

    /** A discovered template. */
    public static final class Template {
        public String source;
        public String sourcePackage;
        public String templateService;
        public String category;
        public String name;
        public String description;
        public List<Field> inputs = new ArrayList<Field>();
        public List<Field> outputs = new ArrayList<Field>();
        public File dir;

        public IData toIData() {
            List<IData> in = new ArrayList<IData>();
            for (Field f : inputs) {
                in.add(f.toIData());
            }
            List<IData> out = new ArrayList<IData>();
            for (Field f : outputs) {
                out.add(f.toIData());
            }
            return Pipeline.doc(
                    "source", source,
                    "sourcePackage", sourcePackage,
                    "templateService", templateService,
                    "category", category,
                    "name", name,
                    "description", description == null ? "" : description,
                    "inputs", Pipeline.docList(in),
                    "outputs", Pipeline.docList(out));
        }
    }

    // ------------------------------------------------------------- listing

    public static List<Template> listBase() {
        List<Template> list = scan(ServerEnv.PACKAGE_NAME, NameRules.BASE_ROOT, SOURCE_BASE);
        Collections.sort(list, new Comparator<Template>() {
            public int compare(Template a, Template b) {
                int c = Integer.compare(categoryRank(a.category), categoryRank(b.category));
                if (c != 0) {
                    return c;
                }
                c = a.category.compareTo(b.category);
                return c != 0 ? c : a.name.compareTo(b.name);
            }
        });
        return list;
    }

    public static List<Template> listCustom(String packageName, String root) {
        List<Template> list = scan(packageName, root, SOURCE_CUSTOM);
        Collections.sort(list, new Comparator<Template>() {
            public int compare(Template a, Template b) {
                int c = a.category.compareTo(b.category);
                return c != 0 ? c : a.name.compareTo(b.name);
            }
        });
        return list;
    }

    private static int categoryRank(String category) {
        int i = BASE_CATEGORY_ORDER.indexOf(category);
        return i < 0 ? BASE_CATEGORY_ORDER.size() : i;
    }

    /** Walks {@code ns/<root>} of a package and returns all Flow services below it. */
    static List<Template> scan(String packageName, String root, String source) {
        List<Template> out = new ArrayList<Template>();
        File rootDir = Packages.nodeDir(packageName, root);
        if (!rootDir.isDirectory()) {
            return out;
        }
        walk(packageName, root, rootDir, root, source, out);
        return out;
    }

    private static void walk(String pkg, String root, File dir, String folderName, String source,
            List<Template> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children);
        for (File child : children) {
            if (!child.isDirectory()) {
                continue;
            }
            File ndf = new File(child, "node.ndf");
            if (!ndf.isFile()) {
                continue;
            }
            String svcType = Packages.serviceType(ndf);
            if (svcType == null) {
                // A folder: recurse, but never into the admin folder of the base package.
                String sub = folderName + "." + child.getName();
                if (SOURCE_BASE.equals(source) && sub.equals(ADMIN_FOLDER)) {
                    continue;
                }
                walk(pkg, root, child, sub, source, out);
            } else if ("flow".equalsIgnoreCase(svcType)) {
                Template t = read(pkg, folderName + ":" + child.getName(), child);
                if (t != null) {
                    t.source = source;
                    t.category = categoryOf(root, folderName);
                    out.add(t);
                }
            }
        }
    }

    private static String categoryOf(String root, String folder) {
        if (folder.equals(root)) {
            return "general";
        }
        String rest = folder.substring(root.length() + 1);
        int dot = rest.indexOf('.');
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    /** Parses a service's node.ndf. Returns null if it is unreadable. */
    static Template read(String pkg, String nsName, File serviceDir) {
        try {
            ValuesXml x = ValuesXml.parse(new File(serviceDir, "node.ndf"));
            Template t = new Template();
            t.sourcePackage = pkg;
            t.templateService = nsName;
            t.name = NameRules.localNameOf(nsName);
            t.description = x.value("node_comment");
            t.dir = serviceDir;
            Element sig = ValuesXml.child(x.root(), "record", "svc_sig");
            t.inputs = fields(ValuesXml.child(sig, "record", "sig_in"));
            t.outputs = fields(ValuesXml.child(sig, "record", "sig_out"));
            return t;
        } catch (Exception e) {
            ServerEnv.warn("Skipping unreadable template " + pkg + "/" + nsName + ": " + e);
            return null;
        }
    }

    private static List<Field> fields(Element sigRecord) {
        List<Field> out = new ArrayList<Field>();
        Element array = ValuesXml.child(sigRecord, "array", "rec_fields");
        for (Element rec : ValuesXml.children(array, "record")) {
            String name = ValuesXml.value(rec, "field_name");
            if (name == null) {
                continue;
            }
            String type = ValuesXml.value(rec, "field_type");
            int dim = parseInt(ValuesXml.value(rec, "field_dim"));
            out.add(new Field(name, typeLabel(type, dim), dim));
        }
        return out;
    }

    /** Maps node.ndf field_type/field_dim to the labels shown in Designer. */
    static String typeLabel(String fieldType, int dim) {
        String base;
        String t = fieldType == null ? "" : fieldType.trim();
        if ("string".equals(t)) {
            base = "String";
        } else if ("record".equals(t)) {
            base = "Document";
        } else if ("recref".equals(t)) {
            base = "Document Reference";
        } else if ("object".equals(t)) {
            base = "Object";
        } else {
            base = t.isEmpty() ? "Unknown" : t;
        }
        if (dim == 1) {
            return "String".equals(base) ? "String List" : base + " List";
        }
        if (dim == 2) {
            return "String".equals(base) ? "String Table" : base + " Table";
        }
        return base;
    }

    private static int parseInt(String s) {
        try {
            return s == null ? 0 : Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // -------------------------------------------------------------- lookup

    /**
     * Finds a template by service name. If {@code sourcePackage} is null, looks in the
     * base package first and then in any package that owns the node.
     */
    public static Template find(String sourcePackage, String templateService) throws FlowTemplatesException {
        String pkg = sourcePackage;
        if (pkg == null) {
            if (templateService.startsWith(NameRules.BASE_ROOT + ".") || templateService.startsWith(NameRules.BASE_ROOT + ":")) {
                pkg = ServerEnv.PACKAGE_NAME;
            } else {
                pkg = Packages.findNodeOwner(templateService);
            }
        }
        if (pkg == null || !Packages.exists(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    "Template " + templateService + " not found");
        }
        if (templateService.startsWith(ADMIN_FOLDER + ":") || templateService.startsWith(ADMIN_FOLDER + ".")) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Admin services are not templates");
        }
        File dir = Packages.nodeDir(pkg, templateService);
        File ndf = new File(dir, "node.ndf");
        if (!ndf.isFile() || !"flow".equalsIgnoreCase(String.valueOf(Packages.serviceType(ndf)))) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    "Template " + templateService + " is not a Flow service in package " + pkg);
        }
        Template t = read(pkg, templateService, dir);
        if (t == null) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    "Template " + templateService + " could not be read");
        }
        t.source = ServerEnv.PACKAGE_NAME.equals(pkg) ? SOURCE_BASE : SOURCE_CUSTOM;
        return t;
    }

    /**
     * Ensures that the given template would be listed by listTemplates: base templates
     * always qualify; custom templates must be in an allowed, enabled, non-Wm package.
     * Used by getTemplateSource so it can never be used to read arbitrary services.
     */
    public static void assertListable(Template t, PackageConfig cfg) throws FlowTemplatesException {
        if (SOURCE_BASE.equals(t.source)) {
            if (!t.templateService.startsWith(NameRules.BASE_ROOT + ".")
                    && !t.templateService.startsWith(NameRules.BASE_ROOT + ":")) {
                throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Not a base template");
            }
            return;
        }
        String pkg = t.sourcePackage;
        if (pkg.startsWith("Wm") || !Packages.isEnabled(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Package " + pkg + " is not a template package");
        }
        List<String> allowed = cfg.allowedCustomPackages();
        if (!allowed.isEmpty() && !allowed.contains(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Package " + pkg + " is not allowed by custom.allowedPackages");
        }
    }
}
