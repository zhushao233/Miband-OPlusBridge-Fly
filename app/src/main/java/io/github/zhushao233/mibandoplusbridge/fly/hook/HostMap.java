// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.os.Bundle;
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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/** One content-addressed host map, built off the Health main thread. */
public final class HostMap {
    public static final String HEALTH_PACKAGE = "com.heytap.health";
    public interface Listener {
        void finished(boolean ok, File json, String error);
    }

    static final int SCHEMA = 6;
    static final String SCANNER_VERSION = "dexkit-2.3.1";
    static final String RULES_VERSION = "anchors-10";
    static final String SCANNER_DEXKIT = "dexkit";
    static final String SCANNER_LEGACY = "legacy";
    static final String SCANNER_PENDING = "pending";
    private static final String CACHE_NAMESPACE =
            SCHEMA + "|" + SCANNER_VERSION + "|" + RULES_VERSION;
    private static final String RECEIPT_FILE = "receipt.json";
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
    private static volatile String status = "scanning";
    private static volatile String scanner = SCANNER_PENDING;
    private static volatile String loaderMode = "";
    private static volatile String abi = "";
    private static volatile String cacheState = "miss";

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

    public static String status() {
        return status;
    }

    public static String scanner() {
        return scanner;
    }

    public static String loaderMode() {
        return loaderMode;
    }

    public static String abi() {
        return abi;
    }

    public static String cacheState() {
        return cacheState;
    }

    /**
     * Loads only a receipt-matched DexKit map. The receipt is created after the full APK hash
     * succeeds, so a cold start does not rehash unchanged large APKs.
     */
    public static void prime(Context context) {
        if (context == null) return;
        try {
            PackageInfo pkg = context.getPackageManager().getPackageInfo(HEALTH_PACKAGE, 0);
            List<String> apks = hostApks(pkg);
            Stamp stamp = stamp(pkg, apks);
            File directory = cacheDirectory(context);
            HostMapIdentity identity = readReceipt(directory, stamp);
            if (identity == null) return;
            JSONObject json = validateAuthoritative(
                    new File(directory, cacheFileName(identity.fingerprint())), identity, stamp);
            if (json == null) return;
            Map<String, HostAnchorResolver.Anchor> parsed = parseAnchors(json);
            if (parsed == null) return;
            anchors = parsed;
            lastScanAtMs = json.optLong("scannedAt", 0);
            status = "ready";
            scanner = SCANNER_DEXKIT;
            loaderMode = "cache";
            abi = "";
            cacheState = "hit";
            HookRuntime.log("HOST_MAP_PRIMED roles=" + parsed.size()
                    + " scanner=dexkit cache=hit fingerprint="
                    + shortHash(identity.fingerprint()));
        } catch (Throwable unavailable) {
            status = "scanning";
            scanner = SCANNER_PENDING;
            loaderMode = "";
            abi = "";
            cacheState = "miss";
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
        String action = allowed ? "install"
                : write && ("scanning".equals(status) || anchor == null) ? "defer" : "skip";
        HookRuntime.log("HOST_MAP_GATE role=" + role + " state=" + state
                + " confidence=" + confidence + " mode=" + (write ? "write" : "read")
                + " action=" + action + " map=" + status + " scanner=" + scanner);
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
        boolean effectiveForce = force || BuildConfig.DEBUG && debugForceRescan();
        if (!RUNNING.compareAndSet(false, true)) {
            finish(listener, false, externalJson(context), "BUSY");
            return;
        }
        lastError = "";
        status = "scanning";
        scanner = SCANNER_PENDING;
        loaderMode = "";
        abi = "";
        cacheState = effectiveForce ? "rescan" : "miss";
        Context app = context.getApplicationContext() == null
                ? context : context.getApplicationContext();
        HandlerThread thread = HookRuntime.thread("OplusBandHostMap");
        new Handler(thread.getLooper()).post(() -> {
            try {
                scan(app, targetPackage, trigger, effectiveForce, listener);
            } catch (Throwable failure) {
                status = "degraded";
                lastError = failure.getClass().getSimpleName();
                HookRuntime.log("HOST_MAP_FAILED scanner=" + scanner
                        + " reason=" + failure.getClass().getSimpleName()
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
            status = "degraded";
            finish(listener, false, null, lastError);
            return;
        }
        ApplicationInfo info = pkg.applicationInfo;
        if (info == null) {
            HookRuntime.log("HOST_MAP_MISSING package=" + targetPackage + " info");
            lastError = "HOST_MAP_MISSING";
            status = "degraded";
            finish(listener, false, null, lastError);
            return;
        }
        List<String> apks = hostApks(pkg);
        Stamp stamp = stamp(pkg, apks);
        File directory = cacheDirectory(context);
        HostMapIdentity identity;
        try {
            identity = HostMapIdentity.compute(targetPackage, stamp.versionCode(),
                    stamp.versionName(), stamp.lastUpdateTime(), apks, stamp.signerSha256(),
                    CACHE_NAMESPACE);
        } catch (IOException unreadable) {
            HookRuntime.log("HOST_MAP_HASH_FAILED " + unreadable.getMessage());
            lastError = "HOST_MAP_HASH_FAILED";
            status = "degraded";
            finish(listener, false, null, lastError);
            return;
        }

        if (!force) {
            JSONObject cached = validateAuthoritative(
                    new File(directory, cacheFileName(identity.fingerprint())), identity, stamp);
            if (cached != null) {
                Map<String, HostAnchorResolver.Anchor> parsed = parseAnchors(cached);
                if (parsed != null) {
                    anchors = parsed;
                    lastScanAtMs = cached.optLong("scannedAt", 0);
                    status = "ready";
                    scanner = SCANNER_DEXKIT;
                    loaderMode = "cache";
                    abi = "";
                    cacheState = "hit";
                    writeReceipt(directory, identity, stamp);
                    pruneCache(directory, cacheFileName(identity.fingerprint()));
                    File file = publish(context, cacheHitView(cached), "cache");
                    HookRuntime.log("HOST_MAP_SCANNED backend=dexkit cache=hit roles="
                            + parsed.size() + " fingerprint=" + shortHash(identity.fingerprint()));
                    finish(listener, true, file, "");
                    return;
                }
            }
        }

        long started = System.currentTimeMillis();
        DexKitNativeLoader.Result nativeResult = DexKitNativeLoader.load(context);
        if (nativeResult.available()) {
            try (DexKitHostLookup lookup = new DexKitHostLookup(apks)) {
                Map<String, HostAnchorResolver.Anchor> resolved =
                        HostAnchorResolver.resolve(lookup);
                status = "ready";
                scanner = SCANNER_DEXKIT;
                loaderMode = nativeResult.mode();
                abi = nativeResult.abi();
                cacheState = force ? "rescan" : "miss";
                completeAuthoritativeScan(context, targetPackage, trigger, started, pkg,
                        apks, stamp, identity, lookup, resolved, directory, listener);
                return;
            } catch (Throwable dexFailure) {
                HookRuntime.log("HOST_MAP_DEXKIT_FAILED reason="
                        + dexFailure.getClass().getSimpleName());
                lastError = "HOST_MAP_DEXKIT_FAILED";
            }
        } else {
            HookRuntime.log("HOST_MAP_DEXKIT_UNAVAILABLE mode=" + nativeResult.mode()
                    + " reason=" + safe(nativeResult.reason()));
            lastError = "HOST_MAP_DEXKIT_UNAVAILABLE";
        }

        HostDexIndex legacy;
        try {
            legacy = HostDexIndex.read(apks);
        } catch (IOException failure) {
            HookRuntime.log("HOST_MAP_DEX_FAILED scanner=legacy reason="
                    + failure.getClass().getSimpleName());
            lastError = "HOST_MAP_DEX_FAILED";
            status = "degraded";
            finish(listener, false, null, lastError);
            return;
        }
        Map<String, HostAnchorResolver.Anchor> resolved = HostAnchorResolver.resolve(legacy);
        long finished = System.currentTimeMillis();
        status = "degraded";
        scanner = SCANNER_LEGACY;
        loaderMode = nativeResult.available() ? "dexkit-failed" : nativeResult.mode();
        abi = nativeResult.abi();
        cacheState = "memory";
        JSONObject json = toJson(targetPackage, trigger, started, finished, pkg, apks, stamp,
                identity, legacy, resolved, SCANNER_LEGACY, loaderMode, abi, status, cacheState);
        anchors = resolved;
        lastScanAtMs = started;
        File file = publish(context, json, "legacy");
        HookRuntime.log("HOST_MAP_SCANNED backend=legacy cache=memory dex=" + legacy.dexCount
                + " classes=" + legacy.classCount() + " methods=" + legacy.methodCount()
                + " ms=" + (finished - started));
        finish(listener, true, file, lastError);
    }

    private static void completeAuthoritativeScan(Context context, String targetPackage,
            String trigger, long started, PackageInfo pkg, List<String> apks,
            Stamp stamp, HostMapIdentity identity, HostDexLookup lookup,
            Map<String, HostAnchorResolver.Anchor> resolved, File directory, Listener listener) {
        long finished = System.currentTimeMillis();
        JSONObject json = toJson(targetPackage, trigger, started, finished, pkg, apks, stamp,
                identity, lookup, resolved, SCANNER_DEXKIT, loaderMode, abi, status, cacheState);
        anchors = resolved;
        lastScanAtMs = started;
        String fileName = cacheFileName(identity.fingerprint());
        write(new File(directory, fileName), json);
        writeReceipt(directory, identity, stamp);
        pruneCache(directory, fileName);
        JSONObject disk = validateAuthoritative(
                new File(directory, fileName), identity, stamp);
        if (disk == null) {
            status = "degraded";
            lastError = "HOST_MAP_CACHE_VERIFY";
            HookRuntime.log("HOST_MAP_CACHE_VERIFY_FAILED scanner=dexkit");
        }
        File file = publish(context, json, trigger);
        HookRuntime.log("HOST_MAP_SCANNED backend=dexkit cache=" + cacheState
                + " loader=" + loaderMode + " abi=" + safe(abi)
                + " dex=" + lookup.dexCount() + " classes=" + displayCount(lookup.classCount())
                + " methods=" + displayCount(lookup.methodCount())
                + " ms=" + (finished - started)
                + " fingerprint=" + shortHash(identity.fingerprint()));
        finish(listener, true, file, status.equals("degraded") ? lastError : "");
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
                + " status=" + status
                + " scanner=" + scanner
                + " loader=" + loaderMode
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

    private static JSONObject toJson(String targetPackage, String trigger, long started,
            long finished, PackageInfo pkg, List<String> apks, Stamp stamp,
            HostMapIdentity identity, HostDexLookup lookup,
            Map<String, HostAnchorResolver.Anchor> anchors, String scanBackend, String loadMode,
            String selectedAbi, String scanStatus, String cache) {
        JSONObject json = new JSONObject();
        try {
            json.put("schema", SCHEMA);
            json.put("schemaVersion", SCHEMA);
            json.put("hostPackage", targetPackage);
            json.put("package", targetPackage);
            json.put("versionName", stamp.versionName());
            json.put("versionCode", stamp.versionCode());
            json.put("lastUpdateTime", stamp.lastUpdateTime());
            json.put("sourceKey", stamp.sourceKey());
            json.put("signerSha256", stamp.signerSha256());
            json.put("apkSetSha256", identity.apkSetSha256());
            json.put("apkSha256", identity.apkSetSha256());
            json.put("fingerprint", identity.fingerprint());
            json.put("scanner", scanBackend);
            json.put("scannerVersion", SCANNER_VERSION);
            json.put("rulesVersion", RULES_VERSION);
            json.put("loaderMode", loadMode);
            json.put("abi", selectedAbi);
            json.put("status", scanStatus);
            json.put("cache", cache);
            JSONArray splits = new JSONArray();
            for (String apk : apks) splits.put(apk);
            json.put("splits", splits);
            json.put("trigger", trigger);
            json.put("scannedAt", finished);
            json.put("scanMs", finished - started);
            json.put("dexCount", lookup.dexCount());
            json.put("classCount", lookup.classCount());
            json.put("methodCount", lookup.methodCount());
            json.put("literalCount", lookup.literalCount());
            JSONObject roles = new JSONObject();
            for (HostAnchorResolver.Anchor anchor : anchors.values()) {
                JSONObject item = new JSONObject();
                item.put("state", anchor.state().name());
                item.put("confidence", anchor.confidence());
                item.put("class", safe(anchor.className()));
                item.put("method", safe(anchor.member()));
                item.put("evidence", safe(anchor.evidence()));
                item.put("candidates", anchor.candidates());
                JSONArray details = new JSONArray();
                for (String candidate : anchor.candidateDetails()) details.put(candidate);
                item.put("candidateDetails", details);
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

    /**
     * Validates the complete content identity and the DexKit provenance. Package-private so
     * cache isolation can be tested without a running Android host process.
     */
    static JSONObject validateAuthoritative(JSONObject file, HostMapIdentity identity,
            Stamp stamp) {
        if (file.optInt("schema", 0) != SCHEMA) return null;
        if (!SCANNER_DEXKIT.equals(file.optString("scanner"))) return null;
        if (!SCANNER_VERSION.equals(file.optString("scannerVersion"))) return null;
        if (!RULES_VERSION.equals(file.optString("rulesVersion"))) return null;
        if (!stamp.hostPackage().equals(file.optString("hostPackage"))) return null;
        if (stamp.versionCode() != file.optLong("versionCode", -1)) return null;
        if (!stamp.versionName().equals(file.optString("versionName", ""))) return null;
        if (stamp.lastUpdateTime() != file.optLong("lastUpdateTime", -1)) return null;
        if (!stamp.sourceKey().equals(file.optString("sourceKey", ""))) return null;
        if (!stamp.signerSha256().equals(file.optString("signerSha256", ""))) return null;
        if (!identity.apkSetSha256().equals(file.optString("apkSetSha256", ""))) return null;
        if (!identity.fingerprint().equals(file.optString("fingerprint", ""))) return null;
        return file;
    }

    private static JSONObject validateAuthoritative(File file, HostMapIdentity identity,
            Stamp stamp) {
        if (file == null || !file.isFile()) return null;
        try {
            return validateAuthoritative(new JSONObject(read(file)), identity, stamp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void writeReceipt(File directory, HostMapIdentity identity, Stamp stamp) {
        try {
            JSONObject receipt = new JSONObject();
            receipt.put("schema", SCHEMA);
            receipt.put("hostPackage", stamp.hostPackage());
            receipt.put("versionCode", stamp.versionCode());
            receipt.put("versionName", stamp.versionName());
            receipt.put("lastUpdateTime", stamp.lastUpdateTime());
            receipt.put("sourceKey", stamp.sourceKey());
            receipt.put("signerSha256", stamp.signerSha256());
            receipt.put("scannerVersion", SCANNER_VERSION);
            receipt.put("rulesVersion", RULES_VERSION);
            receipt.put("apkSetSha256", identity.apkSetSha256());
            receipt.put("fingerprint", identity.fingerprint());
            receipt.put("cacheFile", cacheFileName(identity.fingerprint()));
            write(new File(directory, RECEIPT_FILE), receipt);
        } catch (Throwable failure) {
            HookRuntime.log("HOST_MAP_RECEIPT_FAILED "
                    + failure.getClass().getSimpleName());
        }
    }

    private static HostMapIdentity readReceipt(File directory, Stamp stamp) {
        File receiptFile = new File(directory, RECEIPT_FILE);
        if (!receiptFile.isFile()) return null;
        try {
            JSONObject receipt = new JSONObject(read(receiptFile));
            if (receipt.optInt("schema", 0) != SCHEMA) return null;
            if (!SCANNER_VERSION.equals(receipt.optString("scannerVersion"))) return null;
            if (!RULES_VERSION.equals(receipt.optString("rulesVersion"))) return null;
            if (!stamp.hostPackage().equals(receipt.optString("hostPackage"))) return null;
            if (stamp.versionCode() != receipt.optLong("versionCode", -1)) return null;
            if (!stamp.versionName().equals(receipt.optString("versionName", ""))) return null;
            if (stamp.lastUpdateTime() != receipt.optLong("lastUpdateTime", -1)) return null;
            if (!stamp.sourceKey().equals(receipt.optString("sourceKey", ""))) return null;
            if (!stamp.signerSha256().equals(receipt.optString("signerSha256", ""))) return null;
            String fingerprint = receipt.optString("fingerprint", "");
            if (!fingerprint.matches("[0-9a-f]{64}")) return null;
            String cacheFile = receipt.optString("cacheFile", "");
            if (!cacheFileName(fingerprint).equals(cacheFile)) return null;
            HostMapIdentity identity = new HostMapIdentity(stamp.hostPackage(),
                    stamp.versionCode(), stamp.versionName(), stamp.lastUpdateTime(),
                    stamp.sourceKey(), stamp.signerSha256(),
                    receipt.getString("apkSetSha256"), fingerprint);
            return identity;
        } catch (Throwable invalid) {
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
                List<String> details = new ArrayList<>();
                JSONArray stored = item.optJSONArray("candidateDetails");
                if (stored != null) {
                    int limit = Math.min(stored.length(),
                            HostAnchorResolver.CANDIDATE_STORE_LIMIT);
                    for (int i = 0; i < limit; i++) details.add(stored.optString(i, ""));
                }
                parsed.put(role, new HostAnchorResolver.Anchor(
                        role,
                        HostAnchorResolver.State.valueOf(item.getString("state")),
                        item.getString("confidence"),
                        item.getString("class"),
                        item.getString("method"),
                        item.getString("evidence"),
                        item.optInt("candidates", 0),
                        details));
            }
            return parsed.size() == HostAnchorResolver.roleNames().size() ? parsed : null;
        } catch (Throwable invalid) {
            return null;
        }
    }

    private static Stamp stamp(PackageInfo pkg, List<String> apks) {
        return new Stamp(HEALTH_PACKAGE, pkg.versionName == null ? "" : pkg.versionName,
                pkg.getLongVersionCode(), pkg.lastUpdateTime,
                HostMapIdentity.sourceKey(apks), signerSha256(pkg));
    }

    private static List<String> hostApks(PackageInfo pkg) {
        ApplicationInfo info = pkg.applicationInfo;
        List<String> apks = new ArrayList<>();
        if (info != null && info.sourceDir != null && !info.sourceDir.isBlank()) {
            apks.add(info.sourceDir);
        }
        if (info != null && info.splitSourceDirs != null) {
            String[] splits = Arrays.stream(info.splitSourceDirs)
                    .filter(path -> path != null && !path.isBlank())
                    .sorted().toArray(String[]::new);
            apks.addAll(Arrays.asList(splits));
        }
        return List.copyOf(apks);
    }

    private static String signerSha256(PackageInfo pkg) {
        try {
            SigningInfo signing = pkg.signingInfo;
            Signature[] signatures = signing == null ? null : signing.getApkContentsSigners();
            if (signatures == null || signatures.length == 0) {
                signatures = pkg.signatures;
            }
            if (signatures == null || signatures.length == 0) return "";
            List<byte[]> certificates = new ArrayList<>();
            for (Signature signature : signatures) {
                if (signature != null) certificates.add(signature.toByteArray());
            }
            return HostMapIdentity.certificateSha256(certificates);
        } catch (Throwable unavailable) {
            return "";
        }
    }

    private static File cacheDirectory(Context context) {
        return new File(context.getNoBackupFilesDir(), "host-map");
    }

    private static String cacheFileName(String fingerprint) {
        return "host-map-" + fingerprint + ".json";
    }

    private static JSONObject cacheHitView(JSONObject cached) {
        try {
            return new JSONObject(cached.toString())
                    .put("loaderMode", "cache")
                    .put("abi", "")
                    .put("status", "ready")
                    .put("cache", "hit");
        } catch (Throwable unavailable) {
            return cached;
        }
    }

    private static void pruneCache(File directory, String current) {
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            if (file.isFile() && name.startsWith("host-map-") && name.endsWith(".json")
                    && !current.equals(name)) file.delete();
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
            } finally {
                temporary.delete();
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

    private static String displayCount(int value) {
        return value < 0 ? "on-demand" : Integer.toString(value);
    }

    private static String shortHash(String value) {
        if (value == null || value.length() <= 12) return safe(value);
        return value.substring(0, 12);
    }

    private static boolean debugForceRescan() {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            Object value = properties.getMethod("get", String.class, String.class)
                    .invoke(null, "debug.oplusbridge.hostmap_rescan", "0");
            return "1".equals(value);
        } catch (Throwable unavailable) {
            return false;
        }
    }

    static String sourceKey(List<String> apks) {
        return HostMapIdentity.sourceKey(apks);
    }

    private static void finish(Listener listener, boolean ok, File json, String error) {
        if (listener == null) return;
        try {
            listener.finished(ok, json, error == null ? "" : error);
        } catch (RuntimeException ignored) {
            // The page can close while the background scan is finishing.
        }
    }

    record Stamp(String hostPackage, String versionName, long versionCode,
            long lastUpdateTime, String sourceKey, String signerSha256) {}
}
