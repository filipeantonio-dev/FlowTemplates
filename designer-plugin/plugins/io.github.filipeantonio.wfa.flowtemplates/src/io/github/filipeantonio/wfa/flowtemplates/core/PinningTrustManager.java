package io.github.filipeantonio.wfa.flowtemplates.core;

import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Trust manager used for HTTPS connections to the IS:
 * <ol>
 * <li>certificates trusted by the JVM are always accepted;</li>
 * <li>otherwise, if self-signed certificates are allowed for the profile, the server certificate is
 * accepted only when its SHA-256 fingerprint equals the pinned one;</li>
 * <li>anything else is rejected with {@link UntrustedCertificateException}, which carries the
 * fingerprint so the UI can ask the user to pin it (never accepted silently).</li>
 * </ol>
 */
public final class PinningTrustManager implements X509TrustManager {

    /** Thrown when the server certificate is not trusted; carries its fingerprint. */
    public static final class UntrustedCertificateException extends CertificateException {
        private static final long serialVersionUID = 1L;
        private final String fingerprint;
        private final boolean pinMismatch;

        UntrustedCertificateException(String message, String fingerprint, boolean pinMismatch) {
            super(message);
            this.fingerprint = fingerprint;
            this.pinMismatch = pinMismatch;
        }

        public String getFingerprint() {
            return fingerprint;
        }

        public boolean isPinMismatch() {
            return pinMismatch;
        }
    }

    private final X509TrustManager jvm;
    private final boolean allowSelfSigned;
    private final String pinned;

    public PinningTrustManager(boolean allowSelfSigned, String pinnedFingerprint) throws Exception {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init((KeyStore) null);
        X509TrustManager found = null;
        for (TrustManager tm : f.getTrustManagers()) {
            if (tm instanceof X509TrustManager) {
                found = (X509TrustManager) tm;
                break;
            }
        }
        this.jvm = found;
        this.allowSelfSigned = allowSelfSigned;
        this.pinned = normalize(pinnedFingerprint);
    }

    @Override
    public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        if (chain == null || chain.length == 0) {
            throw new CertificateException("Empty certificate chain");
        }
        String fp = fingerprint(chain[0]);
        try {
            if (jvm == null) {
                throw new CertificateException("No JVM trust manager");
            }
            jvm.checkServerTrusted(chain, authType);
            return;
        } catch (CertificateException notTrustedByJvm) {
            if (!allowSelfSigned) {
                throw new UntrustedCertificateException(
                        "Server certificate is not trusted (enable self-signed certificates for this profile to pin it)",
                        fp, false);
            }
            if (pinned.isEmpty()) {
                throw new UntrustedCertificateException("Server certificate is not pinned yet", fp, false);
            }
            if (!pinned.equals(normalize(fp))) {
                throw new UntrustedCertificateException("Server certificate changed since it was pinned", fp, true);
            }
            // pinned and matching: accepted
        }
    }

    @Override
    public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
        throw new CertificateException("Client certificates are not used");
    }

    @Override
    public X509Certificate[] getAcceptedIssuers() {
        return jvm == null ? new X509Certificate[0] : jvm.getAcceptedIssuers();
    }

    /** SHA-256 fingerprint in the usual "AA:BB:..." form. */
    public static String fingerprint(X509Certificate cert) throws CertificateException {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(cert.getEncoded());
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                if (i > 0) {
                    b.append(':');
                }
                b.append(String.format("%02X", d[i]));
            }
            return b.toString();
        } catch (CertificateException e) {
            throw e;
        } catch (Exception e) {
            throw new CertificateException(e);
        }
    }

    static String normalize(String fp) {
        return fp == null ? "" : fp.replace(":", "").replace(" ", "").trim().toUpperCase();
    }
}
