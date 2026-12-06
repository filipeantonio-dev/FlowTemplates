package wfa.flowtemplates.core;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Reflection helpers for calling IS classes that are not part of the compile-time stubs.
 * A missing class or method is reported as {@link NotFound} so callers can degrade cleanly.
 */
public final class Reflect {

    private Reflect() {
    }

    /** Thrown when none of the candidate methods exists. */
    public static final class NotFound extends Exception {
        private static final long serialVersionUID = 1L;

        NotFound(String message) {
            super(message);
        }
    }

    public static Class<?> cls(String name) throws NotFound {
        try {
            return Class.forName(name);
        } catch (Throwable t) {
            throw new NotFound("Class not found: " + name);
        }
    }

    /**
     * Calls the first method among {@code names} (in order) whose parameter count matches
     * {@code args} and whose parameter types accept the arguments after conversion.
     * Supported conversion: String → com.wm.lang.ns.NSName (via NSName.create).
     *
     * @param target an instance, or a Class for static methods
     */
    public static Object call(Object target, String[] names, Object... args) throws Exception {
        Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass();
        boolean isStatic = target instanceof Class;
        for (String name : names) {
            for (Method m : c.getMethods()) {
                if (!m.getName().equals(name) || m.getParameterTypes().length != args.length
                        || Modifier.isStatic(m.getModifiers()) != isStatic) {
                    continue;
                }
                Object[] converted = convert(m.getParameterTypes(), args);
                if (converted == null) {
                    continue;
                }
                try {
                    return m.invoke(isStatic ? null : target, converted);
                } catch (java.lang.reflect.InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Exception) {
                        throw (Exception) cause;
                    }
                    throw new RuntimeException(cause);
                }
            }
        }
        throw new NotFound("None of " + java.util.Arrays.toString(names) + "/" + args.length + " found on " + c.getName());
    }

    private static Object[] convert(Class<?>[] types, Object[] args) {
        Object[] out = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            Object a = args[i];
            Class<?> t = types[i];
            if (a == null) {
                if (t.isPrimitive()) {
                    return null;
                }
                out[i] = null;
            } else if (t.isInstance(a)) {
                out[i] = a;
            } else if (a instanceof String && "com.wm.lang.ns.NSName".equals(t.getName())) {
                try {
                    out[i] = t.getMethod("create", String.class).invoke(null, a);
                } catch (Exception e) {
                    return null;
                }
            } else {
                return null;
            }
        }
        return out;
    }
}
