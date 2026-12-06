# Helper used by tools/make_flows.py and tools/make_experiments.py to author flow.xml files.
# Formats validated on IS 12.1 (see docs/spike-results.md). Designer-saved files always win.
from xml.sax.saxutils import escape, quoteattr

def setter(field, value, variables=False):
    return (f'<MAPSET NAME="Setter" OVERWRITE="true" VARIABLES="{"true" if variables else "false"}" GLOBALVARIABLES="false" FIELD="{field}">\n'
            f'<DATA ENCODING="XMLValues" I18N="true">\n'
            f'<Values version="2.0">\n  <value name="xml">{escape(value)}</value>\n</Values>\n'
            f'</DATA>\n</MAPSET>')

def copy(frm, to):
    return f'<MAPCOPY FROM="{frm}" TO="{to}"></MAPCOPY>'

def delete(field):
    return f'<MAPDELETE FIELD="{field}"></MAPDELETE>'

def comment(text):
    return f'<COMMENT>{escape(text)}</COMMENT>'

def map_(text, *ops, name=None):
    n = f' NAME={quoteattr(name)}' if name else ''
    return "\n".join([f'<MAP MODE="STANDALONE"{n}>', comment(text), *ops, '</MAP>'])

def invoke(svc, text="", inp=(), out=()):
    parts = [f'<INVOKE TIMEOUT="" SERVICE="{svc}" VALIDATE-IN="$none" VALIDATE-OUT="$none">', comment(text)]
    if inp:
        parts += ['<MAP MODE="INPUT">', *inp, '</MAP>']
    if out:
        parts += ['<MAP MODE="OUTPUT">', *out, '</MAP>']
    parts.append('</INVOKE>')
    return "\n".join(parts)

def seq(name, exit_on, text, *steps):
    n = f' NAME={quoteattr(name)}' if name else ''
    return "\n".join([f'<SEQUENCE{n} TIMEOUT="" EXIT-ON="{exit_on}">', comment(text), *steps, '</SEQUENCE>'])

def branch(text, *children, switch=None, expressions=False):
    sw = f' SWITCH="{switch}"' if switch else ''
    return "\n".join([f'<BRANCH TIMEOUT=""{sw} LABELEXPRESSIONS="{"true" if expressions else "false"}">', comment(text), *children, '</BRANCH>'])

def loop(in_array, text, *steps):
    return "\n".join([f'<LOOP TIMEOUT="" IN-ARRAY="{in_array}" OUT-ARRAY="">', comment(text), *steps, '</LOOP>'])

def exit_(frm, signal, msg=""):
    return f'<EXIT FROM="{frm}" SIGNAL="{signal}" FAILURE-MESSAGE={quoteattr(msg)}></EXIT>'

def flow(*steps):
    body = "\n\n".join(steps)
    return f'<?xml version="1.0" encoding="UTF-8"?>\n\n<FLOW VERSION="3.0" CLEANUP="true">\n<COMMENT></COMMENT>\n\n{body}\n</FLOW>\n'

def indent(xml):
    # pretty indentation for readability (does not touch DATA blocks content semantics)
    import xml.dom.minidom
    return xml

ERR = "/lastError;2;0/error;1;0"  # validated on IS 12.1 (the recref form is not resolved at runtime)

def ensure_correlation():
    return branch("Ensure a correlationId (generated when missing)",
        seq('%correlationId% == $null || %correlationId% == ""', "FAILURE", "",
            invoke("pub.utils:generateUUID", "", out=[copy("/UUID;1;0", "/correlationId;1;0"), delete("/UUID;1;0")])),
        expressions=True)

def get_last_error(target="/errorMessage;1;0"):
    """getLastError -> target; a failure signaled by an EXIT step has no lastError, so a default text is set."""
    return "\n".join([
        invoke("pub.flow:getLastError", "Details of the exception raised in 'try'",
               out=[copy(ERR, target), delete("/lastError;2;0")]),
        branch("Failures signaled by an EXIT step carry no exception details",
               seq("$null", "FAILURE", "",
                   map_("Default message", setter(target, "Failure signaled by an EXIT step (no exception details)"))),
               switch=target.rsplit(";", 2)[0])])
