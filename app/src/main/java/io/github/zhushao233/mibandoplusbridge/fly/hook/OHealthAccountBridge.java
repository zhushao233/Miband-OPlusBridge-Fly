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
    private static final String[][] DIRECT_ACCOUNT_CANDIDATES = {
            {"u0.b", "p"}, {"qg.a", "h"}};
    private static final String INTERNAL = "com.heytap.health.account.impl.InternalImpl";
    private static final String ACCOUNT = "com.heytap.health.account.impl.manager.o";
    private static final String PREFS = "com.heytap.health.base.sp.k0";
    private static final String AC_UTILS = "com.badlogic.gdx.scenes.scene2d.ui.o";
    private static final String AC_UTILS_6132 = "i71.a";
    private static final String TOURIST_STATUS_611 = "sk.q";
    private static final String TOURIST_STATUS_613 = "ki.q";
    private static final String TOURIST_STATUS_6133 = "di.q";

    private final Method accountEntry;
    private final boolean entryReturnsAccount;
    private final Method getAccount;
    private final Method ssoid;
    private final Method acState;
    private final Method touristStatus;
    private final Method touristSetter;
    private final Method prefsDefault;
    private final Method prefsString;
    private final Method prefsBoolean;
    private final String unavailable;
    private volatile String lastReason = "no-read";

    private OHealthAccountBridge(Method accountEntry, boolean entryReturnsAccount,
            Method getAccount, Method ssoid, Method acState, Method touristStatus,
            Method touristSetter,
            Method prefsDefault, Method prefsString, Method prefsBoolean, String unavailable) {
        this.accountEntry = accountEntry;
        this.entryReturnsAccount = entryReturnsAccount;
        this.getAccount = getAccount;
        this.ssoid = ssoid;
        this.acState = acState;
        this.touristStatus = touristStatus;
        this.touristSetter = touristSetter;
        this.prefsDefault = prefsDefault;
        this.prefsString = prefsString;
        this.prefsBoolean = prefsBoolean;
        this.unavailable = unavailable;
    }

    static OHealthAccountBridge resolve(ClassLoader loader) {
        Method wallet = null;
        Method direct = null;
        boolean directReturnsAccount = false;
        Method account = null;
        Method ssoid = null;
        Method acState = null;
        Method touristStatus = null;
        Method touristSetter = null;
        Method prefs = null;
        Method prefsString = null;
        Method prefsBoolean = null;
        String unavailable = null;
        try {
            Class<?> accountClass = Class.forName(ACCOUNT, false, loader);
            ssoid = accountClass.getMethod("getSsoid");
            Class<?> prefsClass = Class.forName(PREFS, false, loader);
            prefs = prefsClass.getMethod("j");
            prefsString = prefsClass.getMethod("q", String.class);
            prefsBoolean = prefsClass.getMethod("f", String.class, boolean.class);
            try {
                Class<?> walletClass = Class.forName(WALLET, false, loader);
                wallet = walletClass.getMethod("b");
                Class<?> internalClass = Class.forName(INTERNAL, false, loader);
                account = internalClass.getMethod("getAccount");
            } catch (ReflectiveOperationException | LinkageError oldEntryMissing) {
                direct = directAccountMethod(loader, accountClass);
                if (direct == null) {
                    throw new NoSuchMethodException("direct account entry");
                }
                directReturnsAccount = true;
            }
        } catch (ReflectiveOperationException | LinkageError missing) {
            unavailable = missing.getClass().getSimpleName() + ":" + missing.getMessage();
        }
        acState = resolveAcState(loader);
        for (String name : touristStatusClassNames()) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                if (touristStatus == null) touristStatus = touristStatusMethod(type);
                if (touristSetter == null) touristSetter = touristSetterMethod(type);
                if (touristStatus != null && touristSetter != null) break;
            } catch (ReflectiveOperationException | LinkageError ignored) { }
        }
        return new OHealthAccountBridge(direct != null ? direct : wallet,
                directReturnsAccount, account, ssoid, acState, touristStatus, touristSetter, prefs,
                prefsString, prefsBoolean, unavailable);
    }

    boolean modern() {
        return unavailable == null && accountEntry != null
                && (entryReturnsAccount || getAccount != null)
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
                lastReason = entryReturnsAccount ? "direct-account" : "account-object";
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
            Object entry = accountEntry.invoke(null);
            if (entry == null) {
                lastReason = entryReturnsAccount ? "no-account" : "no-internal";
                return null;
            }
            if (entryReturnsAccount) return entry;
            Object account = accountGetter(entry).invoke(entry);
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
        if (touristStatus != null) {
            try {
                return Boolean.TRUE.equals(touristStatus.invoke(null));
            } catch (Throwable ignored) { }
        }
        if (prefsDefault == null || prefsBoolean == null) return false;
        try {
            Object value = prefsBoolean.invoke(prefsDefault.invoke(null), "tourist_mode", false);
            return Boolean.TRUE.equals(value);
        } catch (Throwable failure) {
            return false;
        }
    }

    /** Clear a stale tourist flag left by a host downgrade, using Health's own setter. */
    boolean clearTouristMode() {
        if (touristSetter == null) return false;
        try {
            touristSetter.invoke(null, false);
            return true;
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

    static Method resolveAcState(ClassLoader loader) {
        for (String[] candidate : new String[][]{{AC_UTILS, "w"}, {AC_UTILS_6132, "p"}}) {
            try {
                Method method = acStateMethod(
                        Class.forName(candidate[0], false, loader), candidate[1]);
                if (method != null) return method;
            } catch (ReflectiveOperationException | LinkageError ignored) { }
        }
        return null;
    }

    static String[] touristStatusClassNames() {
        return new String[]{TOURIST_STATUS_6133, TOURIST_STATUS_613, TOURIST_STATUS_611};
    }

    static Method directAccountMethod(ClassLoader loader, Class<?> accountClass) {
        for (String[] candidate : DIRECT_ACCOUNT_CANDIDATES) {
            try {
                Class<?> directClass = Class.forName(candidate[0], false, loader);
                Method method = accountEntryMethod(directClass, candidate[1], accountClass);
                if (method != null) return method;
            } catch (ReflectiveOperationException | LinkageError ignored) { }
        }
        return null;
    }

    static Method accountEntryMethod(Class<?> directClass, String name, Class<?> accountClass) {
        try {
            Method method = directClass.getMethod(name);
            return method.getReturnType().isAssignableFrom(accountClass) ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    static Method acStateMethod(Class<?> type, String name) {
        try {
            Method method = type.getMethod(name, Context.class);
            return method.getReturnType() == int.class ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    static Method touristStatusMethod(Class<?> type) {
        try {
            Method method = type.getMethod("b");
            return method.getReturnType() == boolean.class ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    static Method touristSetterMethod(Class<?> type) {
        try {
            Method method = type.getMethod("m", boolean.class);
            return method.getReturnType() == void.class ? method : null;
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    String lastReason() {
        return lastReason;
    }

    private Method accountGetter(Object internal) throws NoSuchMethodException {
        if (getAccount.getDeclaringClass().isInstance(internal)) return getAccount;
        return internal.getClass().getMethod("getAccount");
    }
}
