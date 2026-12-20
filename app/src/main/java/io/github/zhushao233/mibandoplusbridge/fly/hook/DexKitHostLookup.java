// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.io.Closeable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.MethodData;

/** DexKit-backed lookup. Classes are fetched by exact name unless a prefix search is required. */
final class DexKitHostLookup implements HostDexLookup, Closeable {
    private static final String WEARABLE_PREFIX =
            "com.heytap.health.device.tab.itemview.wearable.";

    private final List<DexKitBridge> bridges = new ArrayList<>();
    private final Map<String, ClassData> classCache = new HashMap<>();
    private List<String> wearableClasses;

    DexKitHostLookup(List<String> apkPaths) {
        for (String path : apkPaths) {
            if (path != null && !path.isBlank()) bridges.add(DexKitBridge.create(path));
        }
        if (bridges.isEmpty()) throw new IllegalArgumentException("no host apk");
    }

    @Override public boolean hasClass(String name) {
        return classData(name) != null;
    }

    @Override public boolean hasMethod(String owner, String name, String descriptor) {
        ClassData type = classData(owner);
        if (type == null) return false;
        for (MethodData method : type.getMethods()) {
            if (matchesMethod(method, name, descriptor)) return true;
        }
        return false;
    }

    @Override public boolean hasField(String owner, String name, String type) {
        ClassData holder = classData(owner);
        if (holder == null) return false;
        for (FieldData field : holder.getFields()) {
            if (matchesField(field, name, type)) return true;
        }
        return false;
    }

    @Override public boolean hasLiteral(String literal) {
        return false;
    }

    @Override public HostDexIndex.HostClass hostClass(String name) {
        ClassData data = classData(name);
        if (data == null) return null;
        return hostClass(name, data.getMethods(), data.getFields());
    }

    static HostDexIndex.HostClass hostClass(String name, List<MethodData> methods,
            List<FieldData> fields) {
        HostDexIndex.HostClass result = new HostDexIndex.HostClass(name);
        for (MethodData method : methods) {
            result.methods.add(new HostDexIndex.MethodSig(
                    method.getMethodName(), method.getMethodSign()));
        }
        for (FieldData field : fields) {
            result.fields.put(field.getFieldName(), field.getTypeSign());
        }
        return result;
    }

    static boolean matchesMethod(MethodData method, String name, String descriptor) {
        return name.equals(method.getMethodName())
                && descriptor.equals(method.getMethodSign());
    }

    static boolean matchesField(FieldData field, String name, String type) {
        return name.equals(field.getFieldName())
                && type.equals(field.getTypeSign());
    }

    @Override public List<String> wearableClasses() {
        if (wearableClasses != null) return wearableClasses;
        Set<String> names = new LinkedHashSet<>();
        for (DexKitBridge bridge : bridges) {
            ClassMatcher matcher = ClassMatcher.create().className(
                    WEARABLE_PREFIX, StringMatchType.StartsWith, false);
            for (ClassData type : bridge.findClass(FindClass.create().matcher(matcher))) {
                String name = type.getName();
                if (name.startsWith(WEARABLE_PREFIX) && name.indexOf('$') < 0) names.add(name);
            }
        }
        wearableClasses = List.copyOf(names);
        return wearableClasses;
    }

    @Override public int dexCount() {
        int count = 0;
        for (DexKitBridge bridge : bridges) count += bridge.getDexNum();
        return count;
    }

    @Override public int classCount() {
        return -1;
    }

    @Override public int methodCount() {
        return -1;
    }

    @Override public int literalCount() {
        return -1;
    }

    private ClassData classData(String name) {
        if (classCache.containsKey(name)) return classCache.get(name);
        ClassData found = null;
        for (DexKitBridge bridge : bridges) {
            ClassData candidate = bridge.getClassData(name);
            if (candidate != null) {
                found = candidate;
                break;
            }
        }
        classCache.put(name, found);
        return found;
    }

    @Override public void close() {
        for (DexKitBridge bridge : bridges) {
            try {
                bridge.close();
            } catch (Throwable ignored) {
                // Each bridge owns independent native state; finish closing the rest.
            }
        }
        bridges.clear();
        classCache.clear();
        wearableClasses = null;
    }
}
