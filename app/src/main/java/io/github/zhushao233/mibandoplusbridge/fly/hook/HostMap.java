// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import android.os.Bundle;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.HandlerThread;
import io.github.zhushao233.mibandoplusbridge.fly.BuildConfig;
import io.github.zhushao233.mibandoplusbridge.fly.hook.xposed.HookRuntime;
import io.github.zhushao233.mibandoplusbridge.fly.integration.HostMapProvider;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** One host map per installed host version, built off the Health main thread. */
public final class HostMap {
    public static final String HEALTH_PACKAGE = "com.heytap.health";
    public interface Listener {
        void finished(boolean ok, File json, String error);
    }

    private static final int SCHEMA = 5;
    private static final Set<String> WRITE_ROLES = Set.of(
            HostAnchorResolver.HEALTH_IMPORT,
            HostAnchorResolver.SLEEP_DELETE,
            HostAnchorResolver.SLEEP_STAT_REPLACE,
            HostAnchorResolver.STEP_AGGREGATE,
            HostAnchorResolver.DND);
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static volatile Map<String, HostAnchorResolver.Anchor> anchors = Map.of();
    private static volatile String lastJsonPath;
    private static volatile long lastScanAtMs;
    private static volatile String lastError = "";

    private HostMap() {}

    public static String lastJsonPath() {
        return lastJsonPath;
    }

    public static long lastScanAtMs() {
        return lastScanAtMs;
    }

    public static String lastError() {
        return lastError;
    }

    /**
     * Loads the previous run's anchors before hooks are installed. A miss is not an error: a
     * freshly installed host falls back to the legacy per-hook checks until its first scan ends.
     */
    public static void prime(Context context) {
        if (context == null) return;
        try {
            PackageInfo pkg = context.getPackageManager()
                    .getPackageInfo(HEALTH_PACKAGE, 0);
            File cache = new File(new File(context.getNoBackupFilesDir(), "host-map"),
                    "host-map-" + pkg.getLongVersionCode() + ".json");
            if (!cache.isFile()) return;
            JSONObject json = new JSONObject(read(cache));
            if (json.optInt("schema", 0) != SCHEMA) return;
            if (!HEALTH_PACKAGE.equals(json.optString("hostPackage"))) return;
            if (pkg.getLongVersionCode() != json.optLong("versionCode", -1)) return;
            Map<String, HostAnchorResolver.Anchor> parsed = parseAnchors(json);
            if (parsed != null) {
                anchors = parsed;
                lastScanAtMs = json.optLong("scannedAt", 0);
                HookRuntime.log("HOST_MAP_PRIMED roles=" + parsed.size());
            }
        } catch (Throwable unavailable) {
            HookRuntime.log("HOST_MAP_PRIME_MISSED " + unavailable.getClass().getSimpleName());
        }
    }

    /** Read-only gate. Unknown is allowed before the first map exists for legacy read paths. */
    static boolean allow(String role) {
        return gate(role, false);
    }

    /**
     * Write gate. Unknown, MISSING, AMBIGUOUS and generic fallback anchors are rejected. The DND
     * role is a module-owned privileged broadcast and does not depend on a host class anchor.
     */
    static boolean allowWrite(String role) {
        return gate(role, true);
    }

    static HostAnchorResolver.Anchor anchor(String role) {
        return anchors.get(role);
    }

    private static boolean gate(String role, boolean write) {
        HostAnchorResolver.Anchor anchor = anchors.get(role);
        boolean allowed = allowed(anchor, write);
        String state = anchor == null ? "UNKNOWN" : anchor.state().name();
        String confidence = anchor == null ? "none" : anchor.confidence();
        String action = allowed ? "install" : anchor == null && !write ? "legacy" : "skip";
        HookRuntime.log("HOST_MAP_GATE role=" + role + " state=" + state
                + " confidence=" + confidence + " mode=" + (write ? "write" : "read")
                + " action=" + action);
        return allowed;
    }

    static boolean allowed(HostAnchorResolver.Anchor anchor, boolean write) {
        if (anchor == null) return !write;
        if (anchor.state() != HostAnchorResolver.State.RESOLVED) return false;
        if (!write) return true;
        if (!WRITE_ROLES.contains(anchor.role())) return false;
        return !"fallback".equals(anchor.confidence())
                || HostAnchorResolver.DND.equals(anchor.role());
    }

    /** Starts one scan. A second call while a scan is running is ignored. */
    public static void scanAsync(Context context, String targetPackage, String trigger) {
        scanAsync(context, targetPackage, trigger, false, null);
    }

    public static void scanAsync(Context context, String targetPackage, String trigger,
            Listener listener) {
        scanAsync(context, targetPackage, trigger, false, listener);
    }

    public static void rescanAsync(Context context, String targetPackage, String trigger,
            Listener listener) {
        scanAsync(context, targetPackage, trigger, true, listener);
    }

    private static void scanAsync(Context context, String targetPackage, String trigger,
            boolean force, Listener listener) {
        if (context == null || targetPackage == null || targetPackage.isBlank()) return;
        if (!RUNNING.compareAndSet(false, true)) {
            finish(listener, false, externalJson(context), "BUSY");
            return;
        }
        lastError = "";
        Context app = context.getApplicationContext() == null
                ? context : context.getApplicationContext();
        HandlerThread thread = HookRuntime.thread("OplusBandHostMap");
        new Handler(thread.getLooper()).post(() -> {
            try {
                scan(app, targetPackage, trigger, force, listener);
            } catch (Throwable failure) {
                lastError = failure.getClass().getSimpleName();
                HookRuntime.log("HOST_MAP_FAILED " + failure.getClass().getSimpleName()
                        + " " + safe(failure.getMessage()));
                finish(listener, false, externalJson(app), lastError);
            } finally {
                RUNNING.set(false);
                thread.quitSafely();
            }
        });
    }

    /** The latest externally visible map, or null before the first scan. */
    public static JSONObject readJson(Context context) {
        File file = externalJson(context);
        if (file == null || !file.isFile()) return null;
        try {
            return new JSONObject(read(file));
        } catch (Exception unreadable) {
            return null;
        }
    }

    public static File externalJson(Context context) {
        if (context == null) return null;
        try {
            Context module = context;
            if (!BuildConfig.APPLICATION_ID.equals(context.getPackageName())) {
                module = context.createPackageContext(BuildConfig.APPLICATION_ID, 0);
            }
            File base = module.getExternalFilesDir(null);
            if (base == null) base = module.getNoBackupFilesDir();
            return new File(new File(base, "host-map"), "host-map.json");
        } catch (Throwable failure) {
            return null;
        }
    }

    private static void scan(Context context, String targetPackage, String trigger, boolean force,
            Listener listener) {
        PackageManager manager = context.getPackageManager();
        PackageInfo pkg;
        try {
            pkg = manager.getPackageInfo(targetPackage, 0);
        } catch (PackageManager.NameNotFoundException missing) {
            HookRuntime.log("HOST_MAP_MISSING package=" + targetPackage);
            lastError = "HOST_MAP_MISSING";
            finish(listener, false, null, lastError);
            return;
        }
        ApplicationInfo info = pkg.applicationInfo;
        if (info == null) {
            HookRuntime.log("HOST_MAP_MISSING package=" + targetPackage + " info");
            lastError = "HOST_MAP_MISSING";
            finish(listener, false, null, lastError);
            return;
        }
        List<String> apks = new ArrayList<>();
        if (info.sourceDir != null) apks.add(info.sourceDir);
        if (info.splitSourceDirs != null) {
            for (String split : info.splitSourceDirs) {
                if (split != null) apks.add(split);
            }
        }
        String versionName = safe(pkg.versionName);
        long versionCode = pkg.getLongVersionCode();
        String sourceKey = sourceKey(apks);
        File cache = new File(new File(context.getNoBackupFilesDir(), "host-map"),
                "host-map-" + versionCode + ".json");
        Cached cached = force ? null
                : readCache(cache, targetPackage, versionName, versionCode,
                        pkg.lastUpdateTime, sourceKey);
        if (cached != null) {
            anchors = cached.anchors;
            lastScanAtMs = cached.scannedAt;
            File file = publish(context, cached.json, "cache");
            finish(listener, true, file, "");
            return;
        }

        long started = System.currentTimeMillis();
        HostDexIndex index;
        try {
            index = HostDexIndex.read(apks);
        } catch (IOException failure) {
            HookRuntime.log("HOST_MAP_DEX_FAILED " + failure.getClass().getSimpleName());
            lastError = "HOST_MAP_DEX_FAILED";
            finish(listener, false, null, lastError);
            return;
        }
        Map<String, HostAnchorResolver.Anchor> resolved =
                HostAnchorResolver.resolve(index);
        String apkSha256 = apks.isEmpty() ? "" : sha256(new File(apks.get(0)));
        JSONObject json = toJson(targetPackage, versionName, versionCode, pkg.lastUpdateTime,
                trigger, started, System.currentTimeMillis(), index, resolved, apks, sourceKey,
                apkSha256);
        anchors = resolved;
        lastScanAtMs = started;
        write(cache, json);
        File file = publish(context, json, trigger);
        HookRuntime.log("HOST_MAP_SCANNED dex=" + index.dexCount
                + " classes=" + index.classNames.size()
                + " methods=" + index.methodCount
                + " literals=" + index.literalCount
                + " ms=" + (System.currentTimeMillis() - started));
        finish(listener, true, file, "");
    }

    private static File publish(Context context, JSONObject json, String source) {
        for (HostAnchorResolver.Anchor anchor : anchors.values()) {
            HookRuntime.log(anchor.logLine());
        }
        int resolved = 0;
        int missing = 0;
        int ambiguous = 0;
        for (HostAnchorResolver.Anchor anchor : anchors.values()) {
            switch (anchor.state()) {
                case RESOLVED -> resolved++;
                case MISSING -> missing++;
                case AMBIGUOUS -> ambiguous++;
            }
        }
        File external = null;
        if (BuildConfig.APPLICATION_ID.equals(context.getPackageName())) {
            external = externalJson(context);
            if (external != null) {
                write(external, json);
                lastJsonPath = external.getAbsolutePath();
            }
        } else {
            external = publishToModule(context, json);
        }
        HookRuntime.log("HOST_MAP_READY source=" + source
                + " roles=" + anchors.size()
                + " resolved=" + resolved
                + " missing=" + missing
                + " ambiguous=" + ambiguous
                + " json=" + (lastJsonPath == null ? "none" : lastJsonPath));
        return external;
    }

    private static File publishToModule(Context context, JSONObject json) {
        Bundle request = new Bundle();
        request.putString("package", context.getPackageName());
        request.putString("json", json.toString());
        try {
            Bundle result = context.getContentResolver().call(
                    HostMapProvider.URI, HostMapProvider.METHOD_PUBLISH, null, request);
            String path = result == null ? "" : result.getString("path", "");
            if ("OK".equals(result == null ? "" : result.getString("status", ""))
                    && path != null && !path.isBlank()) {
                lastJsonPath = path;
                return new File(path);
            }
            HookRuntime.log("HOST_MAP_PUBLISH_FAILED reason=provider-result");
        } catch (Throwable failure) {
            HookRuntime.log("HOST_MAP_PUBLISH_FAILED "
                    + failure.getClass().getSimpleName());
        }
        return null;
    }

    private static JSONObject toJson(String targetPackage, String versionName, long versionCode,
            long lastUpdateTime, String trigger, long started, long finished, HostDexIndex index,
            Map<String, HostAnchorResolver.Anchor> anchors, List<String> apks, String sourceKey,
            String apkSha256) {
        JSONObject json = new JSONObject();
        try {
            json.put("schema", SCHEMA);
            json.put("schemaVersion", SCHEMA);
            json.put("hostPackage", targetPackage);
            json.put("package", targetPackage);
            json.put("versionName", versionName);
            json.put("versionCode", versionCode);
            json.put("lastUpdateTime", lastUpdateTime);
            json.put("sourceKey", sourceKey);
            json.put("apkSha256", apkSha256);
            JSONArray splits = new JSONArray();
            for (String apk : apks) splits.put(apk);
            json.put("splits", splits);
            json.put("trigger", trigger);
            json.put("scannedAt", finished);
            json.put("scanMs", finished - started);
            json.put("dexCount", index.dexCount);
            json.put("classCount", index.classNames.size());
            json.put("methodCount", index.methodCount);
            json.put("literalCount", index.literalCount);
            JSONObject roles = new JSONObject();
            for (HostAnchorResolver.Anchor anchor : anchors.values()) {
                JSONObject item = new JSONObject();
                item.put("state", anchor.state().name());
                item.put("confidence", anchor.confidence());
                item.put("class", safe(anchor.className()));
                item.put("method", safe(anchor.member()));
                item.put("evidence", safe(anchor.evidence()));
                item.put("candidates", anchor.candidates());
                roles.put(anchor.role(), item);
            }
            json.put("anchors", roles);
            JSONArray lines = new JSONArray();
            for (HostAnchorResolver.Anchor anchor : anchors.values()) {
                lines.put(anchor.logLine());
            }
            json.put("lines", lines);
        } catch (Exception ignored) {
            // JSONObject only rejects null keys; every value above is already non-null.
        }
        return json;
    }

    private static Cached readCache(File file, String targetPackage, String versionName,
            long versionCode, long lastUpdateTime, String sourceKey) {
        if (file == null || !file.isFile()) return null;
        try {
            JSONObject json = new JSONObject(read(file));
            if (json.optInt("schema", 0) != SCHEMA) return null;
            if (!targetPackage.equals(json.optString("hostPackage"))) return null;
            if (versionCode != json.optLong("versionCode", -1)) return null;
            if (!versionName.equals(json.optString("versionName", ""))) return null;
            if (lastUpdateTime != json.optLong("lastUpdateTime", -1)) return null;
            if (!sourceKey.equals(json.optString("sourceKey", ""))) return null;
            Map<String, HostAnchorResolver.Anchor> parsed = parseAnchors(json);
            if (parsed == null) return null;
            return new Cached(parsed, json.optLong("scannedAt", 0), json);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Map<String, HostAnchorResolver.Anchor> parseAnchors(JSONObject json) {
        try {
            JSONObject roles = json.optJSONObject("anchors");
            if (roles == null) return null;
            Map<String, HostAnchorResolver.Anchor> parsed = new LinkedHashMap<>();
            for (Iterator<String> it = roles.keys(); it.hasNext(); ) {
                String role = it.next();
                JSONObject item = roles.getJSONObject(role);
                parsed.put(role, new HostAnchorResolver.Anchor(
                        role,
                        HostAnchorResolver.State.valueOf(item.getString("state")),
                        item.getString("confidence"),
                        item.getString("class"),
                        item.getString("method"),
                        item.getString("evidence"),
                        item.optInt("candidates", 0)));
            }
            return parsed.size() == HostAnchorResolver.roleNames().size() ? parsed : null;
        } catch (Throwable invalid) {
            return null;
        }
    }

    private static void write(File file, JSONObject json) {
        if (file == null) return;
        File parent = file.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return;
        File temporary = new File(parent, file.getName() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            out.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
        } catch (IOException | org.json.JSONException failure) {
            HookRuntime.log("HOST_MAP_WRITE_FAILED " + failure.getClass().getSimpleName());
            return;
        }
        if (!temporary.renameTo(file)) {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(json.toString(2).getBytes(StandardCharsets.UTF_8));
            } catch (IOException | org.json.JSONException failure) {
                HookRuntime.log("HOST_MAP_WRITE_FAILED " + failure.getClass().getSimpleName());
            }
        }
    }

    private static String read(File file) throws IOException {
        try (FileInputStream in = new FileInputStream(file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }

    static String sourceKey(List<String> apks) {
        StringBuilder key = new StringBuilder();
        for (String path : apks) {
            File file = new File(path);
            if (key.length() > 0) key.append('|');
            key.append(path).append(':').append(file.length()).append(':')
                    .append(file.lastModified());
        }
        return key.toString();
    }

    private static String sha256(File file) {
        if (file == null || !file.isFile()) return "";
        try (FileInputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int count;
            while ((count = in.read(buffer)) > 0) digest.update(buffer, 0, count);
            return HexFormat.of().formatHex(digest.digest());
        } catch (Exception unavailable) {
            return "";
        }
    }

    private static void finish(Listener listener, boolean ok, File json, String error) {
        if (listener == null) return;
        try {
            listener.finished(ok, json, error == null ? "" : error);
        } catch (RuntimeException ignored) {
            // The page can close while the background scan is finishing.
        }
    }

    private record Cached(Map<String, HostAnchorResolver.Anchor> anchors, long scannedAt,
            JSONObject json) {}
}
