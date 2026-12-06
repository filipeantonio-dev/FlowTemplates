import sys, pathlib; sys.path.insert(0, str(pathlib.Path(__file__).parent))
from flowlib import *
from pathlib import Path
import xml.dom.minidom as md
NS = Path(__file__).resolve().parent.parent / Path('spike/is-package/WfaFlowTemplatesSpike/ns/wfaspike/experiments')

def catch_flow(out_ops, label):
    return flow(
      seq("tryCatch", "SUCCESS", label,
        seq("try", "FAILURE", "", exit_("try", "FAILURE", "boom from try")),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", "", out=out_ops))))

flows = {
  "lastErrorRecref": catch_flow([copy("/lastError;4;0;pub.event:exceptionInfo/error;1;0", "/errorMessage;1;0")], "recref path"),
  "lastErrorRecord": catch_flow([copy("/lastError;2;0/error;1;0", "/errorMessage;1;0")], "record path"),
  "lastErrorRaw": catch_flow([], "raw"),
  "lastErrorFromService": flow(
      seq("tryCatch", "SUCCESS", "service exception",
        seq("try", "FAILURE", "", invoke("pub.math:addInts", "", inp=[setter("/num1;1;0", "notANumber"), setter("/num2;1;0", "1")])),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", "", out=[copy("/lastError;4;0;pub.event:exceptionInfo/error;1;0", "/errorMessage;1;0")])))),
  "lastErrorExitParent": flow(
      seq("tryCatch", "SUCCESS", "exit $parent",
        seq("try", "FAILURE", "", exit_("$parent", "FAILURE", "boom from parent")),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", "", out=[copy("/lastError;4;0;pub.event:exceptionInfo/error;1;0", "/errorMessage;1;0")])))),
  "svcRecordPath": flow(
      seq("tryCatch", "SUCCESS", "",
        seq("try", "FAILURE", "", invoke("pub.math:addInts", "", inp=[setter("/num1;1;0", "x"), setter("/num2;1;0", "1")])),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", "", out=[copy("/lastError;2;0/error;1;0", "/errorMessage;1;0"), delete("/lastError;2;0")])))),
  "svcRecref2": flow(
      seq("tryCatch", "SUCCESS", "",
        seq("try", "FAILURE", "", invoke("pub.math:addInts", "", inp=[setter("/num1;1;0", "x"), setter("/num2;1;0", "1")])),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", "", out=[copy("/lastError;2;0;pub.event:exceptionInfo/error;1;0", "/errorMessage;1;0")])))),
  "svcSubstitution": flow(
      seq("tryCatch", "SUCCESS", "",
        seq("try", "FAILURE", "", invoke("pub.math:addInts", "", inp=[setter("/num1;1;0", "x"), setter("/num2;1;0", "1")])),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", ""),
            map_("", setter("/errorMessage;1;0", "%lastError/error%", variables=True), delete("/lastError;2;0"))))),
  "exitSubstitution": flow(
      seq("tryCatch", "SUCCESS", "",
        seq("try", "FAILURE", "", exit_("try", "FAILURE", "boom")),
        seq("catch", "DONE", "", invoke("pub.flow:getLastError", ""),
            map_("", setter("/errorMessage;1;0", "%lastError/error%", variables=True))))),
  "variableSubstitution": flow(
      map_("a", setter("/a;1;0", "A")),
      map_("b", setter("/b;1;0", "x-%a%", variables=True))),
}
for name, xml in flows.items():
    d = NS / name; d.mkdir(parents=True, exist_ok=True)
    pretty = md.parseString(xml.encode()).toprettyxml(indent="  ", encoding="UTF-8").decode()
    pretty = "\n".join(l for l in pretty.splitlines() if l.strip())
    pretty = pretty.replace('<?xml version="1.0" encoding="UTF-8"?>', '<?xml version="1.0" encoding="UTF-8"?>\n', 1)
    (d / "flow.xml").write_text(pretty + "\n", encoding="utf-8", newline="\n")
print("ok")
