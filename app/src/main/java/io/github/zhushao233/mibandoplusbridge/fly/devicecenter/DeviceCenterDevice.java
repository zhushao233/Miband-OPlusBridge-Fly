// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.devicecenter;

import java.util.Locale;
import java.util.Objects;

/** Protocol-neutral view of one device shared with the band device center. */
public record DeviceCenterDevice(
        String sourceId,
        String id,
        String name,
        Kind kind,
        int playState,
        Media media,
        String outputId,
        int headsetVoiceMode,
        int headsetExtra) {

    public enum Kind {
        PHONE(1),
        TABLET(2),
        TV(3),
        WINDOWS(4),
        SOUND(5),
        SCREEN_SOUND(6),
        HEADSET(7);

        private final int wireType;

        Kind(int wireType) {
            this.wireType = wireType;
        }

        public int wireType() {
            return wireType;
        }

        public static Kind fromWireType(int value) {
            for (Kind kind : values()) {
                if (kind.wireType == value) return kind;
            }
            return null;
        }

        public static Kind fromColorOsType(String typeName, String modelId) {
            String type = normalize(typeName);
            Kind exact = switch (type) {
                case "phone", "mobile", "smartphone", "phone2" -> PHONE;
                case "tablet", "pad", "androidpad" -> TABLET;
                case "tv", "television", "televisionbox" -> TV;
                case "laptop", "pc", "computer", "desktop", "windows", "windowscomputer" -> WINDOWS;
                case "speaker", "sound", "bluetoothspeaker", "smartspeaker", "audio" -> SOUND;
                case "screensound", "smartscreen", "smartdisplay", "display", "tvstick" -> SCREEN_SOUND;
                case "headset", "headphone", "headphones", "earphone", "earphones",
                        "earbuds", "earbud", "bluetoothheadset", "bluetoothearphone" -> HEADSET;
                case "watch", "smartwatch", "wristband", "band", "bracelet" -> null;
                default -> null;
            };
            if (exact != null || !type.isEmpty()) return exact;
            String hint = normalize(modelId);
            if (hint.isEmpty()) return null;
            if (hint.contains("watch") || hint.contains("wristband") || hint.contains("bracelet")) return null;
            if (hint.contains("headset") || hint.contains("earbud") || hint.contains("earphone")
                    || hint.contains("headphone") || hint.contains("airpods")
                    || hint.contains("freepods") || hint.contains("enco")) return HEADSET;
            if (hint.contains("tablet") || hint.contains("pad")) return TABLET;
            if (hint.contains("laptop") || hint.contains("notebook") || hint.contains("computer")
                    || hint.contains("windows") || hint.contains("book")) return WINDOWS;
            if (hint.contains("screensound") || hint.contains("smartscreen")
                    || hint.contains("smartdisplay") || hint.contains("display")) return SCREEN_SOUND;
            if (hint.contains("tv") || hint.contains("television")) return TV;
            if (hint.contains("speaker") || hint.contains("sound") || hint.contains("audio")) return SOUND;
            if (hint.contains("phone") || hint.contains("mobile")) return PHONE;
            return null;
        }

        private static String normalize(String value) {
            if (value == null) return "";
            StringBuilder out = new StringBuilder(value.length());
            for (int index = 0; index < value.length(); index++) {
                char item = value.charAt(index);
                if (item == '_' || item == '-' || item == ' ' || item == '.') continue;
                out.append(Character.toLowerCase(item));
            }
            return out.toString();
        }
    }

    /** Media values use the field order confirmed from Mi Fitness 3.62.0. */
    public record Media(String text1, int value2, int value3, int value4, String text5, String text6) {
        public static final Media EMPTY = new Media("", 0, 0, 0, "", "");

        public Media {
            text1 = clean(text1);
            text5 = clean(text5);
            text6 = clean(text6);
            value2 = Math.max(0, value2);
            value3 = Math.max(0, value3);
            value4 = Math.max(0, value4);
        }

        public boolean empty() {
            return text1.isEmpty() && text5.isEmpty() && text6.isEmpty()
                    && value2 == 0 && value3 == 0 && value4 == 0;
        }
    }

    public DeviceCenterDevice {
        sourceId = clean(sourceId);
        id = clean(id);
        name = clean(name);
        kind = Objects.requireNonNull(kind, "DEVICE_KIND_REQUIRED");
        if (sourceId.isEmpty()) throw new IllegalArgumentException("DEVICE_SOURCE_REQUIRED");
        if (id.isEmpty()) throw new IllegalArgumentException("DEVICE_ID_REQUIRED");
        if (name.isEmpty()) name = "设备";
        if (playState < 0 || playState > 2) throw new IllegalArgumentException("DEVICE_PLAY_STATE");
        outputId = clean(outputId);
        headsetVoiceMode = Math.max(0, headsetVoiceMode);
        headsetExtra = Math.max(0, headsetExtra);
    }

    public static DeviceCenterDevice simple(String sourceId, String id, String name, Kind kind) {
        return new DeviceCenterDevice(sourceId, id, name, kind, 0, null, "", 0, 0);
    }

    public DeviceCenterDevice withPlayState(int value) {
        return new DeviceCenterDevice(sourceId, id, name, kind, value, media, outputId,
                headsetVoiceMode, headsetExtra);
    }

    public DeviceCenterDevice withMedia(Media value) {
        return new DeviceCenterDevice(sourceId, id, name, kind, playState, value, outputId,
                headsetVoiceMode, headsetExtra);
    }

    public DeviceCenterDevice withPlayback(int value, Media content, String output) {
        return new DeviceCenterDevice(sourceId, id, name, kind, value, content, output,
                headsetVoiceMode, headsetExtra);
    }

    private static String clean(String value) {
        if (value == null) return "";
        return value.trim();
    }
}
