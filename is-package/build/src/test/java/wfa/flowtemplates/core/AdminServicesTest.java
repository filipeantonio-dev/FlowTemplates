package wfa.flowtemplates.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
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
 * Exercises the admin services against a fake "packages" directory that contains a copy of
 * the real WfaFlowTemplates package, a target package and a customer template package.
 */
public class AdminServicesTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File packages;
    private final List<String> invoked = new ArrayList<String>();
    private boolean failReload;

    @Before
    public void setUp() throws Exception {
        packages = tmp.newFolder("packages");
        ServerAPI.stubPackagesDir = packages;
        copyDir(new File(System.getProperty("wfa.packageDir", "WfaFlowTemplates")).toPath(), new File(packages, "WfaFlowTemplates").toPath());
        createPackage("MyPkg", true);
        createPackage("Disabled", false);
        createPackage("WmPublic", true);
        createPackage("Default", true);
        // Customer template package with one template under "templates.custom"
        createPackage("ClientA_Templates", true);
        File src = new File(packages, "WfaFlowTemplates/ns/wfa/templates/core/tryCatchFinally");
        File dst = new File(packages, "ClientA_Templates/ns/templates/custom/myTemplate");
        copyDir(src.toPath(), dst.toPath());
        write(new File(packages, "ClientA_Templates/ns/templates/node.ndf"), new String(NodeTransformer.folderNdf("templates", "ClientA_Templates"), StandardCharsets.UTF_8));
        write(new File(packages, "ClientA_Templates/ns/templates/custom/node.ndf"), new String(NodeTransformer.folderNdf("templates.custom", "ClientA_Templates"), StandardCharsets.UTF_8));
        // An existing service in MyPkg used for conflict tests
        File existing = new File(packages, "MyPkg/ns/existing/svc");
        copyDir(src.toPath(), existing.toPath());

        invoked.clear();
        failReload = false;
        Service.stubInvoker = new Service.StubInvoker() {
            public IData invoke(String ifc, String svc, IData input) throws Exception {
                invoked.add(ifc + ":" + svc + (input == null ? "" : "(" + Pipeline.getString(input, "package", "") + ")"));
                if (failReload && svc.equals("packageReload")) {
                    throw new Exception("reload failed");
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
        assertEquals("1.0.0", s(p, "packageVersion"));
        assertEquals("1", s(p, "apiVersion"));
        assertEquals("file", s(p, "cloneStrategy"));
        assertEquals("true", s(p, "governanceEnabled"));
    }

    // ---------------------------------------------------------- listTemplates

    @Test
    public void listsBaseTemplatesInCategoryOrder() {
        IData p = IDataFactory.create();
        AdminServices.listTemplates(p);
        assertEquals("true", s(p, "success"));
        IData[] t = (IData[]) get(p, "templates");
        assertEquals(4, t.length);
        assertEquals("wfa.templates.core:batchIterator", s(t[0], "templateService"));
        assertEquals("wfa.templates.core:tryCatchFinally", s(t[1], "templateService"));
        assertEquals("api", s(t[2], "category"));
        assertEquals("messaging", s(t[3], "category"));
        for (IData d : t) {
            assertEquals("base", s(d, "source"));
            assertEquals("WfaFlowTemplates", s(d, "sourcePackage"));
            assertFalse(s(d, "templateService").startsWith("wfa.templates.admin"));
        }
        IData[] inputs = (IData[]) get(t[0], "inputs");
        assertEquals("items", s(inputs[0], "name"));
        assertEquals("Document List", s(inputs[0], "type"));
        assertTrue(s(t[1], "description").contains("tryCatch"));
    }

    @Test
    public void listsCustomTemplatesAndWarnsAboutBadPackages() {
        IData p = Pipeline.doc("customPackages", "ClientA_Templates, Missing, Disabled, WmPublic");
        AdminServices.listTemplates(p);
        assertEquals("true", s(p, "success"));
        IData[] t = (IData[]) get(p, "templates");
        assertEquals(5, t.length);
        IData custom = t[4];
        assertEquals("custom", s(custom, "source"));
        assertEquals("ClientA_Templates", s(custom, "sourcePackage"));
        assertEquals("templates.custom:myTemplate", s(custom, "templateService"));
        assertEquals("custom", s(custom, "category"));
        assertEquals(3, ((String[]) get(p, "warnings")).length);
    }

    @Test
    public void rejectsCustomRootOverlappingBase() {
        IData p = Pipeline.doc("customPackages", "ClientA_Templates", "customRootNamespace", "wfa.templates.x");
        AdminServices.listTemplates(p);
        assertEquals("false", s(p, "success"));
        assertEquals("INVALID_INPUT", s(p, "errorCode"));
    }

    // ------------------------------------------------------ getTemplateSource

    @Test
    public void returnsTemplateSource() {
        IData p = Pipeline.doc("templateService", "wfa.templates.core:tryCatchFinally");
        AdminServices.getTemplateSource(p);
        assertEquals("true", s(p, "success"));
        assertTrue(s(p, "nodeNdf").contains("svc_type"));
        assertTrue(s(p, "flowXml").contains("<FLOW"));
    }

    @Test
    public void refusesAdminServicesAndNonTemplates() {
        IData p = Pipeline.doc("templateService", "wfa.templates.admin:getInfo");
        AdminServices.getTemplateSource(p);
        assertEquals("TEMPLATE_NOT_FOUND", s(p, "errorCode"));

        p = Pipeline.doc("sourcePackage", "MyPkg", "templateService", "existing:svc");
        AdminServices.getTemplateSource(p);
        assertEquals("TEMPLATE_NOT_FOUND", s(p, "errorCode"));
    }

    // ---------------------------------------------------- instantiateTemplate

    @Test
    public void createsServiceAndFolders() throws Exception {
        IData p = Pipeline.doc("templateService", "wfa.templates.core:tryCatchFinally",
                "targetPackage", "MyPkg", "targetService", "orders.process:createOrder", "comment", "Ticket ABC-1");
        AdminServices.instantiateTemplate(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
        assertEquals("orders.process:createOrder", s(p, "createdService"));
        assertEquals("file", s(p, "cloneStrategy"));
        assertTrue(invoked.contains("wm.server.packages:packageReload(MyPkg)"));

        File svc = new File(packages, "MyPkg/ns/orders/process/createOrder");
        assertTrue(new File(svc, "flow.xml").isFile());
        ValuesXml ndf = ValuesXml.parse(new File(svc, "node.ndf"));
        assertEquals("orders.process:createOrder", ndf.value("node_nsName"));
        assertEquals("MyPkg", ndf.value("node_pkg"));
        assertTrue(ndf.value("node_comment").startsWith(
                "Created from template: WfaFlowTemplates/wfa.templates.core:tryCatchFinally\n\nTicket ABC-1"));
        assertEquals("orders", ValuesXml.parse(new File(packages, "MyPkg/ns/orders/node.ndf")).value("node_nsName"));
        assertEquals("orders.process", ValuesXml.parse(new File(packages, "MyPkg/ns/orders/process/node.ndf")).value("node_nsName"));

        // Same name again -> TARGET_EXISTS
        IData again = Pipeline.doc("templateService", "wfa.templates.core:tryCatchFinally",
                "targetPackage", "MyPkg", "targetService", "orders.process:createOrder");
        AdminServices.instantiateTemplate(again);
        assertEquals("TARGET_EXISTS", s(again, "errorCode"));
    }

    @Test
    public void clonesCustomTemplates() {
        IData p = Pipeline.doc("sourcePackage", "ClientA_Templates", "templateService", "templates.custom:myTemplate",
                "targetPackage", "MyPkg", "targetService", "a:b");
        AdminServices.instantiateTemplate(p);
        assertEquals(s(p, "message"), "true", s(p, "success"));
    }

    @Test
    public void validatesInputs() {
        assertError("INVALID_INPUT", "MyPkg", "1bad:name");
        assertError("INVALID_INPUT", "MyPkg", "noColon");
        assertError("INVALID_INPUT", "MyPkg", "class:x");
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
        IData p = Pipeline.doc("templateService", "wfa.templates.core:tryCatchFinally",
                "targetPackage", "MyPkg", "targetService", "rb.folder:svc");
        AdminServices.instantiateTemplate(p);
        assertEquals("CLONE_FAILED", s(p, "errorCode"));
        assertFalse(new File(packages, "MyPkg/ns/rb").exists());
    }

    // ------------------------------------------------------------- governance

    @Test
    public void governanceLocksTemplatesEvenWithoutMaintainers() throws Exception {
        AdminServices.onStartup(IDataFactory.create());
        assertNotNull(UserManager.getGroup(Governance.GROUP));
        assertTrue(UserManager.getGroup(Governance.GROUP).members.isEmpty());
        assertNotNull(ACLManager.getGroup(Governance.ACL));
        assertEquals(Governance.ACL, ACLManager.WRITE.get("wfa.templates.core:tryCatchFinally"));
        assertEquals(Governance.ACL, ACLManager.WRITE.get("wfa.templates.admin"));
        assertEquals("Developers", ACLManager.EXECUTE.get("wfa.templates.admin:listTemplates"));
        assertEquals("Administrators", ACLManager.EXECUTE.get("wfa.templates.admin:applyGovernance"));
        assertTrue(Governance.markerFile().isFile());
        assertTrue(ACLManager.SAVED.contains("aclwrite.cnf"));
        assertTrue(ACLManager.SAVED.contains("aclmap_sm.cnf"));
        assertTrue(ACLManager.SAVED.contains("acls.cnf"));
        assertEquals(Governance.GROUP, ((com.wm.app.b2b.server.Group[]) ACLManager.ACLS.get(Governance.ACL))[0].getName());

        // Second startup: not reapplied (manual changes are kept)
        ACLManager.WRITE.remove("wfa.templates.core:tryCatchFinally");
        AdminServices.onStartup(IDataFactory.create());
        assertNull(ACLManager.WRITE.get("wfa.templates.core:tryCatchFinally"));
    }

    @Test
    public void governanceAddsExistingMaintainersOnly() throws Exception {
        UserManager.USERS.add("filipe");
        write(new File(packages, "WfaFlowTemplates/config/wfaflowtemplates.properties"),
                "governance.maintainers=filipe, ghost\n");
        IData p = Pipeline.doc("mode", "apply");
        AdminServices.applyGovernance(p);
        assertEquals("true", s(p, "success"));
        assertTrue(UserManager.getGroup(Governance.GROUP).members.contains("filipe"));
        assertEquals(1, UserManager.getGroup(Governance.GROUP).members.size());
        assertTrue(((String[]) get(p, "warnings"))[0].contains("ghost"));

        IData r = Pipeline.doc("mode", "remove");
        AdminServices.applyGovernance(r);
        assertNull(ACLManager.WRITE.get("wfa.templates.core:tryCatchFinally"));
    }

    @Test
    public void governanceDisabled() throws Exception {
        write(new File(packages, "WfaFlowTemplates/config/wfaflowtemplates.properties"), "governance.enabled=false\n");
        AdminServices.onStartup(IDataFactory.create());
        assertNull(UserManager.getGroup(Governance.GROUP));
        assertTrue(ACLManager.WRITE.isEmpty());
    }

    // --------------------------------------------------------------- helpers

    private void assertError(String code, String targetPackage, String targetService) {
        IData p = Pipeline.doc("templateService", "wfa.templates.core:tryCatchFinally",
                "targetPackage", targetPackage, "targetService", targetService);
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
