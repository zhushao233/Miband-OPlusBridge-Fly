// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import java.lang.reflect.Constructor;
import java.util.List;
import org.junit.Test;
import org.luckypray.dexkit.result.FieldData;
import org.luckypray.dexkit.result.MethodData;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class DexKitHostLookupTest {
    @Test public void methodLookupUsesShortJvmDescriptor() throws Exception {
        MethodData method = method("Lcom/example/Owner;->getAccount()Lcom/example/Account;");

        assertTrue(DexKitHostLookup.matchesMethod(
                method, "getAccount", "()Lcom/example/Account;"));
        assertFalse(DexKitHostLookup.matchesMethod(
                method, "getAccount", method.getDescriptor()));

        HostDexIndex.HostClass type = DexKitHostLookup.hostClass(
                "com.example.Owner", List.of(method), List.of());
        assertEquals(1, type.methods.size());
        assertEquals("getAccount", type.methods.get(0).name());
        assertEquals("()Lcom/example/Account;", type.methods.get(0).descriptor());
    }

    @Test public void fieldLookupUsesTypeDescriptor() throws Exception {
        FieldData field = field("Lcom/example/Owner;->manager:Lcom/example/Manager;");

        assertTrue(DexKitHostLookup.matchesField(
                field, "manager", "Lcom/example/Manager;"));
        assertFalse(DexKitHostLookup.matchesField(
                field, "manager", field.getDescriptor()));

        HostDexIndex.HostClass type = DexKitHostLookup.hostClass(
                "com.example.Owner", List.of(), List.of(field));
        assertEquals("Lcom/example/Manager;", type.fields.get("manager"));
    }

    private static MethodData method(String descriptor) throws Exception {
        Object bridge = bridgeStub();
        Class<?> markerType = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker");
        for (Constructor<?> constructor : MethodData.class.getConstructors()) {
            Class<?>[] types = constructor.getParameterTypes();
            if (types.length != 10 || types[6] != String.class || types[9] != markerType) continue;
            return (MethodData) constructor.newInstance(
                    bridge, 0, 0, 0, 0, 0, descriptor, 0, List.of(), null);
        }
        throw new AssertionError("MethodData constructor");
    }

    private static FieldData field(String descriptor) throws Exception {
        Object bridge = bridgeStub();
        Class<?> markerType = Class.forName("kotlin.jvm.internal.DefaultConstructorMarker");
        for (Constructor<?> constructor : FieldData.class.getConstructors()) {
            Class<?>[] types = constructor.getParameterTypes();
            if (types.length != 9 || types[6] != String.class || types[8] != markerType) continue;
            return (FieldData) constructor.newInstance(
                    bridge, 0, 0, 0, 0, 0, descriptor, 0, null);
        }
        throw new AssertionError("FieldData constructor");
    }

    /** BaseData rejects a null bridge even though these metadata getters never touch native state. */
    private static Object bridgeStub() throws Exception {
        Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
        java.lang.reflect.Field field = unsafeType.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        Object unsafe = field.get(null);
        Class<?> bridgeType = Class.forName("org.luckypray.dexkit.DexKitBridge");
        return unsafeType.getMethod("allocateInstance", Class.class).invoke(unsafe, bridgeType);
    }
}
