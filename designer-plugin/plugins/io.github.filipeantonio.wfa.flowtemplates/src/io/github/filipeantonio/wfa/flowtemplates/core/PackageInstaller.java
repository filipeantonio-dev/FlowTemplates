package io.github.filipeantonio.wfa.flowtemplates.core;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Installs the embedded WfaFlowTemplates package on an Integration Server running on this computer:
 * extracts the ZIP into {@code <IS instance>/packages/WfaFlowTemplates}; the caller then asks the
 * server to activate (new) or reload (update) it.
 */
public final class PackageInstaller {

    private PackageInstaller() {
    }

    /** True for localhost / this machine's names; false for other or unknown hosts. */
    public static boolean isLocalHost(String host) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        String h = host.toLowerCase(Locale.ROOT);
        if (h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1") || h.equals("[::1]")) {
            return true;
        }
        try {
            InetAddress local = InetAddress.getLocalHost();
            return h.equalsIgnoreCase(local.getHostName()) || h.equalsIgnoreCase(local.getCanonicalHostName())
                    || h.equals(local.getHostAddress());
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Candidate IS "packages" directories near a Designer installation, e.g.
     * {@code C:\IBMwebMethods\IntegrationServer\instances\default\packages}. Best first.
     */
    public static List<File> guessPackagesDirs(File designerInstall) {
        List<File> out = new ArrayList<>();
        File d = designerInstall;
        for (int i = 0; d != null && i < 5; i++, d = d.getParentFile()) {
            File is = new File(d, "IntegrationServer");
            File instances = new File(is, "instances");
            File def = new File(instances, "default/packages");
            if (def.isDirectory() && !out.contains(def)) {
                out.add(def);
            }
            File[] all = instances.listFiles();
            if (all != null) {
                for (File inst : all) {
                    File p = new File(inst, "packages");
                    if (p.isDirectory() && !out.contains(p)) {
                        out.add(p);
                    }
                }
            }
            File legacy = new File(is, "packages");
            if (legacy.isDirectory() && new File(legacy, "WmRoot").isDirectory() && !out.contains(legacy)) {
                out.add(legacy);
            }
        }
        return out;
    }

    /** A packages directory contains WmRoot (every IS has it). */
    public static boolean looksLikePackagesDir(File dir) {
        return dir != null && new File(dir, "WmRoot").isDirectory();
    }

    /**
     * Extracts the package ZIP (manifest.v3 at its root) into {@code packagesDir/<name>}.
     * On update the previous ns/, code/ and pub/ are removed first (no leftovers of an older version)
     * and existing files in config/ are kept (local settings). Returns true for an update.
     */
    public static boolean extract(InputStream zip, File packagesDir, String name) throws IOException {
        File target = new File(packagesDir, name);
        boolean existed = target.isDirectory();
        File canonical = target.getCanonicalFile();
        if (existed) {
            for (String sub : new String[] {"ns", "code", "pub"}) {
                deleteTree(new File(target, sub));
            }
        }
        try (ZipInputStream z = new ZipInputStream(zip)) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                File out = new File(target, e.getName()).getCanonicalFile();
                if (!out.toPath().startsWith(canonical.toPath())) {
                    throw new IOException("Invalid entry in package ZIP: " + e.getName());
                }
                if (e.isDirectory()) {
                    Files.createDirectories(out.toPath());
                } else if (existed && e.getName().startsWith("config/") && out.isFile()) {
                    continue;
                } else {
                    Files.createDirectories(out.getParentFile().toPath());
                    Files.copy(z, out.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        if (!new File(target, "manifest.v3").isFile()) {
            throw new IOException("The package ZIP has no manifest.v3");
        }
        return existed;
    }

    private static void deleteTree(File f) throws IOException {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteTree(c);
            }
        }
        if (f.exists() && !f.delete()) {
            throw new IOException("Could not delete " + f + " (in use?)");
        }
    }
}
