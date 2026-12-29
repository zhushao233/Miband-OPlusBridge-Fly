// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import android.content.Context;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** App-private storage accounting and the non-destructive cache cleanup. */
public final class AppStorage {
    /** Retention choices offered by the storage page. */
    public static final int[] ARCHIVE_KEEP_DAYS = {7, 30, 90};
    private static final String[] UNITS = {"B", "KB", "MB", "GB"};

    private AppStorage() {}

    public record Usage(long totalBytes, long databaseBytes, long rawArchiveBytes,
            int rawFiles, long tempCacheBytes) {
        public long otherBytes() {
            return Math.max(0, totalBytes - databaseBytes - rawArchiveBytes - tempCacheBytes);
        }
    }

    /** Everything under the module's private data directory, including the health archive. */
    public static Usage measure(Context context) {
        Context app = context.getApplicationContext();
        File database = app.getDatabasePath("health-outbox.db");
        long databaseBytes = fileBytes(database)
                + fileBytes(new File(database.getPath() + "-wal"))
                + fileBytes(new File(database.getPath() + "-shm"));
        File raw = new File(app.getNoBackupFilesDir(), "band-history-files");
        return new Usage(directoryBytes(app.getDataDir()), databaseBytes,
                directoryBytes(raw), countRawFiles(raw),
                directoryBytes(app.getCacheDir()));
    }

    /**
     * Removes the rebuildable cache only. Labels, credentials, preferences, logs, host mapping and
     * health records live outside the cache directory and stay untouched.
     */
    public static long clearTemporary(Context context) {
        File cache = context.getApplicationContext().getCacheDir();
        long before = directoryBytes(cache);
        deleteChildren(cache);
        return Math.max(0, before - directoryBytes(cache));
    }

    /** Local archive rows at or after this instant stay. Rows still waiting for OPPO stay too. */
    public static long archiveCutoff(long nowMs, int keepDays) {
        if (nowMs <= 0 || keepDays < 1 || keepDays > 3650) {
            throw new IllegalArgumentException("INVALID_STORAGE_KEEP_DAYS");
        }
        return Math.max(1, nowMs - TimeUnit.DAYS.toMillis(keepDays));
    }

    public static String formatBytes(long bytes) {
        if (bytes <= 0) return "0 B";
        if (bytes < 1024) return bytes + " B";
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        return (value >= 100 ? String.format(Locale.ROOT, "%.0f", value)
                : String.format(Locale.ROOT, "%.1f", value)) + " " + UNITS[unit];
    }

    private static int countRawFiles(File directory) {
        File[] files = directory == null ? null : directory.listFiles();
        if (files == null) return 0;
        int count = 0;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".dat")) count++;
        }
        return count;
    }

    private static long fileBytes(File file) {
        return file != null && file.isFile() ? file.length() : 0;
    }

    private static long directoryBytes(File file) {
        if (file == null) return 0;
        if (file.isFile()) return file.length();
        File[] children = file.listFiles();
        if (children == null) return 0;
        long total = 0;
        for (File child : children) total += directoryBytes(child);
        return total;
    }

    private static void deleteChildren(File directory) {
        File[] children = directory == null ? null : directory.listFiles();
        if (children == null) return;
        for (File child : children) deleteTree(child);
    }

    private static void deleteTree(File file) {
        if (file == null) return;
        if (file.isDirectory()) deleteChildren(file);
        file.delete();
    }
}
