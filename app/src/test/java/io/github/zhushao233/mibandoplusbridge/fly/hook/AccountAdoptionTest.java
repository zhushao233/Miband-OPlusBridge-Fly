// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class AccountAdoptionTest {

    @Test public void publishingAnAccountNeverConfirmsTheBindingDirectly() throws Exception {
        String source = read("hook", "OHealthHealthImportHook.java");
        String publish = method(source, "private void publishAccount(", "private void observeAccountOptions(");
        assertFalse(publish.contains("confirmAccountHash"));
        assertTrue(publish.contains("adoptAccount(seen)"));

        String adopt = method(source, "private void adoptAccount(", "private void requireAccount(");
        assertTrue(adopt.contains("\"adoptAccount\""));
        assertTrue(adopt.contains("ACCOUNT_PROPOSAL_REQUIRED"));
        assertFalse(adopt.contains("while ("));
    }

    @Test public void providerAdoptionChecksTheStoredDecision() throws Exception {
        String source = read("integration", "HealthQueueProvider.java");
        String adopt = method(source, "case \"adoptAccount\": {", "case \"proposeAccount\": {");
        assertTrue(adopt.contains("store.adoptAccount(account)"));
        assertTrue(adopt.contains("ACCOUNT_PROPOSAL_REQUIRED"));
        assertFalse(adopt.contains("store.confirmAccountHash("));
    }

    private static String method(String source, String startMarker, String endMarker) {
        int start = source.indexOf(startMarker);
        int end = source.indexOf(endMarker, start);
        assertTrue("start marker " + startMarker, start >= 0);
        assertTrue("end marker " + endMarker, end > start);
        return source.substring(start, end);
    }

    private static String read(String packageName, String file) throws Exception {
        Path path = Path.of("src/main/java/io/github/zhushao233/mibandoplusbridge/fly",
                packageName, file);
        if (!Files.isRegularFile(path)) path = Path.of("app", path.toString());
        assertTrue("source at " + path.toAbsolutePath(), Files.isRegularFile(path));
        return Files.readString(path);
    }
}
