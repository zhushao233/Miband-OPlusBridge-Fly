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
                    if (initSucceeded(param.hasThrowable(), applicationContext(passed) != null)) {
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
            markInitialized(loader);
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
     * OHealth's own init wrapper sets its initialization flag after the SDK init. When the first
     * attach-time attempt fails it leaves the "initializing" flag set forever, so later retries
     * return early and the account API keeps answering "not init". The replay above initializes
     * the SDK with a real Application context, so finishing those two flags is equivalent to the
     * wrapper's success path and does not touch any account data.
     */
    private static void markInitialized(ClassLoader loader) {
        try {
            Class<?> wrapper = Class.forName("bh.e", false, loader);
            java.lang.reflect.Field initializing = wrapper.getDeclaredField("a");
            initializing.setAccessible(true);
            Object running = initializing.get(null);
            if (running instanceof java.util.concurrent.atomic.AtomicBoolean flag) {
                flag.set(false);
            }
            java.lang.reflect.Field initialized = wrapper.getDeclaredField("b");
            initialized.setAccessible(true);
            Object done = initialized.get(null);
            if (done instanceof java.util.concurrent.atomic.AtomicBoolean flag) {
                flag.set(true);
            }
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARKED");
        } catch (Throwable failure) {
            HookRuntime.log("OHEALTH_ACCOUNT_INIT_MARK_FAILED "
                    + failure.getClass().getSimpleName());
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
