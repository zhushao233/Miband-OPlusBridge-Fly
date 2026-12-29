// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandEcgImporter;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Queues ECG files the band pushed into its archive for the OPPO Health importer. */
public final class WatchEcgSync {
    private static final String PREFS = "band-ecg";
    private static final String KEY_ENABLED = "enabled";
    private static final String KEY_LAST_ATTEMPT = "lastAttemptMs";
    private static final String KEY_LAST_SUCCESS = "lastSuccessMs";
    private static final String KEY_LAST_COUNT = "lastCount";
    private static final String KEY_LAST_ERROR = "lastError";
    private static final long AUTO_SYNC_INTERVAL_MS = 30L * 60L * 1000L;
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final AtomicBoolean RERUN = new AtomicBoolean();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "WatchEcgSync");
        thread.setDaemon(true);
        return thread;
    });

    private WatchEcgSync() { }

    public record Result(boolean ok, int records, String code) {
        public static Result success(int records) {
            return new Result(true, records, "");
        }

        public static Result interrupted(String code) {
            return new Result(false, 0, code == null ? "BAND_ECG_READ_INTERRUPTED" : code);
        }
    }

    @FunctionalInterface
    public interface Callback {
        void finished(Result result);
    }

    public static boolean enabled(Context context) {
        return prefs(app(context)).getBoolean(KEY_ENABLED, true);
    }

    public static boolean setEnabled(Context context, boolean enabled) {
        return prefs(app(context)).edit().putBoolean(KEY_ENABLED, enabled).commit();
    }

    public static boolean running() {
        return RUNNING.get();
    }

    public static long lastSuccessMs(Context context) {
        return prefs(app(context)).getLong(KEY_LAST_SUCCESS, 0);
    }

    public static int lastCount(Context context) {
        return prefs(app(context)).getInt(KEY_LAST_COUNT, 0);
    }

    public static String lastError(Context context) {
        return prefs(app(context)).getString(KEY_LAST_ERROR, "");
    }

    public static void requestIfDue(Context context) {
        requestIfDue(context, null);
    }

    public static void requestIfDue(Context context, Callback callback) {
        Context target = app(context);
        if (!enabled(target) || RUNNING.get()) return;
        String lastError = prefs(target).getString(KEY_LAST_ERROR, "");
        boolean setupBlocked = "BAND_ECG_NO_ACCOUNT".equals(lastError)
                || "BAND_ECG_NO_BINDING".equals(lastError);
        if (!setupBlocked && System.currentTimeMillis()
                - prefs(target).getLong(KEY_LAST_ATTEMPT, 0) < AUTO_SYNC_INTERVAL_MS) return;
        request(target, false, callback);
    }

    /** Called after the protocol service archives a daily-type 11 file from the band. */
    public static void onFileReceived(Context context) {
        Context target = app(context);
        if (!enabled(target)) return;
        if (RUNNING.get()) {
            RERUN.set(true);
            return;
        }
        request(target, false, null);
    }

    public static void request(Context context, boolean userInitiated, Callback callback) {
        Context target = app(context);
        if (!enabled(target)) {
            finish(callback, Result.interrupted("BAND_ECG_DISABLED"));
            return;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            if (userInitiated) {
                finish(callback, Result.interrupted("BAND_ECG_BUSY"));
            } else {
                RERUN.set(true);
            }
            return;
        }
        final long attemptAt = System.currentTimeMillis();
        prefs(target).edit().putLong(KEY_LAST_ATTEMPT, attemptAt).apply();
        try {
            WORKER.execute(() -> runOnce(target, attemptAt, callback));
        } catch (RuntimeException rejected) {
            RUNNING.set(false);
            finish(callback, Result.interrupted("BAND_ECG_READ_INTERRUPTED"));
        }
    }

    private static void runOnce(Context context, long attemptAt, Callback callback) {
        Result result = importOnce(context);
        try {
            LocalPrefs.Editor state = prefs(context).edit()
                    .putLong(KEY_LAST_ATTEMPT, attemptAt)
                    .putInt(KEY_LAST_COUNT, result.records());
            if (result.ok()) {
                state.putLong(KEY_LAST_SUCCESS, System.currentTimeMillis()).remove(KEY_LAST_ERROR);
                SessionLog.line(context, "band ecg queued=" + result.records());
            } else {
                state.putString(KEY_LAST_ERROR, result.code());
                SessionLog.line(context, "band ecg paused " + result.code());
            }
            state.commit();
        } finally {
            RUNNING.set(false);
        }
        finish(callback, result);
        if (RERUN.getAndSet(false) && enabled(context)) request(context, false, null);
    }

    private static Result importOnce(Context context) {
        try {
            return Result.success(BandEcgImporter.importArchived(context));
        } catch (BandEcgImporter.Failure failure) {
            return Result.interrupted(failure.code);
        } catch (Throwable failure) {
            return Result.interrupted("BAND_ECG_READ_INTERRUPTED");
        }
    }

    private static void finish(Callback callback, Result result) {
        if (callback == null) return;
        MAIN.post(() -> callback.finished(result));
    }

    private static Context app(Context context) {
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }

    private static LocalPrefs prefs(Context context) {
        return LocalPrefs.open(context, PREFS);
    }
}
