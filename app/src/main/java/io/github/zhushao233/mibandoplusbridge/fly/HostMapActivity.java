// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import io.github.zhushao233.mibandoplusbridge.fly.hook.HostMap;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen;
import java.io.File;
import org.json.JSONArray;
import org.json.JSONObject;

/** On-device view of the dynamic host anchors. The page never opens or exports the host APK. */
public final class HostMapActivity extends AppCompatActivity {
    private BridgeScreen screen;
    private TextView hostText;
    private TextView rolesText;
    private TextView status;
    private BridgeScreen.ActionRow rescan;
    private boolean scanning;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        screen = BridgeScreen.attach(this, "宿主映射", true);
        LinearLayout host = screen.section("宿主信息");
        hostText = screen.bodyText(host, "正在读取 OPPO 健康信息…");
        LinearLayout roles = screen.section("锚点状态");
        rolesText = screen.bodyText(roles, "正在准备扫描…");
        LinearLayout actions = screen.section("操作");
        status = screen.caption(actions,
                "扫描在后台运行，只显示角色、匹配置信度和类名；账号与健康数据保持在本机。");
        rescan = screen.filled(actions, "重新扫描", () -> scan(true));
        screen.outlined(actions, "导出 HostMap", this::export);
        scan(false);
    }

    private void scan(boolean force) {
        if (scanning) return;
        scanning = true;
        rescan.setEnabled(false);
        status.setText(force ? "正在重新扫描…" : "正在读取缓存或扫描…");
        HostMap.Listener listener = (ok, file, error) -> runOnUiThread(() -> {
            if (isDestroyed()) return;
            scanning = false;
            rescan.setEnabled(true);
            render();
            if (ok && (error == null || error.isBlank())) {
                String path = file == null ? "应用外部目录" : file.getAbsolutePath();
                status.setText("扫描完成，已保存到 " + path);
            } else if (ok) {
                status.setText("已使用降级结果：" + error);
            } else {
                status.setText("扫描中断：" + (error == null || error.isBlank() ? "稍后再试" : error));
            }
        });
        if (force) {
            HostMap.rescanAsync(this, HostIdentity.HEALTH_PACKAGE, "host-map-page", listener);
        } else {
            HostMap.scanAsync(this, HostIdentity.HEALTH_PACKAGE, "host-map-page", listener);
        }
    }

    private void render() {
        JSONObject json = HostMap.readJson(this);
        if (json == null) {
            hostText.setText("宿主映射为空。点「重新扫描」后等待结果。");
            rolesText.setText("扫描完成后会在这里列出每个角色。");
            return;
        }
        StringBuilder host = new StringBuilder();
        host.append("版本：").append(text(json, "versionName", "—")).append('\n');
        host.append("版本号：").append(json.optLong("versionCode", 0)).append('\n');
        host.append("扫描后端：").append(text(json, "scanner", "—")).append('\n');
        host.append("加载方式：").append(text(json, "loaderMode", "—")).append('\n');
        host.append("进程 ABI：").append(text(json, "abi", "—")).append('\n');
        host.append("映射状态：").append(text(json, "status", "—")).append('\n');
        host.append("缓存状态：").append(text(json, "cache", "—")).append('\n');
        JSONArray splits = json.optJSONArray("splits");
        host.append("APK 分片：").append(splits == null ? 0 : splits.length()).append('\n');
        String hash = json.optString("fingerprint", json.optString("apkSha256", ""));
        host.append("内容指纹：").append(shortHash(hash)).append('\n');
        JSONObject anchors = json.optJSONObject("anchors");
        int ambiguous = 0;
        if (anchors != null) {
            java.util.Iterator<String> keys = anchors.keys();
            while (keys.hasNext()) {
                JSONObject item = anchors.optJSONObject(keys.next());
                if (item != null && "AMBIGUOUS".equals(item.optString("state"))) ambiguous++;
            }
        }
        host.append("多候选角色：").append(ambiguous).append('\n');
        host.append("Dex：").append(json.optInt("dexCount", 0)).append('\n');
        host.append("类：").append(countText(json, "classCount")).append('\n');
        host.append("方法：").append(countText(json, "methodCount")).append('\n');
        host.append("扫描耗时：").append(json.optLong("scanMs", 0)).append(" ms");
        hostText.setText(host.toString());

        JSONArray lines = json.optJSONArray("lines");
        if (lines == null || lines.length() == 0) {
            rolesText.setText("结果里暂无角色行。");
            return;
        }
        StringBuilder roles = new StringBuilder();
        for (int i = 0; i < lines.length(); i++) {
            if (i > 0) roles.append('\n');
            roles.append(lines.optString(i));
        }
        rolesText.setText(roles.toString());
    }

    private void export() {
        File file = HostMap.externalJson(this);
        if (file == null || !file.isFile()) {
            Toast.makeText(this, "先完成一次扫描，再导出 HostMap。", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(this,
                    BuildConfig.APPLICATION_ID + ".debuglog", file);
            Intent send = new Intent(Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "导出 HostMap"));
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "HostMap 已保存在 " + file.getAbsolutePath(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private static String text(JSONObject json, String key, String fallback) {
        String value = json.optString(key, fallback);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String shortHash(String value) {
        if (value == null || value.isBlank()) return "—";
        return value.length() <= 16 ? value : value.substring(0, 16) + "…";
    }

    private static String countText(JSONObject json, String key) {
        int value = json.optInt(key, -1);
        return value < 0 ? "按需查询" : Integer.toString(value);
    }
}
