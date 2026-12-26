// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Read-only dex index for a host apk. Class names are kept verbatim; method, field and string
 * signatures are kept as 64-bit hashes so a 134 MB apk stays affordable inside the host process.
 * Full members are retained only for the classes a resolver may inspect.
 */
final class HostDexIndex implements HostDexLookup {
    private static final long MAX_DEX_BYTES = 64L * 1024L * 1024L;
    private static final Set<String> FOCUS = Set.of(
            "com.heytap.health.wallet.utils.j",
            "com.heytap.health.account.impl.InternalImpl",
            "com.heytap.health.account.impl.manager.o",
            "com.heytap.health.account.impl.manager.q",
            "com.heytap.health.account.impl.IAccountServiceImpl",
            "com.heytap.health.base.sp.k0",
            "com.heytap.health.base.sp.j0",
            "com.heytap.health.base.tourist.TouristHelper",
            "com.heytap.health.base.tourist.TouristStatus",
            "com.heytap.health.account.AccountHelper",
            "com.heytap.health.base.sp.SPUtils",
            "com.heytap.databaseengine.apiv2._HeytapHealth",
            "com.heytap.databaseengine.api.SportHealthDataAPI",
            "com.heytap.databaseengine.api.ISportHealthDataAPI",
            "com.heytap.databaseengine.api.g",
            "com.heytap.databaseengine.model.Sleep",
            "com.heytap.health.linkage.ui.DeviceDetailsViewModel",
            "com.heytap.health.linkage.ui.DeviceDetailsPanelActivity",
            "com.heytap.health.watchpair.view.WatchView",
            "com.heytap.health.linkage.ui.DeviceWatchFaceItem",
            "com.heytap.health.linkage.ui.DeviceWatchFaceAdapter",
            "u0.b",
            "qg.a",
            "di.q",
            "di.k",
            "ki.q",
            "ki.k",
            "zc0.m",
            "up.n",
            "vp.e",
            "vp.b",
            "xm.g",
            "com.heytap.health.device.flexadapter.FlexAdapter",
            "com.heytap.health.devicemanager.lock.LockSortTreeSet",
            "sn.a",
            "sn.c",
            "vn.c",
            "zv.a0",
            "zv.c0",
            "zv.b0");
    private static final String WEARABLE = "com.heytap.health.device.tab.itemview.wearable.";

    record MethodSig(String name, String descriptor) {}

    static final class HostClass {
        final String name;
        final Map<String, String> fields = new LinkedHashMap<>();
        final List<MethodSig> methods = new ArrayList<>();

        HostClass(String name) {
            this.name = name;
        }
    }

    final List<String> classNames = new ArrayList<>();
    final Map<String, HostClass> classes = new HashMap<>();
    private final LongSet classHashes = new LongSet();
    private final LongSet methodHashes = new LongSet();
    private final LongSet fieldHashes = new LongSet();
    private final LongSet literalHashes = new LongSet();
    int dexCount;
    int methodCount;
    int literalCount;

    static HostDexIndex read(List<String> apkPaths) throws IOException {
        HostDexIndex index = new HostDexIndex();
        Set<String> seenClasses = new HashSet<>();
        for (String path : apkPaths) {
            if (path == null || path.isBlank()) continue;
            try (ZipFile zip = new ZipFile(path)) {
                List<? extends ZipEntry> entries = zip.stream()
                        .filter(item -> isDex(item.getName()))
                        .sorted((left, right) -> left.getName().compareTo(right.getName()))
                        .toList();
                for (ZipEntry entry : entries) {
                    try {
                        index.dex(zip, entry, seenClasses);
                    } catch (IOException damaged) {
                        // A malformed split must not hide the remaining dex files.
                    }
                }
            }
        }
        index.classHashes.sortUnique();
        index.methodHashes.sortUnique();
        index.fieldHashes.sortUnique();
        index.literalHashes.sortUnique();
        return index;
    }

    private static boolean isDex(String name) {
        if (!name.startsWith("classes") || !name.endsWith(".dex")) return false;
        String middle = name.substring(7, name.length() - 4);
        return middle.isEmpty() || middle.chars().allMatch(Character::isDigit);
    }

    @Override public boolean hasClass(String name) {
        return classHashes.contains(hash("C|" + name));
    }

    @Override public boolean hasMethod(String owner, String name, String descriptor) {
        return methodHashes.contains(hash("M|" + owner + "|" + name + "|" + descriptor));
    }

    @Override public boolean hasField(String owner, String name, String type) {
        return fieldHashes.contains(hash("F|" + owner + "|" + name + "|" + type));
    }

    @Override public boolean hasLiteral(String literal) {
        return literalHashes.contains(hash("S|" + literal));
    }

    @Override public HostClass hostClass(String name) {
        return classes.get(name);
    }

    @Override public List<String> wearableClasses() {
        List<String> found = new ArrayList<>();
        for (String name : classNames) {
            if (name.startsWith(WEARABLE) && name.indexOf('$') < 0) found.add(name);
        }
        return found;
    }

    @Override public int dexCount() {
        return dexCount;
    }

    @Override public int classCount() {
        return classNames.size();
    }

    @Override public int methodCount() {
        return methodCount;
    }

    @Override public int literalCount() {
        return literalCount;
    }

    private void dex(ZipFile zip, ZipEntry entry, Set<String> seenClasses) throws IOException {
        byte[] dex = read(zip, entry);
        if (dex.length < 112 || dex[0] != 'd' || dex[1] != 'e' || dex[2] != 'x') return;
        ByteBuffer buf = ByteBuffer.wrap(dex).order(ByteOrder.LITTLE_ENDIAN);
        int stringIdsSize = buf.getInt(56);
        int stringIdsOff = buf.getInt(60);
        int typeIdsSize = buf.getInt(64);
        int typeIdsOff = buf.getInt(68);
        int protoIdsSize = buf.getInt(72);
        int protoIdsOff = buf.getInt(76);
        int fieldIdsSize = buf.getInt(80);
        int fieldIdsOff = buf.getInt(84);
        int methodIdsSize = buf.getInt(88);
        int methodIdsOff = buf.getInt(92);
        int classDefsSize = buf.getInt(96);
        int classDefsOff = buf.getInt(100);
        if (stringIdsSize <= 0 || stringIdsSize > 4_000_000
                || typeIdsSize <= 0 || typeIdsSize > 2_000_000
                || classDefsSize <= 0 || classDefsSize > 2_000_000) return;
        dexCount++;

        for (int i = 0; i < stringIdsSize; i++) {
            String value = string(dex, buf, stringIdsOff, i);
            if (value == null) continue;
            literalHashes.add(hash("S|" + value));
            literalCount++;
        }
        for (int i = 0; i < fieldIdsSize; i++) {
            int at = fieldIdsOff + i * 8;
            if (at < 0 || at + 8 > dex.length) break;
            String owner = type(dex, buf, typeIdsOff, stringIdsOff, buf.getShort(at) & 0xffff);
            String type = type(dex, buf, typeIdsOff, stringIdsOff, buf.getShort(at + 2) & 0xffff);
            String name = string(dex, buf, stringIdsOff, buf.getInt(at + 4));
            if (owner == null || type == null || name == null) continue;
            fieldHashes.add(hash("F|" + name(owner) + "|" + name + "|" + type));
        }
        for (int i = 0; i < methodIdsSize; i++) {
            int at = methodIdsOff + i * 8;
            if (at < 0 || at + 8 > dex.length) break;
            int ownerIdx = buf.getShort(at) & 0xffff;
            int protoIdx = buf.getShort(at + 2) & 0xffff;
            int nameIdx = buf.getInt(at + 4);
            String owner = type(dex, buf, typeIdsOff, stringIdsOff, ownerIdx);
            String name = string(dex, buf, stringIdsOff, nameIdx);
            String descriptor = proto(dex, buf, typeIdsOff, protoIdsOff, stringIdsOff, protoIdx);
            if (owner == null || name == null || descriptor == null) continue;
            methodHashes.add(hash("M|" + name(owner) + "|" + name + "|" + descriptor));
            methodCount++;
        }
        for (int i = 0; i < classDefsSize; i++) {
            int at = classDefsOff + i * 32;
            if (at < 0 || at + 32 > dex.length) break;
            String descriptor = type(dex, buf, typeIdsOff, stringIdsOff, buf.getInt(at));
            if (descriptor == null) continue;
            String name = name(descriptor);
            if (name.isEmpty() || !seenClasses.add(name)) continue;
            classNames.add(name);
            classHashes.add(hash("C|" + name));
            int dataOff = buf.getInt(at + 24);
            if (FOCUS.contains(name) || name.startsWith(WEARABLE)) {
                classes.put(name, dataOff > 0 && dataOff < dex.length
                        ? members(dex, buf, typeIdsOff, protoIdsOff, stringIdsOff,
                                fieldIdsOff, methodIdsOff, name, dataOff)
                        : new HostClass(name));
            }
        }
    }

    private static HostClass members(byte[] dex, ByteBuffer buf, int typeIdsOff, int protoIdsOff,
            int stringIdsOff, int fieldIdsOff, int methodIdsOff, String className, int dataOff) {
        HostClass host = new HostClass(className);
        int[] pos = {dataOff};
        int staticFields = uleb(dex, pos);
        int instanceFields = uleb(dex, pos);
        int directMethods = uleb(dex, pos);
        int virtualMethods = uleb(dex, pos);
        int fieldIdx = 0;
        for (int group = 0; group < 2; group++) {
            int count = group == 0 ? staticFields : instanceFields;
            fieldIdx = 0;
            for (int i = 0; i < count; i++) {
                fieldIdx += uleb(dex, pos);
                uleb(dex, pos);
                int at = fieldIdsOff + fieldIdx * 8;
                if (at < 0 || at + 8 > dex.length) break;
                String type = type(dex, buf, typeIdsOff, stringIdsOff,
                        buf.getShort(at + 2) & 0xffff);
                String name = string(dex, buf, stringIdsOff, buf.getInt(at + 4));
                if (type != null && name != null) host.fields.put(name, type);
            }
        }
        int methodIdx = 0;
        for (int group = 0; group < 2; group++) {
            int count = group == 0 ? directMethods : virtualMethods;
            methodIdx = 0;
            for (int i = 0; i < count; i++) {
                methodIdx += uleb(dex, pos);
                uleb(dex, pos);
                uleb(dex, pos);
                int at = methodIdsOff + methodIdx * 8;
                if (at < 0 || at + 8 > dex.length) break;
                int protoIdx = buf.getShort(at + 2) & 0xffff;
                String name = string(dex, buf, stringIdsOff, buf.getInt(at + 4));
                String descriptor = proto(dex, buf, typeIdsOff, protoIdsOff, stringIdsOff, protoIdx);
                if (name != null && descriptor != null) {
                    host.methods.add(new MethodSig(name, descriptor));
                }
            }
        }
        return host;
    }

    private static String proto(byte[] dex, ByteBuffer buf, int typeIdsOff, int protoIdsOff,
            int stringIdsOff, int protoIdx) {
        int at = protoIdsOff + protoIdx * 12;
        if (at < 0 || at + 12 > dex.length) return null;
        String result = type(dex, buf, typeIdsOff, stringIdsOff, buf.getInt(at + 4));
        if (result == null) return null;
        int parametersOff = buf.getInt(at + 8);
        StringBuilder descriptor = new StringBuilder("(");
        if (parametersOff > 0 && parametersOff + 4 <= dex.length) {
            int count = buf.getInt(parametersOff);
            if (count >= 0 && count < 512) {
                for (int i = 0; i < count; i++) {
                    int parameterAt = parametersOff + 4 + i * 2;
                    if (parameterAt + 2 > dex.length) break;
                    String parameter = type(dex, buf, typeIdsOff, stringIdsOff,
                            buf.getShort(parameterAt) & 0xffff);
                    if (parameter == null) break;
                    descriptor.append(parameter);
                }
            }
        }
        return descriptor.append(')').append(result).toString();
    }

    private static String type(byte[] dex, ByteBuffer buf, int typeIdsOff, int stringIdsOff,
            int typeIdx) {
        int at = typeIdsOff + typeIdx * 4;
        if (at < 0 || at + 4 > dex.length) return null;
        return string(dex, buf, stringIdsOff, buf.getInt(at));
    }

    /**
     * Reads a string id without going through {@link #type}. Kept separate because type ids point
     * into the string id table and the table offset is not derivable from a type index.
     */
    private static String string(byte[] dex, ByteBuffer buf, int stringIdsOff, int stringIdx) {
        int at = stringIdsOff + stringIdx * 4;
        if (at < 0 || at + 4 > dex.length) return null;
        int dataOff = buf.getInt(at);
        if (dataOff <= 0 || dataOff >= dex.length) return null;
        int pos = dataOff;
        while (pos < dex.length && (dex[pos] & 0x80) != 0) pos++;
        pos++;
        if (pos >= dex.length) return null;
        int start = pos;
        while (pos < dex.length && dex[pos] != 0) pos++;
        if (pos >= dex.length) return null;
        return new String(dex, start, pos - start, StandardCharsets.UTF_8);
    }

    private static int uleb(byte[] dex, int[] pos) {
        int value = 0;
        int shift = 0;
        int at = pos[0];
        while (at < dex.length && shift < 35) {
            int b = dex[at++] & 0xff;
            value |= (b & 0x7f) << shift;
            if ((b & 0x80) == 0) break;
            shift += 7;
        }
        pos[0] = at;
        return value;
    }

    private static String name(String descriptor) {
        if (descriptor == null || descriptor.length() < 2) return "";
        if (descriptor.charAt(0) != 'L' || descriptor.charAt(descriptor.length() - 1) != ';') {
            return descriptor;
        }
        return descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
    }

    static long hash(String value) {
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < value.length(); i++) {
            hash ^= value.charAt(i);
            hash *= 0x100000001b3L;
        }
        hash ^= hash >>> 33;
        hash *= 0xff51afd7ed558ccdL;
        hash ^= hash >>> 33;
        return hash;
    }

    private static byte[] read(ZipFile zip, ZipEntry entry) throws IOException {
        long declared = entry.getSize();
        if (declared > MAX_DEX_BYTES) throw new IOException("dex-too-large");
        try (InputStream in = zip.getInputStream(entry)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    declared > 0 && declared < Integer.MAX_VALUE
                            ? (int) declared : 1 << 20);
            byte[] buffer = new byte[8192];
            long total = 0;
            int count;
            while ((count = in.read(buffer)) > 0) {
                total += count;
                if (total > MAX_DEX_BYTES) throw new IOException("dex-too-large");
                out.write(buffer, 0, count);
            }
            return out.toByteArray();
        }
    }

    private static final class LongSet {
        private long[] values = new long[1024];
        private int size;

        void add(long value) {
            if (size == values.length) values = Arrays.copyOf(values, size + (size >> 1) + 16);
            values[size++] = value;
        }

        void sortUnique() {
            if (size == 0) {
                values = new long[0];
                return;
            }
            Arrays.sort(values, 0, size);
            int unique = 1;
            for (int i = 1; i < size; i++) {
                if (values[i] != values[unique - 1]) values[unique++] = values[i];
            }
            size = unique;
            if (values.length > size * 2 + 16) values = Arrays.copyOf(values, size);
        }

        boolean contains(long value) {
            int low = 0;
            int high = size - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                long current = values[middle];
                if (current < value) low = middle + 1;
                else if (current > value) high = middle - 1;
                else return true;
            }
            return false;
        }
    }
}
