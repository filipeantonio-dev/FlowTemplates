package io.github.filipeantonio.wfa.flowtemplates.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;

/**
 * Invokes IS services over HTTP(S) with JSON ({@code POST /invoke/<folder>/<service>}).
 * Pure JDK: no Eclipse or IBM dependency. Never call from the UI thread.
 */
public class IsClient implements IsInvoker {

    private final IsConnection conn;

    public IsClient(IsConnection conn) {
        this.conn = conn;
    }

    public IsConnection getConnection() {
        return conn;
    }

    @Override
    public String id() {
        return "http|" + conn.getId() + "|" + conn.baseUrl() + "|" + conn.getUser();
    }

    @Override
    public String describe() {
        return conn.describe();
    }

    @Override
    public String host() {
        return conn.getHost();
    }

    @Override
    public int readTimeoutMs() {
        return conn.getReadTimeoutMs();
    }

    @Override
    public int longTimeoutMs() {
        return conn.getInstantiateTimeoutMs();
    }

    /**
     * @param fullServiceName e.g. {@code wfa.templates.admin:listTemplates}
     * @param input           JSON object sent as the pipeline
     * @param readTimeoutMs   read timeout for this call
     */
    @Override
    public Map<String, Object> invoke(String fullServiceName, Map<String, Object> input, int readTimeoutMs)
            throws IsClientException {
        int idx = fullServiceName.indexOf(':');
        String path = "/invoke/" + fullServiceName.substring(0, idx) + "/" + fullServiceName.substring(idx + 1);
        HttpURLConnection http = null;
        try {
            URL url = java.net.URI.create(conn.baseUrl() + path).toURL();
            http = (HttpURLConnection) url.openConnection();
            if (http instanceof HttpsURLConnection) {
                configureTls((HttpsURLConnection) http);
            }
            http.setRequestMethod("POST");
            http.setConnectTimeout(conn.getConnectTimeoutMs());
            http.setReadTimeout(readTimeoutMs);
            http.setUseCaches(false);
            http.setInstanceFollowRedirects(false);
            http.setDoOutput(true);
            http.setRequestProperty("Accept", "application/json");
            http.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            String auth = conn.getUser() + ":" + conn.getPassword();
            http.setRequestProperty("Authorization",
                    "Basic " + Base64.getEncoder().encodeToString(auth.getBytes(StandardCharsets.UTF_8)));

            byte[] body = Json.write(input).getBytes(StandardCharsets.UTF_8);
            http.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = http.getOutputStream()) {
                out.write(body);
            }

            int status = http.getResponseCode();
            String text = read(status >= 400 ? http.getErrorStream() : http.getInputStream());
            return handle(status, text, fullServiceName);
        } catch (IsClientException e) {
            throw e;
        } catch (SSLException e) {
            throw sslError(e);
        } catch (UnknownHostException e) {
            throw new IsClientException(IsClientException.Kind.UNREACHABLE, "Unknown host " + conn.getHost(), 0, null, e);
        } catch (ConnectException | SocketTimeoutException e) {
            throw new IsClientException(IsClientException.Kind.UNREACHABLE,
                    "Cannot reach " + conn.baseUrl() + ": " + e.getMessage(), 0, null, e);
        } catch (IOException e) {
            throw new IsClientException(IsClientException.Kind.UNREACHABLE,
                    "Communication error with " + conn.baseUrl() + ": " + e, 0, null, e);
        } catch (Exception e) {
            throw new IsClientException(IsClientException.Kind.PROTOCOL, "Unexpected error: " + e, 0, null, e);
        } finally {
            if (http != null) {
                http.disconnect();
            }
        }
    }

    static Map<String, Object> handle(int status, String text, String service) throws IsClientException {
        if (status == 401) {
            throw new IsClientException(IsClientException.Kind.UNAUTHORIZED, "Invalid user or password", 401, null, null);
        }
        if (status == 403) {
            throw new IsClientException(IsClientException.Kind.FORBIDDEN,
                    "User is not allowed to invoke " + service + " (Execute ACL)", 403, null, null);
        }
        if (status == 404 || (status >= 500 && looksLikeMissingService(text))) {
            throw new IsClientException(IsClientException.Kind.PACKAGE_NOT_INSTALLED,
                    "Service " + service + " not found: is the WfaFlowTemplates package installed and enabled?", status,
                    null, null);
        }
        if (status < 200 || status >= 300) {
            throw new IsClientException(IsClientException.Kind.HTTP_ERROR,
                    "HTTP " + status + " from " + service + ": " + abbreviate(text), status, null, null);
        }
        try {
            return Json.parseObject(text);
        } catch (IllegalArgumentException e) {
            throw new IsClientException(IsClientException.Kind.PROTOCOL,
                    "Response of " + service + " is not JSON: " + abbreviate(text), status, null, e);
        }
    }

    static boolean looksLikeMissingService(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        return (t.contains("not found") || t.contains("does not exist") || t.contains("unknown service"))
                && (t.contains("service") || t.contains("wfa.templates"));
    }

    private void configureTls(HttpsURLConnection https) throws Exception {
        final PinningTrustManager tm = new PinningTrustManager(conn.isAllowSelfSigned(), conn.getPinnedFingerprint());
        SSLContext ctx = SSLContext.getInstance("TLS");
        ctx.init(null, new TrustManager[] {tm}, null);
        https.setSSLSocketFactory(ctx.getSocketFactory());
        final HostnameVerifier standard = HttpsURLConnection.getDefaultHostnameVerifier();
        final String pinned = PinningTrustManager.normalize(conn.getPinnedFingerprint());
        https.setHostnameVerifier(new HostnameVerifier() {
            @Override
            public boolean verify(String hostname, SSLSession session) {
                if (standard.verify(hostname, session)) {
                    return true;
                }
                // A self-signed certificate rarely matches the host name; accept it only when pinned.
                if (!conn.isAllowSelfSigned() || pinned.isEmpty()) {
                    return false;
                }
                try {
                    Certificate[] certs = session.getPeerCertificates();
                    return certs.length > 0 && certs[0] instanceof X509Certificate
                            && pinned.equals(PinningTrustManager.normalize(
                                    PinningTrustManager.fingerprint((X509Certificate) certs[0])));
                } catch (Exception e) {
                    return false;
                }
            }
        });
    }

    private IsClientException sslError(SSLException e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof PinningTrustManager.UntrustedCertificateException) {
                PinningTrustManager.UntrustedCertificateException u = (PinningTrustManager.UntrustedCertificateException) t;
                return new IsClientException(u.isPinMismatch() ? IsClientException.Kind.SSL_FINGERPRINT_CHANGED
                        : IsClientException.Kind.SSL_UNTRUSTED, u.getMessage(), 0, u.getFingerprint(), e);
            }
        }
        return new IsClientException(IsClientException.Kind.SSL_ERROR, "TLS error: " + e.getMessage(), 0, null, e);
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static String abbreviate(String s) {
        if (s == null) {
            return "";
        }
        String one = s.replaceAll("\\s+", " ").trim();
        return one.length() > 300 ? one.substring(0, 300) + "..." : one;
    }
}
