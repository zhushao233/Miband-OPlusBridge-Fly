// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.content.Context;
import android.media.AudioManager;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import io.github.zhushao233.mibandoplusbridge.fly.devicecenter.DeviceCenterVolume;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/**
 * Applies MiLink volume percentages to STREAM_MUSIC.
 *
 * <p>ColorOS rejects direct volume changes from background host processes. Try the public API
 * once, then fall back to the already-granted root shell using the system volume command. Rapid
 * slider updates are coalesced on one daemon worker so only the newest pending value is applied.</p>
 */
public final class PhoneVolume {
    private static final Object LOCK = new Object();
    private static Context app;
    private static int pendingPercent = -1;
    private static boolean working;
    private static boolean directBlocked;

    private PhoneVolume() {}

    public static boolean setAbsolute(Context context, int percent) {
        if (context == null) return false;
        Context application = context.getApplicationContext();
        Context target = application == null ? context : application;
        int clamped = Math.max(0, Math.min(100, percent));
        synchronized (LOCK) {
            app = target;
            pendingPercent = clamped;
            if (working) return true;
            working = true;
        }
        Thread worker = new Thread(PhoneVolume::drain, "BandVolume");
        worker.setDaemon(true);
        try {
            worker.start();
        } catch (RuntimeException | LinkageError failure) {
            synchronized (LOCK) {
                working = false;
                pendingPercent = -1;
            }
            SessionLog.line(target, "DC_VOLUME worker-failed");
            return false;
        }
        return true;
    }

    private static void drain() {
        while (true) {
            int percent;
            Context context;
            synchronized (LOCK) {
                if (pendingPercent < 0) {
                    working = false;
                    return;
                }
                percent = pendingPercent;
                pendingPercent = -1;
                context = app;
            }
            try {
                apply(context, percent);
            } catch (RuntimeException | LinkageError failure) {
                if (context != null) {
                    SessionLog.line(context, "DC_VOLUME failed "
                            + failure.getClass().getSimpleName());
                }
            }
        }
    }

    private static void apply(Context context, int percent) {
        if (context == null) return;
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (audio == null) {
            SessionLog.line(context, "DC_VOLUME unavailable service");
            return;
        }
        int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        if (max <= 0) {
            SessionLog.line(context, "DC_VOLUME unavailable max=" + max);
            return;
        }
        int target = DeviceCenterVolume.indexForPercent(percent, max);
        int before = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (before == target) {
            SessionLog.line(context, "DC_VOLUME pct=" + percent + " max=" + max
                    + " target=" + target + " before=" + before + " after=" + before
                    + " via=same");
            return;
        }
        boolean direct = false;
        if (!directBlocked) {
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0);
                direct = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == target;
            } catch (RuntimeException | LinkageError failure) {
                direct = false;
            }
            if (!direct) directBlocked = true;
        }
        if (direct) {
            SessionLog.line(context, "DC_VOLUME pct=" + percent + " max=" + max
                    + " target=" + target + " before=" + before + " after=" + target
                    + " via=direct");
            return;
        }
        boolean commandOk = runRoot(target);
        int after = waitForVolume(audio, target);
        SessionLog.line(context, "DC_VOLUME pct=" + percent + " max=" + max
                + " target=" + target + " before=" + before + " after=" + after
                + " via=" + (commandOk && after == target ? "root" : "failed"));
    }

    private static boolean runRoot(int index) {
        Process process = null;
        try {
            process = new ProcessBuilder("su", "-c",
                    "cmd media_session volume --stream 3 --set " + index)
                    .redirectErrorStream(true)
                    .start();
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                return false;
            }
            drain(process.getInputStream());
            return process.exitValue() == 0;
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException | RuntimeException | LinkageError failure) {
            return false;
        } finally {
            if (process != null) process.destroy();
        }
    }

    private static void drain(InputStream input) {
        try (InputStream stream = input) {
            byte[] buffer = new byte[512];
            while (stream.read(buffer) >= 0) { }
        } catch (IOException ignored) { }
    }

    private static int waitForVolume(AudioManager audio, int target) {
        int observed = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        for (int attempt = 0; attempt < 6 && observed != target; attempt++) {
            try {
                Thread.sleep(25L);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                break;
            }
            observed = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        }
        return observed;
    }
}
