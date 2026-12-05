// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecord;
import org.json.JSONObject;
import org.junit.Test;

public final class OHealthSportWriterTest {
    @Test
    public void firstRideUsesTheSessionEnd() {
        assertEquals(1_000L, OHealthSportWriter.nextSlot(1_000L, "", 0, 1, 0));
    }

    @Test
    public void aSummaryImportedBeforeItsTrackGetsANewEnd() {
        assertEquals(1_001L, OHealthSportWriter.nextSlot(1_000L, "1:0:u6", 0, 1, 63_082));
    }

    @Test
    public void theSameTrackStaysOnTheEndAlreadyConfirmed() {
        assertEquals(1_001L, OHealthSportWriter.nextSlot(1_000L, "1:63082:1001:u9", 1_001L, 1, 63_082));
    }

    @Test
    public void aFailedReplaceTriesTheNextMillisecond() {
        assertEquals(1_002L, OHealthSportWriter.nextSlot(1_000L, "1:0:u6", 1_001L, 1, 63_082));
    }

    @Test
    public void aWatchOneDayAheadUsesTheGpsPointTime() {
        long first = 1_700_000_000_000L;
        long day = 86_400_000L;
        HealthRecord track = new HealthRecord("track", "device", "sport_track",
                first + day, first + day + 600_000L, 2, null, 1, "+08:00",
                "continuous", false, null, null, null, null, null, null, null,
                "5,0,0,0,0,0," + first + ",23.4,110.0,0,1.2");
        HealthRecord session = new HealthRecord("session", "device", "sport_session",
                first + day + 9_000L, first + day + 999_000L, 1, null, 1, "+08:00",
                "continuous", false, 10, 100, null, 50, 120, 900, 400, null);
        HealthRecord aligned = OHealthSportWriter.alignToTrack(session, track);
        assertEquals(first + 9_000L, aligned.startMs);
        assertEquals(first + 999_000L, aligned.endMs);
        assertEquals("session", aligned.recordId);
    }

    @Test
    public void cadenceReachesTheMetadataTheDetailsCardReads() throws Exception {
        HealthRecord session = new HealthRecord("session", "device", "sport_session",
                1_000L, 497_000L, 1, null, 1, "+08:00", "continuous", false,
                77, 106, null, 140, 132, 496, null, 21, 156, null);
        JSONObject metadata = new JSONObject(OHealthSportWriter.metadata(session, 1, false, null));
        assertEquals(21, metadata.getInt("avgStepRate"));
        assertEquals(156, metadata.getInt("bestStepRate"));
        JSONObject runExtra = new JSONObject(metadata.getString("runExtra"));
        assertEquals(21, runExtra.getInt("avgCadence"));
        assertEquals(156, runExtra.getInt("maxCadence"));
        assertTrue(metadata.getString("runExtra").startsWith("{"));
    }

    @Test
    public void aClockCorrectionKeepsCadence() {
        long first = 1_700_000_000_000L;
        long day = 86_400_000L;
        HealthRecord track = new HealthRecord("track", "device", "sport_track",
                first + day, first + day + 600_000L, 2, null, 1, "+08:00",
                "continuous", false, null, null, null, null, null, null, null, null, null,
                "5,0,0,0,0,0," + first + ",23.4,110.0,0,1.2");
        HealthRecord session = new HealthRecord("session", "device", "sport_session",
                first + day + 9_000L, first + day + 999_000L, 1, null, 1, "+08:00",
                "continuous", false, 10, 100, null, 50, 120, 900, 400, 21, 156, null);
        HealthRecord aligned = OHealthSportWriter.alignToTrack(session, track);
        assertEquals(Integer.valueOf(21), aligned.avgCadence);
        assertEquals(Integer.valueOf(156), aligned.maxCadence);
    }
}
