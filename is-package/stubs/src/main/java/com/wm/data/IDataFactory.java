/* COMPILE-TIME STUB ONLY (see IData.java). Minimal working implementation for local unit tests. */
package com.wm.data;

import java.util.ArrayList;
import java.util.List;

public class IDataFactory {

    public static IData create() {
        return new StubIData();
    }

    static final class StubIData implements IData {
        final List<Object[]> entries = new ArrayList<Object[]>();

        public IDataCursor getCursor() {
            return new StubCursor(this);
        }
    }

    static final class StubCursor implements IDataCursor {
        private final StubIData data;
        private int pos = -1;

        StubCursor(StubIData data) {
            this.data = data;
        }

        public boolean first(String key) {
            for (int i = 0; i < data.entries.size(); i++) {
                if (data.entries.get(i)[0].equals(key)) {
                    pos = i;
                    return true;
                }
            }
            return false;
        }

        public boolean first() {
            pos = 0;
            return !data.entries.isEmpty();
        }

        public boolean next() {
            pos++;
            return pos < data.entries.size();
        }

        public String getKey() {
            return (String) data.entries.get(pos)[0];
        }

        public Object getValue() {
            return data.entries.get(pos)[1];
        }

        public void setValue(Object value) {
            data.entries.get(pos)[1] = value;
        }

        public void insertAfter(String key, Object value) {
            data.entries.add(pos + 1, new Object[] {key, value});
            pos++;
        }

        public boolean delete() {
            if (pos < 0 || pos >= data.entries.size()) {
                return false;
            }
            data.entries.remove(pos);
            pos--;
            return true;
        }

        public void destroy() {
        }

        void append(String key, Object value) {
            data.entries.add(new Object[] {key, value});
            pos = data.entries.size() - 1;
        }
    }
}
