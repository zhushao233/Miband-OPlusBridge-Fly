// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Extracts the module-signed DexKit shared object into an app-private versioned directory. */
final class DexKitLibraryExtractor {
    private static final long MAX_LIBRARY_BYTES = 16L * 1024L * 1024L;
    private static final Set<String> SUPPORTED_ABIS =
            Set.of("arm64-v8a", "armeabi-v7a", "x86", "x86_64");

    record Extraction(File file, String abi, String sha256) {}

    private DexKitLibraryExtractor() {}

    static Extraction extract(File moduleApk, File root, long moduleVersionCode,
            String[] supportedAbis) throws IOException {
        if (moduleApk == null || !moduleApk.isFile()) throw new IOException("module-apk");
        if (root == null) throw new IOException("no-code-cache");
        if (!root.isDirectory() && !root.mkdirs()) throw new IOException("code-cache-mkdir");
        File canonicalRoot = root.getCanonicalFile();
        String versionDir = "v" + Math.max(0, moduleVersionCode);
        cleanOldVersions(canonicalRoot, versionDir);

        try (ZipFile zip = new ZipFile(moduleApk)) {
            String abi = null;
            ZipEntry entry = null;
            if (supportedAbis != null) {
                for (String candidate : supportedAbis) {
                    if (candidate == null || !SUPPORTED_ABIS.contains(candidate)) continue;
                    ZipEntry found = zip.getEntry("lib/" + candidate + "/libdexkit.so");
                    if (found == null || found.isDirectory()) continue;
                    if (found.getSize() > MAX_LIBRARY_BYTES) {
                        throw new IOException("library-too-large");
                    }
                    abi = candidate;
                    entry = found;
                    break;
                }
            }
            if (entry == null) throw new IOException("abi-missing");

            File directory = new File(new File(canonicalRoot, versionDir), abi).getCanonicalFile();
            if (!under(directory, canonicalRoot)) throw new IOException("outside-code-cache");
            if (!directory.isDirectory() && !directory.mkdirs()) {
                throw new IOException("abi-mkdir");
            }
            removeTemporaryFiles(directory);

            String sourceHash;
            try (InputStream in = zip.getInputStream(entry)) {
                sourceHash = digest(in);
            }
            File target = new File(directory, "libdexkit.so").getCanonicalFile();
            if (!under(target, canonicalRoot)) throw new IOException("outside-code-cache");
            if (Files.isSymbolicLink(target.toPath())) Files.delete(target.toPath());
            if (target.isFile()) {
                String existing = digest(target);
                if (sourceHash.equals(existing)) {
                    makeReadableExecutable(target);
                    return new Extraction(target, abi, sourceHash);
                }
                if (!target.delete()) throw new IOException("stale-library");
            }

            File temporary = Files.createTempFile(directory.toPath(), "libdexkit-", ".tmp")
                    .toFile();
            try {
                String copied;
                try (InputStream in = zip.getInputStream(entry);
                        FileOutputStream out = new FileOutputStream(temporary)) {
                    copied = copy(in, out);
                    out.getFD().sync();
                }
                if (!sourceHash.equals(copied) || !sourceHash.equals(digest(temporary))) {
                    throw new IOException("library-integrity");
                }
                makeReadableExecutable(temporary);
                try {
                    Files.move(temporary.toPath(), target.toPath(),
                            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary.toPath(), target.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                }
                return new Extraction(target, abi, sourceHash);
            } finally {
                if (temporary.exists()) temporary.delete();
            }
        }
    }

    private static void cleanOldVersions(File root, String current) {
        File[] children = root.listFiles();
        if (children == null) return;
        for (File child : children) {
            if (!child.isDirectory() || current.equals(child.getName())) continue;
            if (!child.getName().startsWith("v")) continue;
            deleteTree(child, root);
        }
    }

    private static void removeTemporaryFiles(File directory) {
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (file.isFile() && file.getName().startsWith("libdexkit-")
                    && file.getName().endsWith(".tmp")) file.delete();
        }
    }

    private static void deleteTree(File file, File root) {
        try {
            if (!under(file.getCanonicalFile(), root.getCanonicalFile())) return;
            if (file.isDirectory()) {
                File[] children = file.listFiles();
                if (children != null) {
                    for (File child : children) deleteTree(child, root);
                }
            }
            Files.deleteIfExists(file.toPath());
        } catch (IOException ignored) {
            // A stale cache directory can be retried during the next module load.
        }
    }

    private static boolean under(File file, File root) throws IOException {
        String rootPath = root.getCanonicalPath();
        String filePath = file.getCanonicalPath();
        return filePath.equals(rootPath) || filePath.startsWith(rootPath + File.separator);
    }

    private static void makeReadableExecutable(File file) {
        file.setReadable(true, true);
        file.setExecutable(true, true);
    }

    private static String digest(File file) throws IOException {
        try (InputStream in = new FileInputStream(file)) {
            return digest(in);
        }
    }

    private static String digest(InputStream in) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = in.read(buffer)) > 0) {
                total += count;
                if (total > MAX_LIBRARY_BYTES) throw new IOException("library-too-large");
                digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IOException("sha256-unavailable", unavailable);
        }
    }

    private static String copy(InputStream in, FileOutputStream out) throws IOException {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = in.read(buffer)) > 0) {
                total += count;
                if (total > MAX_LIBRARY_BYTES) throw new IOException("library-too-large");
                out.write(buffer, 0, count);
                digest.update(buffer, 0, count);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IOException("sha256-unavailable", unavailable);
        }
    }
}
