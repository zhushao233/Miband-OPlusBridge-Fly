// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import android.os.SystemClock;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Read-only view of the account SDK bundled with OPPO Health. The wrapper's getToken only returns
 * the cached account entity/authToken; it does not start a login or write account preferences.
 * The token is only accepted when the same account entity reports the current SSO.
 */
final class OHealthLegacyToken {
    private static final String CLASS = "com.heytap.usercenter.accountsdk.AccountAgentWrapper";
    private static final String ACCOUNT = "";
    private static final long CACHE_MS = 30_000L;

    private final Constructor<?> constructor;
    private final Method isLogin;
    private final Method getAccountEntity;
    private final String unavailable;

    private Object agent;
    private Context appContext;
    private long checkedAt;
    private boolean cachedLogin;
    private String cachedToken;
    private String cachedAccount;
    private boolean cached;

    private OHealthLegacyToken(Constructor<?> constructor, Method isLogin, Method getAccountEntity,
            String unavailable) {
        this.constructor = constructor;
        this.isLogin = isLogin;
        this.getAccountEntity = getAccountEntity;
        this.unavailable = unavailable;
    }

    static OHealthLegacyToken resolve(ClassLoader loader) {
        try {
            Class<?> type = Class.forName(CLASS, false, loader);
            return new OHealthLegacyToken(type.getConstructor(),
                    type.getMethod("isLogin", Context.class, String.class),
                    type.getMethod("getAccountEntity", Context.class, String.class), null);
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
            int acState, boolean agentLogin, boolean accountMatches) {
        return storedLogin && usableSsoid && !tourist && acState != 2 && agentLogin
                && accountMatches;
    }

    static boolean sameAccount(String expected, String actual) {
        return expected != null && actual != null
                && !expected.isBlank() && expected.equals(actual);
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

    /**
     * Reads login state, account SSO and token from one account entity snapshot. The token is
     * discarded when the entity belongs to another account.
     */
    synchronized Snapshot snapshot(Context context, String expectedAccount) {
        if (!usableAccount(expectedAccount)) {
            invalidateLocked();
            return null;
        }
        refresh(context, expectedAccount);
        if (!cached || !sameAccount(expectedAccount, cachedAccount)) {
            invalidateLocked();
            return null;
        }
        return new Snapshot(cachedLogin, cachedAccount, cachedToken);
    }

    synchronized void invalidate() {
        invalidateLocked();
    }

    private void refresh(Context context, String expectedAccount) {
        if (unavailable != null) return;
        long now = SystemClock.elapsedRealtime();
        if (cached && now - checkedAt < CACHE_MS
                && sameAccount(expectedAccount, cachedAccount)) {
            return;
        }
        try {
            Context app = context == null ? null : context.getApplicationContext();
            appContext = app == null ? context : app;
            if (agent == null) agent = constructor.newInstance();
            Object entity = getAccountEntity.invoke(agent, appContext, ACCOUNT);
            String account = stringField(entity, "ssoid");
            cachedLogin = Boolean.TRUE.equals(isLogin.invoke(agent, appContext, ACCOUNT));
            cachedToken = stringField(entity, "authToken");
            if (!sameAccount(expectedAccount, account)) {
                invalidateLocked();
                return;
            }
            cachedAccount = account;
            checkedAt = now;
            cached = true;
        } catch (Throwable failure) {
            invalidateLocked();
        }
    }

    private static String stringField(Object target, String name) {
        if (target == null) return null;
        try {
            Field field = target.getClass().getField(name);
            Object value = field.get(target);
            return value instanceof String text && !text.isBlank() ? text : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean usableAccount(String account) {
        return account != null && !account.isBlank() && account.length() <= 512;
    }

    private void invalidateLocked() {
        agent = null;
        appContext = null;
        checkedAt = 0;
        cachedLogin = false;
        cachedToken = null;
        cachedAccount = null;
        cached = false;
    }

    static final class Snapshot {
        private final boolean login;
        private final String account;
        private final String token;

        Snapshot(boolean login, String account, String token) {
            this.login = login;
            this.account = account;
            this.token = token;
        }

        boolean login() {
            return login;
        }

        String token() {
            return token;
        }

        boolean matches(String expectedAccount) {
            return sameAccount(expectedAccount, account);
        }
    }
}
