// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

/** Verifies the synthetic find-band row placement in OHealth more settings. */
public final class OHealthFindPhoneHookTest {
    private static final int FIND = 34;
    private static final int WEATHER = 32;
    private static final int UNBIND = 17;

    @Test public void findRowIsInsertedDirectlyAfterWeather() {
        List<Integer> types = new ArrayList<>(List.of(0, 19, 31, WEATHER, 8, 10, 8, 15, 8, UNBIND));
        assertEquals(4, OHealthFindPhoneHook.settingsRowInsertIndex(types));
        types.add(OHealthFindPhoneHook.settingsRowInsertIndex(types), FIND);
        assertEquals(List.of(0, 19, 31, WEATHER, FIND, 8, 10, 8, 15, 8, UNBIND), types);
    }

    @Test public void findRowFallsBackBeforeUnbindWithoutWeather() {
        List<Integer> types = List.of(0, 19, 31, 8, UNBIND);
        assertEquals(4, OHealthFindPhoneHook.settingsRowInsertIndex(types));
    }

    @Test public void findRowIsAppendedWithoutWeatherOrUnbind() {
        List<Integer> types = List.of(0, 19, 31);
        assertEquals(3, OHealthFindPhoneHook.settingsRowInsertIndex(types));
        assertEquals(0, OHealthFindPhoneHook.settingsRowInsertIndex(List.of()));
    }

    @Test public void existingFindRowIsNotInsertedAgain() {
        List<Integer> types = List.of(0, WEATHER, FIND, 8, UNBIND);
        assertEquals(-1, OHealthFindPhoneHook.settingsRowInsertIndex(types));
    }
}
