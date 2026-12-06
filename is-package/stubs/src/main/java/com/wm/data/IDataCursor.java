/* COMPILE-TIME STUB ONLY (see IData.java). */
package com.wm.data;

public interface IDataCursor {
    boolean first(String key);
    boolean next();
    boolean first();
    String getKey();
    Object getValue();
    void setValue(Object value);
    void insertAfter(String key, Object value);
    boolean delete();
    void destroy();
}
