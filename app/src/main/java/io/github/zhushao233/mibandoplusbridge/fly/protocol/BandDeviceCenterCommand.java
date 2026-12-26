// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.protocol;

import io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterDevice;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;

/** MiLink device-center encoder. The command envelope stays independent from notifications. */
public final class BandDeviceCenterCommand {
    public static final int TYPE = 23;
    public static final int SUBTYPE_REQUEST = 2;
    public static final int SUBTYPE_SNAPSHOT = 3;
    public static final int SUBTYPE_UPDATE = 4;
    public static final int SUBTYPE_AUDIO_CONTROL = 5;
    public static final int SUBTYPE_TV_CONTROL = 6;
    public static final int SUBTYPE_HEADSET_CONTROL = 7;
    public static final int SUBTYPE_CONTROL_RESULT = 8;
    public static final int SUBTYPE_CAST_SNAPSHOT = 10;
    public static final int SUBTYPE_CAST_STATE = 12;

    public record Request(boolean localOnly) {}
    public record AudioControl(String deviceId, int command, int intValue, String stringValue) {}
    public record TvControl(String deviceId, int command) {}
    public record HeadsetControl(String deviceId, int voiceMode, int extra) {}
    public record ControlResult(String deviceId, int result) {}
    public record CastDevice(String key, String name, int state) {}
    public record CastConnection(String deviceKey, int state) {}

    private BandDeviceCenterCommand() {}

    public static XiaomiProto.Command snapshot(List<DeviceCenterDevice> devices) {
        var list = XiaomiProto.MilinkSharedDeviceList.newBuilder();
        if (devices != null) {
            for (DeviceCenterDevice device : devices) {
                if (device != null) list.addDevice(sharedDevice(device));
            }
        }
        return XiaomiProto.Command.newBuilder()
                .setType(TYPE).setSubtype(SUBTYPE_SNAPSHOT)
                .setMilink(XiaomiProto.Milink.newBuilder().setSharedDeviceList(list))
                .build();
    }

    public static XiaomiProto.Command update(DeviceCenterDevice device) {
        if (device == null) throw new IllegalArgumentException("DEVICE_CENTER_DEVICE_REQUIRED");
        return XiaomiProto.Command.newBuilder()
                .setType(TYPE).setSubtype(SUBTYPE_UPDATE)
                .setMilink(XiaomiProto.Milink.newBuilder().setSharedDevice(sharedDevice(device)))
                .build();
    }

    public static XiaomiProto.Command controlResult(String deviceId, int result) {
        if (deviceId == null || deviceId.isBlank()) {
            throw new IllegalArgumentException("DEVICE_CENTER_ID_REQUIRED");
        }
        return XiaomiProto.Command.newBuilder()
                .setType(TYPE).setSubtype(SUBTYPE_CONTROL_RESULT)
                .setMilink(XiaomiProto.Milink.newBuilder().setControlResult(
                        XiaomiProto.MilinkControlResult.newBuilder()
                                .setDeviceId(deviceId.trim()).setResult(result)))
                .build();
    }

    public static XiaomiProto.Command castSnapshot(List<CastDevice> devices) {
        var list = XiaomiProto.MilinkCastDeviceList.newBuilder();
        if (devices != null) {
            for (CastDevice device : devices) {
                if (device == null || device.key() == null || device.key().isBlank()) continue;
                list.addDevice(XiaomiProto.MilinkCastDevice.newBuilder()
                        .setKey(device.key().trim())
                        .setName(device.name() == null ? "" : device.name().trim())
                        .setState(device.state()));
            }
        }
        return XiaomiProto.Command.newBuilder()
                .setType(TYPE).setSubtype(SUBTYPE_CAST_SNAPSHOT)
                .setMilink(XiaomiProto.Milink.newBuilder().setCastDeviceList(list))
                .build();
    }

    public static XiaomiProto.Command castConnection(String deviceKey, int state) {
        if (deviceKey == null || deviceKey.isBlank()) {
            throw new IllegalArgumentException("DEVICE_CENTER_ID_REQUIRED");
        }
        return XiaomiProto.Command.newBuilder()
                .setType(TYPE).setSubtype(SUBTYPE_CAST_STATE)
                .setMilink(XiaomiProto.Milink.newBuilder().setCastConnection(
                        XiaomiProto.MilinkCastConnection.newBuilder()
                                .setDeviceKey(deviceKey.trim()).setState(state)))
                .build();
    }

    public static XiaomiProto.MilinkSharedDevice sharedDevice(DeviceCenterDevice device) {
        if (device == null) throw new IllegalArgumentException("DEVICE_CENTER_DEVICE_REQUIRED");
        var builder = XiaomiProto.MilinkSharedDevice.newBuilder()
                .setType(device.kind().wireType())
                .setDeviceId(device.id())
                .setDeviceName(device.name());
        switch (device.kind()) {
            case PHONE, SOUND, SCREEN_SOUND -> {
                var audio = XiaomiProto.MilinkAudioDevice.newBuilder()
                        .setPlayState(device.playState());
                DeviceCenterDevice.Media media = device.media();
                if (media != null && !media.empty()) {
                    var encoded = XiaomiProto.MilinkMedia.newBuilder();
                    if (!media.text1().isEmpty()) encoded.setText1(media.text1());
                    if (media.value2() != 0) encoded.setValue2(media.value2());
                    if (media.value3() != 0) encoded.setValue3(media.value3());
                    if (media.value4() != 0) encoded.setValue4(media.value4());
                    if (!media.text5().isEmpty()) encoded.setText5(media.text5());
                    if (!media.text6().isEmpty()) encoded.setText6(media.text6());
                    audio.setMedia(encoded);
                }
                if (!device.outputId().isEmpty()) audio.setOutputId(device.outputId());
                builder.setAudioDevice(audio);
            }
            case TV -> {
                var player = XiaomiProto.MilinkPlayerDevice.newBuilder()
                        .setPlayState(device.playState());
                DeviceCenterDevice.Media media = device.media();
                if (media != null && !media.text1().isEmpty()) {
                    player.setMedia(XiaomiProto.MilinkPlayerText.newBuilder()
                            .setText(media.text1()));
                }
                builder.setPlayerDevice(player);
            }
            case HEADSET -> {
                if (device.headsetVoiceMode() > 0 || device.headsetExtra() > 0) {
                    builder.setHeadset(XiaomiProto.MilinkHeadset.newBuilder()
                            .setVoiceMode(device.headsetVoiceMode())
                            .setExtra(device.headsetExtra()));
                }
            }
            case TABLET, WINDOWS -> {
            }
        }
        return builder.build();
    }

    public static Optional<Request> parseRequest(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_REQUEST) || !command.hasMilink()) return Optional.empty();
        var milink = command.getMilink();
        boolean localOnly = milink.hasProtocolRequest()
                && milink.getProtocolRequest().getLocalOnly();
        return Optional.of(new Request(localOnly));
    }

    public static Optional<AudioControl> parseAudioControl(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_AUDIO_CONTROL) || !command.hasMilink()
                || !command.getMilink().hasAudioControl()) return Optional.empty();
        var value = command.getMilink().getAudioControl();
        return Optional.of(new AudioControl(value.getDeviceId(), value.getCommand(),
                value.getIntValue(), value.getStringValue()));
    }

    public static Optional<TvControl> parseTvControl(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_TV_CONTROL) || !command.hasMilink()
                || !command.getMilink().hasTvControl()) return Optional.empty();
        var value = command.getMilink().getTvControl();
        return Optional.of(new TvControl(value.getDeviceId(), value.getCommand()));
    }

    public static Optional<HeadsetControl> parseHeadsetControl(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_HEADSET_CONTROL) || !command.hasMilink()
                || !command.getMilink().hasHeadsetControl()) return Optional.empty();
        var value = command.getMilink().getHeadsetControl();
        return Optional.of(new HeadsetControl(value.getDeviceId(), value.getVoiceMode(),
                value.getExtra()));
    }

    public static Optional<ControlResult> parseControlResult(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_CONTROL_RESULT) || !command.hasMilink()
                || !command.getMilink().hasControlResult()) return Optional.empty();
        var value = command.getMilink().getControlResult();
        return Optional.of(new ControlResult(value.getDeviceId(), value.getResult()));
    }

    public static List<CastDevice> parseCastSnapshot(XiaomiProto.Command command) {
        List<CastDevice> result = new ArrayList<>();
        if (!matches(command, SUBTYPE_CAST_SNAPSHOT) || !command.hasMilink()
                || !command.getMilink().hasCastDeviceList()) return result;
        for (var item : command.getMilink().getCastDeviceList().getDeviceList()) {
            result.add(new CastDevice(item.getKey(), item.getName(), item.getState()));
        }
        return result;
    }

    public static Optional<CastConnection> parseCastConnection(XiaomiProto.Command command) {
        if (!matches(command, SUBTYPE_CAST_STATE) || !command.hasMilink()
                || !command.getMilink().hasCastConnection()) return Optional.empty();
        var value = command.getMilink().getCastConnection();
        return Optional.of(new CastConnection(value.getDeviceKey(), value.getState()));
    }

    /** The full command envelope, including the outer field 25, must fit the negotiated limit. */
    public static XiaomiProto.Command fitToPayload(XiaomiProto.Command command, int limit) {
        if (limit <= 0) throw new IllegalArgumentException("MILINK_PAYLOAD_LIMIT");
        if (command == null || command.getType() != TYPE) {
            throw new IllegalArgumentException("MILINK_COMMAND_REQUIRED");
        }
        if (command.getSerializedSize() <= limit) return command;
        throw new IllegalArgumentException("MILINK_PAYLOAD_TOO_LARGE");
    }

    private static boolean matches(XiaomiProto.Command command, int subtype) {
        return command != null && command.getType() == TYPE
                && command.hasSubtype() && command.getSubtype() == subtype;
    }
}
