// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/** Content-addressed identity for one installed host APK set and scanner ruleset. */
record HostMapIdentity(String hostPackage, long versionCode, String versionName,
        long lastUpdateTime, String sourceKey, String signerSha256, String apkSetSha256,
        String fingerprint) {

    static HostMapIdentity compute(String hostPackage, long versionCode, String versionName,
            long lastUpdateTime, List<String> apkPaths, String signerSha256,
            String namespace) throws IOException {
        String sourceKey = sourceKey(apkPaths);
        String apkSetSha256 = apkSetSha256(apkPaths);
        MessageDigest digest = sha256();
        update(digest, hostPackage);
        update(digest, Long.toString(versionCode));
        update(digest, safe(versionName));
        update(digest, safe(signerSha256));
        update(digest, apkSetSha256);
        update(digest, namespace);
        String fingerprint = HexFormat.of().formatHex(digest.digest());
        return new HostMapIdentity(hostPackage, versionCode, safe(versionName), lastUpdateTime,
                sourceKey, safe(signerSha256), apkSetSha256, fingerprint);
    }

    static String sourceKey(List<String> apkPaths) {
        StringBuilder key = new StringBuilder();
        for (String path : apkPaths) {
            File file = new File(path);
            if (key.length() > 0) key.append('|');
            key.append(path).append(':').append(file.length()).append(':')
                    .append(file.lastModified());
        }
        return key.toString();
    }

    static String apkSetSha256(List<String> apkPaths) throws IOException {
        MessageDigest combined = sha256();
        update(combined, Integer.toString(apkPaths.size()));
        for (int i = 0; i < apkPaths.size(); i++) {
            File file = new File(apkPaths.get(i));
            if (!file.isFile()) throw new IOException("apk-missing");
            update(combined, Integer.toString(i));
            update(combined, Long.toString(file.length()));
            update(combined, digest(file));
        }
        return HexFormat.of().formatHex(combined.digest());
    }

    static String certificateSha256(List<byte[]> certificates) {
        MessageDigest digest = sha256();
        update(digest, Integer.toString(certificates.size()));
        certificates.stream()
                .map(bytes -> HexFormat.of().formatHex(sha256().digest(bytes)))
                .sorted()
                .forEach(value -> update(digest, value));
        return HexFormat.of().formatHex(digest.digest());
    }

    static byte[] digestBytes(byte[] value) {
        return sha256().digest(value);
    }

    private static String digest(File file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream in = new FileInputStream(file)) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) > 0) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    private static void update(MessageDigest digest, String value) {
        byte[] bytes = safe(value).getBytes(StandardCharsets.UTF_8);
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
