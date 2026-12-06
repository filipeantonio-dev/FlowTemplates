import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).parent))
from flowlib import *
from pathlib import Path
NS = Path(__file__).resolve().parent.parent / Path('examples/WfaFlowTemplatesExamples/ns/templates')

# ---------------- tryCatchFinally
tcf = flow(
  seq("main", "DONE", "Error-handling structure (do not change the EXIT-ON settings)",
    ensure_correlation(),
    seq("tryCatch", "SUCCESS", "Runs 'try'; if it fails, runs 'catch'",
      seq("try", "FAILURE", "Business logic. Any failing step jumps to 'catch'. Pipeline changes made here are rolled back on failure.",
        map_("TODO: business logic. Read inputData, write outputData.", name="businessLogic"),
        map_("Success", setter("/status;1;0", "SUCCESS"))),
      seq("catch", "DONE", "Error handling. Errors are returned in status/errorMessage, not rethrown. To propagate the error instead, add an EXIT ($flow, FAILURE) step after 'main'.",
        get_last_error(),
        map_("Error", setter("/status;1;0", "ERROR")))),
    seq("finally", "DONE", "Always runs (success or error): release resources, final logging.",
      map_("TODO: clean-up", name="cleanup"))))

# ---------------- restApiWrapper
api = flow(
  seq("main", "DONE", "REST structure (do not change the EXIT-ON settings)",
    ensure_correlation(),
    seq("validate", "FAILURE", "Payload validation BEFORE the try block: a failed 'try' rolls back the pipeline, so the 400 must be decided here.",
      branch("Missing body -> HTTP 400",
        map_("Bad request",
             setter("/httpStatus;1;0", "400"),
             setter("/status;1;0", "ERROR"),
             setter("/errorMessage;1;0", "Validation: request body is required"),
             name="$null"),
        switch="/requestBody"),
      map_("TODO: schema validation. INVOKE pub.schema:validate (object = requestBody, conformsTo = your document type); if isValid = false, set httpStatus=400, status=ERROR and errorMessage here.", name="schemaValidation")),
    branch("Process only when validation set no HTTP status",
      seq("$null", "FAILURE", "",
        seq("tryCatch", "SUCCESS", "Runs 'try'; if it fails, runs 'catch'",
          seq("try", "FAILURE", "Business logic. Pipeline changes made here are rolled back on failure.",
            map_("TODO: business logic. Read requestBody/headers, write responseBody.", name="businessLogic"),
            map_("Success", setter("/httpStatus;1;0", "200"), setter("/status;1;0", "SUCCESS"))),
          seq("catch", "DONE", "Technical error -> HTTP 500",
            get_last_error(),
            map_("Internal error", setter("/httpStatus;1;0", "500"), setter("/status;1;0", "ERROR"))))),
      switch="/httpStatus"),
    branch("Error response body",
      map_("Error details for the caller",
           setter("/responseBody;2;0/errorMessage;1;0", "%errorMessage%", variables=True),
           setter("/responseBody;2;0/correlationId;1;0", "%correlationId%", variables=True),
           name="ERROR"),
      switch="/status"),
    seq("finally", "DONE", "Always sets the HTTP status and Content-Type",
      invoke("pub.flow:setResponseCode", "HTTP status from httpStatus",
             inp=[copy("/httpStatus;1;0", "/responseCode;1;0")],
             out=[delete("/responseCode;1;0"), delete("/reasonPhrase;1;0")]),
      invoke("pub.flow:setResponseHeader", "Content-Type",
             inp=[setter("/fieldName;1;0", "Content-Type"), setter("/fieldValue;1;0", "application/json; charset=UTF-8")],
             out=[delete("/fieldName;1;0"), delete("/fieldValue;1;0")]))))

# ---------------- batchIterator
add_one = lambda path, label: invoke("pub.math:addInts", label,
    inp=[copy(path, "/num1;1;0"), setter("/num2;1;0", "1")],
    out=[copy("/value;1;0", path), delete("/value;1;0"), delete("/num1;1;0"), delete("/num2;1;0")])
batch = flow(
  seq("main", "DONE", "Error-handling structure (do not change the EXIT-ON settings)",
    ensure_correlation(),
    seq("tryCatch", "SUCCESS", "Runs 'try'; if it fails, runs 'catch'",
      seq("try", "FAILURE", "Batch processing",
        invoke("pub.list:sizeOfList", "summary/total = number of items",
               inp=[copy("/items;2;1", "/fromList;3;1")],
               out=[copy("/size;1;0", "/summary;2;0/total;1;0"), delete("/size;1;0"), delete("/fromList;3;1")]),
        map_("Initialise counters",
             setter("/summary;2;0/successCount;1;0", "0"),
             setter("/summary;2;0/failureCount;1;0", "0")),
        loop("/items", "One iteration per item. Inside the loop 'items' is the current item and $iteration its 1-based position.",
          seq("itemTryCatch", "SUCCESS", "Per-item error handling: a failing item does not stop the batch",
            seq("processItem", "FAILURE", "Processing of one item",
              map_("TODO: business logic for the current item (pipeline variable 'items').", name="businessLogic"),
              add_one("/summary;2;0/successCount;1;0", "successCount + 1")),
            seq("itemCatch", "DONE", "Records the failure and continues with the next item",
              get_last_error("/failure;2;0/errorMessage;1;0"),
              map_("Failure position", setter("/failure;2;0/index;1;0", "%$iteration%", variables=True)),
              invoke("pub.list:appendToDocumentList", "Append to summary/failures",
                     inp=[copy("/summary;2;0/failures;2;1", "/toList;2;1"), copy("/failure;2;0", "/fromItem;2;0")],
                     out=[copy("/toList;2;1", "/summary;2;0/failures;2;1"), delete("/toList;2;1"), delete("/fromItem;2;0"), delete("/failure;2;0")]),
              add_one("/summary;2;0/failureCount;1;0", "failureCount + 1")))),
        branch("Overall status: SUCCESS when no item failed, otherwise PARTIAL",
          map_("All items processed", setter("/status;1;0", "SUCCESS"), name="%summary/failureCount% == 0"),
          map_("Some items failed (see summary/failures)", setter("/status;1;0", "PARTIAL"), name="$default"),
          expressions=True)),
      seq("catch", "DONE", "Unexpected error outside the per-item handling",
        get_last_error(),
        map_("Error", setter("/status;1;0", "ERROR")))),
    seq("finally", "DONE", "Always runs",
      map_("TODO: clean-up", name="cleanup"))))

# ---------------- publishableDocHandler
pub = flow(
  seq("main", "DONE", "Error-handling structure (do not change the EXIT-ON settings)",
    map_("correlationId from the document envelope (_env exists only on published documents)",
         copy("/canonicalDoc;2;0/_env;2;0/uuid;1;0", "/correlationId;1;0")),
    ensure_correlation(),
    seq("tryCatch", "SUCCESS", "Runs 'try'; if it fails, runs 'catch'",
      seq("try", "FAILURE", "Document processing",
        map_("TODO: business logic for canonicalDoc.", name="businessLogic"),
        map_("Processed", setter("/ackStatus;1;0", "ACK"), setter("/status;1;0", "SUCCESS"))),
      seq("catch", "DONE", "Classifies the error. Retry is thrown AFTER 'main', because a step failing inside an EXIT-ON=DONE sequence would be swallowed.",
        get_last_error(),
        map_("TODO: set isTransient=true for transient errors (e.g. connection/timeouts) that should be retried",
             setter("/isTransient;1;0", "false"), name="classifyError"),
        branch("Permanent errors are logged and rejected",
          seq("$default", "FAILURE", "",
            invoke("pub.flow:debugLog", "Permanent error",
                   inp=[setter("/message;1;0", "Permanent error, correlationId=%correlationId%: %errorMessage%", variables=True),
                        setter("/function;1;0", "publishableDocHandler"),
                        setter("/level;1;0", "Error")],
                   out=[delete("/message;1;0"), delete("/function;1;0"), delete("/level;1;0")]),
            map_("Rejected", setter("/ackStatus;1;0", "REJECTED"), setter("/status;1;0", "ERROR"))),
          seq("true", "FAILURE", "Transient: keep for retry after 'main'",
            map_("Retry", setter("/ackStatus;1;0", "RETRY"), setter("/status;1;0", "ERROR"))),
          switch="/isTransient"))),
    seq("finally", "DONE", "Always runs",
      map_("TODO: clean-up", name="cleanup"))),
  branch("Transient error: ask the trigger to retry (requires max retry attempts > 0 on the trigger)",
    seq("true", "FAILURE", "",
      invoke("pub.flow:throwExceptionForRetry", "", inp=[copy("/errorMessage;1;0", "/message;1;0")])),
    switch="/isTransient"))

for rel, xml in [("core/tryCatchFinally", tcf), ("api/restApiWrapper", api),
                 ("core/batchIterator", batch), ("messaging/publishableDocHandler", pub)]:
    d = NS / rel; d.mkdir(parents=True, exist_ok=True)
    # pretty-print for readability
    import xml.dom.minidom as md
    pretty = md.parseString(xml.encode()).toprettyxml(indent="  ", encoding="UTF-8").decode()
    pretty = "\n".join(l for l in pretty.splitlines() if l.strip())
    pretty = pretty.replace('<?xml version="1.0" encoding="UTF-8"?>', '<?xml version="1.0" encoding="UTF-8"?>\n', 1)
    (d / "flow.xml").write_text(pretty + "\n", encoding="utf-8", newline="\n")
    print("wrote", d / "flow.xml")
