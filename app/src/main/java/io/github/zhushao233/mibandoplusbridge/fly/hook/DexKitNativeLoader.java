// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import io.github.zhushao233.mibandoplusbridge.fly.BuildConfig;
import java.io.File;

/** Loads the module-owned DexKit native library without assuming Xposed exposes module libs. */
final class DexKitNativeLoader {
    record Result(boolean available, String mode, String abi, String reason) {}

    private static Result loaded;

    private DexKitNativeLoader() {}

    static synchronized Result load(Context context) {
        if (loaded != null) return loaded;
        String mode = debugMode();
        if ("legacy".equals(mode)) {
            loaded = new Result(false, "forced-legacy", "", "debug-forced");
            return loaded;
        }
        Throwable directFailure = null;
        if (!"extract".equals(mode)) {
            try {
                System.loadLibrary("dexkit");
                verifyBridgeClass();
                loaded = new Result(true, "direct", primaryAbi(), "");
                return loaded;
            } catch (Throwable failure) {
                directFailure = failure;
            }
        }
        try {
            if (context == null) throw new IllegalStateException("no-context");
            PackageManager manager = context.getPackageManager();
            PackageInfo module = manager.getPackageInfo(BuildConfig.APPLICATION_ID, 0);
            ApplicationInfo info = module.applicationInfo;
            if (info == null || info.sourceDir == null || info.sourceDir.isBlank()) {
                throw new IllegalStateException("module-apk-missing");
            }
            File root = new File(context.getCodeCacheDir(), "host-map-dexkit");
            DexKitLibraryExtractor.Extraction extracted = DexKitLibraryExtractor.extract(
                    new File(info.sourceDir), root, module.getLongVersionCode(),
                    Build.SUPPORTED_ABIS);
            System.load(extracted.file().getAbsolutePath());
            verifyBridgeClass();
            loaded = new Result(true, "extracted", extracted.abi(), "");
            return loaded;
        } catch (Throwable extractedFailure) {
            String reason = extractedFailure.getClass().getSimpleName();
            if (directFailure != null) {
                reason += ";" + directFailure.getClass().getSimpleName();
            }
            loaded = new Result(false, "none", "", reason);
            return loaded;
        }
    }

    static void resetForTests() {
        loaded = null;
    }

    private static void verifyBridgeClass() throws ClassNotFoundException {
        Class.forName("org.luckypray.dexkit.DexKitBridge", true,
                DexKitNativeLoader.class.getClassLoader());
    }

    private static String primaryAbi() {
        return Build.SUPPORTED_ABIS.length == 0 ? "" : Build.SUPPORTED_ABIS[0];
    }

    private static String debugMode() {
        if (!BuildConfig.DEBUG) return "auto";
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            Object value = properties.getMethod("get", String.class, String.class)
                    .invoke(null, "debug.oplusbridge.dexkit", "auto");
            return value instanceof String ? (String) value : "auto";
        } catch (Throwable unavailable) {
            return "auto";
        }
    }
}
