// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.util.Log;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;

/** Asks the running OHealth music controller to refresh or handle a band key. */
public final class NativeMusic {
    public static final String ACTION = "io.github.zhushao233.mibandoplusbridge.fly.MUSIC";
    private static final String HEALTH = "com.heytap.health";
    private static final ComponentName HEALTH_SERVICE = new ComponentName(
            HEALTH, "com.heytap.health.rpc.host.HealthRpcMsgService");

    private NativeMusic() {}

    public static void onBandCommand(Context context, XiaomiProto.Command command) {
        if (command == null || command.getType() != 18) return;
        int subtype = command.getSubtype();
        if (subtype == 0) {
            if (!PhoneMusic.handle(0, 0, true)) dispatch(context, 0, 0, true);
        } else if (subtype == 2 && command.hasMusic() && command.getMusic().hasMediaKey()) {
            var key = command.getMusic().getMediaKey();
            if (!PhoneMusic.handle(key.getKey(), key.getVolume(), false)) {
                dispatch(context, key.getKey(), key.getVolume(), false);
            }
        }
    }

    public static void requestRefresh(Context context) {
        if (!PhoneMusic.handle(0, 0, true)) dispatch(context, 0, 0, true);
    }

    /** Same pause key the band sends. Listener first, then the Health controller. */
    public static void pause(Context context) {
        if (!PhoneMusic.handle(1, 0, false)) dispatch(context, 1, 0, false);
    }

    /** Routes a MiLink audio action through OHealth's music controller. */
    public static boolean handleDeviceCenter(Context context,
                                             io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterAudioPlan.Action action,
                                             int value) {
        if (context == null || action == null) return false;
        return switch (action) {
            case PLAY -> dispatch(context, 0, 0, false);
            case PAUSE -> dispatch(context, 1, 0, false);
            case PREVIOUS -> dispatch(context, 3, 0, false);
            case NEXT -> dispatch(context, 4, 0, false);
            case VOLUME -> false;
            case SEEK -> dispatchSeek(context, value);
            default -> false;
        };
    }

    private static boolean dispatchSeek(Context context, int deltaSeconds) {
        Intent event = new Intent(ACTION).setPackage(HEALTH)
                .putExtra("refresh", false)
                .putExtra("key", 2)
                .putExtra("seekSeconds", deltaSeconds);
        return send(context, event, "MUSIC_KEY key=2 dc");
    }

    private static boolean dispatch(Context context, int key, int volume, boolean refresh) {
        Context app = context.getApplicationContext();
        Intent event = new Intent(ACTION).setPackage(HEALTH)
                .putExtra("refresh", refresh)
                .putExtra("key", key)
                .putExtra("volume", volume);
        return send(app, event, refresh ? null : "MUSIC_KEY " + key);
    }

    private static boolean send(Context context, Intent event, String logLine) {
        Context app = context.getApplicationContext();
        if (app == null) return false;
        try {
            boolean bound = app.bindService(new Intent().setComponent(HEALTH_SERVICE), new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName name, IBinder binder) {
                    app.sendBroadcast(event);
                    if (logLine != null) Log.i("OplusBandBridge", logLine);
                    try { app.unbindService(this); } catch (RuntimeException ignored) { }
                }

                @Override public void onServiceDisconnected(ComponentName name) { }
            }, Context.BIND_AUTO_CREATE);
            if (!bound) {
                Log.i("OplusBandBridge", "MUSIC native unavailable");
                io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(context, "MUSIC_NATIVE unavailable");
            }
            return bound;
        } catch (RuntimeException unavailable) {
            Log.i("OplusBandBridge", "MUSIC native unavailable");
            io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(context, "MUSIC_NATIVE unavailable");
            return false;
        }
    }
}
