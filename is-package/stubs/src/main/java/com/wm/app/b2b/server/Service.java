/* COMPILE-TIME STUB ONLY (see com/wm/data/IData.java). */
package com.wm.app.b2b.server;

import com.wm.data.IData;
import com.wm.data.IDataFactory;

public class Service {

    /** Test hook: local unit tests can intercept invocations. Not part of the real API. */
    public interface StubInvoker {
        IData invoke(String ifc, String svc, IData input) throws Exception;
    }

    public static StubInvoker stubInvoker;

    public static IData doInvoke(String ifc, String svc, IData input) throws Exception {
        if (stubInvoker != null) {
            return stubInvoker.invoke(ifc, svc, input);
        }
        return IDataFactory.create();
    }
}
