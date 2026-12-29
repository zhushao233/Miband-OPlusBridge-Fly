// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import android.content.Context;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandEcgImporter;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** Queues ECG files the band pushed into its archive for the OPPO Health importer. */
public final class WatchEcgSync {
    private static final String PREFS = "band-ecg";
    private static final String KEY_LAST_ATTEMPT = "lastAttemptMs";
    private static final String KEY_LAST_ERROR = "lastError";
    private static final long AUTO_SYNC_INTERVAL_MS = 30L * 60L * 1000L;
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static final AtomicBoolean RERUN = new AtomicBoolean();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "WatchEcgSync");
        thread.setDaemon(true);
        return thread;
    });

    private WatchEcgSync() { }

    private record Result(boolean ok, int records, String code) {
        static Result success(int records) {
            return new Result(true, records, "");
        }

        static Result interrupted(String code) {
            return new Result(false, 0, code == null ? "BAND_ECG_READ_INTERRUPTED" : code);
        }
    }

    /** Mirrors the other automatic health imports: no user-facing toggle, throttled scans. */
    public static void requestIfDue(Context context) {
        Context target = app(context);
        if (RUNNING.get()) return;
        String lastError = prefs(target).getString(KEY_LAST_ERROR, "");
        boolean setupBlocked = "BAND_ECG_NO_ACCOUNT".equals(lastError)
                || "BAND_ECG_NO_BINDING".equals(lastError);
        if (!setupBlocked && System.currentTimeMillis()
                - prefs(target).getLong(KEY_LAST_ATTEMPT, 0) < AUTO_SYNC_INTERVAL_MS) return;
        request(target);
    }

    /** Called after the protocol service archives a daily-type 11 file from the band. */
    public static void onFileReceived(Context context) {
        Context target = app(context);
        if (RUNNING.get()) {
            RERUN.set(true);
            return;
        }
        request(target);
    }

    private static void request(Context target) {
        if (!RUNNING.compareAndSet(false, true)) {
            RERUN.set(true);
            return;
        }
        final long attemptAt = System.currentTimeMillis();
        prefs(target).edit().putLong(KEY_LAST_ATTEMPT, attemptAt).apply();
        try {
            WORKER.execute(() -> runOnce(target, attemptAt));
        } catch (RuntimeException rejected) {
            RUNNING.set(false);
        }
    }

    private static void runOnce(Context context, long attemptAt) {
        Result result = importOnce(context);
        try {
            LocalPrefs.Editor state = prefs(context).edit()
                    .putLong(KEY_LAST_ATTEMPT, attemptAt);
            if (result.ok()) {
                state.remove(KEY_LAST_ERROR);
                SessionLog.line(context, "band ecg queued=" + result.records());
            } else {
                state.putString(KEY_LAST_ERROR, result.code());
                SessionLog.line(context, "band ecg paused " + result.code());
            }
            state.commit();
        } finally {
            RUNNING.set(false);
        }
        if (RERUN.getAndSet(false)) request(app(context));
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

    private static Context app(Context context) {
        Context app = context.getApplicationContext();
        return app == null ? context : app;
    }

    private static LocalPrefs prefs(Context context) {
        return LocalPrefs.open(context, PREFS);
    }
}
