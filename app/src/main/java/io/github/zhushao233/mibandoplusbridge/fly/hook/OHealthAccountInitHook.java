// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.HookRuntime;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XC_MethodHook;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XposedBridge;
import java.lang.reflect.Method;

/**
 * OPPO Health initializes the account SDK from a ContentProvider, before its Application is
 * attached. The SDK keeps the passed Context, replaces it with {@code getApplicationContext()}
 * and then calls the inner manager with that result. On a cold start the wrapper is not attached
 * yet, the result is null, and the inner init throws. The SDK leaves its initializing flag set,
 * so every later account query reports "not init" for the rest of the process.
 *
 * <p>In 6.11.x the first init runs inside {@code BaseApplication.attachBaseContext}. The
 * framework assigns {@code LoadedApk.mApplication} only after attach returns, so
 * {@code getApplicationContext()} is still null even though the wrapper is attached. This hook
 * runs the SDK init again from {@code Application.onCreate} with the same config. It never skips
 * the original init, creates an account, logs in or writes preferences.
 */
public final class OHealthAccountInitHook {
    private static final String MANAGER = "com.oplus.accountsdk.base.account.AcAccountManager";
    private static final String[] WRAPPER_CANDIDATES = {"bh.e", "re.e"};
    private static volatile boolean installed;
    private static volatile boolean ready;
    private static volatile boolean replayPending;
    private static volatile Object pendingConfig;
    private static volatile Method pendingMethod;
    private static volatile ClassLoader managerLoader;

    private OHealthAccountInitHook() {}

    public static synchronized void install(ClassLoader loader) {
        if (installed || loader == null) return;
        managerLoader = loader;
        try {
            Class<?> manager = Class.forName(MANAGER, false, loader);
            XposedBridge.hookAllMethods(manager, "init", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length != 2 || !(param.args[0] instanceof Context passed)
                            || param.args[1] == null) return;
                    boolean attached = applicationContext(passed) != null;
                    Context application = attached ? null : application();
                    if (shouldReplaceContext(attached, application != null)) {
                        param.args[0] = application;
                        HookRuntime.log("OHEALTH_ACCOUNT_INIT_CONTEXT");
                        if (param.method instanceof Method method && method.getParameterCount() == 2) {
                            pendingMethod = method;
                            pendingConfig = param.args[1];
                        }
                    } else if (!attached) {
                        replayPending = true;
                        pendingConfig = param.args[1];
                        if (param.method instanceof Method method && method.getParameterCount() == 2) {
                            pendingMethod = method;
                        }
                        HookRuntime.log("OHEALTH_ACCOUNT_INIT_DEFERRED type="
                                + passed.getClass().getSimpleName()
                                + " current=" + (application != null ? "present" : "missing"));
                    }
                }

                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args.length != 2 || !(param.args[0] instanceof Context passed)) return;
                    if (param.hasThrowable()) {
                        Throwable failure = param.getThrowable();
                        HookRuntime.log("OHEALTH_ACCOUNT_INIT_FAILED "
                                + failure.getClass().getSimpleName()
                                + " " + String.valueOf(failure.getMessage()));
                        replayPending = true;
                        pendingConfig = param.args[1];
                        if (param.method instanceof Method method && method.getParameterCount() == 2) {
                            pendingMethod = method;
                        }
                        return;
                    }
                    if (initSucceeded(param.hasThrowable(), applicationContext(passed) != null)
                            && initVerified(loader)) {
                        ready = true;
                        replayPending = false;
                        HookRuntime.log("OHEALTH_ACCOUNT_INIT_READY");
                    } else {
                        replayPending = true;
                        pendingConfig = param.args[1];
                        if (param.method instanceof Method method && method.getParameterCount() == 2) {
                            pendingMethod = method;
                        }
                    }
                }
            });
            installed = true;
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_HOOKED");
        } catch (Throwable failure) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_HOOK_SKIPPED "
                    + failure.getClass().getSimpleName());
        }
    }

    /** True once init ran with a usable application context. */
    static boolean ready() {
        return ready;
    }

    /**
     * Re-run the SDK init once the Application is attached. {@code hostConfig} keeps the last
     * config passed by OHealth, so the replay uses the same app id and brand and cannot change
     * the account. The restore schedule bounds how often this runs.
     */
    static void replay(Context application) {
        if (!installed) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_SKIPPED reason=not-installed");
            return;
        }
        if (ready) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_SKIPPED reason=ready");
            return;
        }
        if (!replayPending) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_SKIPPED reason=no-pending-init");
            return;
        }
        Context context = applicationContext(application);
        ClassLoader loader = managerLoader;
        if (context == null || loader == null) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_SKIPPED reason="
                    + (context == null ? "no-context" : "no-loader"));
            return;
        }
        try {
            Object config = pendingConfig;
            Method init = pendingMethod;
            if (init == null) {
                Class<?> manager = Class.forName(MANAGER, false, loader);
                init = initMethod(manager);
            }
            if (config == null || init == null) {
                HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_SKIPPED reason="
                        + (config == null ? "no-config" : "no-method"));
                return;
            }
            init.setAccessible(true);
            init.invoke(null, context, config);
            if (!initVerified(loader)) {
                replayPending = true;
                pendingConfig = config;
                pendingMethod = init;
                ready = false;
                HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED reason=unverified");
                return;
            }
            markInitialized(loader, true);
            ready = true;
            replayPending = false;
            pendingConfig = null;
            pendingMethod = null;
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY");
        } catch (Throwable failure) {
            Throwable cause = failure.getCause() == null ? failure : failure.getCause();
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_REPLAY_FAILED "
                    + cause.getClass().getSimpleName() + " "
                    + String.valueOf(cause.getMessage()));
        }
    }

    /**
     * OHealth's own init wrapper sets these flags after a verified init. The wrapper class is a
     * renamed host detail ({@code bh.e} in 6.11.x, {@code re.e} in 6.13.x), so never touch it on
     * older hosts or before AcAccountManager has produced its manager and host config.
     */
    static boolean markInitialized(ClassLoader loader, boolean initVerified) {
        Wrapper wrapper = wrapper(loader);
        if (wrapper == null) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_SKIPPED reason=wrapper-missing");
            return false;
        }
        boolean modernHost = hasClass(loader,
                "com.heytap.health.account.impl.IAccountServiceImpl");
        if (!modernHost) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_SKIPPED reason=legacy-host");
            return false;
        }
        try {
            return mark(wrapper, initVerified);
        } catch (Throwable failure) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED "
                    + failure.getClass().getSimpleName());
            return false;
        }
    }

    static boolean markWrapper(Class<?> type, boolean initVerified) {
        if (type == null) return false;
        return mark(wrapper(type, type.getName()), initVerified);
    }

    private static boolean mark(Wrapper wrapper, boolean initVerified) {
        if (wrapper == null) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_SKIPPED reason=wrapper-missing");
            return false;
        }
        try {
            if (!markEligible(initVerified, true, true)) {
                HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED reason="
                        + (initVerified ? "wrapper-flags" : "unverified"));
                return false;
            }
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_BEGIN wrapper=" + wrapper.name());
            wrapper.initializing().set(false);
            wrapper.initialized().set(true);
            if (wrapper.initializing().get() || !wrapper.initialized().get()) {
                HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED reason=verify");
                return false;
            }
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARKED wrapper=" + wrapper.name());
            return true;
        } catch (Throwable failure) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED "
                    + failure.getClass().getSimpleName());
            return false;
        }
    }

    static boolean markEligible(boolean initVerified, boolean wrapperPresent,
            boolean wrapperFlagsPresent) {
        return initVerified && wrapperPresent && wrapperFlagsPresent;
    }

    static boolean wrapperShape(boolean atomicFlags, boolean singleton) {
        return atomicFlags && singleton;
    }

    private static Wrapper wrapper(ClassLoader loader) {
        for (String name : WRAPPER_CANDIDATES) {
            try {
                Class<?> type = Class.forName(name, false, loader);
                Wrapper wrapper = wrapper(type, name);
                if (wrapper != null) return wrapper;
            } catch (Throwable missing) { }
        }
        return null;
    }

    private static Wrapper wrapper(Class<?> type, String name) {
        try {
            Object running = staticField(type, "a");
            Object done = staticField(type, "b");
            boolean atomicFlags =
                    running instanceof java.util.concurrent.atomic.AtomicBoolean
                            && done instanceof java.util.concurrent.atomic.AtomicBoolean;
            if (!wrapperShape(atomicFlags, singleton(type))) return null;
            return new Wrapper(name,
                    (java.util.concurrent.atomic.AtomicBoolean) running,
                    (java.util.concurrent.atomic.AtomicBoolean) done);
        } catch (Throwable missing) {
            return null;
        }
    }

    private static boolean singleton(Class<?> type) {
        try {
            java.lang.reflect.Field field = type.getDeclaredField("INSTANCE");
            field.setAccessible(true);
            return java.lang.reflect.Modifier.isStatic(field.getModifiers())
                    && field.getType() == type && field.get(null) != null;
        } catch (Throwable missing) {
            return false;
        }
    }

    private static Object staticField(Class<?> type, String name) throws IllegalAccessException {
        try {
            java.lang.reflect.Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return java.lang.reflect.Modifier.isStatic(field.getModifiers()) ? field.get(null) : null;
        } catch (NoSuchFieldException missing) {
            return null;
        }
    }

    private static boolean initVerified(ClassLoader loader) {
        try {
            Class<?> manager = Class.forName(MANAGER, false, loader);
            java.lang.reflect.Field accountManager =
                    manager.getDeclaredField("accountManager");
            accountManager.setAccessible(true);
            java.lang.reflect.Field hostConfig = manager.getDeclaredField("hostConfig");
            hostConfig.setAccessible(true);
            return accountManager.get(null) != null && hostConfig.get(null) != null;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    private static boolean hasClass(ClassLoader loader, String name) {
        try {
            Class.forName(name, false, loader);
            return true;
        } catch (Throwable missing) {
            return false;
        }
    }

    private static Method initMethod(Class<?> manager) {
        for (Method method : manager.getDeclaredMethods()) {
            if (method.getName().equals("init") && method.getParameterCount() == 2) {
                return method;
            }
        }
        return null;
    }

    private record Wrapper(String name, java.util.concurrent.atomic.AtomicBoolean initializing,
            java.util.concurrent.atomic.AtomicBoolean initialized) {}

    static boolean shouldReplaceContext(boolean passedAttached, boolean applicationAvailable) {
        return !passedAttached && applicationAvailable;
    }

    /** A failed init must not be remembered as ready, even when its context was usable. */
    static boolean initSucceeded(boolean hasThrowable, boolean contextUsable) {
        return !hasThrowable && contextUsable;
    }

    /** A wrapper whose base is not attached throws instead of returning null on some builds. */
    private static Context applicationContext(Context base) {
        if (base == null) return null;
        try {
            return base.getApplicationContext();
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static Context application() {
        try {
            Class<?> thread = Class.forName("android.app.ActivityThread");
            Object current = thread.getMethod("currentApplication").invoke(null);
            if (current instanceof Context ready) {
                return applicationContext(ready);
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { }
        return null;
    }

}
