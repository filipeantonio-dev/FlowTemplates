package wfa.flowtemplates.core;

/**
 * Error codes returned in the {@code errorCode} output of every admin service.
 * The Designer plugin maps these codes to user-facing messages, so never rename them.
 */
public enum ErrorCode {
    INVALID_INPUT,
    TEMPLATE_NOT_FOUND,
    TARGET_EXISTS,
    TARGET_PACKAGE_BLOCKED,
    TARGET_PACKAGE_NOT_FOUND,
    PACKAGE_DISABLED,
    CLONE_FAILED,
    UNSUPPORTED_VERSION,
    PACKAGE_EXISTS,
    PACKAGE_CREATE_FAILED,
    INTERNAL_ERROR
}
