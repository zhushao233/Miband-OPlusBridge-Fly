// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import org.junit.Test;

public final class WorkoutLocationFramesTest {
    /** Captured at 18:19:10 during a walk; 54 bytes with speed and bearing omitted. */
    private static final String GOLDEN_HEX =
            "080810305230c2022d0801109ecacfd8061986200725cc835b4021e9a725437b66374029"
            + "9999999999d94f404566668a414d66666641";

    @Test public void goldenFrameDecodesToTheVendorValues() throws Exception {
        XiaomiProto.Command command = XiaomiProto.Command.parseFrom(hex(GOLDEN_HEX));
        assertEquals(8, command.getType());
        assertEquals(48, command.getSubtype());
        assertTrue(command.hasHealth());
        assertTrue(command.getHealth().hasWorkoutLocation());
        XiaomiProto.WorkoutLocation location = command.getHealth().getWorkoutLocation();
        assertEquals(1, location.getUnknown1());
        assertEquals(1796465950, location.getTimestamp());
        assertEquals(110.059335, location.getLongitude(), 1e-9);
        assertEquals(23.400318333333335, location.getLatitude(), 1e-9);
        assertEquals(63.7, location.getAltitude(), 1e-9);
        assertEquals(Float.intBitsToFloat(0x418a6666), location.getHorizontalAccuracy(), 0f);
        assertEquals(Float.intBitsToFloat(0x41666666), location.getVerticalAccuracy(), 0f);
        assertTrue(!location.hasSpeed());
        assertTrue(!location.hasBearing());
    }

    @Test public void rebuiltGoldenFrameKeepsTheWireBytes() throws Exception {
        byte[] expected = hex(GOLDEN_HEX);
        byte[] rebuilt = WorkoutLocationFrames.location(
                1796465950,
                110.059335,
                23.400318333333335,
                Double.longBitsToDouble(0x404fd99999999999L),
                null,
                null,
                Float.intBitsToFloat(0x418a6666),
                Float.intBitsToFloat(0x41666666)).toByteArray();
        assertArrayEquals(expected, rebuilt);
    }

    @Test public void openReplyUsesWorkoutOpenPair() {
        XiaomiProto.Command command = WorkoutLocationFrames.openReply(
                WorkoutLocationFrames.REPLY_READY);
        assertEquals(8, command.getType());
        assertEquals(30, command.getSubtype());
        assertTrue(command.getHealth().hasWorkoutOpenReply());
        assertEquals(0, command.getHealth().getWorkoutOpenReply().getUnknown1());
        assertEquals(2, command.getHealth().getWorkoutOpenReply().getUnknown2());
        assertEquals(10, command.getHealth().getWorkoutOpenReply().getUnknown3());
    }

    @Test public void openReplyCarriesTheSearchingQuality() {
        XiaomiProto.Command command = WorkoutLocationFrames.openReply(
                WorkoutLocationFrames.REPLY_READY,
                WorkoutLocationFrames.QUALITY_SEARCHING);
        assertEquals(8, command.getType());
        assertEquals(30, command.getSubtype());
        assertEquals(0, command.getHealth().getWorkoutOpenReply().getUnknown1());
        assertEquals(2, command.getHealth().getWorkoutOpenReply().getUnknown2());
        assertEquals(2, command.getHealth().getWorkoutOpenReply().getUnknown3());
    }

    @Test public void rebuiltOpenRepliesKeepTheVendorWireBytes() {
        assertEquals("0808101e5209d2010608001002180a",
                hex(WorkoutLocationFrames.openReply(0, 10).toByteArray()));
        assertEquals("0808101e5209d20106080010021802",
                hex(WorkoutLocationFrames.openReply(0, 2).toByteArray()));
        assertEquals("0808101e5209d2010608011002180a",
                hex(WorkoutLocationFrames.openReply(1, 10).toByteArray()));
    }

    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(Character.forDigit((value >> 4) & 0xf, 16))
                    .append(Character.forDigit(value & 0xf, 16));
        }
        return text.toString();
    }

    private static byte[] hex(String text) {
        byte[] bytes = new byte[text.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(text.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }
}
