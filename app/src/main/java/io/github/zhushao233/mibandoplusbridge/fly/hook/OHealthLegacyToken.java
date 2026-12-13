// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Read-only view of the account SDK bundled with OPPO Health. The wrapper's getToken only returns
 * the cached IpcAccountEntity.authToken; it does not start a login or write account preferences.
 */
final class OHealthLegacyToken {
    private static final String CLASS = "com.heytap.usercenter.accountsdk.AccountAgentWrapper";
    private static final String ACCOUNT = "";
    private static final long CACHE_MS = 30_000L;

    private final Constructor<?> constructor;
    private final Method isLogin;
    private final Method getToken;
    private final String unavailable;

    private Object agent;
    private Context appContext;
    private long checkedAt;
    private boolean cachedLogin;
    private String cachedToken;
    private boolean cached;

    private OHealthLegacyToken(Constructor<?> constructor, Method isLogin, Method getToken,
            String unavailable) {
        this.constructor = constructor;
        this.isLogin = isLogin;
        this.getToken = getToken;
        this.unavailable = unavailable;
    }

    static OHealthLegacyToken resolve(ClassLoader loader) {
        try {
            Class<?> type = Class.forName(CLASS, false, loader);
            return new OHealthLegacyToken(type.getConstructor(),
                    type.getMethod("isLogin", Context.class, String.class),
                    type.getMethod("getToken", Context.class, String.class), null);
        } catch (Throwable missing) {
            return new OHealthLegacyToken(null, null, null,
                    missing.getClass().getSimpleName());
        }
    }

    boolean available() {
        return unavailable == null;
    }

    String unavailableReason() {
        return unavailable == null ? "ready" : unavailable;
    }

    /** Pure gate for the legacy token fallback. */
    static boolean eligible(boolean storedLogin, boolean usableSsoid, boolean tourist,
            int acState, boolean agentLogin) {
        return storedLogin && usableSsoid && !tourist && acState != 2 && agentLogin;
    }

    /**
     * Keeps the original result first, then the stored token, and only then the legacy token.
     * A blank or absent legacy token never replaces an existing result.
     */
    static String choose(String original, String stored, String legacy, boolean eligible) {
        if (original != null && !original.isBlank()) return original;
        if (stored != null && !stored.isBlank()) return stored;
        if (eligible && legacy != null && !legacy.isBlank()) return legacy;
        return original;
    }

    synchronized boolean isLogin(Context context) {
        refresh(context);
        return cached && cachedLogin;
    }

    synchronized String token(Context context) {
        refresh(context);
        return cached ? cachedToken : null;
    }

    private void refresh(Context context) {
        if (unavailable != null) return;
        long now = SystemClock.elapsedRealtime();
        if (cached && now - checkedAt < CACHE_MS) return;
        try {
            Context app = context == null ? null : context.getApplicationContext();
            appContext = app == null ? context : app;
            if (agent == null) agent = constructor.newInstance();
            cachedLogin = Boolean.TRUE.equals(isLogin.invoke(agent, appContext, ACCOUNT));
            Object value = getToken.invoke(agent, appContext, ACCOUNT);
            cachedToken = value instanceof String text && !text.isBlank() ? text : null;
            checkedAt = now;
            cached = true;
        } catch (Throwable failure) {
            cached = false;
            cachedLogin = false;
            cachedToken = null;
        }
    }
}
