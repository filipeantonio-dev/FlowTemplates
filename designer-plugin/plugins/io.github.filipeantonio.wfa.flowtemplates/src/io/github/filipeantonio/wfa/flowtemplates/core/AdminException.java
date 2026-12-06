package io.github.filipeantonio.wfa.flowtemplates.core;

/** Business error returned by an admin service ({@code success=false}). */
public class AdminException extends Exception {

    private static final long serialVersionUID = 1L;

    private final String errorCode;

    public AdminException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode == null ? "" : errorCode;
    }

    public String getErrorCode() {
        return errorCode;
    }

    /** User-facing explanation of the error code, followed by the server message. */
    public String getUserMessage() {
        return ErrorMessages.forCode(errorCode, getMessage());
    }
}
