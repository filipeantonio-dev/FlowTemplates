package io.github.filipeantonio.wfa.flowtemplates.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.sun.net.httpserver.HttpServer;

/** Unit tests of the Eclipse-independent core of the Designer plugin. */
public class CoreTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private HttpServer server;
    private int port;
    /** service name → [status, body] */
    private final Map<String, Object[]> responses = new LinkedHashMap<>();
    private final List<String> requests = new ArrayList<>();
    private String lastAuth;

    @Before
    public void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/invoke/", ex -> {
            String svc = ex.getRequestURI().getPath().substring("/invoke/".length()).replace('/', ':');
            lastAuth = ex.getRequestHeaders().getFirst("Authorization");
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream in = ex.getRequestBody()) {
                in.transferTo(body);
            }
            requests.add(svc + " " + body.toString(StandardCharsets.UTF_8));
            Object[] r = responses.getOrDefault(svc, new Object[] {404, "Service not found"});
            byte[] out = ((String) r[1]).getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json");
            ex.sendResponseHeaders((Integer) r[0], out.length);
            try (OutputStream os = ex.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();
        port = server.getAddress().getPort();
    }

    @After
    public void stopServer() {
        server.stop(0);
    }

    private AdminApi api() {
        return new AdminApi(new IsClient(new IsConnection.Builder().host("127.0.0.1").port(port)
                .user("dev").password("pässword").build()));
    }

    // ------------------------------------------------------------------ JSON

    @Test
    public void jsonRoundTrip() {
        String text = "{\"a\":\"x\\\"y\\n\\u00e9/\",\"b\":[1,2.5,true,false,null],\"c\":{}}";
        Map<String, Object> m = Json.parseObject(text);
        assertEquals("x\"y\né/", m.get("a"));
        assertEquals(Long.valueOf(1), ((List<?>) m.get("b")).get(0));
        assertEquals(2.5, (Double) ((List<?>) m.get("b")).get(1), 0.0);
        assertNull(((List<?>) m.get("b")).get(4));
        assertEquals(m, Json.parseObject(Json.write(m)));
        assertEquals("\"\\u0001\"", Json.write("\u0001"));
    }

    @Test
    public void jsonRejectsGarbage() {
        for (String bad : new String[] {"", "{", "{\"a\":}", "[1,]", "{\"a\":1} x", "\"\\q\"", "tru"}) {
            try {
                Json.parse(bad);
                fail("accepted: " + bad);
            } catch (IllegalArgumentException expected) {
                // ok
            }
        }
    }

    @Test
    public void jsonListsAcceptSingleObjects() {
        Map<String, Object> m = Json.parseObject("{\"t\":{\"a\":\"1\"},\"s\":\"x\"}");
        assertEquals(1, Json.objects(m, "t").size());
        assertEquals("x", Json.strings(m, "s").get(0));
        assertTrue(Json.objects(m, "missing").isEmpty());
    }

    // ------------------------------------------------------------- AdminApi

    @Test
    public void getInfoAndAuthHeader() throws Exception {
        responses.put("wfa.templates.admin:getInfo", new Object[] {200,
                "{\"packageVersion\":\"1.0.0\",\"apiVersion\":\"1\",\"isVersion\":\"10.15\",\"cloneStrategy\":\"file\",\"governanceEnabled\":\"true\",\"success\":\"true\"}"});
        ServerInfo info = api().getInfo();
        assertEquals("1.0.0", info.getPackageVersion());
        assertEquals(1, info.getApiVersion());
        assertTrue(info.isGovernanceEnabled());
        assertNull(AdminApi.compatibilityProblem(info));
        assertEquals("Basic " + Base64.getEncoder().encodeToString("dev:pässword".getBytes(StandardCharsets.UTF_8)), lastAuth);
    }

    @Test
    public void compatibility() {
        assertNotNull(AdminApi.compatibilityProblem(new ServerInfo("2.0.0", 2, "", "file", true)));
        assertNotNull(AdminApi.compatibilityProblem(new ServerInfo("0.9", 0, "", "file", true)));
    }

    @Test
    public void listTemplates() throws Exception {
        responses.put("wfa.templates.admin:listTemplates", new Object[] {200, "{\"success\":\"true\",\"templates\":["
                + "{\"source\":\"base\",\"sourcePackage\":\"WfaFlowTemplates\",\"templateService\":\"wfa.templates.core:tryCatchFinally\",\"category\":\"core\",\"name\":\"tryCatchFinally\",\"description\":\"d\","
                + "\"inputs\":[{\"name\":\"inputData\",\"type\":\"Document\",\"dimension\":\"0\"}],\"outputs\":{\"name\":\"status\",\"type\":\"String\",\"dimension\":\"0\"}},"
                + "{\"source\":\"custom\",\"sourcePackage\":\"ClientA\",\"templateService\":\"templates.x:y\",\"category\":\"x\",\"name\":\"y\"}],"
                + "\"warnings\":\"Custom package 'Z' does not exist; skipped\"}"});
        AdminApi.Listing l = api().listTemplates("ClientA, Z", "templates");
        assertEquals(2, l.templates.size());
        TemplateInfo t = l.templates.get(0);
        assertTrue(t.isBase());
        assertEquals("Core", t.getCategoryLabel());
        assertEquals("inputData", t.getInputs().get(0).getName());
        assertEquals("status", t.getOutputs().get(0).getName());
        assertEquals("Custom - ClientA", l.templates.get(1).getOriginLabel());
        assertEquals(1, l.warnings.size());
        assertTrue(requests.get(0).contains("\"customPackages\":\"ClientA, Z\""));
        assertTrue(requests.get(0).contains("\"customRootNamespace\":\"templates\""));
    }

    @Test
    public void businessErrorBecomesAdminException() throws Exception {
        responses.put("wfa.templates.admin:instantiateTemplate", new Object[] {200,
                "{\"success\":\"false\",\"errorCode\":\"TARGET_EXISTS\",\"message\":\"a:b already exists\"}"});
        TemplateInfo t = new TemplateInfo("base", "WfaFlowTemplates", "wfa.templates.core:tryCatchFinally", "core",
                "tryCatchFinally", "", new ArrayList<>(), new ArrayList<>());
        try {
            api().instantiateTemplate(t, "MyPkg", "a:b", null);
            fail();
        } catch (AdminException e) {
            assertEquals("TARGET_EXISTS", e.getErrorCode());
            assertTrue(e.getUserMessage().contains("already exists"));
        }
    }

    @Test
    public void transportErrors() {
        responses.put("wfa.templates.admin:getInfo", new Object[] {401, "no"});
        assertKind(IsClientException.Kind.UNAUTHORIZED);
        responses.put("wfa.templates.admin:getInfo", new Object[] {403, "no"});
        assertKind(IsClientException.Kind.FORBIDDEN);
        responses.put("wfa.templates.admin:getInfo", new Object[] {404, "x"});
        assertKind(IsClientException.Kind.PACKAGE_NOT_INSTALLED);
        responses.put("wfa.templates.admin:getInfo", new Object[] {500, "[ISS.0086.9154] Service wfa.templates.admin:getInfo not found"});
        assertKind(IsClientException.Kind.PACKAGE_NOT_INSTALLED);
        responses.put("wfa.templates.admin:getInfo", new Object[] {500, "boom"});
        assertKind(IsClientException.Kind.HTTP_ERROR);
        responses.put("wfa.templates.admin:getInfo", new Object[] {200, "<html>login</html>"});
        assertKind(IsClientException.Kind.PROTOCOL);
        responses.put("wfa.templates.admin:getInfo", new Object[] {200, "{\"other\":1}"});
        assertKind(IsClientException.Kind.PROTOCOL);
    }

    @Test
    public void unreachable() throws Exception {
        int free;
        try (ServerSocket s = new ServerSocket(0)) {
            free = s.getLocalPort();
        }
        AdminApi a = new AdminApi(new IsClient(new IsConnection.Builder().host("127.0.0.1").port(free).build()));
        try {
            a.getInfo();
            fail();
        } catch (IsClientException e) {
            assertEquals(IsClientException.Kind.UNREACHABLE, e.getKind());
            assertTrue(ErrorMessages.forTransport(e, "DEV").contains("Cannot reach DEV"));
        } catch (AdminException e) {
            fail();
        }
    }

    private void assertKind(IsClientException.Kind kind) {
        try {
            api().getInfo();
            fail("expected " + kind);
        } catch (IsClientException e) {
            assertEquals(e.getMessage(), kind, e.getKind());
        } catch (AdminException e) {
            fail("expected " + kind + " but got AdminException");
        }
    }

    // ---------------------------------------------------- connection/cache

    @Test
    public void connectionJsonNeverContainsPassword() {
        IsConnection c = new IsConnection.Builder().name("DEV").https(true).host("dev").port(5543).user("u")
                .password("secret").serverAlias("DEV_IS").allowSelfSigned(true).pinnedFingerprint("AA:BB").build();
        String json = Json.write(c.toJson());
        assertFalse(json.contains("secret"));
        IsConnection back = IsConnection.fromJson(Json.parseObject(json), "secret");
        assertEquals(c.getId(), back.getId());
        assertEquals("https://dev:5543", back.baseUrl());
        assertEquals("DEV_IS", back.getServerAlias());
        assertTrue(back.isAllowSelfSigned());
        assertEquals("secret", back.getPassword());
        assertEquals(3000, back.getConnectTimeoutMs());
    }

    @Test
    public void cacheExpiresAndSingleLoader() {
        AtomicLong now = new AtomicLong(1000);
        TemplateCache cache = new TemplateCache(60_000, now::get);
        cache.putListing("k", new AdminApi.Listing(new ArrayList<>(), new ArrayList<>()), null);
        assertNotNull(cache.get("k"));
        now.addAndGet(60_001);
        assertNull(cache.get("k"));
        assertTrue(cache.tryStartLoading("k"));
        assertFalse(cache.tryStartLoading("k"));
        cache.finishLoading("k");
        assertTrue(cache.tryStartLoading("k"));
    }

    @Test
    public void fingerprintNormalisation() {
        assertEquals("AABB01", PinningTrustManager.normalize("aa:bb:01"));
    }

    // --------------------------------------------------------- names / LSD

    @Test
    public void nameRules() {
        assertNull(NameRules.validateServiceName("orders.v1:create_order"));
        assertNotNull(NameRules.validateServiceName("orders:"));
        assertNotNull(NameRules.validateServiceName("orders..x:y"));
        assertNotNull(NameRules.validateServiceName("orders:new"));
        assertNotNull(NameRules.validateCustomRoot("wfa.templates"));
        assertNull(NameRules.validateCustomRoot("templates"));
    }

    @Test
    public void localServiceWriter() throws Exception {
        File base = new File(System.getProperty("wfa.packageDir", "../../is-package/WfaFlowTemplates"),
                "ns/wfa/templates/core/tryCatchFinally");
        AdminApi.TemplateSource src = new AdminApi.TemplateSource("WfaFlowTemplates",
                new String(Files.readAllBytes(new File(base, "node.ndf").toPath()), StandardCharsets.UTF_8),
                new String(Files.readAllBytes(new File(base, "flow.xml").toPath()), StandardCharsets.UTF_8));
        TemplateInfo t = new TemplateInfo("base", "WfaFlowTemplates", "wfa.templates.core:tryCatchFinally", "core",
                "tryCatchFinally", "", new ArrayList<>(), new ArrayList<>());
        File ns = tmp.newFolder("MyPkg", "ns");
        List<File> created = LocalServiceWriter.write(ns, t, src, "MyPkg", "orders.process:createOrder", "Ticket 1");
        assertEquals(7, created.size());
        ValuesXml ndf = ValuesXml.parse(new File(ns, "orders/process/createOrder/node.ndf"));
        assertEquals("orders.process:createOrder", ndf.value("node_nsName"));
        assertEquals("MyPkg", ndf.value("node_pkg"));
        assertTrue(ndf.value("node_comment").startsWith(NodeTransformer.COMMENT_PREFIX));
        try {
            LocalServiceWriter.write(ns, t, src, "MyPkg", "orders.process:createOrder", null);
            fail();
        } catch (java.io.IOException expected) {
            assertTrue(new File(ns, "orders/process/createOrder/flow.xml").isFile());
        }
        try {
            LocalServiceWriter.write(ns, t, src, "MyPkg", "orders.process.createOrder:x", null);
            fail();
        } catch (java.io.IOException expected) {
            assertFalse(new File(ns, "orders/process/createOrder/x").exists());
        }
    }

    @Test
    public void embeddedPackageVersion() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bytes)) {
            z.putNextEntry(new ZipEntry("ns/x.txt"));
            z.write(1);
            z.putNextEntry(new ZipEntry("manifest.v3"));
            z.write("<?xml version=\"1.0\"?><Values version=\"2.0\"><value name=\"version\">1.2.3</value></Values>"
                    .getBytes(StandardCharsets.UTF_8));
        }
        assertEquals("1.2.3", EmbeddedPackage.version(new ByteArrayInputStream(bytes.toByteArray())));
        assertTrue(EmbeddedPackage.compare("1.10.0", "1.9.2") > 0);
        assertEquals(0, EmbeddedPackage.compare("1.0", "1.0.0"));
    }
}
