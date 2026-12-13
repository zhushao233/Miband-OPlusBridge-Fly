// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import java.lang.reflect.Method;

/**
 * Read-only account view for OPPO Health 6.11.x. The wallet helper returns the same internal
 * account object Health uses; nothing here initializes a login or rewrites a preference.
 */
final class OHealthAccountBridge {
    private static final String WALLET = "com.heytap.health.wallet.utils.j";
    private static final String INTERNAL = "com.heytap.health.account.impl.InternalImpl";
    private static final String ACCOUNT = "com.heytap.health.account.impl.manager.o";
    private static final String PREFS = "com.heytap.health.base.sp.k0";
    private static final String AC_UTILS = "com.badlogic.gdx.scenes.scene2d.ui.o";

    private final Method walletInternal;
    private final Method getAccount;
    private final Method ssoid;
    private final Method acState;
    private final Method prefsDefault;
    private final Method prefsString;
    private final Method prefsBoolean;
    private final String unavailable;
    private volatile String lastReason = "no-read";

    private OHealthAccountBridge(Method walletInternal, Method getAccount, Method ssoid,
            Method acState, Method prefsDefault, Method prefsString, Method prefsBoolean,
            String unavailable) {
        this.walletInternal = walletInternal;
        this.getAccount = getAccount;
        this.ssoid = ssoid;
        this.acState = acState;
        this.prefsDefault = prefsDefault;
        this.prefsString = prefsString;
        this.prefsBoolean = prefsBoolean;
        this.unavailable = unavailable;
    }

    static OHealthAccountBridge resolve(ClassLoader loader) {
        Method wallet = null;
        Method account = null;
        Method ssoid = null;
        Method acState = null;
        Method prefs = null;
        Method prefsString = null;
        Method prefsBoolean = null;
        String unavailable = null;
        try {
            Class<?> walletClass = Class.forName(WALLET, false, loader);
            wallet = walletClass.getMethod("b");
            Class<?> internalClass = Class.forName(INTERNAL, false, loader);
            account = internalClass.getMethod("getAccount");
            Class<?> accountClass = Class.forName(ACCOUNT, false, loader);
            ssoid = accountClass.getMethod("getSsoid");
            Class<?> prefsClass = Class.forName(PREFS, false, loader);
            prefs = prefsClass.getMethod("j");
            prefsString = prefsClass.getMethod("q", String.class);
            prefsBoolean = prefsClass.getMethod("f", String.class, boolean.class);
        } catch (ReflectiveOperationException | LinkageError missing) {
            unavailable = missing.getClass().getSimpleName() + ":" + missing.getMessage();
        }
        try {
            acState = Class.forName(AC_UTILS, false, loader).getMethod("w", Context.class);
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        return new OHealthAccountBridge(wallet, account, ssoid, acState, prefs, prefsString,
                prefsBoolean, unavailable);
    }

    boolean modern() {
        return unavailable == null && walletInternal != null && getAccount != null
                && ssoid != null && prefsDefault != null;
    }

    String unavailableReason() {
        return unavailable == null ? (modern() ? "ready" : "partial") : unavailable;
    }

    /** The same SSO Health uses, without calling cacheAccountInfo or reLogin. */
    String readSsoid() {
        if (!modern()) {
            lastReason = "class-missing";
            return null;
        }
        try {
            Object account = accountManager();
            if (account == null) return null;
            Object value = ssoid.invoke(account);
            if (value instanceof String text && !text.isBlank()) {
                lastReason = "account-object";
                return text;
            }
            lastReason = "empty-account";
            return null;
        } catch (Throwable failure) {
            lastReason = "account-read-" + failure.getClass().getSimpleName();
            return null;
        }
    }

    /** The live OHealth account manager object, used only to replay its own token fetch. */
    Object accountManager() {
        if (!modern()) {
            lastReason = "class-missing";
            return null;
        }
        try {
            Object internal = walletInternal.invoke(null);
            if (internal == null) {
                lastReason = "no-internal";
                return null;
            }
            Object account = accountGetter(internal).invoke(internal);
            if (account == null) {
                lastReason = "no-account";
                return null;
            }
            return account;
        } catch (Throwable failure) {
            lastReason = "account-read-" + failure.getClass().getSimpleName();
            return null;
        }
    }

    String readStoredSsoid() {
        if (prefsDefault == null || prefsString == null) return null;
        try {
            Object value = prefsString.invoke(prefsDefault.invoke(null), "user_ssoid");
            return value instanceof String text ? text : null;
        } catch (Throwable failure) {
            return null;
        }
    }

    boolean storedLogin() {
        if (prefsDefault == null || prefsBoolean == null) return false;
        try {
            Object value = prefsBoolean.invoke(prefsDefault.invoke(null), "login_status", false);
            return Boolean.TRUE.equals(value);
        } catch (Throwable failure) {
            return false;
        }
    }

    boolean touristMode() {
        if (prefsDefault == null || prefsBoolean == null) return false;
        try {
            Object value = prefsBoolean.invoke(prefsDefault.invoke(null), "tourist_mode", false);
            return Boolean.TRUE.equals(value);
        } catch (Throwable failure) {
            return false;
        }
    }

    String readStoredToken() {
        if (prefsDefault == null || prefsString == null) return null;
        try {
            Object value = prefsString.invoke(prefsDefault.invoke(null), "account_token");
            return value instanceof String text && !text.isBlank() ? text : null;
        } catch (Throwable failure) {
            return null;
        }
    }

    /**
     * AcOpenInnerAccountClient.innerIsLogin() calls AcLocalCacheInstance.a(Context) when the
     * cached state is "logout", and that path deletes the auth and hash files. Read the same
     * cached state directly instead; this method has no side effects.
     */
    int readAcState(Context context) {
        if (!modern() || acState == null || context == null) return -1;
        try {
            Object value = acState.invoke(null, context);
            return value instanceof Integer state ? state : -1;
        } catch (Throwable failure) {
            return -1;
        }
    }

    static boolean acLogin(int state) {
        return state == 1;
    }

    String lastReason() {
        return lastReason;
    }

    private Method accountGetter(Object internal) throws NoSuchMethodException {
        if (getAccount.getDeclaringClass().isInstance(internal)) return getAccount;
        return internal.getClass().getMethod("getAccount");
    }
}
