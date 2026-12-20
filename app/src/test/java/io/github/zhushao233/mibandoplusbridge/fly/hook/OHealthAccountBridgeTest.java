// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import java.lang.reflect.Method;
import org.junit.Test;
import static org.junit.Assert.assertSame;

public final class OHealthAccountBridgeTest {
    @Test public void renamedAccountStateMethodIsUsedWhenLegacyClassIsEmpty() {
        Method method = OHealthAccountBridge.acStateMethod(FakeAcUtils.class, "p");

        assertSame(FakeAcUtils.class, method.getDeclaringClass());
        assertSame(int.class, method.getReturnType());
    }

    @Test public void legacyAccountStateClassWithoutMethodIsIgnored() {
        org.junit.Assert.assertNull(OHealthAccountBridge.acStateMethod(EmptyLegacy.class, "w"));
    }

    public static final class EmptyLegacy {}

    public static final class FakeAcUtils {
        public static int p(Context context) {
            return 0;
        }
    }
}
