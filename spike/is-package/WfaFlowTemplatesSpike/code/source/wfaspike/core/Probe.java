package wfaspike.core;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import com.wm.app.b2b.server.ServerAPI;
import com.wm.data.IData;
import com.wm.data.IDataCursor;
import com.wm.data.IDataFactory;
import com.wm.data.IDataUtil;

/**
 * Phase 0 spike probes. Read-only: nothing here changes the server.
 * Install the WfaFlowTemplatesSpike package ONLY on a development IS and remove it afterwards.
 */
public final class Probe {

    /** Classes inspected when introspectClass is called without className. */
    static final String[] DEFAULT_CLASSES = {
        "com.wm.app.b2b.server.ns.Namespace",
        "com.wm.lang.ns.NSNode",
        "com.wm.lang.ns.NSName",
        "com.wm.lang.ns.NSService",
        "com.wm.lang.flow.FlowService",
        "com.wm.app.b2b.server.PackageManager",
        "com.wm.app.b2b.server.Package",
        "com.wm.app.b2b.server.UserManager",
        "com.wm.app.b2b.server.Group",
        "com.wm.app.b2b.server.User",
        "com.wm.app.b2b.server.ACLManager",
        "com.wm.app.b2b.server.ACLGroup",
        "com.wm.app.b2b.server.InvokeState",
        "com.wm.app.b2b.server.Build",
    };

    private Probe() {
    }

    // ---------------------------------------------------------- introspection

    public static void introspectClass(IData pipeline) {
        String cls = get(pipeline, "className");
        String[] names = cls == null ? DEFAULT_CLASSES : new String[] {cls};
        List<IData> out = new ArrayList<IData>();
        for (String name : names) {
            IData d = IDataFactory.create();
            put(d, "className", name);
            try {
                Class<?> c = Class.forName(name);
                put(d, "found", "true");
                put(d, "superclass", c.getSuperclass() == null ? "" : c.getSuperclass().getName());
                List<String> ifaces = new ArrayList<String>();
                for (Class<?> i : c.getInterfaces()) {
                    ifaces.add(i.getName());
                }
                put(d, "interfaces", ifaces.toArray(new String[0]));
                List<String> sigs = new ArrayList<String>();
                for (Constructor<?> k : c.getConstructors()) {
                    sigs.add("new " + c.getSimpleName() + params(k.getParameterTypes()));
                }
                Method[] methods = c.getMethods();
                Arrays.sort(methods, new Comparator<Method>() {
                    public int compare(Method a, Method b) {
                        return a.getName().compareTo(b.getName());
                    }
                });
                for (Method m : methods) {
                    if (m.getDeclaringClass() == Object.class) {
                        continue;
                    }
                    sigs.add((Modifier.isStatic(m.getModifiers()) ? "static " : "") + m.getReturnType().getSimpleName()
                            + " " + m.getName() + params(m.getParameterTypes()));
                }
                put(d, "members", sigs.toArray(new String[0]));
            } catch (Throwable t) {
                put(d, "found", "false");
                put(d, "error", t.toString());
            }
            out.add(d);
        }
        put(pipeline, "classes", out.toArray(new IData[0]));
    }

    private static String params(Class<?>[] types) {
        StringBuilder b = new StringBuilder("(");
        for (int i = 0; i < types.length; i++) {
            if (i > 0) {
                b.append(", ");
            }
            b.append(types[i].getName());
        }
        return b.append(')').toString();
    }

    // -------------------------------------------------------- namespace files

    /** Lists services (with svc_type) below a folder of any package, e.g. WmRoot / wm.server.access. */
    public static void listServices(IData pipeline) {
        String pkg = get(pipeline, "packageName");
        String folder = get(pipeline, "folder");
        List<String> out = new ArrayList<String>();
        if (pkg != null && folder != null) {
            File dir = new File(new File(packageDir(pkg), "ns"), folder.replace('.', '/'));
            walk(dir, folder, out);
        }
        put(pipeline, "services", out.toArray(new String[0]));
    }

    private static void walk(File dir, String folder, List<String> out) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        Arrays.sort(children);
        for (File c : children) {
            File ndf = new File(c, "node.ndf");
            if (!c.isDirectory() || !ndf.isFile()) {
                continue;
            }
            String text = read(ndf);
            String type = between(text, "<value name=\"svc_type\">", "</value>");
            if (type == null) {
                walk(c, folder + "." + c.getName(), out);
            } else {
                out.add(folder + ":" + c.getName() + " [" + type + "]");
            }
        }
    }

    /** Raw files of a node (folder or service) of any package, to compare formats with ours. */
    public static void readNodeFiles(IData pipeline) {
        String pkg = get(pipeline, "packageName");
        String ns = get(pipeline, "nsName");
        if (pkg == null || ns == null) {
            put(pipeline, "error", "packageName and nsName are required");
            return;
        }
        File dir = new File(new File(packageDir(pkg), "ns"), ns.replace('.', '/').replace(':', '/'));
        List<IData> files = new ArrayList<IData>();
        File[] list = dir.listFiles();
        if (list != null) {
            Arrays.sort(list);
            for (File f : list) {
                if (f.isFile()) {
                    IData d = IDataFactory.create();
                    put(d, "name", f.getName());
                    put(d, "content", read(f));
                    files.add(d);
                }
            }
        }
        put(pipeline, "directory", dir.getAbsolutePath());
        put(pipeline, "files", files.toArray(new IData[0]));
    }

    // ------------------------------------------------------------- ACL probe

    /** Calls every zero/one-String-argument getter of ACLManager whose name contains "Acl" for a node. */
    public static void aclProbe(IData pipeline) {
        String node = get(pipeline, "nodeName");
        List<String> out = new ArrayList<String>();
        try {
            Class<?> c = Class.forName("com.wm.app.b2b.server.ACLManager");
            for (Method m : c.getMethods()) {
                if (!Modifier.isStatic(m.getModifiers()) || !m.getName().startsWith("get")
                        || !m.getName().toLowerCase().contains("acl")) {
                    continue;
                }
                Class<?>[] p = m.getParameterTypes();
                try {
                    Object v;
                    if (p.length == 0) {
                        v = m.invoke(null);
                    } else if (p.length == 1 && node != null && p[0] == String.class) {
                        v = m.invoke(null, node);
                    } else if (p.length == 1 && node != null && p[0].getName().equals("com.wm.lang.ns.NSName")) {
                        v = m.invoke(null, p[0].getMethod("create", String.class).invoke(null, node));
                    } else {
                        continue;
                    }
                    out.add(m.getName() + params(p) + " = " + describe(v));
                } catch (Throwable t) {
                    out.add(m.getName() + params(p) + " -> " + t);
                }
            }
        } catch (Throwable t) {
            out.add("ACLManager not available: " + t);
        }
        put(pipeline, "results", out.toArray(new String[0]));
    }

    private static String describe(Object v) {
        if (v == null) {
            return "null";
        }
        if (v instanceof Object[]) {
            return Arrays.toString((Object[]) v);
        }
        return v.getClass().getName() + ": " + v;
    }


    // ------------------------------------------------------------ grep flows

    /**
     * Searches flow.xml files of all non-Wfa packages for a text (e.g. "getLastError") and returns
     * the matching lines, to compare our generated format with flows saved by Designer.
     */
    public static void grepFlows(IData pipeline) {
        String text = get(pipeline, "text");
        int max = 40;
        List<String> out = new ArrayList<String>();
        File packages = packageDir("WfaFlowTemplatesSpike").getParentFile();
        File[] pkgs = packages.listFiles();
        if (text != null && pkgs != null) {
            Arrays.sort(pkgs);
            for (File p : pkgs) {
                if (p.getName().startsWith("Wfa")) {
                    continue;
                }
                grep(new File(p, "ns"), p.getName(), text, out, max);
                if (out.size() >= max) {
                    break;
                }
            }
        }
        put(pipeline, "matches", out.toArray(new String[0]));
    }

    private static void grep(File dir, String pkg, String text, List<String> out, int max) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File c : children) {
            if (out.size() >= max) {
                return;
            }
            if (c.isDirectory()) {
                grep(c, pkg, text, out, max);
            } else if (c.getName().equals("flow.xml")) {
                String[] lines = read(c).split("\\r?\\n");
                for (int i = 0; i < lines.length && out.size() < max; i++) {
                    if (lines[i].contains(text)) {
                        StringBuilder ctx = new StringBuilder(pkg + " " + c.getParentFile().getName() + ":" + (i + 1) + ":");
                        for (int j = i; j < Math.min(lines.length, i + 6); j++) {
                            ctx.append("\n").append(lines[j].trim());
                        }
                        out.add(ctx.toString());
                    }
                }
            }
        }
    }

    // --------------------------------------------------------------- helpers

    static File packageDir(String pkg) {
        try {
            return ServerAPI.getPackageConfigDir(pkg).getParentFile();
        } catch (Throwable t) {
            return new File("packages", pkg);
        }
    }

    static String read(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return "(" + e + ")";
        }
    }

    static String between(String s, String a, String b) {
        int i = s.indexOf(a);
        if (i < 0) {
            return null;
        }
        int j = s.indexOf(b, i + a.length());
        return j < 0 ? null : s.substring(i + a.length(), j);
    }

    static String get(IData d, String key) {
        IDataCursor c = d.getCursor();
        try {
            Object v = IDataUtil.get(c, key);
            return v == null || v.toString().trim().isEmpty() ? null : v.toString().trim();
        } finally {
            c.destroy();
        }
    }

    static void put(IData d, String key, Object value) {
        IDataCursor c = d.getCursor();
        try {
            IDataUtil.put(c, key, value);
        } finally {
            c.destroy();
        }
    }
}
