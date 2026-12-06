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
 * <li>Templates live in the customer's own template package(s), below a root namespace
 * (e.g. {@code templates}). The folder path below the root is the menu category; it can be nested
 * (e.g. {@code integration.rest}).</li>
 * </ul>
 * Only Flow services ({@code svc_type=flow}) are templates.
 */
public final class TemplateCatalog {

    public static final String SOURCE_PACKAGE = "package";
    public static final String GENERAL_CATEGORY = "general";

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
        public String source = SOURCE_PACKAGE;
        public String sourcePackage;
        public String templateService;
        /** Folder path below the root ("core", "integration.rest"), or "general" for the root itself. */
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

    /** Templates of a template package below {@code root}, sorted by category then name. */
    public static List<Template> list(String packageName, String root) {
        List<Template> list = scan(packageName, root);
        Collections.sort(list, new Comparator<Template>() {
            public int compare(Template a, Template b) {
                int c = a.category.compareTo(b.category);
                return c != 0 ? c : a.name.compareTo(b.name);
            }
        });
        return list;
    }


    /** Walks {@code ns/<root>} of a package and returns all Flow services below it. */
    static List<Template> scan(String packageName, String root) {
        List<Template> out = new ArrayList<Template>();
        File rootDir = Packages.nodeDir(packageName, root);
        if (!rootDir.isDirectory()) {
            return out;
        }
        walk(packageName, root, rootDir, root, out);
        return out;
    }

    private static void walk(String pkg, String root, File dir, String folderName, List<Template> out) {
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
            boolean idf = new File(child, "node.idf").isFile();
            if (!ndf.isFile()) {
                if (idf) { // Designer 12.1 folder
                    walk(pkg, root, child, folderName + "." + child.getName(), out);
                }
                continue;
            }
            String svcType = Packages.serviceType(ndf);
            if (svcType == null) {
                walk(pkg, root, child, folderName + "." + child.getName(), out);
            } else if ("flow".equalsIgnoreCase(svcType)) {
                Template t = read(pkg, folderName + ":" + child.getName(), child);
                if (t != null) {
                    t.category = categoryOf(root, folderName);
                    out.add(t);
                }
            }
        }
    }

    /** Full folder path below the root; "general" for services directly in the root. */
    static String categoryOf(String root, String folder) {
        return folder.equals(root) ? GENERAL_CATEGORY : folder.substring(root.length() + 1);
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
     * Finds a template by service name in its package (resolved from the namespace if
     * {@code sourcePackage} is null). Nodes of WfaFlowTemplates itself are never templates.
     */
    public static Template find(String sourcePackage, String templateService) throws FlowTemplatesException {
        if (templateService.startsWith(NameRules.BASE_ROOT + ".") || templateService.startsWith(NameRules.BASE_ROOT + ":")) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    templateService + " belongs to WfaFlowTemplates and is not a template");
        }
        String pkg = sourcePackage != null ? sourcePackage : Packages.findNodeOwner(templateService);
        if (pkg == null || !Packages.exists(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Template " + templateService + " not found");
        }
        File dir = Packages.nodeDir(pkg, templateService);
        File ndf = new File(dir, "node.ndf");
        if (!ndf.isFile() || !"flow".equalsIgnoreCase(String.valueOf(Packages.serviceType(ndf)))) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    "Template " + templateService + " is not a Flow service in package " + pkg);
        }
        Template t = read(pkg, templateService, dir);
        if (t == null) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Template " + templateService + " could not be read");
        }
        return t;
    }

    /**
     * Ensures that the template comes from an acceptable template package and lies below the
     * template root, so getTemplateSource/instantiateTemplate can never be used on arbitrary services.
     */
    public static void assertListable(Template t, String root, PackageConfig cfg) throws FlowTemplatesException {
        String pkg = t.sourcePackage;
        if (Packages.isReserved(pkg) || !Packages.isEnabled(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND, "Package " + pkg + " is not a template package");
        }
        List<String> allowed = cfg.allowedTemplatePackages();
        if (!allowed.isEmpty() && !allowed.contains(pkg)) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    "Package " + pkg + " is not allowed by templates.allowedPackages");
        }
        if (root != null && !t.templateService.startsWith(root + ".") && !t.templateService.startsWith(root + ":")) {
            throw new FlowTemplatesException(ErrorCode.TEMPLATE_NOT_FOUND,
                    t.templateService + " is not below the template root namespace " + root);
        }
    }
}
