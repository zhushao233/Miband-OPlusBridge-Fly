// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.HookRuntime;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Handler;
import android.os.HandlerThread;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XC_MethodHook;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XposedBridge;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.XposedHelpers;
import io.github.zhushao233.mibandoplusbridge.fly.integration.DeviceCardProvider;
import io.github.zhushao233.mibandoplusbridge.fly.integration.NativePanel;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONObject;

/**
 * Registers the bridge in 「设备空间」(device space).
 *
 * <p>ColorOS 16 MyDevices 17.4 shrinks the companion table and observer to R8 short names
 * ({@code n}/{@code j}/{@code c}/{@code aa.Nw}). ColorOS 17 MyDevices 17.25 restored the stable
 * names {@code getSupportDeviceApplications}, {@code addDeviceObserver(String, IDeviceAppObserver)},
 * and {@code onDeviceAdd}/{@code onDeviceRemoved}/{@code onDeviceUpdated}.
 * {@code DeviceAppConfigManager}, {@code AppAgentManager}, and {@code DeviceApp} kept their names.
 * The injection point is resolved from those shapes at runtime, so one build's obfuscated name is not pinned.
 */
public final class MyDevicesHook {
    private static final String PACKAGE = "io.github.zhushao233.mibandoplusbridge.fly";
    private static final String MANAGER = "com.heytap.mydevices.core.config.DeviceAppConfigManager";
    private static final String APP_AGENT = "com.heytap.mydevices.core.agent.AppAgentManager";
    private static final String CARRIED_OBSERVER = "mydevices.cardObserver";
    private static final String CARRIED_CARD = "mydevices.cardId";
    private static volatile ObserverSession active;
    private static volatile Object agentInstance;
    private static Runnable ensureObserverTick;
    private static Handler agentHandler;

    private MyDevicesHook() {}

    public static void install(Context context, ClassLoader hostLoader) throws Exception {
        String process = Application.getProcessName();
        if (process == null
                || !(process.equals("com.heytap.mydevices") || process.startsWith("com.heytap.mydevices:"))) {
            return;
        }
        hookDetailJump(context);
        hookCardClick(context, hostLoader);
        hookIconPackage(hostLoader);
        hookPlaceholderIcon(context, hostLoader);
        hookCardIcon(context, hostLoader);
        hookCardPicture(context, hostLoader);
        hookDeviceCardList(context, hostLoader);
        hookQuickCards(context, hostLoader);
        if (!"com.heytap.mydevices".equals(process)) return;
        resetSpaceSession(context);
        Class<?> deviceApp = Class.forName("com.oplus.mydevices.domain.entities.config.DeviceApp", false, hostLoader);
        Class<?> deletion = Class.forName("com.oplus.mydevices.domain.entities.config.DelDeviceMethod", false, hostLoader);
        // Min app and OS versions stay 0. Build 17.4 filters on the installed versionCode and ColorOS version, so a pinned 36 drops the card on a newer OS.
        Object app = deviceApp.getConstructor(String.class, String.class, long.class,
                        int.class, boolean.class, boolean.class, Boolean.class, deletion)
                .newInstance("米系穿戴桥接·飞跃版", PACKAGE, 0L, 0,
                        true, true, Boolean.TRUE, deletion.getField("NONE").get(null));
        Method packageName = deviceApp.getMethod("getPackageName");
        Class<?> manager = Class.forName(MANAGER, false, hostLoader);
        Class<?> agent = Class.forName(APP_AGENT, false, hostLoader);
        for (java.lang.reflect.Constructor<?> constructor : agent.getDeclaredConstructors()) {
            try {
                XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam param) {
                        agentInstance = param.thisObject;
                        rememberAgent(param.thisObject);
                    }
                });
            } catch (Throwable ignored) {
            }
        }
        Method cache = cacheList(manager);
        Method support = method(manager, "getSupportDeviceApplications");
        Method register = registerMethod(agent);
        Method unregister = unregisterMethod(agent);
        Class<?> observerType = register.getParameterTypes()[1];
        Method removed = callback(observerType, "onDeviceRemoved", String.class, boolean.class, String.class);
        Method added = singleStringCallback(observerType, "onDeviceAdd", true);
        Method updated = singleStringCallback(observerType, "onDeviceUpdated", false);
        XC_MethodHook include = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                if (param.hasThrowable() || !(param.getResult() instanceof List<?> original)) return;
                // f() is declared to return CopyOnWriteArrayList. An ArrayList makes queryAppConfig fail, and device space then shows no cards.
                boolean cache = original instanceof CopyOnWriteArrayList<?>;
                if (!cache && (original.isEmpty() || !deviceApp.isInstance(original.get(0)))) return;
                List<Object> copy = cache ? new CopyOnWriteArrayList<>() : new ArrayList<>(original.size() + 1);
                boolean present = false;
                for (Object item : original) {
                    copy.add(item);
                    if (deviceApp.isInstance(item) && PACKAGE.equals(packageName.invoke(item))) present = true;
                }
                if (!present) copy.add(app);
                param.setResult(copy);
            }
        };
        XposedBridge.hookMethod(cache, include);
        if (support != null && !support.equals(cache)) XposedBridge.hookMethod(support, include);
        // Membership is decided from this companion table. ColorOS 16 has two (String)boolean methods; 17 names them isSupport and isSupportDetailPanel.
        for (Method method : manager.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != boolean.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 1 || params[0] != String.class) continue;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable() && PACKAGE.equals(param.args[0])) param.setResult(Boolean.TRUE);
                }
            });
        }
        // A hot reload stops the old observer thread. The host keeps the observer it already handed over,
        // so this generation resumes with that same observer.
        HookRuntime.track(MyDevicesHook::unregister);
        Object carried = HookRuntime.carried(CARRIED_OBSERVER);
        if (observerType.isInstance(carried)) register(context, carried, removed, added, updated);
        XposedBridge.hookMethod(register, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                agentInstance = param.thisObject;
                if (!param.hasThrowable() && PACKAGE.equals(param.args[0])
                        && observerType.isInstance(param.args[1])) {
                    HookRuntime.log("DEVICE_CARD_OBSERVER_ADDED");
                    register(context, param.args[1], removed, added, updated);
                }
            }
        });
        // The host can register before this hook is installed. Ask it for the observer that is
        // already bound to this package, and retry whenever an agent instance becomes visible.
        ensureObserverTick = () -> {
            Object instance = agentInstance;
            if (instance == null || active != null) return;
            try {
                Object observer = XposedHelpers.callMethod(instance, "getDeviceAppObserver", PACKAGE);
                if (observerType.isInstance(observer)) {
                    HookRuntime.log("DEVICE_CARD_OBSERVER_RECOVERED");
                    register(context, observer, removed, added, updated);
                }
            } catch (Throwable failure) {
                HookRuntime.log("DEVICE_CARD_OBSERVER_RECOVER_UNAVAILABLE "
                        + failure.getClass().getSimpleName());
            }
        };
        try {
            XposedHelpers.findAndHookMethod(agent, "getDeviceAppObserver", String.class,
                    new XC_MethodHook() {
                        @Override protected void afterHookedMethod(MethodHookParam param) {
                            if (!PACKAGE.equals(param.args[0]) || param.hasThrowable()) return;
                            agentInstance = param.thisObject;
                            Object observer = param.getResult();
                            if (!observerType.isInstance(observer)) return;
                            HookRuntime.log("DEVICE_CARD_OBSERVER_LOOKUP");
                            register(context, observer, removed, added, updated);
                        }
                    });
        } catch (Throwable missing) {
            HookRuntime.log("DEVICE_CARD_OBSERVER_LOOKUP_HOOK_UNAVAILABLE");
        }
        try {
            XposedHelpers.findAndHookMethod(agent, "getAppAgents", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    agentInstance = param.thisObject;
                    rememberAgent(param.thisObject);
                }
            });
        } catch (Throwable ignored) {
        }
        XposedBridge.hookMethod(unregister, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!PACKAGE.equals(param.args[0])) return;
                HookRuntime.carry(CARRIED_OBSERVER, null);
                unregister();
            }
        });
        HookRuntime.log("DEVICE_CARD_BIND cache=" + cache.getName()
                + " register=" + register.getName()
                + " observer=" + observerType.getName());
        rememberAgent(agentInstance);
    }

    /** A new MyDevices generation has not re-added the bridge card yet; drop the old lease. */
    private static void resetSpaceSession(Context context) {
        Handler target = listHandler();
        if (target == null) {
            resetSpaceSessionNow(context);
            return;
        }
        target.post(() -> resetSpaceSessionNow(context));
    }

    private static void resetSpaceSessionNow(Context context) {
        boolean keepHealth = false;
        try {
            android.os.Bundle display = bandDisplay(context);
            String health = display == null ? "" : cardId(text(display.getString("mac", "")));
            keepHealth = !health.isEmpty() && Boolean.TRUE.equals(cardInSpaceDb(context, health));
        } catch (Throwable ignored) {
        }
        try {
            android.os.Bundle extras = new android.os.Bundle();
            extras.putLong("sinceMs", android.os.Process.getStartElapsedRealtime());
            extras.putBoolean("keepHealth", keepHealth);
            android.os.Bundle result = context.getContentResolver().call(
                    DeviceCardProvider.URI, "spaceSessionReset", null, extras);
            boolean cleared = result != null && result.getBoolean("cleared");
            HookRuntime.log("DEVICE_CARD_SESSION_RESET cleared=" + cleared);
        } catch (Throwable failure) {
            HookRuntime.log("DEVICE_CARD_SESSION_RESET_UNAVAILABLE "
                    + failure.getClass().getSimpleName());
        }
        if (keepHealth) reportHealthSpace(context, true);
    }

    private static void rememberAgent(Object instance) {
        if (instance == null) return;
        Runnable ensure = ensureObserverTick;
        if (ensure == null) return;
        Handler handler = agentHandler();
        handler.removeCallbacks(ensure);
        handler.postDelayed(ensure, 500L);
    }

    private static synchronized Handler agentHandler() {
        if (agentHandler == null) {
            agentHandler = new Handler(HookRuntime.thread("band-device-agent").getLooper());
        }
        return agentHandler;
    }

    private static Handler listHandler;
    private static String lastListState;

    private static synchronized Handler listHandler() {
        if (listHandler == null) {
            listHandler = new Handler(HookRuntime.thread("band-device-list").getLooper());
        }
        return listHandler;
    }

    /** The rendered card list is the ground truth for whether Health already shows this band. */
    private static void hookDeviceCardList(Context context, ClassLoader loader) {
        Class<?> activity;
        try {
            activity = Class.forName(
                    "com.oplus.mydevices.deviceui.devicecard.DeviceCardHomeActivity", false, loader);
        } catch (Throwable missing) {
            return;
        }
        Method setter = null;
        for (Method method : activity.getDeclaredMethods()) {
            if (!"s1".equals(method.getName())) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 3 && params[0] == List.class
                    && params[1] == boolean.class && params[2] == boolean.class) {
                setter = method;
                break;
            }
        }
        if (setter == null) {
            HookRuntime.log("DEVICE_CARD_LIST_HOOK_UNAVAILABLE");
            return;
        }
        XposedBridge.hookMethod(setter, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.args[0] instanceof List<?> list)) return;
                List<Object> copy = new ArrayList<>(list);
                listHandler().post(() -> reportCardList(context, copy));
            }
        });
        HookRuntime.log("DEVICE_CARD_LIST_HOOK s1");
    }

    private static void reportCardList(Context context, List<Object> items) {
        String mac = "";
        String name = "";
        String modelId = "";
        String deviceId = "";
        try {
            android.os.Bundle display = context.getContentResolver().call(
                    DeviceCardProvider.URI, "bandDisplay", null, null);
            if (display != null) {
                mac = text(display.getString("mac", ""));
                name = text(display.getString("name", ""));
                modelId = text(display.getString("modelId", ""));
                deviceId = text(display.getString("deviceId", ""));
            }
        } catch (Throwable failure) {
            HookRuntime.log("DEVICE_CARD_LIST_DISPLAY_UNAVAILABLE "
                    + failure.getClass().getSimpleName());
            return;
        }
        if (mac.isEmpty()) return;
        String healthId = cardId(mac);
        String normalizedName = name.replace(" ", "");
        boolean health = false;
        boolean bridge = false;
        String sample = "";
        for (Object item : items) {
            String id = stringMethod(item, "getId");
            String pkg = stringMethod(item, "getPackageName");
            String itemName = stringMethod(item, "getName");
            String itemModel = stringMethod(item, "getModelId");
            boolean ours = PACKAGE.equals(pkg)
                    || (!deviceId.isEmpty() && deviceId.equals(id))
                    || id.startsWith("miband11_");
            boolean sameBand = healthId.equals(id)
                    || (!modelId.isEmpty() && modelId.equals(itemModel))
                    || (!normalizedName.isEmpty()
                    && normalizedName.equals(itemName.replace(" ", "")));
            if (ours) bridge = true;
            else if (sameBand) health = true;
            if (sample.isEmpty() && (ours || sameBand)) {
                sample = "id=" + id + " pkg=" + pkg + " model=" + itemModel + " name=" + itemName;
            }
        }
        String state = "health=" + health + " bridge=" + bridge + " size=" + items.size();
        if (!state.equals(lastListState)) {
            lastListState = state;
            HookRuntime.log("DEVICE_CARD_LIST " + state
                    + (sample.isEmpty() ? "" : " " + sample));
        }
        try {
            android.os.Bundle extras = new android.os.Bundle();
            extras.putBoolean("present", health);
            context.getContentResolver().call(DeviceCardProvider.URI, "spaceHealthCard", null, extras);
        } catch (Throwable failure) {
            HookRuntime.log("DEVICE_CARD_LIST_REPORT_UNAVAILABLE "
                    + failure.getClass().getSimpleName());
        }
    }

    /**
     * The control-center card provider renders each card through {@code call(method, cardId, ...)}.
     * Its card id is the same id stored in {@code device_cards.db}, so this is the earliest signal
     * that Health's own card is really on screen. Renew the defer lease from it instead of waiting
     * for the device-space home page to be opened.
     */
    private static void hookQuickCards(Context context, ClassLoader loader) {
        Class<?> provider;
        Method target;
        try {
            provider = Class.forName(
                    "com.oplus.mydevices.quickapp.provider.DeviceQuickAppCardWidgetProvider",
                    false, loader);
            target = provider.getDeclaredMethod("call", String.class, String.class,
                    android.os.Bundle.class);
        } catch (Throwable missing) {
            HookRuntime.log("DEVICE_CARD_QUICK_HOOK_UNAVAILABLE");
            return;
        }
        XposedBridge.hookMethod(target, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length < 2) return;
                String method = param.args[0] instanceof String text ? text : "";
                String card = param.args[1] instanceof String text ? text : "";
                if (card.isEmpty()) return;
                android.os.Bundle display = bandDisplay(context);
                if (display == null) return;
                String health = cardId(text(display.getString("mac", "")));
                if (health.isEmpty() || !health.equalsIgnoreCase(card)) return;
                if ("com.oplus.mydevices.onCardDestroy".equals(method)) {
                    reportHealthSpace(context, false);
                } else if ("com.oplus.mydevices.onCardCreate".equals(method)
                        || "com.oplus.mydevices.onCardShow".equals(method)
                        || "com.oplus.mydevices.getCardData".equals(method)) {
                    reportHealthSpace(context, true);
                }
            }
        });
        HookRuntime.log("DEVICE_CARD_QUICK_HOOK call");
    }

    private static volatile android.os.Bundle bandDisplayCache;
    private static volatile long bandDisplayAtMs;
    private static final long BAND_DISPLAY_TTL_MS = 30_000L;

    private static android.os.Bundle bandDisplay(Context context) {
        long now = android.os.SystemClock.elapsedRealtime();
        android.os.Bundle cached = bandDisplayCache;
        if (cached != null && now >= bandDisplayAtMs
                && now - bandDisplayAtMs < BAND_DISPLAY_TTL_MS) {
            return cached;
        }
        try {
            android.os.Bundle display = context.getContentResolver().call(
                    DeviceCardProvider.URI, "bandDisplay", null, null);
            if (display != null) {
                bandDisplayCache = display;
                bandDisplayAtMs = now;
                return display;
            }
        } catch (Throwable ignored) {
        }
        return cached;
    }

    private static volatile Boolean lastHealthSpace;
    private static volatile long lastHealthSpaceAtMs;
    private static volatile long lastHealthDbCheckMs;

    private static void reportHealthSpace(Context context, boolean present) {
        long now = android.os.SystemClock.elapsedRealtime();
        Boolean before = lastHealthSpace;
        if (before != null && before == present && now - lastHealthSpaceAtMs < 30_000L) return;
        try {
            android.os.Bundle extras = new android.os.Bundle();
            extras.putBoolean("present", present);
            context.getContentResolver().call(DeviceCardProvider.URI, "spaceHealthCard", null, extras);
            lastHealthSpace = present;
            lastHealthSpaceAtMs = now;
            if (before == null || before != present) {
                HookRuntime.log("DEVICE_CARD_HEALTH_SPACE present=" + present);
            }
        } catch (Throwable failure) {
            HookRuntime.log("DEVICE_CARD_HEALTH_SPACE_UNAVAILABLE "
                    + failure.getClass().getSimpleName());
        }
    }

    /** Renews the defer lease from the card database so it does not expire between renders. */
    private static void refreshHealthFromDb(Context context) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (now - lastHealthDbCheckMs < 60_000L) return;
        lastHealthDbCheckMs = now;
        android.os.Bundle display = bandDisplay(context);
        if (display == null) return;
        String health = cardId(text(display.getString("mac", "")));
        if (health.isEmpty()) return;
        Boolean present = cardInSpaceDb(context, health);
        if (present != null) reportHealthSpace(context, present);
    }

    private static Boolean cardInSpaceDb(Context context, String cardId) {
        if (cardId == null || cardId.isEmpty()) return Boolean.FALSE;
        java.io.File file = context.getDatabasePath("device_cards.db");
        if (!file.isFile()) return Boolean.FALSE;
        try (android.database.sqlite.SQLiteDatabase db =
                     android.database.sqlite.SQLiteDatabase.openDatabase(file.getPath(), null,
                             android.database.sqlite.SQLiteDatabase.OPEN_READONLY);
             android.database.Cursor cursor = db.query("devices", new String[]{"device_id"},
                     "device_id=?", new String[]{cardId}, null, null, null)) {
            return cursor != null && cursor.moveToFirst();
        } catch (Throwable failure) {
            HookRuntime.log("DEVICE_CARD_DB_UNAVAILABLE " + failure.getClass().getSimpleName());
            return null;
        }
    }

    private static String stringMethod(Object target, String name) {
        try {
            Object value = XposedHelpers.callMethod(target, name);
            return value == null ? "" : String.valueOf(value);
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String cardId(String mac) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("MD5")
                    .digest(mac.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte value : digest) hex.append(String.format(java.util.Locale.US, "%02x", value & 0xff));
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException missing) {
            return "";
        }
    }

    /** Device space reads this cache. The method is {@code j} on 16 and {@code f} on 17; the return type stayed. */
    private static Method cacheList(Class<?> manager) {
        Method found = null;
        for (Method method : manager.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getParameterCount() != 0) continue;
            if (!CopyOnWriteArrayList.class.isAssignableFrom(method.getReturnType())) continue;
            if (found != null) throw new IllegalStateException("DEVICE_CARD_CACHE_AMBIGUOUS");
            found = method;
        }
        if (found == null) throw new IllegalStateException("DEVICE_CARD_CACHE_MISSING");
        return found;
    }

    /** 17 uses the stable name. 16 has one {@code (String, interface)} register method, and the second argument is the observer. */
    private static Method registerMethod(Class<?> agent) throws NoSuchMethodException {
        for (Method method : agent.getDeclaredMethods()) {
            if ("addDeviceObserver".equals(method.getName()) && method.getParameterCount() == 2
                    && method.getParameterTypes()[0] == String.class
                    && method.getParameterTypes()[1].isInterface()) return method;
        }
        Method found = null;
        for (Method method : agent.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 2 && params[0] == String.class && params[1].isInterface()) {
                if (found != null) throw new IllegalStateException("DEVICE_CARD_REGISTER_AMBIGUOUS");
                found = method;
            }
        }
        if (found == null) throw new NoSuchMethodException("DEVICE_CARD_REGISTER_MISSING");
        return found;
    }

    /**
     * 17 names this {@code removeDeviceObserver}. On 16 the unregister method is the only non-final
     * {@code (String)void} ({@code d}). {@code n} has the same signature and is final, so it is not the unregister.
     */
    private static Method unregisterMethod(Class<?> agent) throws NoSuchMethodException {
        Method named = method(agent, "removeDeviceObserver", String.class);
        if (named != null) return named;
        Method found = null;
        for (Method method : agent.getDeclaredMethods()) {
            int flags = method.getModifiers();
            if (Modifier.isStatic(flags) || Modifier.isFinal(flags) || method.getReturnType() != void.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 1 || params[0] != String.class) continue;
            if (found != null) throw new IllegalStateException("DEVICE_CARD_UNREGISTER_AMBIGUOUS");
            found = method;
        }
        if (found == null) throw new NoSuchMethodException("DEVICE_CARD_UNREGISTER_MISSING");
        return found;
    }

    private static Method callback(Class<?> observer, String stableName, Class<?>... params) throws NoSuchMethodException {
        Method named = method(observer, stableName, params);
        if (named != null) return named;
        for (Method method : observer.getMethods()) {
            if (method.getReturnType() != void.class) continue;
            Class<?>[] actual = method.getParameterTypes();
            if (actual.length != params.length) continue;
            boolean same = true;
            for (int i = 0; i < params.length; i++) if (actual[i] != params[i]) same = false;
            if (same) return method;
        }
        throw new NoSuchMethodException("DEVICE_CARD_CALLBACK_MISSING");
    }

    /** Add and update are both {@code (String)void}. 17 names them. 16 declares {@code b} as add and {@code c} as update. */
    private static Method singleStringCallback(Class<?> observer, String stableName, boolean add) throws NoSuchMethodException {
        Method named = method(observer, stableName, String.class);
        if (named != null) return named;
        ArrayList<Method> found = new ArrayList<>();
        for (Method method : observer.getMethods()) {
            if (method.getDeclaringClass() == Object.class || method.getReturnType() != void.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 1 && params[0] == String.class) found.add(method);
        }
        found.sort(Comparator.comparing(Method::getName));
        if (found.size() != 2) throw new NoSuchMethodException("DEVICE_CARD_CALLBACK_AMBIGUOUS");
        return add ? found.get(0) : found.get(1);
    }

    private static Method method(Class<?> type, String name, Class<?>... params) {
        try {
            return type.getDeclaredMethod(name, params);
        } catch (NoSuchMethodException ignored) {
            try {
                return type.getMethod(name, params);
            } catch (NoSuchMethodException missing) {
                return null;
            }
        }
    }



    /**
     * A control-center tap ends in {@code startActivity}. The redirect matches the detail action and the band id,
     * then points the intent at the Health panel registered for that action, so one build's obfuscated class is not pinned.
     */
    private static void hookDetailJump(Context context) {
        XposedBridge.hookAllMethods(Instrumentation.class, "execStartActivity", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null) return;
                for (Object arg : param.args) {
                    if (!(arg instanceof Intent intent)) continue;
                    if (NativePanel.redirect(context, intent)) HookRuntime.log("DETAIL_JUMP_NATIVE");
                    return;
                }
            }
        });
    }

    /**
     * Control-center and device-space card taps end in {@code QuickAppCardAction.A(deviceId)}. The bridge
     * has no CardCapabilityProvider, so the stock path aborts before starting the detail intent.
     */
    private static void hookCardClick(Context context, ClassLoader loader) {
        Class<?> action;
        try {
            action = Class.forName(
                    "com.oplus.mydevices.quickapp.action.QuickAppCardAction", false, loader);
        } catch (Throwable missing) {
            HookRuntime.log("DETAIL_CARD_CLICK_HOOK_UNAVAILABLE");
            return;
        }
        Method target = null;
        for (Method method : action.getDeclaredMethods()) {
            if (method.getReturnType() != android.os.Bundle.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length == 1 && params[0] == String.class) {
                target = method;
                break;
            }
        }
        if (target == null) {
            HookRuntime.log("DETAIL_CARD_CLICK_HOOK_UNAVAILABLE");
            return;
        }
        XposedBridge.hookMethod(target, new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (param.args == null || param.args.length == 0) return;
                if (!(param.args[0] instanceof String deviceId)
                        || !NativePanel.bandDevice(deviceId)) return;
                try {
                    Intent intent = new Intent(NativePanel.PANEL);
                    intent.addCategory(Intent.CATEGORY_DEFAULT);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    intent.putExtra("device_id", deviceId);
                    if (!NativePanel.redirect(context, intent)) return;
                    context.startActivity(intent);
                    param.setResult(new android.os.Bundle());
                    HookRuntime.log("DETAIL_JUMP_NATIVE");
                } catch (Throwable failure) {
                    HookRuntime.log("DETAIL_JUMP_UNAVAILABLE "
                            + failure.getClass().getSimpleName());
                }
            }
        });
        HookRuntime.log("DETAIL_CARD_CLICK_HOOK " + target.getName());
    }

    /**
     * Device center looks up the icon plugin by the package that provides the device.
     * The bridge package has no plugin, so the lookup falls through to the default phone picture.
     * When the row is this band, the package becomes Health's, and the icons Health already registered are used.
     */
    private static void hookIconPackage(ClassLoader loader) {
        Class<?> type;
        try {
            type = Class.forName("com.oplus.mydevices.domain.entities.device.DeviceInfoKt", false, loader);
        } catch (ClassNotFoundException missing) {
            HookRuntime.log("ICON_PACKAGE_HOOK_UNAVAILABLE");
            return;
        }
        Method found = null;
        for (Method method : type.getDeclaredMethods()) {
            if (!Modifier.isStatic(method.getModifiers()) || method.getReturnType() != String.class) continue;
            Class<?>[] params = method.getParameterTypes();
            if (params.length != 1 || params[0].isPrimitive()) continue;
            String name = method.getName();
            if (!name.contains("Plugin") && !name.contains("plugin") && !name.contains("Package")) continue;
            found = method;
            if ("getPluginLookupPackage".equals(name)) break;
        }
        if (found == null) {
            HookRuntime.log("ICON_PACKAGE_HOOK_UNAVAILABLE");
            return;
        }
        XposedBridge.hookMethod(found, new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || param.args.length == 0 || !ourBand(param.args[0])) return;
                param.setResult(NativePanel.HEALTH);
            }
        });
        HookRuntime.log("ICON_PACKAGE_HOOK " + found.getName());
    }

    private static boolean ourBand(Object device) {
        if (device == null) return false;
        for (String name : new String[]{"getDeviceAppPackage", "getPackageName"}) {
            try {
                if (PACKAGE.equals(String.valueOf(XposedHelpers.callMethod(device, name)))) return true;
            } catch (Throwable ignored) { }
        }
        for (String name : new String[]{"getMyDeviceId", "getDeviceId", "getId"}) {
            try {
                String id = String.valueOf(XposedHelpers.callMethod(device, name));
                if (id.startsWith("miband11_")) return true;
            } catch (Throwable ignored) { }
        }
        return false;
    }

    /**
     * The placeholder method is {@code (String, DeviceType, Integer) -> int}. The class name changes by version.
     * With no plugin registered it returns {@code icon_default_device}. A band uses {@code default_wristband};
     * a watch shape uses {@code default_watch}.
     */
    private static void hookPlaceholderIcon(Context context, ClassLoader loader) {
        Class<?> deviceType;
        try {
            deviceType = Class.forName("com.oplus.mydevices.domain.entities.device.DeviceType", false, loader);
        } catch (ClassNotFoundException missing) {
            HookRuntime.log("ICON_PLACEHOLDER_HOOK_UNAVAILABLE");
            return;
        }
        int watch = context.getResources().getIdentifier("default_watch", "drawable", "com.heytap.mydevices");
        int band = context.getResources().getIdentifier("default_wristband", "drawable", "com.heytap.mydevices");
        if (watch == 0 && band == 0) {
            HookRuntime.log("ICON_PLACEHOLDER_HOOK_UNAVAILABLE");
            return;
        }
        int hooked = 0;
        android.content.pm.ApplicationInfo info = context.getApplicationInfo();
        java.util.List<String> apks = new java.util.ArrayList<>();
        if (info.sourceDir != null) apks.add(info.sourceDir);
        if (info.splitSourceDirs != null) {
            for (String split : info.splitSourceDirs) apks.add(split);
        }
        for (String apk : apks) {
            try {
                for (String name : DexAnchors.classNames(apk)) {
                    if (!name.startsWith("aa.") || name.indexOf('$') >= 0 || name.length() > 6) continue;
                    Class<?> type;
                    try {
                        type = Class.forName(name, false, loader);
                    } catch (Throwable ignored) {
                        continue;
                    }
                    for (Method method : type.getDeclaredMethods()) {
                        if (method.getReturnType() != int.class) continue;
                        Class<?>[] params = method.getParameterTypes();
                        if (params.length != 3 || params[0] != String.class || params[1] != deviceType
                                || params[2] != Integer.class) continue;
                        XposedBridge.hookMethod(method, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam param) {
                                int icon = placeholderIcon(param.args, watch, band);
                                if (icon == 0) return;
                                param.setResult(icon);
                            }
                        });
                        hooked++;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        HookRuntime.log(hooked == 0 ? "ICON_PLACEHOLDER_HOOK_UNAVAILABLE" : "ICON_PLACEHOLDER_HOOK " + hooked);
    }

    /**
     * Device space rewrites a picture URL to its own file provider, using the last path segment.
     * The picture is copied into that cache file. Returning another app's file descriptor here
     * takes down the whole device-space process.
     */
    private static void hookCardIcon(Context context, ClassLoader loader) {
        try {
            Class<?> provider = Class.forName(
                    "com.oplus.mydevices.quickapp.provider.DeviceQuickAppCardWidgetProvider", false, loader);
            XposedHelpers.findAndHookMethod(provider, "openFile", android.net.Uri.class, String.class,
                    new XC_MethodHook() {
                        @Override protected void beforeHookedMethod(MethodHookParam param) {
                            android.net.Uri uri = (android.net.Uri) param.args[0];
                            java.util.List<String> segments = uri == null ? java.util.List.of() : uri.getPathSegments();
                            if (segments.isEmpty() || !segments.get(0).matches("miband-body-\\d+\\.png")) return;
                            try {
                                android.os.Bundle display = context.getContentResolver().call(
                                        DeviceCardProvider.URI, "bandDisplay", null, null);
                                if (display == null) return;
                                String image = display.getString("imageUri", "");
                                if (image == null || !image.startsWith("content://" + DeviceCardProvider.AUTHORITY + "/")) return;
                                java.io.File dir = new java.io.File(context.getCacheDir(), "device_image");
                                java.io.File dest = new java.io.File(dir, segments.get(0));
                                if (dest.isFile() && dest.length() > 0) return;
                                if (!dir.isDirectory() && !dir.mkdirs()) return;
                                try (java.io.InputStream in = context.getContentResolver().openInputStream(
                                        android.net.Uri.parse(image));
                                     java.io.OutputStream out = new java.io.FileOutputStream(dest)) {
                                    if (in == null) return;
                                    byte[] buffer = new byte[8192];
                                    int read;
                                    while ((read = in.read(buffer)) >= 0) out.write(buffer, 0, read);
                                }
                            } catch (Throwable failure) {
                                HookRuntime.log("SPACE_IMAGE_UNAVAILABLE " + failure.getClass().getSimpleName());
                            }
                        }
                    });
            HookRuntime.log("SPACE_IMAGE_HOOK openFile");
        } catch (Throwable failure) {
            HookRuntime.log("SPACE_IMAGE_HOOK_UNAVAILABLE " + failure.getClass().getSimpleName());
        }
    }

    /** The card the user sees belongs to Health. Its picture URL is replaced with the preview. */
    private static void hookCardPicture(Context context, ClassLoader loader) {
        try {
            Class<?> info = Class.forName(
                    "com.oplus.mydevices.domain.entities.device.DeviceInfo", false, loader);
            XposedHelpers.findAndHookMethod(info, "getDevicePictureUrl", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    String image = pictureFor(context, param.thisObject);
                    if (!image.isEmpty()) param.setResult(image);
                }
            });
            HookRuntime.log("SPACE_PICTURE_HOOK getDevicePictureUrl");
        } catch (Throwable failure) {
            HookRuntime.log("SPACE_PICTURE_HOOK_UNAVAILABLE " + failure.getClass().getSimpleName());
        }
    }

    static final long PICTURE_CACHE_TTL_MS = 30_000L;
    private static volatile PictureCache pictureCache;

    record PictureCache(String mac, String uri, long atMs) {
        boolean fresh(long nowMs, long ttlMs) {
            return atMs >= 0 && nowMs >= atMs && (nowMs - atMs) < ttlMs;
        }
    }

    static void invalidatePictureCache() {
        pictureCache = null;
    }

    private static PictureCache updatePictureCache(android.os.Bundle display, long nowMs) {
        PictureCache prev = pictureCache;
        String mac = prev == null ? "" : prev.mac();
        String uri = prev == null ? "" : prev.uri();
        if (display != null) {
            String rawMac = display.getString("mac", "");
            String rawUri = display.getString("imageUri", "");
            mac = rawMac == null ? "" : rawMac;
            uri = rawUri == null ? "" : rawUri;
        }
        PictureCache next = new PictureCache(mac, uri, nowMs);
        pictureCache = next;
        return next;
    }

    private static String pictureFor(Context context, Object device) {
        try {
            long now = android.os.SystemClock.elapsedRealtime();
            PictureCache current = pictureCache;
            if (current == null || !current.fresh(now, PICTURE_CACHE_TTL_MS)) {
                android.os.Bundle display = context.getContentResolver().call(
                        DeviceCardProvider.URI, "bandDisplay", null, null);
                current = updatePictureCache(display, now);
            }
            if (current.uri().isEmpty() || current.mac().isEmpty()) return "";
            String mac = String.valueOf(XposedHelpers.callMethod(device, "getMac"));
            if (!io.github.zhushao233.mibandoplusbridge.fly.data.MacIds.same(current.mac(), mac)) return "";
            return current.uri();
        } catch (Throwable failure) {
            return "";
        }
    }

    private static int placeholderIcon(Object[] args, int watch, int band) {
        if (args == null || args.length < 2 || args[1] == null) return 0;
        String pkg = args[0] instanceof String text ? text : "";
        if (!PACKAGE.equals(pkg) && !NativePanel.HEALTH.equals(pkg)) return 0;
        try {
            String typeName = String.valueOf(XposedHelpers.callMethod(args[1], "getTypeName"));
            if ("wristband".equals(typeName)) return band != 0 ? band : watch;
            if ("watch".equals(typeName)) return watch != 0 ? watch : band;
        } catch (Throwable ignored) {
            return 0;
        }
        return 0;
    }


    private static synchronized void register(Context context, Object observer,
                                               Method removed, Method added, Method updated) {
        if (active != null && active.observer == observer) return;
        unregister();
        HookRuntime.carry(CARRIED_OBSERVER, observer);
        HandlerThread thread = new HandlerThread("band-device-card-observer");
        thread.start();
        ObserverSession session = new ObserverSession(context.getApplicationContext(), observer,
                removed, added, updated, thread);
        active = session;
        try {
            session.context.getContentResolver().registerContentObserver(DeviceCardProvider.URI, false, session.changes);
            session.handler.post(session::refresh);
        } catch (RuntimeException unavailable) {
            active = null;
            session.thread.quitSafely();
            HookRuntime.log("DEVICE_CARD_OBSERVER_UNAVAILABLE", unavailable);
        }
    }

    private static synchronized void unregister() {
        ObserverSession session = active;
        active = null;
        if (session != null) {
            session.context.getContentResolver().unregisterContentObserver(session.changes);
            session.handler.removeCallbacksAndMessages(null);
            session.thread.quitSafely();
        }
    }

    private static final long[] REFRESH_RETRY_DELAYS_MS = {
            2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L, 15_000L, 15_000L
    };

    static long refreshRetryDelayMs(int attempt) {
        if (attempt < 0 || attempt >= REFRESH_RETRY_DELAYS_MS.length) return -1L;
        return REFRESH_RETRY_DELAYS_MS[attempt];
    }

    private record Snapshot(String id, long revision) {}

    private static final class ObserverSession {
        final Context context;
        final Object observer;
        final Method removed;
        final Method added;
        final Method updated;
        final HandlerThread thread;
        final Handler handler;
        final ContentObserver changes;
        final Runnable retryRefresh = this::refresh;
        Snapshot last;
        String withdrawn;
        int retryAttempt;

        ObserverSession(Context context, Object observer, Method removed, Method added,
                        Method updated, HandlerThread thread) {
            this.context = context;
            this.observer = observer;
            this.removed = removed;
            this.added = added;
            this.updated = updated;
            this.thread = thread;
            handler = new Handler(thread.getLooper());
            changes = new ContentObserver(handler) {
                @Override public void onChange(boolean selfChange) {
                    handler.removeCallbacks(retryRefresh);
                    retryAttempt = 0;
                    refresh();
                }
            };
        }

        void refresh() {
            if (active != this) return;
            // Renew the Health-card lease before deciding whether to publish the bridge row.
            refreshHealthFromDb(context);
            try (Cursor cursor = context.getContentResolver().query(DeviceCardProvider.URI,
                    new String[]{"device_id", "device_data"}, null, null, null)) {
                if (cursor == null) {
                    scheduleRetry();
                    return;
                }
                retryAttempt = 0;
                handler.removeCallbacks(retryRefresh);
                Snapshot now = null;
                if (cursor.moveToFirst()) {
                    String id = cursor.getString(0);
                    if (id != null && !id.isBlank()) {
                        now = new Snapshot(id, new JSONObject(cursor.getString(1)).optLong("revision"));
                    }
                }
                if (active != this) return;
                Snapshot before = last;
                // Hot reload drops this session. The host still shows the card the previous generation added.
                if (before == null) {
                    Object remembered = HookRuntime.carried(CARRIED_CARD);
                    if (remembered instanceof String id && !id.isBlank()) before = new Snapshot(id, Long.MIN_VALUE);
                }
                if (now == null && before == null) before = published();
                if (before != null && (now == null || !before.id().equals(now.id()))
                        && !before.id().equals(withdrawn)) {
                    invalidatePictureCache();
                    removed.invoke(observer, before.id(), false, PACKAGE);
                    withdrawn = before.id();
                    HookRuntime.carry(CARRIED_CARD, null);
                }
                if (now != null) {
                    withdrawn = null;
                    HookRuntime.carry(CARRIED_CARD, now.id());
                    if (before == null || !before.id().equals(now.id())) {
                        invalidatePictureCache();
                        added.invoke(observer, now.id());
                    } else if (before.revision() != now.revision()) {
                        invalidatePictureCache();
                        updated.invoke(observer, now.id());
                    }
                }
                last = now;
            } catch (Exception unavailable) {
                HookRuntime.log("DEVICE_CARD_OBSERVER_UNAVAILABLE", unavailable);
                scheduleRetry();
            }
        }

        private void scheduleRetry() {
            if (active != this) return;
            long delayMs = refreshRetryDelayMs(retryAttempt);
            if (delayMs < 0) return;
            retryAttempt++;
            handler.removeCallbacks(retryRefresh);
            handler.postDelayed(retryRefresh, delayMs);
        }

        /** The registered band, even when the card query is empty because Health already has one. */
        private Snapshot published() {
            try {
                android.os.Bundle display = context.getContentResolver().call(
                        DeviceCardProvider.URI, "bandDisplay", null, null);
                if (display != null) updatePictureCache(display, android.os.SystemClock.elapsedRealtime());
                if (display == null || !display.getBoolean("registered", false)) return null;
                String id = display.getString("deviceId", "");
                if (id == null || id.isBlank()) return null;
                return new Snapshot(id, Long.MIN_VALUE);
            } catch (RuntimeException unavailable) {
                return null;
            }
        }
    }
}
