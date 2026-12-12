// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Receives a HostMap from the module code running inside a target process. That process cannot
 * write the module's private cache, so the map is validated here and stored by the module process.
 */
public final class HostMapProvider extends ContentProvider {
    public static final String AUTHORITY =
            "io.github.zhushao233.mibandoplusbridge.fly.host-map";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY);
    public static final String METHOD_PUBLISH = "publish";
    private static final int MAX_JSON_BYTES = 512 * 1024;

    @Override public boolean onCreate() {
        return true;
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (!METHOD_PUBLISH.equals(method)) throw new SecurityException("HOST_MAP_METHOD_UNSUPPORTED");
        Context context = getContext();
        if (context == null) throw new IllegalStateException("HOST_MAP_CONTEXT_MISSING");
        String claimed = extras == null ? "" : extras.getString("package", "");
        String packageName = ModuleStatusProvider.authorizedPackage(
                context, Binder.getCallingUid(), claimed);
        if (packageName == null) throw new SecurityException("HOST_MAP_CALLER_NOT_TARGET");

        String text = extras == null ? "" : extras.getString("json", "");
        if (text == null || text.isBlank() || text.getBytes(StandardCharsets.UTF_8).length > MAX_JSON_BYTES) {
            throw new SecurityException("HOST_MAP_PAYLOAD_INVALID");
        }
        JSONObject json;
        long versionCode;
        try {
            json = new JSONObject(text);
            if (!packageName.equals(json.optString("hostPackage"))) {
                throw new SecurityException("HOST_MAP_PACKAGE_MISMATCH");
            }
            versionCode = json.optLong("versionCode", -1);
            JSONObject anchors = json.optJSONObject("anchors");
            JSONArray lines = json.optJSONArray("lines");
            if (versionCode <= 0 || anchors == null || lines == null) {
                throw new SecurityException("HOST_MAP_PAYLOAD_INVALID");
            }
        } catch (org.json.JSONException invalid) {
            throw new SecurityException("HOST_MAP_PAYLOAD_INVALID");
        }

        File external = externalFile(context);
        File cached = new File(new File(context.getNoBackupFilesDir(), "host-map"),
                "host-map-" + versionCode + ".json");
        if (!write(external, json) || !write(cached, json)) {
            throw new IllegalStateException("HOST_MAP_WRITE_FAILED");
        }
        Bundle result = new Bundle();
        result.putString("status", "OK");
        result.putString("path", external.getAbsolutePath());
        return result;
    }

    private static File externalFile(Context context) {
        File base = context.getExternalFilesDir(null);
        if (base == null) base = context.getNoBackupFilesDir();
        return new File(new File(base, "host-map"), "host-map.json");
    }

    private static boolean write(File file, JSONObject json) {
        File parent = file.getParentFile();
        if (parent == null || (!parent.isDirectory() && !parent.mkdirs())) return false;
        File temporary = new File(parent, file.getName() + ".tmp");
        byte[] bytes;
        try {
            bytes = json.toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (org.json.JSONException invalid) {
            return false;
        }
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            out.write(bytes);
        } catch (IOException failure) {
            return false;
        }
        if (temporary.renameTo(file)) return true;
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(bytes);
            return true;
        } catch (IOException failure) {
            return false;
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        throw new SecurityException("HOST_MAP_IPC_ONLY");
    }

    @Override public String getType(Uri uri) {
        return null;
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        throw new SecurityException("HOST_MAP_IPC_ONLY");
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new SecurityException("HOST_MAP_IPC_ONLY");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new SecurityException("HOST_MAP_IPC_ONLY");
    }
}
