package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Designer 12.1 stores Flow services as {@code flow.flow} (the source, starting with
 * {@code interface <folder>} / {@code service <name>}) next to a stub {@code flow.xml} and a
 * {@code node.ndf} with {@code svc_subtype=wmflow}. Folders may have only {@code node.idf}.
 * Keep in sync with the plug-in copy (LSD mode).
 */
public final class FlowSource {

    public static final String FILE = "flow.flow";

    private static final Pattern INTERFACE = Pattern.compile("(?m)^(\\s*interface\\s+)\\S+");
    private static final Pattern SERVICE = Pattern.compile("(?m)^(\\s*service\\s+)\\S+");

    private FlowSource() {
    }

    /** Rewrites the {@code interface}/{@code service} header of a flow.flow for the new service. */
    public static String rename(String source, String targetService) {
        String folder = targetService.substring(0, targetService.indexOf(':'));
        String name = targetService.substring(targetService.indexOf(':') + 1);
        String s = replaceFirst(INTERFACE, source, folder);
        return replaceFirst(SERVICE, s, name);
    }

    private static String replaceFirst(Pattern p, String s, String value) {
        Matcher m = p.matcher(s);
        if (!m.find()) {
            return s;
        }
        return s.substring(0, m.start()) + m.group(1) + value + s.substring(m.end());
    }
}
