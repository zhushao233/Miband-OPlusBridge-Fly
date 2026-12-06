// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import static org.junit.Assert.assertEquals;

import android.health.connect.datatypes.SleepSessionRecord;
import org.junit.Test;

public final class HealthConnectSyncTest {
    @Test public void sleepStagesMapToHealthConnectTypes() {
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_DEEP,
                HealthConnectStages.stageType(2));
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_LIGHT,
                HealthConnectStages.stageType(3));
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING_REM,
                HealthConnectStages.stageType(4));
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_AWAKE,
                HealthConnectStages.stageType(5));
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_SLEEPING,
                HealthConnectStages.stageType(6));
        assertEquals(SleepSessionRecord.StageType.STAGE_TYPE_UNKNOWN,
                HealthConnectStages.stageType(1));
    }
}
