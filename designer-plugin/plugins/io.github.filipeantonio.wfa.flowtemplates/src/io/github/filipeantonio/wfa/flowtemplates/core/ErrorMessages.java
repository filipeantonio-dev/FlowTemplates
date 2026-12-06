package io.github.filipeantonio.wfa.flowtemplates.core;

/**
 * User-facing texts for admin-service error codes and transport failures.
 * Keep the codes in sync with wfa.flowtemplates.core.ErrorCode on the IS side.
 */
public final class ErrorMessages {

    private ErrorMessages() {
    }

    public static String forCode(String code, String serverMessage) {
        String base;
        switch (code == null ? "" : code) {
            case "INVALID_INPUT": base = "The request is not valid."; break;
            case "TEMPLATE_NOT_FOUND": base = "The template no longer exists on the server. Use Refresh Templates."; break;
            case "TARGET_EXISTS": base = "A service or folder with that name already exists."; break;
            case "TARGET_PACKAGE_BLOCKED": base = "Services cannot be created in this package."; break;
            case "TARGET_PACKAGE_NOT_FOUND": base = "The target package does not exist on the server."; break;
            case "PACKAGE_DISABLED": base = "The target package is disabled."; break;
            case "CLONE_FAILED": base = "The server could not create the service."; break;
            case "PACKAGE_EXISTS": base = "A package with that name already exists."; break;
            case "PACKAGE_CREATE_FAILED": base = "The server could not create the package."; break;
            case "UNSUPPORTED_VERSION": base = "This operation is not supported by the server's version."; break;
            case "INTERNAL_ERROR": base = "Unexpected server error. See the Integration Server log ([WfaFlowTemplates])."; break;
            default: base = "The server returned an error.";
        }
        return serverMessage == null || serverMessage.isEmpty() ? base : base + "\n\n" + serverMessage;
    }

    public static String forTransport(IsClientException e, String serverLabel) {
        switch (e.getKind()) {
            case UNREACHABLE:
                return "Cannot reach " + serverLabel + ".\n\nCheck that Designer is connected to the server (or the connection settings in Preferences > Flow Templates).\n\n" + e.getMessage();
            case SSL_UNTRUSTED:
                return "The HTTPS certificate of " + serverLabel + " is not trusted.\n\nSHA-256: " + e.getFingerprint();
            case SSL_FINGERPRINT_CHANGED:
                return "The HTTPS certificate of " + serverLabel + " CHANGED since it was pinned.\n\nNew SHA-256: "
                        + e.getFingerprint() + "\n\nIf the certificate was renewed, clear the pinned fingerprint in the preferences and connect again. Otherwise do not continue.";
            case SSL_ERROR:
                return "HTTPS error with " + serverLabel + ".\n\n" + e.getMessage();
            case UNAUTHORIZED:
                return "Invalid user or password for " + serverLabel + ".";
            case FORBIDDEN:
                return "Your user is not allowed to use WfaFlowTemplates on " + serverLabel
                        + ".\n\nIt must be in the Developers group (Execute ACL of wfa.templates.admin).";
            case PACKAGE_NOT_INSTALLED:
                return "The WfaFlowTemplates package is not installed (or is disabled) on " + serverLabel + ".";
            case HTTP_ERROR:
            case PROTOCOL:
            default:
                return "Unexpected response from " + serverLabel + ".\n\n" + e.getMessage();
        }
    }

    /** Manual installation instructions shown when the package is missing. */
    public static final String INSTALL_INSTRUCTIONS =
            "The plug-in installs WfaFlowTemplates on an Integration Server running on this computer:\n"
            + "Flow Templates > Set up Flow Templates... > Install.\n\n"
            + "For a remote server:\n"
            + "1. Save the package ZIP (Preferences > Flow Templates > Save package ZIP...).\n"
            + "2. Copy it to <IS instance>/replicate/inbound/.\n"
            + "3. IS Admin > Packages > Management > Install Inbound Releases > select it > Install.\n"
            + "4. Make sure your user is in the Developers group.\n\n"
            + "https://github.com/filipeantonio-dev/WfaFlowTemplates";
}
