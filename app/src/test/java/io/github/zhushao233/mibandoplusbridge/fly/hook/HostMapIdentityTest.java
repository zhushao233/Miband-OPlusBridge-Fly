// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public final class HostMapIdentityTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void sameVersionWithChangedApkGetsNewIdentity() throws Exception {
        File apk = temporary.newFile("base.apk");
        Files.write(apk.toPath(), new byte[] {1, 2, 3});
        List<String> files = List.of(apk.getAbsolutePath());
        HostMapIdentity first = HostMapIdentity.compute("com.heytap.health", 6132, "6.13.2",
                100, files, "certificate", "schema|scanner|rules");
        Files.write(apk.toPath(), new byte[] {1, 2, 3, 4});
        HostMapIdentity changed = HostMapIdentity.compute("com.heytap.health", 6132, "6.13.2",
                100, files, "certificate", "schema|scanner|rules");
        HostMapIdentity repeated = HostMapIdentity.compute("com.heytap.health", 6132, "6.13.2",
                100, files, "certificate", "schema|scanner|rules");

        assertNotEquals(first.apkSetSha256(), changed.apkSetSha256());
        assertNotEquals(first.fingerprint(), changed.fingerprint());
        org.junit.Assert.assertEquals(changed.fingerprint(), repeated.fingerprint());
    }

    @Test public void ruleOrCertificateChangeInvalidatesIdentity() throws Exception {
        File apk = temporary.newFile("base.apk");
        Files.write(apk.toPath(), new byte[] {7});
        List<String> files = List.of(apk.getAbsolutePath());
        HostMapIdentity baseline = HostMapIdentity.compute("com.heytap.health", 6132, "6.13.2",
                100, files, "certificate-a", "schema|scanner|rules-a");
        HostMapIdentity rules = HostMapIdentity.compute("com.heytap.health", 6132, "6.13.2",
                100, files, "certificate-a", "schema|scanner|rules-b");
        HostMapIdentity certificate = HostMapIdentity.compute("com.heytap.health", 6132,
                "6.13.2", 100, files, "certificate-b", "schema|scanner|rules-a");

        assertNotEquals(baseline.fingerprint(), rules.fingerprint());
        assertNotEquals(baseline.fingerprint(), certificate.fingerprint());
    }

    @Test public void authoritativeCacheRejectsLegacyAndMismatchedIdentity() throws Exception {
        File apk = temporary.newFile("base.apk");
        Files.write(apk.toPath(), new byte[] {9, 8, 7});
        List<String> files = List.of(apk.getAbsolutePath());
        HostMapIdentity identity = HostMapIdentity.compute("com.heytap.health", 6132,
                "6.13.2", 1234, files, "certificate", "schema|rules");
        HostMap.Stamp stamp = new HostMap.Stamp("com.heytap.health", "6.13.2", 6132,
                1234, identity.sourceKey(), "certificate");

        assertNotNull(HostMap.validateAuthoritative(validJson(identity), identity, stamp));
        JSONObject legacy = validJson(identity).put("scanner", HostMap.SCANNER_LEGACY);
        assertNull(HostMap.validateAuthoritative(legacy, identity, stamp));
        JSONObject oldSchema = validJson(identity).put("schema", 5);
        assertNull(HostMap.validateAuthoritative(oldSchema, identity, stamp));
        JSONObject wrongRules = validJson(identity).put("rulesVersion", "old-rules");
        assertNull(HostMap.validateAuthoritative(wrongRules, identity, stamp));
        JSONObject wrongContent = validJson(identity).put("apkSetSha256", "different");
        assertNull(HostMap.validateAuthoritative(wrongContent, identity, stamp));
    }

    private static JSONObject validJson(HostMapIdentity identity) throws Exception {
        return new JSONObject()
                .put("schema", HostMap.SCHEMA)
                .put("scanner", HostMap.SCANNER_DEXKIT)
                .put("scannerVersion", HostMap.SCANNER_VERSION)
                .put("rulesVersion", HostMap.RULES_VERSION)
                .put("hostPackage", identity.hostPackage())
                .put("versionCode", identity.versionCode())
                .put("versionName", identity.versionName())
                .put("lastUpdateTime", identity.lastUpdateTime())
                .put("sourceKey", identity.sourceKey())
                .put("signerSha256", identity.signerSha256())
                .put("apkSetSha256", identity.apkSetSha256())
                .put("fingerprint", identity.fingerprint());
    }
}
