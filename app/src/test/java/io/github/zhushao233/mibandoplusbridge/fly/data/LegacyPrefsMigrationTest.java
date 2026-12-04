// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class LegacyPrefsMigrationTest {
    @Test public void keepsOnlyPrefsFilesUnderDataMisc() {
        String listing = "/data/misc/apexdata/09d9/prefs/io.github.zhushao233.mibandoplusbridge.fly/notification-settings.xml\n"
                + "Permission denied\n"
                + "/data/misc/x/prefs/io.github.zhushao233.mibandoplusbridge.fly/../evil.xml\n"
                + "/data/data/other/shared_prefs/a.xml\n";
        assertEquals(List.of(
                "/data/misc/apexdata/09d9/prefs/io.github.zhushao233.mibandoplusbridge.fly/notification-settings.xml"),
                LegacyPrefsMigration.lines(listing));
    }
}
