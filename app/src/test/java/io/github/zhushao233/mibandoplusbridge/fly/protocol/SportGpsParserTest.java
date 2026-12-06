// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class SportGpsParserTest {
    @Test public void dropsPointThatReplaysAPositionFromThirtySecondsEarlier() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(10_000, 23.400100, 110.059000));
        points.add(point(20_000, 23.400200, 110.059000));
        points.add(point(30_000, 23.400000, 110.059000));
        points.add(point(40_000, 23.400300, 110.059000));
        points.add(point(50_000, 23.400400, 110.059000));

        List<double[]> kept = SportGpsParser.dropReplayedSpikes(points);

        assertEquals(5, kept.size());
        for (double[] point : kept) {
            if (point[2] == 30_000) throw new AssertionError("replayed point kept");
        }
    }

    @Test public void keepsRepeatedCoordinatesWhenTheTrackIsStationary() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(10_000, 23.400000, 110.059000));
        points.add(point(20_000, 23.400000, 110.059000));
        points.add(point(30_000, 23.400000, 110.059000));

        assertEquals(4, SportGpsParser.dropReplayedSpikes(points).size());
    }

    @Test public void keepsFastMovementThatIsNotAReplay() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(10_000, 23.400100, 110.059000));
        points.add(point(20_000, 23.400300, 110.059000));
        points.add(point(30_000, 23.400500, 110.059000));

        assertEquals(4, SportGpsParser.dropReplayedSpikes(points).size());
    }

    @Test public void dropsReplayWhenTheBandWritesTheSameSecondTwice() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(10_000, 23.400100, 110.059000));
        points.add(point(20_000, 23.400200, 110.059000));
        points.add(point(30_000, 23.400300, 110.059000));
        points.add(point(40_000, 23.400400, 110.059000));
        points.add(point(50_000, 23.400500, 110.059000));
        points.add(point(55_000, 23.400300, 110.059000));
        points.add(point(55_000, 23.400300, 110.059000));
        points.add(point(60_000, 23.400600, 110.059000));

        List<double[]> kept = SportGpsParser.dropReplayedSpikes(points);

        assertEquals(7, kept.size());
        for (double[] point : kept) {
            if (point[2] == 55_000) throw new AssertionError("duplicated replay kept");
        }
    }

    @Test public void keepsLiveFrameWhenTheReplayComesFirstInTheSameSecond() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(10_000, 23.400100, 110.059000));
        points.add(point(20_000, 23.400200, 110.059000));
        points.add(point(30_000, 23.400300, 110.059000));
        points.add(point(40_000, 23.400400, 110.059000));
        points.add(point(50_000, 23.400500, 110.059000));
        points.add(point(55_000, 23.400300, 110.059000));
        points.add(point(55_000, 23.400550, 110.059000));
        points.add(point(60_000, 23.400600, 110.059000));

        List<double[]> kept = SportGpsParser.dropReplayedSpikes(points);

        assertEquals(8, kept.size());
        boolean live = false;
        for (double[] point : kept) {
            if (point[2] == 55_000) {
                assertEquals(23.400550, point[0], 0);
                live = true;
            }
        }
        if (!live) throw new AssertionError("live frame dropped");
    }

    @Test public void dropsIsolatedJumpFasterThanABandWorkout() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400100, 110.059000));
        points.add(point(2_000, 23.400110, 110.059000));

        List<double[]> kept = SportGpsParser.dropImpossibleJumps(points);

        assertEquals(2, kept.size());
        assertEquals(23.400000, kept.get(0)[0], 0);
        assertEquals(23.400110, kept.get(1)[0], 0);
    }

    @Test public void keepsGenuineRunningPace() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(2_000, 23.400100, 110.059000));
        points.add(point(4_000, 23.400200, 110.059000));

        assertEquals(3, SportGpsParser.dropImpossibleJumps(points).size());
    }

    @Test public void keepsFirstFixAfterAPauseGap() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400010, 110.059000));
        points.add(point(188_000, 23.401000, 110.059000));
        points.add(point(189_000, 23.401010, 110.059000));

        List<double[]> kept = SportGpsParser.dropImpossibleJumps(points);

        assertEquals(4, kept.size());
        assertEquals(23.401000, kept.get(2)[0], 0);
    }

    @Test public void smoothsOneHertzZigzagAndKeepsEndpoints() {
        List<double[]> points = new ArrayList<>();
        for (int second = 0; second <= 10; second++) {
            double zigzag = second % 2 == 0 ? 0.000020 : -0.000020;
            points.add(point(second * 1_000L, 23.400000 + second * 0.000010 + zigzag,
                    110.059000));
        }
        double first = points.get(0)[0];
        double last = points.get(points.size() - 1)[0];
        double slope = (last - first) / (points.get(points.size() - 1)[2] - points.get(0)[2]);

        List<double[]> smoothed = SportGpsParser.smoothTrack(points);

        assertEquals(first, smoothed.get(0)[0], 0);
        assertEquals(last, smoothed.get(smoothed.size() - 1)[0], 0);
        for (double[] point : smoothed) {
            double trend = first + slope * (point[2] - points.get(0)[2]);
            double offsetMeters = Math.abs(point[0] - trend) * 110_540;
            assertTrue(offsetMeters < 0.5);
        }
    }

    @Test public void doesNotSmoothAcrossAnIrregularSamplingGap() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400010, 110.059000));
        points.add(point(2_000, 23.399990, 110.059000));
        points.add(point(7_000, 23.400010, 110.059000));
        points.add(point(8_000, 23.399990, 110.059000));
        points.add(point(9_000, 23.400000, 110.059000));

        List<double[]> smoothed = SportGpsParser.smoothTrack(points);

        assertEquals(4, smoothed.size());
        assertEquals(points.get(2)[0], smoothed.get(1)[0], 0);
        assertEquals(points.get(3)[0], smoothed.get(2)[0], 0);
    }

    @Test public void doesNotSmoothAcrossAPauseGap() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400010, 110.059000));
        points.add(point(2_000, 23.400000, 110.059000));
        points.add(point(42_000, 23.401000, 110.059000));
        points.add(point(43_000, 23.401010, 110.059000));
        points.add(point(44_000, 23.401000, 110.059000));

        List<double[]> smoothed = SportGpsParser.smoothTrack(points);

        assertEquals(6, smoothed.size());
        assertEquals(points.get(2)[0], smoothed.get(2)[0], 0);
        assertEquals(points.get(3)[0], smoothed.get(3)[0], 0);
    }

    @Test public void marksOnePausePointBeforeEachLongTimeGap() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400100, 110.059000));
        points.add(point(2_000, 23.400200, 110.059000));
        points.add(point(42_000, 23.400300, 110.059000));
        points.add(point(43_000, 23.400400, 110.059000));

        List<double[]> marked = SportGpsParser.markPauseGaps(points);

        assertEquals(6, marked.size());
        double[] pause = marked.get(3);
        assertEquals(23.400200, pause[0], 0);
        assertEquals(110.059000, pause[1], 0);
        assertEquals(2_001, pause[2], 0);
        assertEquals(0, pause[3], 0);
        assertEquals(1, pause[4], 0);
        assertEquals(0, marked.get(2)[4], 0);
        assertEquals(0, marked.get(4)[4], 0);
    }

    @Test public void keepsOrdinarySamplingGapWithoutPausePoint() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400010, 110.059000));
        points.add(point(8_000, 23.400020, 110.059000));
        points.add(point(9_000, 23.400030, 110.059000));

        List<double[]> marked = SportGpsParser.markPauseGaps(points);

        assertEquals(4, marked.size());
        for (double[] point : marked) assertEquals(0, point[4], 0);
    }

    @Test public void emptyGapListNeverInventsAPauseAfterSimplification() {
        List<double[]> simplified = new ArrayList<>();
        simplified.add(point(0, 23.400000, 110.059000));
        simplified.add(point(120_000, 23.401000, 110.059000));

        List<double[]> marked = SportGpsParser.markPauseGaps(simplified, List.of());

        assertEquals(2, marked.size());
        for (double[] point : marked) assertEquals(0, point[4], 0);
    }

    @Test public void keepsOneHertzTrackWithoutPausePoints() {
        List<double[]> points = new ArrayList<>();
        for (int second = 0; second < 10; second++) {
            points.add(point(second * 1_000L, 23.400000 + second * 0.000100, 110.059000));
        }

        List<double[]> marked = SportGpsParser.markPauseGaps(points);

        assertEquals(points.size(), marked.size());
        for (double[] point : marked) assertEquals(0, point[4], 0);
    }

    @Test public void payloadKeepsFiveFieldsAndWritesPauseState() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400100, 110.059000));
        points.add(point(41_000, 23.400300, 110.059000));

        String payload = SportGpsParser.payload(SportGpsParser.markPauseGaps(points));
        String[] part = payload.split(",");

        assertEquals("5", part[0]);
        assertEquals(0, (part.length - 6) % 5);
        assertEquals(4, (part.length - 6) / 5);
        assertEquals("1", part[6 + 2 * 5 + 3]);
        assertEquals("0", part[6 + 3 * 5 + 3]);
    }

    @Test public void payloadKeepsSubMeterCoordinatePrecision() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000123, 110.059000456));
        points.add(point(1_000, 23.400000223, 110.059000556));

        String payload = SportGpsParser.payload(points);

        assertTrue(payload.contains("23.40000012"));
        assertTrue(payload.contains("110.05900046"));
    }

    private static double[] point(long timeMs, double latitude, double longitude) {
        return new double[] {latitude, longitude, timeMs};
    }
}
