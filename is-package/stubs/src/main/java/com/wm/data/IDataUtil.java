/* COMPILE-TIME STUB ONLY (see IData.java). */
package com.wm.data;

public class IDataUtil {

    public static Object get(IDataCursor c, String key) {
        return c.first(key) ? c.getValue() : null;
    }

    public static String getString(IDataCursor c, String key) {
        Object v = get(c, key);
        return v == null ? null : v.toString();
    }

    public static void put(IDataCursor c, String key, Object value) {
        if (c.first(key)) {
            c.setValue(value);
        } else {
            ((IDataFactory.StubCursor) c).append(key, value);
        }
    }
}
