// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterDevice;
import java.io.ByteArrayOutputStream;
import java.util.List;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;
import org.junit.Test;
import static org.junit.Assert.*;

public final class BandDeviceCenterCommandTest {
    @Test public void snapshotUsesType23Subtype3AndOuterField25() {
        var phone = new DeviceCenterDevice("local-phone", "android:abc", "我的手机",
                DeviceCenterDevice.Kind.PHONE, 0, null, "", 0, 0);
        var tablet = DeviceCenterDevice.simple("pad", "cos:pad", "平板",
                DeviceCenterDevice.Kind.TABLET);
        var command = BandDeviceCenterCommand.snapshot(List.of(phone, tablet));
        assertEquals(23, command.getType());
        assertEquals(3, command.getSubtype());
        assertTrue(command.hasMilink());
        assertFalse(command.hasPhonebook());
        var list = command.getMilink().getSharedDeviceList();
        assertEquals(2, list.getDeviceCount());
        var first = list.getDevice(0);
        assertEquals(1, first.getType());
        assertEquals("android:abc", first.getDeviceId());
        assertTrue(first.hasAudioDevice());
        assertFalse(first.hasPlayerDevice());
        var second = list.getDevice(1);
        assertEquals(2, second.getType());
        assertFalse(second.hasAudioDevice());
        assertFalse(second.hasHeadset());
    }

    @Test public void emptySnapshotKeepsTheSharedListWrapperOnTheWire() {
        var command = BandDeviceCenterCommand.snapshot(List.of());
        assertTrue(command.getMilink().hasSharedDeviceList());
        assertEquals(0, command.getMilink().getSharedDeviceList().getDeviceCount());
        assertArrayEquals(new byte[]{
                0x08, 0x17, 0x10, 0x03, (byte) 0xca, 0x01, 0x02, 0x12, 0x00
        }, command.toByteArray());
    }

    @Test public void deviceOneOfMatchesTheWireType() {
        var media = new DeviceCenterDevice.Media("标题", 2, 30, 60, "辅助", "来源");
        var sound = new DeviceCenterDevice("speaker", "cos:speaker", "音箱",
                DeviceCenterDevice.Kind.SOUND, 1, media, "out-1", 0, 0);
        var encoded = BandDeviceCenterCommand.sharedDevice(sound);
        assertEquals(5, encoded.getType());
        assertTrue(encoded.hasAudioDevice());
        assertFalse(encoded.hasPlayerDevice());
        var audio = encoded.getAudioDevice();
        assertEquals(1, audio.getPlayState());
        assertEquals("out-1", audio.getOutputId());
        assertEquals("标题", audio.getMedia().getText1());
        assertEquals(2, audio.getMedia().getValue2());
        assertEquals(30, audio.getMedia().getValue3());
        assertEquals(60, audio.getMedia().getValue4());
        assertEquals("辅助", audio.getMedia().getText5());
        assertEquals("来源", audio.getMedia().getText6());

        var tv = new DeviceCenterDevice("tv", "cos:tv", "电视",
                DeviceCenterDevice.Kind.TV, 2, new DeviceCenterDevice.Media("视频", 0, 0, 0, "", ""),
                "", 0, 0);
        var encodedTv = BandDeviceCenterCommand.sharedDevice(tv);
        assertEquals(3, encodedTv.getType());
        assertTrue(encodedTv.hasPlayerDevice());
        assertEquals(2, encodedTv.getPlayerDevice().getPlayState());
        assertEquals("视频", encodedTv.getPlayerDevice().getMedia().getText());

        var headset = new DeviceCenterDevice("buds", "cos:buds", "耳机",
                DeviceCenterDevice.Kind.HEADSET, 0, null, "", 3, 0);
        var encodedHeadset = BandDeviceCenterCommand.sharedDevice(headset);
        assertEquals(7, encodedHeadset.getType());
        assertTrue(encodedHeadset.hasHeadset());
        assertEquals(3, encodedHeadset.getHeadset().getVoiceMode());
        assertTrue(encodedHeadset.getHeadset().hasExtra());
    }

    @Test public void unknownHeadsetModeOmitsModeState() {
        var headset = new DeviceCenterDevice("buds", "cos:buds", "耳机",
                DeviceCenterDevice.Kind.HEADSET, 0, null, "", 0, 0);
        var encoded = BandDeviceCenterCommand.sharedDevice(headset);
        assertEquals(7, encoded.getType());
        assertEquals("cos:buds", encoded.getDeviceId());
        assertEquals("耳机", encoded.getDeviceName());
        assertFalse(encoded.hasHeadset());
        assertFalse(encoded.hasAudioDevice());
    }

    @Test public void phonePlaybackCarriesTrackArtistPositionAndDuration() {
        var media = new DeviceCenterDevice.Media("歌名", 12, 180, 45, "歌手", "");
        var phone = DeviceCenterDevice.simple("local-phone", "android:abc", "我的手机",
                DeviceCenterDevice.Kind.PHONE).withPlayback(1, media, "");
        var encoded = BandDeviceCenterCommand.sharedDevice(phone);
        assertEquals(1, encoded.getType());
        assertTrue(encoded.hasAudioDevice());
        assertEquals(1, encoded.getAudioDevice().getPlayState());
        assertEquals("歌名", encoded.getAudioDevice().getMedia().getText1());
        assertEquals(12, encoded.getAudioDevice().getMedia().getValue2());
        assertEquals(180, encoded.getAudioDevice().getMedia().getValue3());
        assertEquals(45, encoded.getAudioDevice().getMedia().getValue4());
        assertEquals("歌手", encoded.getAudioDevice().getMedia().getText5());
        assertFalse(encoded.getAudioDevice().getMedia().hasText6());
    }

    @Test public void requestUsesWrappedProtocolMessageField12() {
        var request = XiaomiProto.Command.newBuilder()
                .setType(23).setSubtype(2)
                .setMilink(XiaomiProto.Milink.newBuilder().setProtocolRequest(
                        XiaomiProto.MilinkProtocolRequest.newBuilder().setLocalOnly(true)))
                .build();
        var parsed = BandDeviceCenterCommand.parseRequest(request);
        assertTrue(parsed.isPresent());
        assertTrue(parsed.get().localOnly());
        assertTrue(BandDeviceCenterCommand.parseRequest(
                request.toBuilder().setSubtype(3).build()).isEmpty());
    }

    @Test public void controlDecodersReadKnownFields() {
        var audio = XiaomiProto.Command.newBuilder().setType(23).setSubtype(5)
                .setMilink(XiaomiProto.Milink.newBuilder().setAudioControl(
                        XiaomiProto.MilinkAudioControl.newBuilder()
                                .setDeviceId("cos:speaker").setCommand(4)
                                .setIntValue(12).setStringValue("x")))
                .build();
        var parsedAudio = BandDeviceCenterCommand.parseAudioControl(audio);
        assertTrue(parsedAudio.isPresent());
        assertEquals("cos:speaker", parsedAudio.get().deviceId());
        assertEquals(4, parsedAudio.get().command());
        assertEquals(12, parsedAudio.get().intValue());
        assertEquals("x", parsedAudio.get().stringValue());

        var tv = XiaomiProto.Command.newBuilder().setType(23).setSubtype(6)
                .setMilink(XiaomiProto.Milink.newBuilder().setTvControl(
                        XiaomiProto.MilinkTvControl.newBuilder().setDeviceId("cos:tv").setCommand(2)))
                .build();
        assertEquals(2, BandDeviceCenterCommand.parseTvControl(tv).orElseThrow().command());

        var headset = XiaomiProto.Command.newBuilder().setType(23).setSubtype(7)
                .setMilink(XiaomiProto.Milink.newBuilder().setHeadsetControl(
                        XiaomiProto.MilinkHeadsetControl.newBuilder()
                                .setDeviceId("cos:buds").setVoiceMode(1).setExtra(3)))
                .build();
        var parsedHeadset = BandDeviceCenterCommand.parseHeadsetControl(headset).orElseThrow();
        assertEquals(1, parsedHeadset.voiceMode());
        assertEquals(3, parsedHeadset.extra());
    }

    @Test public void controlResultUsesField7AndSubtype8() {
        var command = BandDeviceCenterCommand.controlResult("cos:tv", 1);
        assertEquals(8, command.getSubtype());
        var parsed = BandDeviceCenterCommand.parseControlResult(command).orElseThrow();
        assertEquals("cos:tv", parsed.deviceId());
        assertEquals(1, parsed.result());
    }

    @Test public void unknownMilinkFieldSurvivesParseAndReserialize() throws Exception {
        var milink = XiaomiProto.Milink.newBuilder().setProtocolRequest(
                XiaomiProto.MilinkProtocolRequest.newBuilder().setLocalOnly(true)).build();
        byte[] raw = milink.toByteArray();
        ByteArrayOutputStream modified = new ByteArrayOutputStream();
        modified.write(raw);
        modified.write(new byte[]{(byte) 0xd0, 0x05, 0x07});
        byte[] inner = modified.toByteArray();
        ByteArrayOutputStream outer = new ByteArrayOutputStream();
        outer.write(new byte[]{0x08, 0x17, 0x10, 0x02});
        outer.write((byte) 0xca);
        outer.write(0x01);
        writeVarint(outer, inner.length);
        outer.write(inner);
        var command = XiaomiProto.Command.parseFrom(outer.toByteArray());
        assertTrue(command.hasMilink());
        assertTrue(command.getMilink().getProtocolRequest().getLocalOnly());
        byte[] roundTrip = command.toByteArray();
        assertContains(roundTrip, new byte[]{(byte) 0xd0, 0x05, 0x07});
    }

    @Test public void payloadLimitIsCheckedOnTheWholeEnvelope() {
        var command = BandDeviceCenterCommand.snapshot(List.of(
                DeviceCenterDevice.simple("pad", "cos:pad", "平板",
                        DeviceCenterDevice.Kind.TABLET)));
        assertEquals(command, BandDeviceCenterCommand.fitToPayload(
                command, command.getSerializedSize()));
        assertThrows(IllegalArgumentException.class, () ->
                BandDeviceCenterCommand.fitToPayload(command, command.getSerializedSize() - 1));
        assertThrows(IllegalArgumentException.class, () ->
                BandDeviceCenterCommand.fitToPayload(command, 0));
        var notification = XiaomiProto.Command.newBuilder().setType(7).setSubtype(0).build();
        assertThrows(IllegalArgumentException.class, () ->
                BandDeviceCenterCommand.fitToPayload(notification, 100));
    }

    private static void writeVarint(ByteArrayOutputStream out, int value) {
        int current = value;
        while ((current & ~0x7f) != 0) {
            out.write((current & 0x7f) | 0x80);
            current >>>= 7;
        }
        out.write(current);
    }

    private static void assertContains(byte[] data, byte[] needle) {
        outer:
        for (int start = 0; start + needle.length <= data.length; start++) {
            for (int index = 0; index < needle.length; index++) {
                if (data[start + index] != needle[index]) continue outer;
            }
            return;
        }
        fail("serialized bytes lost the unknown field");
    }
}
