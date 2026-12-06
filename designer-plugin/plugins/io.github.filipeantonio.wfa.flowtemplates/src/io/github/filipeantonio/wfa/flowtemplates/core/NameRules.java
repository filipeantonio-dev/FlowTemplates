package io.github.filipeantonio.wfa.flowtemplates.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validation rules for namespace names. Port of wfa.flowtemplates.core.NameRules (IS side);
 * keep both in sync. Used for real-time validation in the creation dialog.
 */
public final class NameRules {

    /** Each folder/service segment: starts with a letter, then letters, digits or underscore. */
    private static final Pattern SEGMENT = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");

    /** Package names follow the same rule. */
    private static final Pattern PACKAGE = SEGMENT;

    private static final Set<String> JAVA_RESERVED = new HashSet<String>(Arrays.asList(
            "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
            "continue", "default", "do", "double", "else", "enum", "extends", "false", "final", "finally",
            "float", "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long",
            "native", "new", "null", "package", "private", "protected", "public", "return", "short",
            "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws",
            "transient", "true", "try", "void", "volatile", "while"));

    /** Root namespace reserved for the base templates. */
    public static final String BASE_ROOT = "wfa.templates";

    private NameRules() {
    }

    /**
     * Validates {@code folder(.subfolder)*:service}.
     *
     * @return null if valid, otherwise a human-readable reason
     */
    public static String validateServiceName(String fullName) {
        if (fullName == null || fullName.isEmpty()) {
            return "Service name is empty";
        }
        int idx = fullName.indexOf(':');
        if (idx <= 0 || idx != fullName.lastIndexOf(':') || idx == fullName.length() - 1) {
            return "Expected format folder.subfolder:serviceName";
        }
        String reason = validateFolderPath(fullName.substring(0, idx));
        if (reason != null) {
            return reason;
        }
        return validateSegment(fullName.substring(idx + 1));
    }

    /** Validates {@code folder(.subfolder)*}. Returns null if valid. */
    public static String validateFolderPath(String folderPath) {
        if (folderPath == null || folderPath.isEmpty()) {
            return "Folder is empty";
        }
        for (String seg : folderPath.split("\\.", -1)) {
            String reason = validateSegment(seg);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    private static String validateSegment(String seg) {
        if (seg.isEmpty()) {
            return "Empty name segment";
        }
        if (!SEGMENT.matcher(seg).matches()) {
            return "Invalid name '" + seg + "': must start with a letter and contain only letters, digits or _";
        }
        if (JAVA_RESERVED.contains(seg)) {
            return "'" + seg + "' is a reserved word";
        }
        return null;
    }

    public static boolean isValidPackageName(String name) {
        return name != null && PACKAGE.matcher(name).matches();
    }

    /** Custom template roots must never overlap the base templates. */
    public static String validateCustomRoot(String root) {
        String reason = validateFolderPath(root);
        if (reason != null) {
            return reason;
        }
        if (root.equals(BASE_ROOT) || root.startsWith(BASE_ROOT + ".")) {
            return "Custom root namespace cannot be '" + BASE_ROOT + "' or below it";
        }
        return null;
    }

    public static String folderOf(String fullName) {
        return fullName.substring(0, fullName.indexOf(':'));
    }

    public static String localNameOf(String fullName) {
        return fullName.substring(fullName.indexOf(':') + 1);
    }

    /** "a.b:c" → "a/b/c" (relative path below a package's ns directory). */
    public static String toNsPath(String fullName) {
        return fullName.replace('.', '/').replace(':', '/');
    }
}
