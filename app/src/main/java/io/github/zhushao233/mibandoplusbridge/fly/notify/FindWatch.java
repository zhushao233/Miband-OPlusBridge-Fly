// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import android.content.Intent;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandSystemCommand;
import nodomain.freeyourgadget.gadgetbridge.proto.xiaomi.XiaomiProto;

/** Mirrors a band-side find-watch stop back to the phone UI. */
public final class FindWatch {
    public static final String ACTION_STATE = "io.github.zhushao233.mibandoplusbridge.fly.FIND_WATCH_STATE";
    public static final String EXTRA_RINGING = "ringing";
    private static final String HEALTH = "com.heytap.health";

    private FindWatch() {}

    public static void onBandCommand(Context context, XiaomiProto.Command command) {
        if (BandSystemCommand.findWatchState(command) != BandSystemCommand.FindWatch.STOP) return;
        SessionLog.line(context, "FIND_WATCH_STOP source=band");
        broadcast(context, false);
    }

    private static void broadcast(Context context, boolean ringing) {
        if (context == null) return;
        Context app = context.getApplicationContext() == null
                ? context : context.getApplicationContext();
        Intent state = new Intent(ACTION_STATE).putExtra(EXTRA_RINGING, ringing);
        app.sendBroadcast(new Intent(state).setPackage(HEALTH));
        app.sendBroadcast(new Intent(state).setPackage(app.getPackageName()));
    }
}
