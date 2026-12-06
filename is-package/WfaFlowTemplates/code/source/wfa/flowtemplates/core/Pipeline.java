package wfa.flowtemplates.core;

import java.util.List;

import com.wm.data.IData;
import com.wm.data.IDataCursor;
import com.wm.data.IDataFactory;
import com.wm.data.IDataUtil;

/** Small null-safe helpers around IData. Only public IS API is used. */
public final class Pipeline {

    private Pipeline() {
    }

    /** Returns the trimmed String value of {@code key}, or {@code null} if absent or blank. */
    public static String getString(IData data, String key) {
        IDataCursor c = data.getCursor();
        try {
            Object v = IDataUtil.get(c, key);
            if (v == null) {
                return null;
            }
            String s = v.toString().trim();
            return s.isEmpty() ? null : s;
        } finally {
            c.destroy();
        }
    }

    public static String getString(IData data, String key, String defaultValue) {
        String v = getString(data, key);
        return v == null ? defaultValue : v;
    }

    public static void put(IData data, String key, Object value) {
        IDataCursor c = data.getCursor();
        try {
            IDataUtil.put(c, key, value);
        } finally {
            c.destroy();
        }
    }

    public static IData doc(Object... keyValues) {
        IData d = IDataFactory.create();
        for (int i = 0; i + 1 < keyValues.length; i += 2) {
            if (keyValues[i + 1] != null) {
                put(d, (String) keyValues[i], keyValues[i + 1]);
            }
        }
        return d;
    }

    public static IData[] docList(List<IData> list) {
        return list.toArray(new IData[list.size()]);
    }

    public static String[] stringList(List<String> list) {
        return list.toArray(new String[list.size()]);
    }
}
