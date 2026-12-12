// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public final class HostDexIndexTest {
    @Test public void readsMultipleDexSplitsAndCompressedEntries() throws Exception {
        Path dir = Files.createTempDirectory("host-dex");
        Path base = dir.resolve("base.apk");
        Path split = dir.resolve("split.apk");
        TestDex.writeApk(base, List.of(
                TestDex.dex("Lcom/example/Foo;"),
                TestDex.damaged(),
                TestDex.dex("Lcom/example/Bar;")));
        TestDex.writeApk(split, List.of(TestDex.dex("Lcom/example/Baz;"), TestDex.empty()));

        HostDexIndex index = HostDexIndex.read(List.of(base.toString(), split.toString()));

        assertEquals(3, index.classNames.size());
        assertTrue(index.hasClass("com.example.Foo"));
        assertTrue(index.hasClass("com.example.Bar"));
        assertTrue(index.hasClass("com.example.Baz"));
        assertEquals(3, index.dexCount);
    }

    @Test public void cacheKeyChangesWithPathSizeAndTimestamp() throws Exception {
        Path dir = Files.createTempDirectory("host-key");
        Path first = dir.resolve("base.apk");
        Path second = dir.resolve("split.apk");
        Files.writeString(first, "aa");
        Files.writeString(second, "bb");
        String initial = HostMap.sourceKey(List.of(first.toString()));
        assertEquals(initial, HostMap.sourceKey(List.of(first.toString())));

        Files.writeString(first, "aaaa");
        String resized = HostMap.sourceKey(List.of(first.toString()));
        assertNotEquals(initial, resized);

        Files.setLastModifiedTime(first, FileTime.fromMillis(1234567));
        assertNotEquals(resized, HostMap.sourceKey(List.of(first.toString())));
        assertTrue(HostMap.sourceKey(List.of(first.toString(), second.toString())).contains("|"));
    }
}
