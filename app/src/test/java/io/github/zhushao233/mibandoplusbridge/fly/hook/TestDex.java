// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Minimal dex/apk fixtures for the read-only host index tests. */
final class TestDex {
    private TestDex() {}

    static void writeApk(Path file, List<byte[]> dexFiles) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream raw = Files.newOutputStream(file);
             ZipOutputStream zip = new ZipOutputStream(raw)) {
            zip.setLevel(9);
            for (int i = 0; i < dexFiles.size(); i++) {
                zip.putNextEntry(new ZipEntry(i == 0 ? "classes.dex" : "classes" + (i + 1) + ".dex"));
                zip.write(dexFiles.get(i));
                zip.closeEntry();
            }
        }
    }

    static byte[] dex(String... classNames) {
        int count = classNames.length;
        int stringIdsOff = 0x70;
        int typeIdsOff = stringIdsOff + count * 4;
        int classDefsOff = typeIdsOff + count * 4;
        int stringDataOff = classDefsOff + count * 32;
        int[] stringOffsets = new int[count];
        int cursor = stringDataOff;
        for (int i = 0; i < count; i++) {
            stringOffsets[i] = cursor;
            cursor += 1 + classNames[i].getBytes(StandardCharsets.UTF_8).length + 1;
        }

        ByteBuffer out = ByteBuffer.allocate(cursor).order(ByteOrder.LITTLE_ENDIAN);
        out.put("dex\n035\0".getBytes(StandardCharsets.US_ASCII));
        out.put(new byte[104]);
        for (int offset : stringOffsets) out.putInt(offset);
        for (int i = 0; i < count; i++) out.putInt(i);
        for (int i = 0; i < count; i++) {
            out.putInt(i);
            out.putInt(0xffffffff);
            out.putInt(0);
            out.putInt(0xffffffff);
            out.putInt(0);
            out.putInt(0);
            out.putInt(0);
            out.putInt(0);
        }
        for (String className : classNames) {
            byte[] value = className.getBytes(StandardCharsets.UTF_8);
            out.put((byte) value.length);
            out.put(value);
            out.put((byte) 0);
        }

        byte[] bytes = out.array();
        ByteBuffer header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        header.putInt(32, bytes.length);
        header.putInt(36, 0x70);
        header.putInt(40, 0x12345678);
        header.putInt(56, count);
        header.putInt(60, stringIdsOff);
        header.putInt(64, count);
        header.putInt(68, typeIdsOff);
        header.putInt(96, count);
        header.putInt(100, classDefsOff);
        return bytes;
    }

    static byte[] damaged() {
        return "not-a-dex".getBytes(StandardCharsets.US_ASCII);
    }

    static byte[] empty() {
        return new byte[0];
    }
}
