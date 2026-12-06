package wfaspike;

// -----( IS Java Code Template v1.2

import com.wm.data.*;
import com.wm.util.Values;
import com.wm.app.b2b.server.Service;
import com.wm.app.b2b.server.ServiceException;
// --- <<IS-START-IMPORTS>> ---
// --- <<IS-END-IMPORTS>> ---

public final class tools

{
	// ---( internal utility methods )---

	final static tools _instance = new tools();

	static tools _newInstance() { return new tools(); }

	static tools _cast(Object o) { return (tools)o; }

	// ---( server methods )---




	public static final void aclProbe (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(aclProbe)>> ---
		// @sigtype java 3.5
		// [i] field:0:required nodeName
		// [o] field:1:required results
		wfaspike.core.Probe.aclProbe(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void grepFlows (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(grepFlows)>> ---
		// @sigtype java 3.5
		// [i] field:0:required text
		// [o] field:1:required matches
		wfaspike.core.Probe.grepFlows(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void introspectClass (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(introspectClass)>> ---
		// @sigtype java 3.5
		// [i] field:0:optional className
		// [o] record:1:required classes
		// [o] - field:0:required className
		// [o] - field:0:required found
		// [o] - field:0:optional superclass
		// [o] - field:1:optional interfaces
		// [o] - field:1:optional members
		// [o] - field:0:optional error
		wfaspike.core.Probe.introspectClass(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void listServices (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(listServices)>> ---
		// @sigtype java 3.5
		// [i] field:0:required packageName
		// [i] field:0:required folder
		// [o] field:1:required services
		wfaspike.core.Probe.listServices(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void readNodeFiles (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(readNodeFiles)>> ---
		// @sigtype java 3.5
		// [i] field:0:required packageName
		// [i] field:0:required nsName
		// [o] field:0:required directory
		// [o] record:1:required files
		// [o] - field:0:required name
		// [o] - field:0:required content
		wfaspike.core.Probe.readNodeFiles(pipeline);
		// --- <<IS-END>> ---


	}
}
