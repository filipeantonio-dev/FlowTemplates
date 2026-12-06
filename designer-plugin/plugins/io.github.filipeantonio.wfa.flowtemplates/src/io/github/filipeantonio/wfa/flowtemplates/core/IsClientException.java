package io.github.filipeantonio.wfa.flowtemplates.core;

/**
 * Transport-level failure talking to the Integration Server. Business errors returned by the
 * admin services (success=false) are NOT exceptions: see {@link ApiResult}.
 */
public class IsClientException extends Exception {

    private static final long serialVersionUID = 1L;

    public enum Kind {
        /** Host unreachable, connection refused, timeout. */
        UNREACHABLE,
        /** HTTPS certificate not trusted; {@link #getFingerprint()} holds the server certificate SHA-256. */
        SSL_UNTRUSTED,
        /** Pinned certificate changed: possible man-in-the-middle, never auto-accepted. */
        SSL_FINGERPRINT_CHANGED,
        /** Other TLS error (protocol, hostname...). */
        SSL_ERROR,
        /** HTTP 401. */
        UNAUTHORIZED,
        /** HTTP 403. */
        FORBIDDEN,
        /** HTTP 404 or "service not found": WfaFlowTemplates is not installed. */
        PACKAGE_NOT_INSTALLED,
        /** Other HTTP error (5xx, unexpected status). */
        HTTP_ERROR,
        /** Response is not the JSON we expect. */
        PROTOCOL
    }

    private final Kind kind;
    private final int httpStatus;
    private final String fingerprint;

    public IsClientException(Kind kind, String message, int httpStatus, String fingerprint, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.httpStatus = httpStatus;
        this.fingerprint = fingerprint;
    }

    public IsClientException(Kind kind, String message) {
        this(kind, message, 0, null, null);
    }

    public Kind getKind() {
        return kind;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public String getFingerprint() {
        return fingerprint;
    }
}
