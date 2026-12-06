package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.regex.Pattern;

/**
 * Turns a template's {@code node.ndf} into the {@code node.ndf} of a new service.
 *
 * Port of wfa.flowtemplates.core.NodeTransformer (IS side), used in Local Service Development mode;
 * keep both implementations in sync (same tests on both sides).
 */
public final class NodeTransformer {

    /**
     * Any top-level entry that carries ACL information is dropped from the copy
     * ({@code check_internal_acls} is a service setting, not an ACL: it is kept).
     */
    static final Pattern ACL_ENTRY = Pattern.compile("(?i)(?!check_internal_acls$).*acl.*");

    public static final String COMMENT_PREFIX = "Created from template: ";

    private NodeTransformer() {
    }

    /**
     * @param templateNdf      template node.ndf content
     * @param sourcePackage    package that holds the template
     * @param templateService  template name (e.g. wfa.templates.core:tryCatchFinally)
     * @param targetPackage    destination package
     * @param targetService    new service name
     * @param extraComment     optional text appended after the origin line
     */
    public static byte[] transformServiceNdf(byte[] templateNdf, String sourcePackage, String templateService,
            String targetPackage, String targetService, String extraComment) throws Exception {
        ValuesXml x = ValuesXml.parse(templateNdf);

        // 1. Identity of the new node. Services saved by Designer 12.1 have no node_type/node_nsName/
        //    node_pkg (the IS derives them from the path); adding node_nsName/node_pkg to such a file makes
        //    the IS skip the node silently. So identity is only rewritten when the template carries it.
        if (x.value("node_nsName") != null || x.value("node_type") != null) {
            x.setValue("node_nsName", targetService);
            x.setValue("node_pkg", targetPackage);
        }

        // 2. Never carry restrictive ACLs over: the new service inherits from its folder/package.
        x.removeTopLevel(ACL_ENTRY);

        // 3. Comments: origin line, optional user text, then the original template description.
        String original = x.value("node_comment");
        StringBuilder c = new StringBuilder();
        c.append(COMMENT_PREFIX).append(sourcePackage).append('/').append(templateService);
        if (extraComment != null && !extraComment.trim().isEmpty()) {
            c.append("\n\n").append(extraComment.trim());
        }
        if (original != null && !original.trim().isEmpty()) {
            c.append("\n\n--- Template description ---\n").append(original.trim());
        }
        x.setValue("node_comment", c.toString());

        return x.toBytes();
    }

    /** node.ndf for a new folder. */
    public static byte[] folderNdf(String folderName, String packageName) {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n\n"
                + "<Values version=\"2.0\">\n"
                + "  <value name=\"node_type\">interface</value>\n"
                + "  <value name=\"node_subtype\">unknown</value>\n"
                + "  <value name=\"node_nsName\">" + escape(folderName) + "</value>\n"
                + "  <value name=\"node_pkg\">" + escape(packageName) + "</value>\n"
                + "  <value name=\"is_public\">false</value>\n"
                + "</Values>\n";
        return xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
