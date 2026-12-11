// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public final class AllowlistCacheTest {
    private static final long NOW = 1_000_000L;

    @Test public void aDisabledMainSwitchBlocksEveryPackage() {
        AllowlistCache cache = new AllowlistCache(false, true, List.of("com.example.open"),
                List.of("com.example.closed"), NOW);
        AllowlistCache.Decision decision = AllowlistCache.evaluate(cache, "com.example.open", NOW);
        assertNotNull(decision.block);
        assertTrue(decision.block.contains("main_switch"));
        assertFalse(decision.refresh);
    }

    @Test public void aClosedPackageIsBlockedButOpenAndUnknownPackagesAreAdmitted() {
        AllowlistCache cache = new AllowlistCache(true, true, List.of("com.example.open"),
                List.of("com.example.closed"), NOW);
        assertNotNull(AllowlistCache.evaluate(cache, "com.example.closed", NOW).block);
        assertNull(AllowlistCache.evaluate(cache, "com.example.open", NOW).block);
        assertNull(AllowlistCache.evaluate(cache, "com.example.unknown", NOW).block);
        assertFalse(AllowlistCache.evaluate(cache, "com.example.unknown", NOW).refresh);
    }

    @Test public void aMissingSnapshotAdmitsAndRequestsARefresh() {
        AllowlistCache.Decision decision = AllowlistCache.evaluate(null, "com.example", NOW);
        assertNull(decision.block);
        assertTrue(decision.refresh);
    }

    @Test public void anExpiredSnapshotAdmitsAndRequestsARefresh() {
        AllowlistCache cache = new AllowlistCache(false, true, List.of(), List.of("com.example"), NOW);
        AllowlistCache.Decision fresh = AllowlistCache.evaluate(cache, "com.example",
                NOW + AllowlistCache.TTL_MS);
        assertNotNull(fresh.block);
        assertFalse(fresh.refresh);

        AllowlistCache.Decision expired = AllowlistCache.evaluate(cache, "com.example",
                NOW + AllowlistCache.TTL_MS + 1);
        assertNull(expired.block);
        assertTrue(expired.refresh);

        AllowlistCache.Decision future = AllowlistCache.evaluate(cache, "com.example", NOW - 1);
        assertNull(future.block);
        assertTrue(future.refresh);
    }

    @Test public void theNotificationPathDoesNotWaitForRoom() throws Exception {
        String source = readHookSource();
        int start = source.indexOf("private static String readAllowBlock(");
        int end = source.indexOf("private static void installPolicyPush(", start);
        assertTrue("readAllowBlock present", start >= 0);
        assertTrue("installPolicyPush follows readAllowBlock", end > start);
        String method = source.substring(start, end);
        assertFalse(method.contains("await"));
        assertFalse(method.contains("Thread.sleep"));
        assertFalse(method.contains("roomSwitchStatus"));
    }

    private static String readHookSource() throws Exception {
        String relative = "src/main/java/io/github/zhushao233/mibandoplusbridge/fly/hook/OHealthDeviceHook.java";
        Path path = Path.of(relative);
        if (!Files.isRegularFile(path)) path = Path.of("app", relative);
        assertTrue("hook source at " + path.toAbsolutePath(), Files.isRegularFile(path));
        return Files.readString(path);
    }
}
