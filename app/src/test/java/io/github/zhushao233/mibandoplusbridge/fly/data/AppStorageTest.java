// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertEquals;

import java.util.concurrent.TimeUnit;
import org.junit.Test;

public final class AppStorageTest {
    @Test public void archiveCutoffKeepsTheRequestedNumberOfDays() {
        long now = 1_800_000_000_000L;
        assertEquals(now - TimeUnit.DAYS.toMillis(7), AppStorage.archiveCutoff(now, 7));
        assertEquals(now - TimeUnit.DAYS.toMillis(90), AppStorage.archiveCutoff(now, 90));
    }

    @Test public void archiveCutoffNeverDropsToTheEpoch() {
        assertEquals(1, AppStorage.archiveCutoff(1, 7));
    }

    @Test(expected = IllegalArgumentException.class)
    public void archiveCutoffRejectsZeroDays() {
        AppStorage.archiveCutoff(1_800_000_000_000L, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void archiveCutoffRejectsInvalidClock() {
        AppStorage.archiveCutoff(0, 7);
    }

    @Test public void formatsStorageSizesForThePage() {
        assertEquals("0 B", AppStorage.formatBytes(0));
        assertEquals("1023 B", AppStorage.formatBytes(1023));
        assertEquals("1.0 KB", AppStorage.formatBytes(1024));
        assertEquals("1.5 MB", AppStorage.formatBytes(1536L * 1024));
        assertEquals("190 MB", AppStorage.formatBytes(190L * 1024 * 1024));
    }
}
