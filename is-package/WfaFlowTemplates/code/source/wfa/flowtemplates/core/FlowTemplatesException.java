package wfa.flowtemplates.core;

/**
 * Business error raised inside the admin services. It is never propagated to the
 * caller as a ServiceException: {@link AdminServices} converts it into
 * {@code success=false}, {@code errorCode} and {@code message}.
 */
public class FlowTemplatesException extends Exception {

    private static final long serialVersionUID = 1L;

    private final ErrorCode code;

    public FlowTemplatesException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public FlowTemplatesException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    public ErrorCode getCode() {
        return code;
    }
}
