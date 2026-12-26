// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.Manifest;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterAudioPlan;
import io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterDevice;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandDeviceCenterCommand;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Executes the band MiLink audio controls against Android media sessions and A2DP routing. */
public final class DeviceCenterAudioBridge {
    private static final Object LOCK = new Object();
    private static Context app;
    private static BluetoothAdapter adapter;
    private static BluetoothA2dp a2dp;
    private static boolean proxyRequested;
    private static boolean pendingPhone;
    private static String pendingHeadset = "";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final BluetoothProfile.ServiceListener listener =
            new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profile, BluetoothProfile proxy) {
                    if (profile != BluetoothProfile.A2DP) return;
                    synchronized (LOCK) {
                        a2dp = (BluetoothA2dp) proxy;
                        applyPendingLocked();
                    }
                }

                @Override public void onServiceDisconnected(int profile) {
                    if (profile != BluetoothProfile.A2DP) return;
                    synchronized (LOCK) {
                        a2dp = null;
                        proxyRequested = false;
                    }
                }
            };

    private DeviceCenterAudioBridge() {}

    public static void handle(Context context, List<DeviceCenterDevice> devices,
                              BandDeviceCenterCommand.AudioControl control) {
        if (context == null || control == null) return;
        synchronized (LOCK) {
            Context application = context.getApplicationContext();
            app = application == null ? context : application;
        }
        DeviceCenterAudioPlan.Plan plan = DeviceCenterAudioPlan.plan(devices,
                control.deviceId(), control.command(), control.intValue(), control.stringValue());
        if (plan.action() == DeviceCenterAudioPlan.Action.UNSUPPORTED) {
            log("DC_AUDIO unsupported cmd=" + control.command()
                    + " id=" + shortHash(control.deviceId())
                    + " target=" + shortHash(control.stringValue()));
            return;
        }
        switch (plan.action()) {
            case VOLUME -> {
                boolean accepted = PhoneVolume.setAbsolute(context, plan.value());
                if (accepted) refreshAfterControl(context);
                log("DC_AUDIO action=" + plan.action() + " value=" + plan.value()
                        + " accepted=" + accepted);
            }
            case PLAY, PAUSE, SEEK, PREVIOUS, NEXT -> {
                boolean accepted = PhoneMusic.handleDeviceCenter(plan.action(), plan.value());
                if (!accepted) {
                    accepted = NativeMusic.handleDeviceCenter(context, plan.action(), plan.value());
                }
                if (accepted) refreshAfterControl(context);
                log("DC_AUDIO action=" + plan.action() + " value=" + plan.value()
                        + " accepted=" + accepted);
            }
            case ROUTE -> routeTo(plan.target());
            default -> { }
        }
    }

    private static void refreshAfterControl(Context context) {
        Context application = context.getApplicationContext();
        Context target = application == null ? context : application;
        MAIN.postDelayed(() -> {
            if (PhoneMusic.attached()) PhoneMusic.handle(0, 0, true);
            else NativeMusic.requestRefresh(target);
        }, 650L);
    }

    private static void routeTo(DeviceCenterDevice target) {
        if (target == null) return;
        if (target.kind() == DeviceCenterDevice.Kind.PHONE) {
            requestRoute(true, "");
            return;
        }
        if (target.kind() == DeviceCenterDevice.Kind.HEADSET) {
            requestRoute(false, target.name());
            return;
        }
        log("DC_AUDIO route-unsupported kind=" + target.kind() + " id=" + shortHash(target.id()));
    }

    private static void requestRoute(boolean toPhone, String headsetName) {
        synchronized (LOCK) {
            if (app == null) return;
            pendingPhone = toPhone;
            pendingHeadset = toPhone ? "" : (headsetName == null ? "" : headsetName);
            if (!ensureProxyLocked()) return;
            applyPendingLocked();
        }
    }

    private static boolean ensureProxyLocked() {
        if (app == null) return false;
        if (app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            log("DC_AUDIO denied");
            pendingHeadset = "";
            pendingPhone = false;
            return false;
        }
        if (adapter == null) {
            BluetoothManager manager = app.getSystemService(BluetoothManager.class);
            adapter = manager == null ? null : manager.getAdapter();
        }
        if (adapter == null || !adapter.isEnabled()) {
            log("DC_AUDIO bt-unavailable");
            pendingHeadset = "";
            pendingPhone = false;
            return false;
        }
        if (a2dp != null) return true;
        if (proxyRequested) {
            log("DC_AUDIO proxy-pending");
            return false;
        }
        try {
            proxyRequested = adapter.getProfileProxy(app, listener, BluetoothProfile.A2DP);
        } catch (RuntimeException unavailable) {
            proxyRequested = false;
            log("DC_AUDIO proxy-unavailable");
        }
        if (!proxyRequested) log("DC_AUDIO proxy-unavailable");
        return a2dp != null;
    }

    private static void applyPendingLocked() {
        if (a2dp == null) return;
        if (pendingPhone) {
            pendingPhone = false;
            Object result = invoke(a2dp, "setActiveDevice",
                    new Class<?>[]{BluetoothDevice.class}, new Object[]{null});
            log("DC_AUDIO route=phone ok=" + result);
            return;
        }
        String name = pendingHeadset;
        if (name == null || name.isBlank()) return;
        pendingHeadset = "";
        BluetoothDevice device = findHeadsetLocked(name);
        if (device == null) {
            log("DC_AUDIO route=headset match=false name=" + shortHash(name));
            return;
        }
        int state = BluetoothProfile.STATE_DISCONNECTED;
        try {
            state = a2dp.getConnectionState(device);
        } catch (RuntimeException ignored) { }
        if (state != BluetoothProfile.STATE_CONNECTED) {
            Object connected = invoke(a2dp, "connect",
                    new Class<?>[]{BluetoothDevice.class}, new Object[]{device});
            log("DC_AUDIO route=headset match=true state=" + state + " connect=" + connected);
            return;
        }
        Object active = invoke(a2dp, "setActiveDevice",
                new Class<?>[]{BluetoothDevice.class}, new Object[]{device});
        log("DC_AUDIO route=headset match=true state=" + state + " ok=" + active);
    }

    private static BluetoothDevice findHeadsetLocked(String name) {
        String wanted = normalize(name);
        if (wanted.isEmpty()) return null;
        BluetoothDevice exact = null;
        BluetoothDevice partial = null;
        Set<BluetoothDevice> bonded;
        try {
            bonded = adapter.getBondedDevices();
        } catch (RuntimeException denied) {
            return null;
        }
        if (bonded == null) return null;
        for (BluetoothDevice device : bonded) {
            if (device == null) continue;
            String candidate = normalize(deviceName(device));
            if (candidate.isEmpty()) candidate = normalize(aliasName(device));
            if (candidate.isEmpty()) continue;
            boolean connected = false;
            try {
                connected = a2dp != null
                        && a2dp.getConnectionState(device) == BluetoothProfile.STATE_CONNECTED;
            } catch (RuntimeException ignored) { }
            if (candidate.equals(wanted)) {
                if (connected) return device;
                if (exact == null) exact = device;
            } else if ((candidate.contains(wanted) || wanted.contains(candidate)) && partial == null) {
                partial = device;
            }
        }
        return exact != null ? exact : partial;
    }

    private static String deviceName(BluetoothDevice device) {
        try {
            String name = device.getName();
            return name == null ? "" : name;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String aliasName(BluetoothDevice device) {
        try {
            String alias = device.getAlias();
            return alias == null ? "" : alias;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String normalize(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int index = 0; index < value.length(); index++) {
            char item = Character.toLowerCase(value.charAt(index));
            if (Character.isLetterOrDigit(item)) out.append(item);
        }
        return out.toString();
    }

    private static Object invoke(BluetoothA2dp proxy, String name, Class<?>[] types, Object[] args) {
        try {
            Method method = BluetoothA2dp.class.getMethod(name, types);
            Object result = method.invoke(proxy, args);
            return result == null ? Boolean.FALSE : result;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return "unavailable:" + unavailable.getClass().getSimpleName();
        }
    }

    private static String shortHash(String value) {
        if (value == null || value.isBlank()) return "none";
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest, 0, 4);
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            return "00000000";
        }
    }

    private static void log(String line) {
        Context current = app;
        if (current != null) SessionLog.line(current, line);
    }
}
