package wfa.templates;

// -----( IS Java Code Template v1.2

import com.wm.data.*;
import com.wm.util.Values;
import com.wm.app.b2b.server.Service;
import com.wm.app.b2b.server.ServiceException;
// --- <<IS-START-IMPORTS>> ---
// --- <<IS-END-IMPORTS>> ---

public final class admin

{
	// ---( internal utility methods )---

	final static admin _instance = new admin();

	static admin _newInstance() { return new admin(); }

	static admin _cast(Object o) { return (admin)o; }

	// ---( server methods )---




	public static final void applyGovernance (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(applyGovernance)>> ---
		// @sigtype java 3.5
		// [i] field:0:optional mode {"apply","remove"}
		// [o] field:0:required success
		// [o] field:0:required errorCode
		// [o] field:0:required message
		// [o] field:1:required actions
		// [o] field:1:required warnings
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.applyGovernance(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void getInfo (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(getInfo)>> ---
		// @sigtype java 3.5
		// [o] field:0:required packageVersion
		// [o] field:0:required apiVersion
		// [o] field:0:required isVersion
		// [o] field:0:required cloneStrategy
		// [o] field:0:required governanceEnabled
		// [o] field:0:required success
		// [o] field:0:required errorCode
		// [o] field:0:required message
		// [o] field:1:required warnings
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.getInfo(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void getTemplateSource (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(getTemplateSource)>> ---
		// @sigtype java 3.5
		// [i] field:0:optional sourcePackage
		// [i] field:0:required templateService
		// [i] field:0:optional customRootNamespace
		// [o] field:0:required sourcePackage
		// [o] field:0:required nodeNdf
		// [o] field:0:required flowXml
		// [o] field:0:required encoding
		// [o] field:0:required success
		// [o] field:0:required errorCode
		// [o] field:0:required message
		// [o] field:1:required warnings
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.getTemplateSource(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void instantiateTemplate (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(instantiateTemplate)>> ---
		// @sigtype java 3.5
		// [i] field:0:optional sourcePackage
		// [i] field:0:required templateService
		// [i] field:0:required targetPackage
		// [i] field:0:required targetService
		// [i] field:0:optional comment
		// [o] field:0:required createdService
		// [o] field:0:required cloneStrategy
		// [o] field:0:required success
		// [o] field:0:required errorCode
		// [o] field:0:required message
		// [o] field:1:required warnings
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.instantiateTemplate(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void listTemplates (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(listTemplates)>> ---
		// @sigtype java 3.5
		// [i] field:0:optional customPackages
		// [i] field:0:optional customRootNamespace
		// [o] record:1:required templates
		// [o] - field:0:required source
		// [o] - field:0:required sourcePackage
		// [o] - field:0:required templateService
		// [o] - field:0:required category
		// [o] - field:0:required name
		// [o] - field:0:required description
		// [o] - record:1:required inputs
		// [o] -- field:0:required name
		// [o] -- field:0:required type
		// [o] -- field:0:required dimension
		// [o] - record:1:required outputs
		// [o] -- field:0:required name
		// [o] -- field:0:required type
		// [o] -- field:0:required dimension
		// [o] field:0:required success
		// [o] field:0:required errorCode
		// [o] field:0:required message
		// [o] field:1:required warnings
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.listTemplates(pipeline);
		// --- <<IS-END>> ---


	}



	public static final void onStartup (IData pipeline)
        throws ServiceException
	{
		// --- <<IS-START(onStartup)>> ---
		// @sigtype java 3.5
		// Fully qualified on purpose: no imports/shared section to keep in sync with Designer.
		wfa.flowtemplates.core.AdminServices.onStartup(pipeline);
		// --- <<IS-END>> ---


	}
}
