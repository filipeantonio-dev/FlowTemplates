package wfa.flowtemplates.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.wm.app.b2b.server.ACLManager;
import com.wm.app.b2b.server.ServerAPI;
import com.wm.app.b2b.server.Service;
import com.wm.app.b2b.server.UserManager;
import com.wm.data.IData;
import com.wm.data.IDataCursor;
import com.wm.data.IDataFactory;
import com.wm.data.IDataUtil;

/**
 * Exercises the admin services against a fake "packages" directory that contains a copy of the
 * real WfaFlowTemplates package, a customer template package, a target package and others.
 */
public class AdminServicesTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File packages;
    private final List<String> invoked = new ArrayList<String>();
    private boolean failReload;
    private boolean failActivate;

    @Before
    public void setUp() throws Exception {
        packages = tmp.newFolder("packages");
        ServerAPI.stubPackagesDir = packages;
        copyDir(new File(System.getProperty("wfa.packageDir", "WfaFlowTemplates")).toPath(),
                new File(packages, "WfaFlowTemplates").toPath());
        createPackage("MyPkg", true);
        createPackage("Disabled", false);
        createPackage("WmPublic", true);
        createPackage("Default", true);
        createPackage("ClientA_Templates", true);
        File starter = new File(System.getProperty("wfa.examplesDir", "../examples/WfaFlowTemplatesExamples"),
                "ns/templates/core/tryCatchFinally");
        folder("ClientA_Templates", "templates");
        folder("ClientA_Templates", "templates.core");
        folder("ClientA_Templates", "templates.integration");
        folder("ClientA_Templates", "templates.integration.rest");
        copyDir(starter.toPath(), new File(packages, "ClientA_Templates/ns/templates/core/myTemplate").toPath());
        copyDir(starter.toPath(), new File(packages, "ClientA_Templates/ns/templates/integration/rest/restT").toPath());
        copyDir(starter.toPath(), new File(packages, "ClientA_Templates/ns/templates/rootT").toPath());
        copyDir(starter.toPath(), new File(packages, "MyPkg/ns/existing/svc").toPath());

        invoked.clear();
        failReload = false;
        failActivate = false;
        Service.stubInvoker = new Service.StubInvoker() {
            public IData invoke(String ifc, String svc, IData input) throws Exception {
                if (svc.equals("debugLog")) {
                    return IDataFactory.create();
                }
                invoked.add(ifc + ":" + svc + "(" + Pipeline.getString(input, "package", "") + ")");
                if (failReload && svc.equals("packageReload")) {
                    throw new Exception("reload failed");
                }
                if (failActivate && svc.equals("packageActivate")) {
                    throw new Exception("activate failed");
                }
                return IDataFactory.create();
            }
        };
        UserManager.reset();
        ACLManager.reset();
        com.wm.app.b2b.server.Server.confDir = tmp.newFolder("config");
    }

    @After
    public void tearDown() {
        Service.stubInvoker = null;
    }

    // ---------------------------------------------------------------- getInfo

    @Test
    public void getInfo() {
        IData p = IDataFactory.create();
        AdminServices.getInfo(p);
        assertEquals("true", s(p, "success"));
        assertEquals("1.1.4", s(p, "packageVersion"));
        assertEquals("2", s(p, "apiVersion"));
        assertEquals("file", s(p, "cloneStrategy"));
    }

    // ---------------------------------------------------------- listTemplates

    @Test
    public void listsTemplatesWithNestedCategories() {
        IData p = Pipeline.doc("templatePackages", "ClientA_Templates, Missing, Disabled, WmPublic, WfaFlowTemplates",
                "templateRoot", "templates");
        AdminServices.listTemplates(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        IData[] t = (IData[]) get(p, "templates");
        assertEquals(3, t.length);
        assertEquals("core", s(t[0], "category"));
        assertEquals("templates.core:myTemplate", s(t[0], "templateService"));
        assertEquals("general", s(t[1], "category"));
        assertEquals("integration.rest", s(t[2], "category"));
        assertEquals("ClientA_Templates", s(t[2], "sourcePackage"));
        assertEquals("inputData", s(((IData[]) get(t[0], "inputs"))[0], "name"));
        assertEquals(4, ((String[]) get(p, "warnings")).length);
    }

    @Test
    public void adminPackageNeverListsTemplates() {
        IData p = Pipeline.doc("templatePackages", "WfaFlowTemplates", "templateRoot", "templates");
        AdminServices.listTemplates(p);
        assertEquals(0, ((IData[]) get(p, "templates")).length);
    }

    @Test
    public void rejectsRootInsideWfaNamespace() {
        IData p = Pipeline.doc("templatePackages", "ClientA_Templates", "templateRoot", "wfa.templates.x");
        AdminServices.listTemplates(p);
        assertEquals("INVALID_INPUT", s(p, "errorCode"));
    }

    // ------------------------------------------------------ getTemplateSource

    @Test
    public void returnsTemplateSource() {
        IData p = Pipeline.doc("templateService", "templates.core:myTemplate", "templateRoot", "templates");
        AdminServices.getTemplateSource(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        assertEquals("ClientA_Templates", s(p, "sourcePackage"));
        assertTrue(s(p, "flowXml").contains("<FLOW"));
    }

    @Test
    public void refusesNonTemplates() {
        assertSourceError("wfa.templates.admin:getInfo", "templates");
        assertSourceError("templates.core:myTemplate", "other");
        assertSourceError("existing:svc", "templates");
    }

    private void assertSourceError(String svc, String root) {
        IData p = Pipeline.doc("templateService", svc, "templateRoot", root);
        AdminServices.getTemplateSource(p);
        assertEquals(svc, "TEMPLATE_NOT_FOUND", s(p, "errorCode"));
    }

    // ---------------------------------------------------- instantiateTemplate

    @Test
    public void createsServiceAndFolders() throws Exception {
        IData p = Pipeline.doc("sourcePackage", "ClientA_Templates", "templateService", "templates.core:myTemplate",
                "templateRoot", "templates", "targetPackage", "MyPkg", "targetService", "orders.process:createOrder",
                "comment", "Ticket ABC-1");
        AdminServices.instantiateTemplate(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        assertTrue(invoked.contains("wm.server.packages:packageReload(MyPkg)"));
        File svc = new File(packages, "MyPkg/ns/orders/process/createOrder");
        assertTrue(new File(svc, "flow.xml").isFile());
        ValuesXml ndf = ValuesXml.parse(new File(svc, "node.ndf"));
        assertEquals("orders.process:createOrder", ndf.value("node_nsName"));
        assertEquals("MyPkg", ndf.value("node_pkg"));
        assertTrue(ndf.value("node_comment").startsWith(
                "Created from template: ClientA_Templates/templates.core:myTemplate\n\nTicket ABC-1"));

        IData again = Pipeline.doc("templateService", "templates.core:myTemplate", "targetPackage", "MyPkg",
                "targetService", "orders.process:createOrder");
        AdminServices.instantiateTemplate(again);
        assertEquals("TARGET_EXISTS", s(again, "errorCode"));
    }

    @Test
    public void validatesInputs() {
        assertError("INVALID_INPUT", "MyPkg", "1bad:name");
        assertError("INVALID_INPUT", "MyPkg", "noColon");
        assertError("TARGET_PACKAGE_NOT_FOUND", "Nope", "a:b");
        assertError("PACKAGE_DISABLED", "Disabled", "a:b");
        assertError("TARGET_PACKAGE_BLOCKED", "WfaFlowTemplates", "a:b");
        assertError("TARGET_PACKAGE_BLOCKED", "WmPublic", "a:b");
        assertError("TARGET_PACKAGE_BLOCKED", "Default", "a:b");
        assertError("TARGET_EXISTS", "MyPkg", "existing:svc");
        assertError("TARGET_EXISTS", "MyPkg", "existing.svc:child");
        assertTrue(invoked.isEmpty());
    }

    @Test
    public void rollsBackWhenReloadFails() {
        failReload = true;
        IData p = Pipeline.doc("templateService", "templates.core:myTemplate", "targetPackage", "MyPkg",
                "targetService", "rb.folder:svc");
        AdminServices.instantiateTemplate(p);
        assertEquals("CLONE_FAILED", s(p, "errorCode"));
        assertFalse(new File(packages, "MyPkg/ns/rb").exists());
    }

    // ----------------------------------------------------------- setup wizard

    @Test
    public void listsCandidatePackages() {
        IData p = IDataFactory.create();
        AdminServices.listPackages(p);
        assertEquals(Arrays.asList("ClientA_Templates", "Default", "MyPkg"), Arrays.asList((String[]) get(p, "packages")));
    }

    @Test
    public void createsTemplatePackage() throws Exception {
        IData p = Pipeline.doc("packageName", "Acme_Templates");
        AdminServices.createTemplatePackage(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        assertTrue(new File(packages, "Acme_Templates/ns").isDirectory());
        assertEquals("1.0", ValuesXml.parse(new File(packages, "Acme_Templates/manifest.v3")).value("version"));
        assertTrue(invoked.contains("wm.server.packages:packageActivate(Acme_Templates)"));

        IData again = Pipeline.doc("packageName", "Acme_Templates");
        AdminServices.createTemplatePackage(again);
        assertEquals("PACKAGE_EXISTS", s(again, "errorCode"));

        IData bad = Pipeline.doc("packageName", "1bad");
        AdminServices.createTemplatePackage(bad);
        assertEquals("INVALID_INPUT", s(bad, "errorCode"));

        IData wm = Pipeline.doc("packageName", "WmMine");
        AdminServices.createTemplatePackage(wm);
        assertEquals("TARGET_PACKAGE_BLOCKED", s(wm, "errorCode"));
    }

    @Test
    public void rollsBackPackageWhenActivationFails() {
        failActivate = true;
        IData p = Pipeline.doc("packageName", "Broken_Templates");
        AdminServices.createTemplatePackage(p);
        assertEquals("PACKAGE_CREATE_FAILED", s(p, "errorCode"));
        assertFalse(new File(packages, "Broken_Templates").exists());
    }

    @Test
    public void preparesTemplateRootOnce() throws Exception {
        IData p = Pipeline.doc("targetPackage", "MyPkg", "templateRoot", "CustomTemplates.Core");
        AdminServices.prepareTemplateRoot(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        assertEquals(Arrays.asList("CustomTemplates", "CustomTemplates.Core"), Arrays.asList((String[]) get(p, "created")));
        assertEquals("CustomTemplates.Core",
                ValuesXml.parse(new File(packages, "MyPkg/ns/CustomTemplates/Core/node.ndf")).value("node_nsName"));
        assertEquals(1, count("wm.server.packages:packageReload(MyPkg)"));
        File[] children = new File(packages, "MyPkg/ns/CustomTemplates/Core").listFiles();
        assertEquals(1, children.length); // node.ndf only: no services are created

        IData again = Pipeline.doc("targetPackage", "MyPkg", "templateRoot", "CustomTemplates.Core");
        AdminServices.prepareTemplateRoot(again);
        assertEquals(0, ((String[]) get(again, "created")).length);
        assertEquals(1, count("wm.server.packages:packageReload(MyPkg)"));

        IData svc = Pipeline.doc("targetPackage", "MyPkg", "templateRoot", "existing.svc");
        AdminServices.prepareTemplateRoot(svc);
        assertEquals("TARGET_EXISTS", s(svc, "errorCode"));
    }

    @Test
    public void designerSavedTemplateKeepsDesignerFormat() throws Exception {
        String designer = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Values version=\"2.0\">\n"
                + "  <value name=\"svc_type\">flow</value>\n  <value name=\"check_internal_acls\">no</value>\n"
                + "  <value name=\"node_acl\">Developers</value>\n  <value name=\"is_public\">false</value>\n</Values>\n";
        ValuesXml out = ValuesXml.parse(NodeTransformer.transformServiceNdf(designer.getBytes(StandardCharsets.UTF_8),
                "P", "templates:t", "Q", "a:b", "c"));
        assertNull(out.value("node_nsName"));
        assertNull(out.value("node_pkg"));
        assertEquals("no", out.value("check_internal_acls"));
        assertNull(out.value("node_acl"));
        assertTrue(out.value("node_comment").startsWith(NodeTransformer.COMMENT_PREFIX));
    }

    @Test
    public void designer121FormatIsListedAndCloned() throws Exception {
        String base = "ClientA_Templates/ns/templates/v121";
        write(new File(packages, base + "/node.idf"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Values version=\"2.0\">\n</Values>\n");
        String ndf = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Values version=\"2.0\">\n"
                + "  <value name=\"svc_type\">flow</value>\n  <value name=\"svc_subtype\">wmflow</value>\n"
                + "  <value name=\"check_internal_acls\">no</value>\n</Values>\n";
        write(new File(packages, base + "/svc/node.ndf"), ndf);
        write(new File(packages, base + "/svc/flow.xml"), "<FLOW VERSION=\"3.2\" CLEANUP=\"true\">\n</FLOW>\n");
        write(new File(packages, base + "/svc/flow.flow"), "interface templates.v121\nservice svc\nproperties {\n}\n{\n}\n");

        IData list = Pipeline.doc("templatePackages", "ClientA_Templates", "templateRoot", "templates");
        AdminServices.listTemplates(list);
        boolean found = false;
        for (IData t : (IData[]) get(list, "templates")) {
            found |= "templates.v121:svc".equals(s(t, "templateService"));
        }
        assertTrue("idf-only folder must be walked", found);

        IData p = Pipeline.doc("templateService", "templates.v121:svc", "targetPackage", "MyPkg",
                "targetService", "fresh.folder:copy");
        AdminServices.instantiateTemplate(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        File svc = new File(packages, "MyPkg/ns/fresh/folder/copy");
        String src = new String(Files.readAllBytes(new File(svc, "flow.flow").toPath()), StandardCharsets.UTF_8);
        assertTrue(src, src.startsWith("interface fresh.folder\nservice copy\n"));
        assertEquals(ndf, new String(Files.readAllBytes(new File(svc, "node.ndf").toPath()), StandardCharsets.UTF_8));
        assertTrue(new File(svc, "flow.xml").isFile());

        IData source = Pipeline.doc("templateService", "templates.v121:svc", "templateRoot", "templates");
        AdminServices.getTemplateSource(source);
        assertTrue(s(source, "flowSource").startsWith("interface templates.v121"));
    }

    // ---------------------------------------------------------------- startup

    @Test
    public void startupSetsExecuteAclsOncePerVersion() throws Exception {
        AdminServices.onStartup(IDataFactory.create());
        assertEquals("Developers", ACLManager.EXECUTE.get("wfa.templates.admin:listTemplates"));
        assertEquals("Developers", ACLManager.EXECUTE.get("wfa.templates.admin:prepareTemplateRoot"));
        assertEquals("Internal", ACLManager.EXECUTE.get("wfa.templates.admin:onStartup"));
        assertTrue(ACLManager.SAVED.contains("aclmap_sm.cnf"));
        assertTrue(ACLManager.WRITE.isEmpty());
        assertTrue(Governance.markerFile().isFile());

        ACLManager.EXECUTE.remove("wfa.templates.admin:listTemplates");
        AdminServices.onStartup(IDataFactory.create());
        assertNull(ACLManager.EXECUTE.get("wfa.templates.admin:listTemplates"));
    }

    // --------------------------------------------------------------- helpers

    private int count(String call) {
        int n = 0;
        for (String c : invoked) {
            if (c.equals(call)) {
                n++;
            }
        }
        return n;
    }

    private void assertError(String code, String targetPackage, String targetService) {
        IData p = Pipeline.doc("templateService", "templates.core:myTemplate", "targetPackage", targetPackage,
                "targetService", targetService);
        AdminServices.instantiateTemplate(p);
        assertEquals(targetPackage + "/" + targetService + ": " + s(p, "message"), code, s(p, "errorCode"));
        assertEquals("false", s(p, "success"));
    }

    private void createPackage(String name, boolean enabled) throws IOException {
        File dir = new File(packages, name);
        new File(dir, "ns").mkdirs();
        write(new File(dir, "manifest.v3"), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<Values version=\"2.0\">\n"
                + "  <value name=\"enabled\">" + (enabled ? "yes" : "no") + "</value>\n"
                + "  <value name=\"version\">1.0</value>\n</Values>\n");
    }

    private void folder(String pkg, String ns) throws IOException {
        write(new File(packages, pkg + "/ns/" + ns.replace('.', '/') + "/node.ndf"),
                new String(NodeTransformer.folderNdf(ns, pkg), StandardCharsets.UTF_8));
    }

    private static void write(File f, String content) throws IOException {
        f.getParentFile().mkdirs();
        Files.write(f.toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    private static Object get(IData d, String key) {
        IDataCursor c = d.getCursor();
        try {
            return IDataUtil.get(c, key);
        } finally {
            c.destroy();
        }
    }

    private static String s(IData d, String key) {
        Object v = get(d, key);
        return v == null ? null : v.toString();
    }

    private static void copyDir(final Path src, final Path dst) throws IOException {
        Files.walkFileTree(src, new SimpleFileVisitor<Path>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(dst.resolve(src.relativize(dir).toString()));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.copy(file, dst.resolve(src.relativize(file).toString()), StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
