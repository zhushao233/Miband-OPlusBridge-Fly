// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import static org.junit.Assert.assertEquals;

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

    @Test public void marksOnePausePointBeforeEachLongTimeGap() {
        List<double[]> points = new ArrayList<>();
        points.add(point(0, 23.400000, 110.059000));
        points.add(point(1_000, 23.400100, 110.059000));
        points.add(point(2_000, 23.400200, 110.059000));
        points.add(point(22_000, 23.400300, 110.059000));
        points.add(point(23_000, 23.400400, 110.059000));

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
        points.add(point(21_000, 23.400300, 110.059000));

        String payload = SportGpsParser.payload(SportGpsParser.markPauseGaps(points));
        String[] part = payload.split(",");

        assertEquals("5", part[0]);
        assertEquals(0, (part.length - 6) % 5);
        assertEquals(4, (part.length - 6) / 5);
        assertEquals("1", part[6 + 2 * 5 + 3]);
        assertEquals("0", part[6 + 3 * 5 + 3]);
    }

    private static double[] point(long timeMs, double latitude, double longitude) {
        return new double[] {latitude, longitude, timeMs};
    }
}
