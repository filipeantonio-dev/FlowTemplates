package io.github.filipeantonio.wfa.flowtemplates.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Information about the WfaFlowTemplates.zip embedded in the plugin (resources/). */
public final class EmbeddedPackage {

    public static final String RESOURCE = "resources/WfaFlowTemplates.zip";

    private EmbeddedPackage() {
    }

    /** Reads the "version" of manifest.v3 at the root of the ZIP, or null if not found. */
    public static String version(InputStream zip) throws IOException {
        try (ZipInputStream z = new ZipInputStream(zip)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                if ("manifest.v3".equals(e.getName())) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = z.read(buf)) > 0) {
                        out.write(buf, 0, n);
                    }
                    try {
                        String v = ValuesXml.parse(out.toByteArray()).value("version");
                        return v == null ? null : v.trim();
                    } catch (Exception ex) {
                        throw new IOException("Invalid manifest.v3 in embedded package", ex);
                    }
                }
            }
        }
        return null;
    }

    /** Compares dotted versions numerically ("1.10.0" &gt; "1.9.2"). Non-numeric parts compare as text. */
    public static int compare(String a, String b) {
        String[] x = (a == null ? "" : a).split("[.-]");
        String[] y = (b == null ? "" : b).split("[.-]");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            String p = i < x.length ? x[i] : "0";
            String q = i < y.length ? y[i] : "0";
            int c;
            try {
                c = Integer.compare(Integer.parseInt(p), Integer.parseInt(q));
            } catch (NumberFormatException e) {
                c = p.compareTo(q);
            }
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }
}
