// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import androidx.annotation.NonNull;
import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.zhushao233.mibandoplusbridge.fly.BuildConfig;
import io.github.zhushao233.mibandoplusbridge.fly.HostIdentity;
import io.github.zhushao233.mibandoplusbridge.fly.data.BetaPolicy;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.HookRuntime;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XC_MethodHook;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XposedHelpers;
import io.github.zhushao233.mibandoplusbridge.fly.service.EnvironmentTargets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * libxposed API 102 entry. The only Java entry, so the framework can hot reload it.
 *
 * <p>A hot reload skips the package callbacks. The old generation stops its threads and
 * listeners, then hands over each host package it saw: package name, class loader, and the
 * Application context once it exists. The new generation removes the old hooks and installs its
 * own. Pages the host already built keep what the old code drew on them until they refresh.</p>
 */
public final class EntryPoint extends XposedModule {
    private static final String CLOCK_PACKAGE = "com.coloros.alarmclock";
    private static final String HEALTH_PACKAGE = "com.heytap.health";
    private static final String HOST_MAP_READY =
            "io.github.zhushao233.mibandoplusbridge.fly.HOST_MAP_READY";
    private static final String STATE_PROCESS = "process";
    private static final String STATE_TARGETS = "targets";
    private static final String STATE_CARRIED = "carried";
    private static final AtomicBoolean installed = new AtomicBoolean();
    private static final AtomicBoolean healthInstalled = new AtomicBoolean();
    private static final HealthHookInstaller WRITE_HOOKS = new HealthHookInstaller();
    private static final long[] WRITE_RETRY_MS = { 3_000L, 10_000L, 20_000L };

    private final List<Target> targets = new CopyOnWriteArrayList<>();
    private String processName = "";

    /** One host package in this process. Fields hold host objects only. */
    private static final class Target {
        final String packageName;
        final ClassLoader loader;
        volatile Context context;
        volatile boolean loadedReported;

        Target(String packageName, ClassLoader loader, Context context) {
            this.packageName = packageName;
            this.loader = loader;
            this.context = context;
        }
    }

    @Override public void onModuleLoaded(@NonNull ModuleLoadedParam param) {
        HookRuntime.attach(this);
        processName = param.getProcessName();
    }

    @Override public void onPackageReady(@NonNull PackageReadyParam param) {
        String pkg = param.getPackageName();
        if (!handled(pkg)) return;
        Target target = new Target(pkg, param.getClassLoader(), null);
        targets.add(target);
        dispatch(target);
    }

    @Override public boolean onHotReloading(@NonNull HotReloadingParam param) {
        HookRuntime.close();
        ArrayList<Object[]> saved = new ArrayList<>();
        for (Target target : targets) {
            saved.add(new Object[] {target.packageName, target.loader, target.context});
        }
        HashMap<String, Object> state = new HashMap<>();
        state.put(STATE_PROCESS, processName);
        state.put(STATE_TARGETS, saved);
        state.put(STATE_CARRIED, new HashMap<>(HookRuntime.carriedState()));
        param.setSavedInstanceState(state);
        probe("HOT_RELOAD_LEAVING targets=" + saved.size());
        return true;
    }

    @Override public void onHotReloaded(@NonNull HotReloadedParam param) {
        HookRuntime.attach(this);
        processName = param.getProcessName();
        int old = param.getOldHookHandles().size();
        param.getOldHookHandles().forEach(XposedInterface.HookHandle::unhook);
        if (!(param.getSavedInstanceState() instanceof Map<?, ?> state)) {
            probe("HOT_RELOAD_WITHOUT_STATE unhooked=" + old);
            return;
        }
        if (state.get(STATE_CARRIED) instanceof Map<?, ?> carried) HookRuntime.restoreCarried(carried);
        if (state.get(STATE_TARGETS) instanceof List<?> saved) {
            for (Object entry : saved) {
                if (!(entry instanceof Object[] values) || values.length != 3
                        || !(values[0] instanceof String pkg) || !(values[1] instanceof ClassLoader loader)) continue;
                Target target = new Target(pkg, loader, values[2] instanceof Context context ? context : null);
                targets.add(target);
                try {
                    dispatch(target);
                } catch (Throwable failure) {
                    probe("HOT_RELOAD_DISPATCH_FAILED pkg=" + pkg + " " + failure.getClass().getSimpleName());
                }
            }
        }
        probe("HOT_RELOADED process=" + processName + " unhooked=" + old + " targets=" + targets.size());
    }

    private static boolean handled(String pkg) {
        return EnvironmentTargets.isKnown(pkg);
    }

    private static String processOf(String packageName) {
        String running = Application.getProcessName();
        return running == null || running.isBlank() ? packageName : running;
    }

    private static void reportLoaded(Target target, Context context) {
        if (target == null || context == null || target.loadedReported) return;
        target.loadedReported = true;
        ModuleStatusReporter.loaded(context, target.packageName,
                processOf(target.packageName));
    }

    /**
     * Installs hooks for one host package. On first load the Application is still missing, so most
     * hooks wait for {@code Application.attach}. After a hot reload the saved context is used directly.
     */
    private void dispatch(Target load) {
        if (BetaPolicy.expired()) {
            probe("BETA_EXPIRED pkg=" + load.packageName);
            return;
        }
        String process = processName;
        if (load.context != null) reportLoaded(load, load.context);
        if (HostIdentity.MI_PACKAGE.equals(load.packageName)
                || HostIdentity.DEVICES_PACKAGE.equals(load.packageName)
                || CLOCK_PACKAGE.equals(load.packageName)) {
            probe("PACKAGE_LOADED pkg=" + load.packageName + " process=" + process);
        }
        if (CLOCK_PACKAGE.equals(load.packageName)) {
            whenAttached(load, app -> {
                reportLoaded(load, app);
                try {
                    ClockAlarmHook.install(app, load.loader);
                    ModuleStatusReporter.initialized(app, load.packageName,
                            processOf(load.packageName));
                } catch (Throwable failure) {
                    probe("CLOCK_ALARM_HOOK_SKIPPED "
                            + failure.getClass().getSimpleName());
                    ModuleStatusReporter.initFailed(app, load.packageName,
                            processOf(load.packageName), failure.getClass().getSimpleName());
                }
            });
            return;
        }
        if (EnvironmentTargets.isSystemUi(load.packageName)) {
            probe("SYSTEMUI_PACKAGE_LOADED pkg=" + load.packageName + " process=" + process);
            // The predicate sits on a framework class, so the hook needs no Application context and
            // can go in before the process finishes starting. A missing anchor only costs the swipe
            // protection; the bridge itself keeps working.
            try {
                SystemUiNoticeHook.install(load.loader);
            } catch (Throwable failure) {
                probe("NOTICE_KEEP_UNAVAILABLE " + failure.getClass().getSimpleName());
            }
            whenAttached(load, app -> {
                reportLoaded(load, app);
                ModuleStatusReporter.initialized(app, load.packageName,
                        processOf(load.packageName));
            });
            return;
        }
        if (HEALTH_PACKAGE.equals(load.packageName)) {
            probe("OHEALTH_PACKAGE_LOADED process=" + process);
            if (BuildConfig.DEBUG) {
                OHealthLoginDebug.install(load.loader);
            }
            // Account providers start before Application.onCreate. Install this while the package
            // is loading so the SDK receives an attached Context on the very first init attempt.
            OHealthAccountInitHook.install(load.loader);
            if (load.context != null) {
                installHealth(load, load.context, load.loader);
                return;
            }
            XposedHelpers.findAndHookMethod("com.heytap.health.SportHealthApplication", load.loader,
                    "onCreate", new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            if (param.hasThrowable()) return;
                            Context context = (Context) param.thisObject;
                            load.context = context;
                            installHealth(load, context, load.loader);
                        }
                    });
            whenAttached(load, app -> installHealth(load, app, load.loader));
            return;
        }
        whenAttached(load, context -> {
            reportLoaded(load, context);
            if (!installed.compareAndSet(false, true)) return;
            probe("ATTACH process=" + process);
            if (HostIdentity.DEVICES_PACKAGE.equals(load.packageName)) {
                try {
                    MyDevicesHook.install(context, load.loader);
                    probe("DEVICE_CARD_HOOK_INSTALLED");
                    ModuleStatusReporter.initialized(context, load.packageName,
                            processOf(load.packageName));
                } catch (Throwable skipped) {
                    probe("DEVICE_CARD_HOOK_SKIPPED "
                            + skipped.getClass().getSimpleName()
                            + (skipped.getMessage() == null ? "" : " " + skipped.getMessage()));
                    ModuleStatusReporter.initFailed(context, load.packageName,
                            processOf(load.packageName), skipped.getClass().getSimpleName());
                }
                return;
            }
            if (!HostIdentity.installed(context, HostIdentity.MI_PACKAGE)) {
                probe("MI_PACKAGE_ABSENT");
                ModuleStatusReporter.initFailed(context, load.packageName,
                        processOf(load.packageName), "HOST_ABSENT");
                return;
            }
            boolean importReady = false;
            try {
                MiFitnessImportHook.install(context, load.loader);
                probe("OplusBandBridge: IMPORT_HOOK_INSTALLED");
                importReady = true;
            } catch (Throwable incompatible) {
                probe("OplusBandBridge: HOST_VERSION_UNSUPPORTED");
            }
            try {
                TransportProbeHook.install(context, load.loader);
            } catch (Throwable incompatible) {
                probe("TRANSPORT_PROBE_UNAVAILABLE");
            }
            try {
                ProtocolCaptureHook.install(context, load.loader);
            } catch (Throwable incompatible) {
                probe("PROTOCOL_CAPTURE_UNAVAILABLE");
            }
            if (importReady) {
                ModuleStatusReporter.initialized(context, load.packageName,
                        processOf(load.packageName));
            } else {
                ModuleStatusReporter.initFailed(context, load.packageName,
                        processOf(load.packageName), "IMPORT_HOOK_UNAVAILABLE");
            }
        });
    }

    /** Runs now if the host Application is known, else after {@code Application.attach}. */
    private static void whenAttached(Target load, java.util.function.Consumer<Context> action) {
        Context known = load.context;
        if (known != null) {
            action.accept(known);
            return;
        }
        XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                Context context = (Context) param.args[0];
                if (context == null) return;
                Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
                if (load.context == null) load.context = app;
                action.accept(app);
            }
        });
    }

    /**
     * LSPosed only relays the framework log into its own log on this device. A plain
     * android.util.Log call from this module stayed off that page. Write to both so a
     * missing line means the hook was not injected, rather than a log on the invisible channel.
     */
    private static void probe(String line) {
        HookRuntime.log(line);
    }

    /** Hook errors and compact process summary that survive into the exported debug bundle. */
    private static void probeTrace(Context context, String line) {
        HookRuntime.log(line);
        io.github.zhushao233.mibandoplusbridge.fly.hook.OHealthDeviceHook.traceLine(context, line);
    }

    static boolean isMainHealthProcess(String process) {
        return HEALTH_PACKAGE.equals(process);
    }

    static boolean isTransportHealthProcess(String process) {
        return (HEALTH_PACKAGE + ":transport").equals(process);
    }

    static boolean isSportDaemonProcess(String process) {
        return process != null && process.endsWith(":SportDaemonService");
    }

    static String healthSummary(String process, int installedCount, int failedCount) {
        String name = process == null || process.isBlank() ? "unknown" : process;
        return "OHEALTH_HOOKS_READY process=" + name + " ok=" + installedCount + " fail=" + failedCount;
    }

    private static void installHealth(Target target, Context context, ClassLoader loader) {
        if (target != null) reportLoaded(target, context);
        if (context == null || !healthInstalled.compareAndSet(false, true)) return;
        String process = Application.getProcessName();
        boolean main = isMainHealthProcess(process);
        boolean transport = isTransportHealthProcess(process);
        boolean sportDaemon = isSportDaemonProcess(process);
        probe("OHEALTH_HOOKS_BEGIN process=" + process);
        HostMap.prime(context);
        probe("OHEALTH_HOST_MAP_BOOT process=" + process
                + " hostMap=" + HostMap.status()
                + " scanner=" + HostMap.scanner()
                + " loader=" + HostMap.loaderMode()
                + " cache=" + HostMap.cacheState());
        if (!main) {
            OHealthHealthImportHook.installTokenFallbackOnly(context, loader);
        }
        int ok = 0;
        int fail = 0;
        if (main && HostMap.allow(HostAnchorResolver.WEATHER)) {
            try {
                OHealthWeatherHook.install(context, loader);
                probe("OHEALTH_WEATHER_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "HOST_VERSION_UNSUPPORTED_OHEALTH");
                fail++;
            }
        }
        if ((main || transport) && HostMap.allow(HostAnchorResolver.DEVICE_CARD)) {
            try {
                OHealthDeviceHook.install(context, loader);
                probe("OHEALTH_DEVICE_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_DEVICE_HOOK_UNAVAILABLE");
                fail++;
            }
        }
        if (main) {
            try {
                OHealthFindPhoneHook.install(context, loader);
                probe("OHEALTH_FIND_PHONE_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_FIND_PHONE_HOOK_UNAVAILABLE");
                fail++;
            }
        }
        if ((main || transport) && HostMap.allow(HostAnchorResolver.MUSIC)) {
            try {
                OHealthMusicHook.install(context, loader);
                probe("OHEALTH_MUSIC_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_MUSIC_HOOK_UNAVAILABLE");
                fail++;
            }
        }
        HealthHookInstaller.Result initialWrite = installWriteHooks(context, loader, process,
                main, sportDaemon, transport, false);
        ok += initialWrite.installed();
        fail += initialWrite.failed();
        if (!main && initialWrite.incomplete()) {
            awaitHostMapReady(context, loader, process, main, sportDaemon, transport);
            awaitWriteHooksReady(context, loader, process, sportDaemon, transport, 0);
        }
        if (main) {
            HostMap.scanAsync(context, HEALTH_PACKAGE, "health-main",
                    (scanned, json, error) -> HookRuntime.main().post(() -> {
                        if (!scanned) {
                            logWriteDeferred(process, initialWrite.deferred(), "scan_" + error);
                            return;
                        }
                        HealthHookInstaller.Result retry = installWriteHooks(context, loader,
                                process, true, false, false, true);
                        if (!OHealthFindPhoneHook.rowInstalled()) {
                            try {
                                OHealthFindPhoneHook.retryRow(loader);
                                probe("OHEALTH_FIND_PHONE_HOOK_INSTALLED trigger=host-map");
                            } catch (Throwable unavailable) {
                                probeTrace(context, "OHEALTH_FIND_PHONE_HOOK_UNAVAILABLE "
                                        + unavailable.getClass().getSimpleName());
                            }
                        }
                        probe("OHEALTH_HOOKS_WRITE_RETRY process=" + process
                                + " installed=" + retry.installed()
                                + " failed=" + retry.failed()
                                + " deferred=" + retry.deferred().size());
                        context.sendBroadcast(new Intent(HOST_MAP_READY)
                                .setPackage(HEALTH_PACKAGE));
                    }));
        }
        if (HostMap.allow(HostAnchorResolver.LOCK_CARD)) try {
            OHealthLockCardHook.install(context, loader);
            probe("OHEALTH_LOCK_CARD_HOOK_INSTALLED");
            ok++;
        } catch (Throwable incompatible) {
            probeTrace(context, "OHEALTH_LOCK_CARD_HOOK_UNAVAILABLE");
            fail++;
        }
        if (main) {
            try {
                OHealthSleepHook.install(context, loader);
                probe("OHEALTH_SLEEP_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_SLEEP_HOOK_UNAVAILABLE");
                fail++;
            }
            if (HostMap.allow(HostAnchorResolver.HOME_METRIC)) try {
                OHealthHomeMetricHook.install(context, loader);
                probe("OHEALTH_HOME_METRIC_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_HOME_METRIC_HOOK_UNAVAILABLE");
                fail++;
            }
        }
        if (main || transport) {
            if (HostMap.allow(HostAnchorResolver.NOTIFICATION_ACCESS)) try {
                OHealthNotificationAccessHook.install(context, loader);
                probe("OHEALTH_NOTIFICATION_ACCESS_HOOK_INSTALLED");
                ok++;
            } catch (Throwable incompatible) {
                probeTrace(context, "OHEALTH_NOTIFICATION_ACCESS_HOOK_UNAVAILABLE");
                fail++;
            }
        }
        probeTrace(context, healthSummary(process, ok, fail));
        probe("OHEALTH_HOOKS_STATE process=" + process
                + " hostMap=" + HostMap.status()
                + " scanner=" + HostMap.scanner()
                + " loader=" + HostMap.loaderMode()
                + " cache=" + HostMap.cacheState());
        if (fail == 0) {
            ModuleStatusReporter.initialized(context, HEALTH_PACKAGE, process);
        } else {
            ModuleStatusReporter.initFailed(context, HEALTH_PACKAGE, process,
                    "hooks_failed=" + fail + " ok=" + ok);
        }
    }

    private static HealthHookInstaller.Result installWriteHooks(Context context,
            ClassLoader loader, String process, boolean main, boolean sportDaemon,
            boolean transport, boolean retry) {
        HealthHookInstaller.Result result = WRITE_HOOKS.install(main, sportDaemon, transport,
                HostMap::allowWrite, group -> {
                    try {
                        installWriteHook(context, loader, group);
                    } catch (Throwable failure) {
                        probeTrace(context, writeFailure(group, failure));
                        throw failure;
                    }
                });
        logWriteDeferred(process, result.deferred(), retry ? "retry" : "initial");
        return result;
    }

    private static void awaitHostMapReady(Context context, ClassLoader loader, String process,
            boolean main, boolean sportDaemon, boolean transport) {
        HookRuntime.receive(context, new BroadcastReceiver() {
            @Override public void onReceive(Context receiverContext, Intent intent) {
                if (intent == null || !HOST_MAP_READY.equals(intent.getAction())) return;
                HostMap.prime(receiverContext);
                HealthHookInstaller.Result retry = installWriteHooks(receiverContext, loader,
                        process, main, sportDaemon, transport, true);
                probe("OHEALTH_HOOKS_WRITE_RETRY process=" + process
                        + " trigger=host-map-ready"
                        + " installed=" + retry.installed()
                        + " failed=" + retry.failed()
                        + " deferred=" + retry.deferred().size());
            }
        }, new IntentFilter(HOST_MAP_READY), null, null, Context.RECEIVER_NOT_EXPORTED);
    }

    private static void awaitWriteHooksReady(Context context, ClassLoader loader, String process,
            boolean sportDaemon, boolean transport, int attempt) {
        if (attempt >= WRITE_RETRY_MS.length) return;
        HookRuntime.main().postDelayed(() -> {
            HostMap.prime(context);
            HealthHookInstaller.Result retry = installWriteHooks(context, loader, process,
                    false, sportDaemon, transport, true);
            probe("OHEALTH_HOOKS_WRITE_RETRY process=" + process
                    + " trigger=host-map-timer attempt=" + (attempt + 1)
                    + " installed=" + retry.installed()
                    + " failed=" + retry.failed()
                    + " deferred=" + retry.deferred().size());
            if (!retry.incomplete()) return;
            if (attempt + 1 < WRITE_RETRY_MS.length) {
                awaitWriteHooksReady(context, loader, process,
                        sportDaemon, transport, attempt + 1);
                return;
            }
            logWriteDeferred(process, retry.deferred(), "map-not-ready");
            if (retry.failed() > 0) {
                probe("HOST_MAP_WRITE_DEFERRED process=" + process
                        + " reason=install-failed failed=" + retry.failed());
            }
        }, WRITE_RETRY_MS[attempt]);
    }

    private static void installWriteHook(Context context, ClassLoader loader,
            HealthHookInstaller.Group group) throws Throwable {
        switch (group) {
            case HEALTH_IMPORT -> {
                OHealthHealthImportHook.install(context, loader);
                probe("OHEALTH_IMPORT_HOOK_INSTALLED");
            }
            case SLEEP_DELETE -> {
                if (!installSleepRowDelete(context, loader)) {
                    throw new NoSuchMethodException("SLEEP_DELETE");
                }
                probe("OHEALTH_SLEEP_DELETE_HOOKED");
            }
            case SLEEP_STAT_REPLACE -> {
                installSleepStatReplace(loader);
                probe("OHEALTH_SLEEP_STAT_REPLACE_HOOKED");
            }
            case STEP_AGGREGATE -> {
                OHealthStepAggregateHook.install(context, loader);
                probe("OHEALTH_STEP_AUDIT_HOOKED");
            }
            case DND -> {
                OHealthDndHook.install(context);
                probe("OHEALTH_DND_HOOK_INSTALLED");
            }
        }
    }

    private static String writeFailure(HealthHookInstaller.Group group, Throwable failure) {
        String detail = failure.getClass().getSimpleName();
        return switch (group) {
            case HEALTH_IMPORT -> "OHEALTH_IMPORT_HOOK_UNAVAILABLE " + detail;
            case SLEEP_DELETE -> "OHEALTH_SLEEP_DELETE_HOOK_UNAVAILABLE " + detail;
            case SLEEP_STAT_REPLACE -> "OHEALTH_SLEEP_STAT_REPLACE_HOOK_UNAVAILABLE " + detail;
            case STEP_AGGREGATE -> "OHEALTH_STEP_AUDIT_HOOK_UNAVAILABLE " + detail;
            case DND -> "OHEALTH_DND_HOOK_UNAVAILABLE " + detail;
        };
    }

    private static void logWriteDeferred(String process, List<HealthHookInstaller.Group> groups,
            String reason) {
        for (HealthHookInstaller.Group group : groups) {
            probe("HOST_MAP_WRITE_DEFERRED process=" + process
                    + " group=" + group.role + " reason=" + reason);
        }
    }

    /**
     * Table 1010 delete returns 0 and removes nothing. This process owns the database,
     * so drop rows by start time. The caller's end is inclusive.
     */
    private static boolean installSleepRowDelete(Context context, ClassLoader loader) {
        XC_MethodHook drop = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                int removed = deleteSleepRows(context, loader,
                        param.args.length == 0 ? null : param.args[0]);
                if (removed > 0) param.setResult(0);
            }
        };
        XC_MethodHook dropManager = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                int removed = deleteSleepRows(context, loader,
                        param.args.length == 0 ? null : param.args[0]);
                if (removed > 0) {
                    HookRuntime.log("OHEALTH_SLEEP_DELETE_MANAGER rows=" + removed);
                }
            }
        };
        // 6.11.7 moved the shared store implementation to store.j and renamed delete to a().
        if (hookSleepDelete(loader, "com.heytap.databaseengineservice.store.j", "a", drop)) return true;
        if (hookSleepManagerDelete(loader, dropManager)) return true;
        return hookSleepDelete(loader,
                "com.heytap.databaseengineservice.store.SportDataStore", "delete", drop);
    }

    private static int deleteSleepRows(Context context, ClassLoader loader, Object option)
            throws Exception {
        if (option == null) return -1;
        int table;
        try {
            table = (Integer) option.getClass().getMethod("getDataTable").invoke(option);
        } catch (Throwable unavailable) {
            HookRuntime.log("OHEALTH_SLEEP_DELETE_OPTION_UNAVAILABLE");
            return -1;
        }
        if (table != OHealthSleepWriter.TABLE_SLEEP) return -1;
        String account = (String) option.getClass().getMethod("getSsoid").invoke(option);
        String device = (String) option.getClass().getMethod("getDeviceUniqueId").invoke(option);
        long start = (Long) option.getClass().getMethod("getStartTime").invoke(option);
        long end = (Long) option.getClass().getMethod("getEndTime").invoke(option);
        if (account == null || account.isBlank() || device == null || device.isBlank()
                || end < start) {
            return -1;
        }
        Class<?> dbClass = Class.forName(
                "com.heytap.databaseengineservice.db.AppDatabase", false, loader);
        Object database = appDatabase(dbClass, context);
        Object helper = database.getClass().getMethod("getOpenHelper").invoke(database);
        Object sqlite = helper.getClass().getMethod("getWritableDatabase").invoke(helper);
        try {
            Object removed = sqlite.getClass()
                    .getMethod("delete", String.class, String.class, String[].class)
                    .invoke(sqlite, "DBSleepTable",
                            "ssoid = ? AND device_unique_id = ?"
                                    + " AND start_time >= ? AND start_time <= ?",
                            new String[] {account, device,
                                    Long.toString(start), Long.toString(end)});
            int count = removed instanceof Integer ? (Integer) removed : 0;
            if (count > 0) return count;
            HookRuntime.log("OHEALTH_SLEEP_DELETE_EMPTY");
            return 0;
        } catch (Throwable sqlFailure) {
            HookRuntime.log("OHEALTH_SLEEP_DELETE_SQL_FAILED "
                    + sqlFailure.getClass().getSimpleName());
            return -1;
        }
    }

    private static boolean hookSleepManagerDelete(ClassLoader loader, XC_MethodHook hook) {
        String owner = "com.heytap.databaseengineservice.OIHealthManager";
        String method = "deleteSportHealthData";
        try {
            XposedHelpers.findAndHookMethod(owner, loader, method,
                    "com.heytap.databaseengine.option.DataDeleteOption",
                    "com.heytap.databaseengine.callback.IDataOperateListener", hook);
            HookRuntime.log("OHEALTH_SLEEP_DELETE_ANCHOR " + owner + "." + method);
            return true;
        } catch (Throwable missing) {
            HookRuntime.log("OHEALTH_SLEEP_DELETE_ANCHOR_UNAVAILABLE " + owner + "." + method);
            return false;
        }
    }

    private static boolean hookSleepDelete(ClassLoader loader, String owner, String method, XC_MethodHook hook) {
        try {
            XposedHelpers.findAndHookMethod(owner, loader, method,
                    "com.heytap.databaseengine.option.DataDeleteOption", hook);
            HookRuntime.log("OHEALTH_SLEEP_DELETE_ANCHOR " + owner + "." + method);
            return true;
        } catch (Throwable missing) {
            HookRuntime.log("OHEALTH_SLEEP_DELETE_ANCHOR_UNAVAILABLE " + owner + "." + method);
            return false;
        }
    }

    /** 6.11.7 renamed {@code AppDatabase.getInstance} to {@code G}. */
    private static Object appDatabase(Class<?> dbClass, Context context) throws Exception {
        try {
            return dbClass.getMethod("getInstance", Context.class).invoke(null, context);
        } catch (NoSuchMethodException renamed) {
            return dbClass.getMethod("G", Context.class).invoke(null, context);
        }
    }

    /**
     * An API save of table 1011 passes keep-old and leaves the existing totals in place.
     * The corrected night overwrites the stacked summary.
     */
    private static void installSleepStatReplace(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(
                "com.heytap.databaseengineservice.store.stat.SleepStatProcess", loader,
                "getUpdateData", long.class, long.class,
                "com.heytap.databaseengineservice.db.table.DBSleepDataStat",
                "com.heytap.databaseengineservice.db.table.DBSleepDataStat",
                boolean.class, new XC_MethodHook() {
                    @Override protected void beforeHookedMethod(MethodHookParam param) {
                        if (Boolean.TRUE.equals(param.args[4])) param.setResult(param.args[1]);
                    }
                });
    }


}
