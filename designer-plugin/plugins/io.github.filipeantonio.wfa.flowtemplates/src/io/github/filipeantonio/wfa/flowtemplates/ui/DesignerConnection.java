package io.github.filipeantonio.wfa.flowtemplates.ui;

import java.lang.reflect.Array;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import io.github.filipeantonio.wfa.flowtemplates.Activator;
import io.github.filipeantonio.wfa.flowtemplates.core.IsClientException;
import io.github.filipeantonio.wfa.flowtemplates.core.IsInvoker;

/**
 * Invokes IS services through the session Designer already has with the server of the selected
 * Package Navigator node: same server, same user, no password or profile to configure.
 *
 * Everything is reflection: the navigator node exposes its server connection
 * ({@code getServer()} on Designer 12.1), which holds an IS client
 * {@code com.wm.app.b2b.client.Context}; the pipeline is converted to/from {@code com.wm.data.IData}
 * with the classes of that Context's class loader.
 */
public final class DesignerConnection implements IsInvoker {

    static final String CONTEXT_CLASS = "com.wm.app.b2b.client.Context";
    static final String[] SERVER_GETTERS = {"getServer", "getServerConnection", "getISServer", "getConnection"};

    /** Server connection class → path of getters to its Context (null = none found). */
    private static final Map<Class<?>, String[]> PATHS = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> LOGGED = new ConcurrentHashMap<>();

    private final Object server;
    private final String name;
    private final String host;

    private DesignerConnection(Object server, String name, String host) {
        this.server = server;
        this.name = name;
        this.host = host;
    }

    /** Session of the node's server, or null if this Designer version does not expose one. */
    public static DesignerConnection forNode(Object node) {
        if (node == null) {
            return null;
        }
        try {
            Object server = DesignerBridge.call(node, SERVER_GETTERS);
            if (server == null) {
                return null;
            }
            if (path(server) == null) {
                return null;
            }
            String name = DesignerBridge.string(node, DesignerBridge.SERVER_NAME);
            if (name == null || name.isEmpty()) {
                name = DesignerBridge.string(server, new String[] {"getName", "getAlias", "getServerName"});
            }
            String host = DesignerBridge.string(server, new String[] {"getHost", "getHostName", "getServerHost"});
            if (host == null) {
                host = hostFromToString(server.toString());
            }
            return new DesignerConnection(server, name == null ? "Integration Server" : name, host);
        } catch (Throwable t) {
            Activator.warn("Could not use Designer's server connection; falling back to the HTTP profile", t);
            return null;
        }
    }

    /** "localhost:5555" → "localhost". */
    static String hostFromToString(String s) {
        if (s == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([A-Za-z0-9_.\\-]+):(\\d{2,5})").matcher(s);
        return m.find() ? m.group(1) : null;
    }

    @Override
    public String id() {
        return "designer|" + name + "|" + (host == null ? "" : host);
    }

    @Override
    public String describe() {
        return "Designer server '" + name + "'" + (host == null ? "" : " (" + host + ")");
    }

    @Override
    public String host() {
        return host;
    }

    public String getName() {
        return name;
    }

    // ------------------------------------------------------------- invoke

    @Override
    public Map<String, Object> invoke(String fullServiceName, Map<String, Object> input, int readTimeoutMs)
            throws IsClientException {
        int idx = fullServiceName.indexOf(':');
        String ns = fullServiceName.substring(0, idx);
        String svc = fullServiceName.substring(idx + 1);
        Object context;
        try {
            context = context(server);
        } catch (Throwable t) {
            throw new IsClientException(IsClientException.Kind.UNREACHABLE,
                    "Designer is not connected to " + name + ": " + rootMessage(t), 0, null, t);
        }
        if (context == null) {
            throw new IsClientException(IsClientException.Kind.UNREACHABLE,
                    "Designer is not connected to " + name + ". Log on to the server in Designer and try again.");
        }
        ClassLoader cl = context.getClass().getClassLoader();
        try {
            Object in = toIData(input, cl);
            Class<?> idata = Class.forName("com.wm.data.IData", false, cl);
            Method m = context.getClass().getMethod("invoke", String.class, String.class, idata);
            Object out = m.invoke(context, ns, svc, in);
            return fromIData(out);
        } catch (InvocationTargetException e) {
            throw classify(fullServiceName, e.getTargetException());
        } catch (Throwable t) {
            throw new IsClientException(IsClientException.Kind.PROTOCOL,
                    "Could not invoke " + fullServiceName + " through Designer: " + rootMessage(t), 0, null, t);
        }
    }

    private IsClientException classify(String service, Throwable t) {
        String msg = rootMessage(t);
        String low = msg.toLowerCase(Locale.ROOT);
        IsClientException.Kind kind;
        if ((low.contains("not found") || low.contains("does not exist") || low.contains("unknown service"))
                && low.contains(service.substring(0, service.indexOf(':')).toLowerCase(Locale.ROOT))) {
            kind = IsClientException.Kind.PACKAGE_NOT_INSTALLED;
        } else if (low.contains("access denied") || low.contains("not authorized") || low.contains("acl")
                || low.contains("permission")) {
            kind = IsClientException.Kind.FORBIDDEN;
        } else if (low.contains("not connected") || low.contains("connection") || low.contains("socket")
                || low.contains("session")) {
            kind = IsClientException.Kind.UNREACHABLE;
        } else {
            kind = IsClientException.Kind.HTTP_ERROR;
        }
        return new IsClientException(kind, msg, 0, null, t);
    }

    static String rootMessage(Throwable t) {
        Throwable r = t;
        while (r.getCause() != null && r.getCause() != r) {
            r = r.getCause();
        }
        String m = r.getMessage();
        if (m == null || m.isEmpty()) {
            m = t.getMessage();
        }
        return m == null || m.isEmpty() ? r.getClass().getSimpleName() : m;
    }

    // --------------------------------------------- discovery of the Context

    /** Getter path from the server connection to its Context, discovered once per class. */
    private static String[] path(Object server) {
        Class<?> c = server.getClass();
        String[] cached = PATHS.get(c);
        if (cached != null) {
            return cached.length == 0 ? null : cached;
        }
        String[] found = discover(server);
        PATHS.put(c, found == null ? new String[0] : found);
        if (found == null && LOGGED.putIfAbsent(c, Boolean.TRUE) == null) {
            Activator.warn("No IS client Context found on " + c.getName() + " (getters: " + getters(c)
                    + "); using the HTTP connection profile instead", null);
        } else if (found != null && LOGGED.putIfAbsent(c, Boolean.TRUE) == null) {
            Activator.info("Using Designer's session to the IS: " + c.getName() + "." + String.join("().", found) + "()");
        }
        return found;
    }

    /** Context-returning getter on the server, or one level below (session/connection objects). */
    private static String[] discover(Object server) {
        for (Method m : getterList(server.getClass())) {
            if (isContextType(m.getReturnType())) {
                return new String[] {m.getName()};
            }
        }
        for (Method m : getterList(server.getClass())) {
            String rt = m.getReturnType().getName();
            if (!(rt.contains("Session") || rt.contains("Connection") || rt.contains("Client"))
                    || rt.startsWith("java.")) {
                continue;
            }
            for (Method m2 : getterList(m.getReturnType())) {
                if (isContextType(m2.getReturnType())) {
                    return new String[] {m.getName(), m2.getName()};
                }
            }
        }
        return null;
    }

    private static Object context(Object server) throws Exception {
        String[] p = path(server);
        if (p == null) {
            return null;
        }
        Object cur = server;
        for (String g : p) {
            if (cur == null) {
                return null;
            }
            Method m = cur.getClass().getMethod(g);
            m.setAccessible(true);
            cur = m.invoke(cur);
        }
        return cur;
    }

    private static boolean isContextType(Class<?> t) {
        for (Class<?> c = t; c != null; c = c.getSuperclass()) {
            if (CONTEXT_CLASS.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    private static List<Method> getterList(Class<?> c) {
        List<Method> out = new ArrayList<>();
        for (Method m : c.getMethods()) {
            if (m.getParameterCount() == 0 && !Modifier.isStatic(m.getModifiers()) && m.getReturnType() != void.class
                    && !m.getReturnType().isPrimitive() && m.getDeclaringClass() != Object.class) {
                out.add(m);
            }
        }
        return out;
    }

    private static String getters(Class<?> c) {
        StringBuilder b = new StringBuilder();
        for (Method m : getterList(c)) {
            if (b.length() > 0) {
                b.append(", ");
            }
            b.append(m.getName()).append(':').append(m.getReturnType().getSimpleName());
        }
        return b.toString();
    }

    // --------------------------------------------------- Map <-> IData

    static Object toIData(Map<String, Object> map, ClassLoader cl) throws Exception {
        Class<?> factory = Class.forName("com.wm.data.IDataFactory", true, cl);
        Object idata = factory.getMethod("create").invoke(null);
        Object cursor = idata.getClass().getMethod("getCursor").invoke(idata);
        Method insert = cursor.getClass().getMethod("insertAfter", String.class, Object.class);
        try {
            for (Map.Entry<String, Object> e : map.entrySet()) {
                insert.invoke(cursor, e.getKey(), toIDataValue(e.getValue(), cl));
            }
        } finally {
            cursor.getClass().getMethod("destroy").invoke(cursor);
        }
        return idata;
    }

    @SuppressWarnings("unchecked")
    private static Object toIDataValue(Object v, ClassLoader cl) throws Exception {
        if (v instanceof Map) {
            return toIData((Map<String, Object>) v, cl);
        }
        if (v instanceof List) {
            List<Object> l = (List<Object>) v;
            boolean docs = !l.isEmpty() && l.get(0) instanceof Map;
            if (docs) {
                Class<?> idata = Class.forName("com.wm.data.IData", false, cl);
                Object arr = Array.newInstance(idata, l.size());
                for (int i = 0; i < l.size(); i++) {
                    Array.set(arr, i, toIData((Map<String, Object>) l.get(i), cl));
                }
                return arr;
            }
            String[] arr = new String[l.size()];
            for (int i = 0; i < l.size(); i++) {
                arr[i] = l.get(i) == null ? null : l.get(i).toString();
            }
            return arr;
        }
        return v == null ? null : v.toString();
    }

    static Map<String, Object> fromIData(Object idata) throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        if (idata == null) {
            return out;
        }
        Object cursor = idata.getClass().getMethod("getCursor").invoke(idata);
        Class<?> cc = cursor.getClass();
        Method next = cc.getMethod("next");
        Method key = cc.getMethod("getKey");
        Method value = cc.getMethod("getValue");
        try {
            while (Boolean.TRUE.equals(next.invoke(cursor))) {
                out.put(String.valueOf(key.invoke(cursor)), fromIDataValue(value.invoke(cursor)));
            }
        } finally {
            cc.getMethod("destroy").invoke(cursor);
        }
        return out;
    }

    private static Object fromIDataValue(Object v) throws Exception {
        if (v == null) {
            return null;
        }
        if (v.getClass().isArray()) {
            List<Object> l = new ArrayList<>();
            for (int i = 0; i < Array.getLength(v); i++) {
                l.add(fromIDataValue(Array.get(v, i)));
            }
            return l;
        }
        if (isIData(v.getClass())) {
            return fromIData(v);
        }
        return v.toString();
    }

    private static boolean isIData(Class<?> c) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            for (Class<?> i : k.getInterfaces()) {
                if ("com.wm.data.IData".equals(i.getName()) || isIData(i)) {
                    return true;
                }
            }
        }
        return false;
    }
}
