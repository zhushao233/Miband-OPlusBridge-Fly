// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.HookRuntime;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XC_MethodHook;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XposedHelpers;
import io.github.zhushao233.mibandoplusbridge.fly.integration.HostNotifyProvider;
import io.github.zhushao233.mibandoplusbridge.fly.notify.FindPhone;
import io.github.zhushao233.mibandoplusbridge.fly.notify.FindWatch;
import java.util.ArrayList;
import java.util.List;

/** Band find-phone uses OHealth's ring. The device-page find row rings this band. */
public final class OHealthFindPhoneHook {
    private static final String HANDLER =
            "com.heytap.health.watch.commonsync.messagehandler.FindPhoneHandler";
    private static final String HANDLER_6117 =
            "com.heytap.health.watch.commonsync.messagehandler.g";
    private static final String UTIL = "com.heytap.health.watch.commonsync.util.FindPhoneUtil";
    private static final String UTIL_6117 = "ne0.d";
    private static final String FIND_ROW =
            "com.heytap.health.device.tab.itemview.wearable.MenuFindDeviceItem";
    private static final String FIND_ROW_6117 =
            "com.heytap.health.device.tab.itemview.wearable.f0";
    private static final String MORE_SETTINGS =
            "com.heytap.health.settings.band.settings.MoreSettingsActivity";
    private static final String MORE_SETTINGS_ADAPTER =
            "com.heytap.health.settings.band.settings.MoreSettingsAdapter";
    private static final String MORE_SETTINGS_ITEM =
            "com.heytap.health.settings.band.settings.g";
    private static final String MORE_SETTINGS_ITEM_6132 =
            "com.heytap.health.settings.band.settings.f";
    private static final String FIND_WATCH_ACTIVITY =
            "com.heytap.wearable.watch.findwatch.FindWatchActivity";
    private static final String FIND_WATCH_MAC_EXTRA = "settingsDeviceMac";
    private static final int FIND_WATCH_STATUS_IDLE = 1;
    private static final int FIND_WATCH_STATUS_RINGING = 2;
    private static final int MORE_SETTINGS_FIND_TYPE = 34;
    private static final int MORE_SETTINGS_WEATHER_TYPE = 32;
    private static final int MORE_SETTINGS_UNBIND_TYPE = 17;
    private static final long RING_PULSE_MS = 1_000;
    private static final long RING_LIMIT_MS = 60_000;
    private static final long RING_VIBRATE_MS = 2_000;
    private static final long RING_VIBRATE_PERIOD_MS = 2_500;
    private static boolean findingWatch;
    private static Handler ringHandler;
    private static Runnable ringPulse;
    private static boolean ringActive;
    private static long ringDeadline;
    private static Vibrator ringVibrator;
    private static long lastRingVibrate;
    private static boolean receiverInstalled;
    private static boolean rowInstalled;
    private static boolean settingsInstalled;
    private static boolean settingsCreateInstalled;
    private static boolean settingsBindInstalled;
    private static boolean settingsClickInstalled;
    private static boolean findWatchActivityInstalled;
    private static Context appContext;
    private static Handler findWatchHandler;
    private static Runnable findWatchStop;
    private static Runnable findWatchListener;

    private OHealthFindPhoneHook() {}

    public static boolean install(Context context, ClassLoader loader) {
        if (!"com.heytap.health".equals(android.app.Application.getProcessName())) return false;
        appContext = context.getApplicationContext() == null
                ? context : context.getApplicationContext();
        synchronized (OHealthFindPhoneHook.class) {
            if (!receiverInstalled) {
                installReceiver(context, loader);
                receiverInstalled = true;
            }
        }
        installMoreSettings(loader);
        installFindWatchActivity(loader);
        return installRow(loader);
    }

    public static boolean rowInstalled() {
        return rowInstalled;
    }

    public static boolean retryRow(ClassLoader loader) {
        return installRow(loader);
    }

    private static synchronized boolean installMoreSettings(ClassLoader loader) {
        if (settingsInstalled) return true;
        if (!settingsCreateInstalled) {
            try {
                XposedHelpers.findAndHookMethod(MORE_SETTINGS, loader, "onCreate",
                        Bundle.class, new XC_MethodHook() {
                            @Override protected void afterHookedMethod(MethodHookParam param) {
                                addSettingsRow(param.thisObject, loader);
                            }
                        });
                settingsCreateInstalled = true;
            } catch (Throwable unavailable) {
                HookRuntime.log("OHEALTH_FIND_SETTINGS_CREATE_UNAVAILABLE");
            }
        }
        if (!settingsBindInstalled) {
            try {
                XposedHelpers.findAndHookMethod(MORE_SETTINGS_ADAPTER, loader, "onBindViewHolder",
                        "androidx.recyclerview.widget.RecyclerView$ViewHolder", int.class,
                        new XC_MethodHook() {
                            @Override protected void afterHookedMethod(MethodHookParam param) {
                                bindSettingsRow(param.thisObject, param.args[0], (Integer) param.args[1]);
                            }
                        });
                settingsBindInstalled = true;
            } catch (Throwable unavailable) {
                HookRuntime.log("OHEALTH_FIND_SETTINGS_BIND_UNAVAILABLE");
            }
        }
        if (!settingsClickInstalled) {
            XC_MethodHook click = new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!(param.args[0] instanceof Integer type)
                            || type != MORE_SETTINGS_FIND_TYPE) {
                        return;
                    }
                    if (!ourSettingsBand(param.thisObject)) return;
                    param.setResult(null);
                    HookRuntime.log("FIND_WATCH row=MoreSettings");
                    showFindWatch(param.thisObject);
                }
            };
            for (String method : new String[]{"L2", "M2"}) {
                try {
                    XposedHelpers.findAndHookMethod(MORE_SETTINGS, loader, method,
                            int.class, int.class, String.class, click);
                    settingsClickInstalled = true;
                    break;
                } catch (Throwable unavailable) { }
            }
            if (!settingsClickInstalled) {
                try {
                    XposedHelpers.findAndHookMethod(MORE_SETTINGS, loader, "onItemClick",
                            int.class, click);
                    settingsClickInstalled = true;
                } catch (Throwable legacyUnavailable) {
                    HookRuntime.log("OHEALTH_FIND_SETTINGS_CLICK_UNAVAILABLE");
                }
            }
        }
        settingsInstalled = settingsCreateInstalled
                && settingsBindInstalled && settingsClickInstalled;
        if (settingsInstalled) {
            HookRuntime.log("OHEALTH_FIND_SETTINGS_INSTALLED");
            return true;
        }
        HookRuntime.log("OHEALTH_FIND_SETTINGS_UNAVAILABLE");
        return false;
    }

    private static synchronized boolean installFindWatchActivity(ClassLoader loader) {
        if (findWatchActivityInstalled) return true;
        boolean contentInstalled = false;
        boolean createInstalled = false;
        try {
            XposedHelpers.findAndHookMethod(FIND_WATCH_ACTIVITY, loader, "onCreate",
                    Bundle.class, new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            bindFindWatchActivity(param.thisObject);
                        }
                    });
            createInstalled = true;
        } catch (Throwable unavailable) {
            HookRuntime.log("OHEALTH_FIND_WATCH_CREATE_UNAVAILABLE");
        }
        try {
            XposedHelpers.findAndHookMethod(FIND_WATCH_ACTIVITY, loader, "onBellClick",
                    View.class, new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam param) {
                            if (!ourFindWatchActivity(param.thisObject)) return;
                            param.setResult(null);
                            Context context = contextOf(param.thisObject);
                            if (isFindingWatch()) {
                                stopFindWatch(context, "official");
                            } else {
                                startFindWatch(context);
                            }
                        }
                    });
            contentInstalled = true;
        } catch (Throwable unavailable) {
            HookRuntime.log("OHEALTH_FIND_WATCH_BELL_UNAVAILABLE");
        }
        try {
            XposedHelpers.findAndHookMethod(FIND_WATCH_ACTIVITY, loader, "onDestroy",
                    new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam param) {
                            if (!ourFindWatchActivity(param.thisObject)) return;
                            setFindWatchListener(null);
                            stopFindWatch(contextOf(param.thisObject), "activity-close");
                        }
                    });
        } catch (Throwable unavailable) {
            HookRuntime.log("OHEALTH_FIND_WATCH_DESTROY_UNAVAILABLE");
        }
        for (String name : new String[]{"l6", "d6"}) {
            try {
                XposedHelpers.findAndHookMethod(FIND_WATCH_ACTIVITY, loader, name,
                        boolean.class, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam param) {
                                if (ourFindWatchActivity(param.thisObject)) param.args[0] = true;
                            }
                        });
                contentInstalled = true;
                HookRuntime.log("OHEALTH_FIND_WATCH_CONTENT_INSTALLED method=" + name);
                break;
            } catch (Throwable unavailable) { }
        }
        findWatchActivityInstalled = createInstalled || contentInstalled;
        if (findWatchActivityInstalled) {
            HookRuntime.log("OHEALTH_FIND_WATCH_ACTIVITY_INSTALLED");
            return true;
        }
        HookRuntime.log("OHEALTH_FIND_WATCH_ACTIVITY_UNAVAILABLE");
        return false;
    }

    @SuppressWarnings("unchecked")
    private static void addSettingsRow(Object activity, ClassLoader loader) {
        try {
            if (!ourSettingsBand(activity)) return;
            Object adapter = XposedHelpers.getObjectField(activity, "j");
            if (adapter == null) return;
            ArrayList<Object> items =
                    (ArrayList<Object>) XposedHelpers.getObjectField(adapter, "k");
            if (items == null) return;
            List<Integer> types = new ArrayList<>(items.size());
            for (Object item : items) types.add(settingsType(item));
            int insert = settingsRowInsertIndex(types);
            if (insert < 0) return;
            Object row = newSettingsRow(loader, MORE_SETTINGS_FIND_TYPE);
            items.add(insert, row);
            XposedHelpers.callMethod(adapter, "notifyDataSetChanged");
            HookRuntime.log("OHEALTH_FIND_SETTINGS_ROW");
        } catch (Throwable unavailable) {
            HookRuntime.log("OHEALTH_FIND_SETTINGS_ROW_UNAVAILABLE");
        }
    }

    static int settingsRowInsertIndex(List<Integer> types) {
        int weather = -1;
        int unbind = -1;
        for (int i = 0; i < types.size(); i++) {
            int type = types.get(i);
            if (type == MORE_SETTINGS_FIND_TYPE) return -1;
            if (type == MORE_SETTINGS_WEATHER_TYPE && weather < 0) weather = i;
            if (type == MORE_SETTINGS_UNBIND_TYPE && unbind < 0) unbind = i;
        }
        if (weather >= 0) return weather + 1;
        return unbind >= 0 ? unbind : types.size();
    }

    private static Object newSettingsRow(ClassLoader loader, int type) throws Exception {
        for (String className : new String[]{MORE_SETTINGS_ITEM_6132, MORE_SETTINGS_ITEM}) {
            try {
                Class<?> itemClass = XposedHelpers.findClass(className, loader);
                itemClass.getDeclaredField("a");
                java.lang.reflect.Constructor<?> constructor =
                        itemClass.getDeclaredConstructor(int.class);
                constructor.setAccessible(true);
                return constructor.newInstance(type);
            } catch (Throwable missing) { }
        }
        throw new NoSuchMethodException("MORE_SETTINGS_ITEM");
    }

    private static void bindSettingsRow(Object adapter, Object holder, int position) {
        try {
            ArrayList<?> items = (ArrayList<?>) XposedHelpers.getObjectField(adapter, "k");
            if (items == null || position < 0 || position >= items.size()) return;
            if (settingsType(items.get(position)) != MORE_SETTINGS_FIND_TYPE) return;
            Object title = XposedHelpers.getObjectField(holder, "i");
            if (title instanceof TextView text) {
                text.setText("查找手环");
                text.setVisibility(View.VISIBLE);
            }
            Object description = XposedHelpers.getObjectField(holder, "m");
            if (description instanceof TextView text) text.setVisibility(View.GONE);
            Object icon = XposedHelpers.getObjectField(holder, "j");
            if (icon instanceof ImageView image) {
                image.setImageResource(findIcon(image.getContext()));
                image.setVisibility(View.VISIBLE);
            }
            Object arrow = XposedHelpers.getObjectField(holder, "n");
            if (arrow instanceof ImageView image) image.setVisibility(View.VISIBLE);
            Object redDot = XposedHelpers.getObjectField(holder, "k");
            if (redDot instanceof View view) view.setVisibility(View.GONE);
            Object warning = XposedHelpers.getObjectField(holder, "l");
            if (warning instanceof View view) view.setVisibility(View.GONE);
        } catch (Throwable ignored) { }
    }

    private static int findIcon(android.content.Context context) {
        int icon = context.getResources().getIdentifier(
                "settings_ic_find_device", "drawable", context.getPackageName());
        return icon == 0 ? android.R.drawable.ic_menu_search : icon;
    }

    private static int settingsType(Object item) {
        if (item == null) return -1;
        try {
            return XposedHelpers.getIntField(item, "a");
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private static boolean ourSettingsBand(Object activity) {
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        if (activity == null || band == null || !band.getBoolean("registered", false)) return false;
        String expected = band.getString("mac", "");
        if (expected.isBlank()) return false;
        try {
            String mac = (String) XposedHelpers.getObjectField(activity, "l");
            return mac != null && expected.equalsIgnoreCase(mac);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void installReceiver(Context context, ClassLoader loader) {
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        IntentFilter filter = new IntentFilter(FindPhone.ACTION);
        filter.addAction(FindWatch.ACTION_STATE);
        HookRuntime.receive(app, new BroadcastReceiver() {
            @Override public void onReceive(Context receiverContext, Intent intent) {
                if (intent == null) return;
                if (FindPhone.ACTION.equals(intent.getAction())) {
                    if (intent.getBooleanExtra("start", false)) startRing(loader, receiverContext);
                    else stopRing(loader);
                    return;
                }
                if (FindWatch.ACTION_STATE.equals(intent.getAction())
                        && !intent.getBooleanExtra(FindWatch.EXTRA_RINGING, true)) {
                    stopFindWatch(receiverContext, "band", false);
                }
            }
        }, filter, FindPhone.PERMISSION, null, Context.RECEIVER_EXPORTED);
    }

    private static synchronized boolean installRow(ClassLoader loader) {
        if (rowInstalled) return true;
        XC_MethodHook click = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!ourBand(param.thisObject)) return;
                param.setResult(null);
                showFindWatch(param.thisObject);
            }
        };
        if (hookRow(loader, FIND_ROW, "itemClick", click)
                || hookRow(loader, FIND_ROW_6117, "J", click)) {
            rowInstalled = true;
            return true;
        }
        HostAnchorResolver.Anchor anchor = HostMap.anchor(HostAnchorResolver.FIND_ROW);
        if (anchor != null && anchor.state() == HostAnchorResolver.State.RESOLVED
                && anchor.className() != null && !anchor.className().isBlank()) {
            if (!anchor.member().isBlank() && hookRow(loader, anchor.className(), anchor.member(), click)) {
                rowInstalled = true;
                return true;
            }
            if (hookRow(loader, anchor.className(), "itemClick", click)
                    || hookRow(loader, anchor.className(), "J", click)) {
                rowInstalled = true;
                return true;
            }
        }
        throw new IllegalStateException("FIND_ROW_UNAVAILABLE");
    }

    private static boolean hookRow(ClassLoader loader, String className, String method,
            XC_MethodHook click) {
        try {
            XposedHelpers.findAndHookMethod(className, loader, method, click);
            HookRuntime.log("FIND_WATCH row=" + className + "#" + method);
            return true;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    private static void showFindWatch(Object host) {
        Context context = contextOf(host);
        if (context == null) {
            HookRuntime.log("FIND_WATCH native unavailable");
            return;
        }
        if (showOfficialActivity(context)) return;
        if (!OHealthFindBandPanel.show(context)) {
            HookRuntime.log("FIND_WATCH panel unavailable");
            startFindWatch(context);
        }
    }

    private static boolean showOfficialActivity(Context context) {
        if (!findWatchActivityInstalled) return false;
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        String mac = band == null ? "" : band.getString("mac", "");
        if (mac == null || mac.isBlank()) return false;
        try {
            Intent intent = new Intent();
            intent.setClassName("com.heytap.health", FIND_WATCH_ACTIVITY);
            intent.putExtra(FIND_WATCH_MAC_EXTRA, mac);
            if (!(context instanceof android.app.Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
            HookRuntime.log("FIND_WATCH official");
            return true;
        } catch (Throwable unavailable) {
            HookRuntime.log("FIND_WATCH official unavailable", unavailable);
            return false;
        }
    }

    private static void bindFindWatchActivity(Object activity) {
        if (!ourFindWatchActivity(activity)) return;
        forceFindWatchContent(activity);
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        String name = band == null ? "" : band.getString("name", "");
        try {
            Object view = XposedHelpers.getObjectField(activity, "x");
            if (view instanceof TextView text
                    && (text.getText() == null || text.getText().toString().isBlank())
                    && name != null && !name.isBlank()) {
                text.setText(name);
            }
        } catch (Throwable ignored) { }
        setFindWatchListener(() -> updateFindWatchActivity(activity));
        updateFindWatchActivity(activity);
    }

    private static boolean ourFindWatchActivity(Object activity) {
        if (activity == null) return false;
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        if (band == null || !band.getBoolean("registered", false)) return false;
        String expected = band.getString("mac", "");
        if (expected.isBlank()) return false;
        try {
            String actual = (String) XposedHelpers.getObjectField(activity, "z");
            return actual != null && expected.equalsIgnoreCase(actual);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void forceFindWatchContent(Object activity) {
        for (String name : new String[]{"l6", "d6"}) {
            try {
                XposedHelpers.callMethod(activity, name, true);
                return;
            } catch (Throwable ignored) { }
        }
    }

    private static void updateFindWatchActivity(Object activity) {
        if (!ourFindWatchActivity(activity)) return;
        forceFindWatchContent(activity);
        int status = isFindingWatch()
                ? FIND_WATCH_STATUS_RINGING : FIND_WATCH_STATUS_IDLE;
        for (String name : new String[]{"m6", "e6"}) {
            try {
                XposedHelpers.callMethod(activity, name, status);
                return;
            } catch (Throwable ignored) { }
        }
    }

    private static Context contextOf(Object host) {
        if (host instanceof Context context) return context;
        if (host instanceof View view) return view.getContext();
        if (host != null) {
            for (java.lang.reflect.Field field : host.getClass().getDeclaredFields()) {
                try {
                    field.setAccessible(true);
                    Object value = field.get(host);
                    if (value instanceof Context context) return context;
                    if (value instanceof View view) return view.getContext();
                } catch (Throwable ignored) { }
            }
        }
        return appContext;
    }

    static boolean isFindingWatch() {
        return findingWatch;
    }

    static void setFindWatchListener(Runnable listener) {
        findWatchListener = listener;
    }

    static boolean startFindWatch(Context context) {
        if (context == null) return false;
        if (findingWatch) return true;
        if (!sendFindWatch(context, true)) {
            HookRuntime.log("FIND_WATCH native unavailable");
            return false;
        }
        findingWatch = true;
        scheduleFindWatchStop(null, context);
        HookRuntime.log("FIND_WATCH start");
        notifyFindWatchState();
        return true;
    }

    static boolean stopFindWatch(Context context, String reason) {
        return stopFindWatch(context, reason, true);
    }

    private static boolean stopFindWatch(Context context, String reason, boolean sendStop) {
        if (!findingWatch) return false;
        findingWatch = false;
        cancelFindWatchStop();
        if (sendStop && context != null) sendFindWatch(context, false);
        HookRuntime.log("FIND_WATCH stop reason=" + reason);
        notifyFindWatchState();
        return true;
    }

    private static void notifyFindWatchState() {
        Runnable listener = findWatchListener;
        if (listener == null) return;
        try {
            listener.run();
        } catch (Throwable ignored) { }
    }

    private static boolean sendFindWatch(Context context, boolean start) {
        Bundle extras = new Bundle();
        extras.putBoolean("start", start);
        try {
            Bundle result = context.getContentResolver().call(
                    HostNotifyProvider.URI, "findWatch", null, extras);
            return result != null && "QUEUED".equals(result.getString("status"));
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static void scheduleFindWatchStop(ClassLoader loader, Context context) {
        Handler handler = findWatchHandler;
        if (handler == null) {
            handler = new Handler(Looper.getMainLooper());
            findWatchHandler = handler;
        }
        cancelFindWatchStop();
        Context app = context.getApplicationContext() == null ? context : context.getApplicationContext();
        findWatchStop = () -> {
            stopFindWatch(app, "timeout");
        };
        handler.postDelayed(findWatchStop, RING_LIMIT_MS);
    }

    private static void cancelFindWatchStop() {
        if (findWatchHandler != null && findWatchStop != null) {
            findWatchHandler.removeCallbacks(findWatchStop);
        }
        findWatchStop = null;
    }

    private static void startRing(ClassLoader loader, Context context) {
        Handler current = ringHandler;
        if (current == null) {
            current = new Handler(Looper.getMainLooper());
            ringHandler = current;
        }
        final Handler handler = current;
        if (ringPulse != null) handler.removeCallbacks(ringPulse);
        ringActive = true;
        ringDeadline = SystemClock.elapsedRealtime() + RING_LIMIT_MS;
        ringVibrator = context.getSystemService(Vibrator.class);
        lastRingVibrate = 0;
        HookRuntime.log("FIND_PHONE ring start");
        ringPulse = new Runnable() {
            @Override public void run() {
                if (!ringActive) return;
                if (SystemClock.elapsedRealtime() >= ringDeadline) {
                    stopRing(loader);
                    return;
                }
                if (!play(loader)) {
                    ringActive = false;
                    stopVibration();
                    return;
                }
                vibrateRing();
                handler.postDelayed(this, RING_PULSE_MS);
            }
        };
        handler.post(ringPulse);
    }

    private static void stopRing(ClassLoader loader) {
        ringActive = false;
        if (ringHandler != null && ringPulse != null) {
            ringHandler.removeCallbacks(ringPulse);
        }
        ringPulse = null;
        stop(loader);
        stopVibration();
        HookRuntime.log("FIND_PHONE ring stop");
    }

    private static void vibrateRing() {
        long now = SystemClock.elapsedRealtime();
        if (ringVibrator == null || !ringVibrator.hasVibrator()
                || now - lastRingVibrate < RING_VIBRATE_PERIOD_MS) {
            return;
        }
        lastRingVibrate = now;
        ringVibrator.vibrate(VibrationEffect.createOneShot(
                RING_VIBRATE_MS, VibrationEffect.DEFAULT_AMPLITUDE));
    }

    private static void stopVibration() {
        if (ringVibrator != null) ringVibrator.cancel();
        ringVibrator = null;
        lastRingVibrate = 0;
    }

    private static boolean play(ClassLoader loader) {
        try {
            Object handler = XposedHelpers.newInstance(XposedHelpers.findClass(HANDLER, loader));
            XposedHelpers.callMethod(handler, "playRing");
            return true;
        } catch (Throwable renamed) { }
        try {
            Class<?> handler = XposedHelpers.findClass(HANDLER_6117, loader);
            java.lang.reflect.Method ring = handler.getDeclaredMethod("a", String.class);
            ring.setAccessible(true);
            ring.invoke(null, (Object) null);
            return true;
        } catch (Throwable failure) {
            HookRuntime.log("FIND_PHONE native unavailable");
            return false;
        }
    }

    private static void stop(ClassLoader loader) {
        try {
            Class<?> util = XposedHelpers.findClass(UTIL, loader);
            Object instance = XposedHelpers.getStaticObjectField(util, "INSTANCE");
            XposedHelpers.callMethod(instance, "stopPlayRing");
            XposedHelpers.callMethod(instance, "setVolumeToOrigin");
            return;
        } catch (Throwable renamed) { }
        try {
            Class<?> util = XposedHelpers.findClass(UTIL_6117, loader);
            Object instance = XposedHelpers.getStaticObjectField(util, "INSTANCE");
            XposedHelpers.callMethod(instance, "d");
        } catch (Throwable failure) {
            HookRuntime.log("FIND_PHONE native unavailable");
        }
    }

    private static boolean ourBand(Object item) {
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        if (item == null || band == null || !band.getBoolean("registered", false)) return false;
        String expected = band.getString("mac", "");
        if (expected.isBlank()) return false;
        try {
            Object info;
            try {
                info = XposedHelpers.callMethod(item, "getCurrSelectWearableDevice");
            } catch (Throwable renamed) {
                Object controller = XposedHelpers.getObjectField(item, "i");
                try {
                    info = XposedHelpers.callMethod(controller, "k");
                } catch (Throwable renamedAgain) {
                    try {
                        info = XposedHelpers.callMethod(controller, "l");
                    } catch (Throwable modern) {
                        Object row = XposedHelpers.callMethod(controller, "n");
                        info = XposedHelpers.getObjectField(row, "a");
                    }
                }
            }
            if (info == null) return false;
            Object mac = XposedHelpers.callMethod(info, "getMac");
            return mac != null && expected.equalsIgnoreCase(String.valueOf(mac));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
