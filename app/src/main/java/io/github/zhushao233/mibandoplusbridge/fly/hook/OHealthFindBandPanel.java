// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The device page's find row opens this panel instead of silently sending the command.
 * Ringing stays owned by {@link OHealthFindPhoneHook}; the panel only mirrors and toggles it.
 */
final class OHealthFindBandPanel {
    private static final int BACKGROUND = 0xFF0E0E0E;
    private static final int CARD = 0xFF1B1B1B;
    private static final int TEXT = 0xFFF4F4F4;
    private static final int SECONDARY = 0xFF9AA0A6;
    private static final int ACCENT = 0xFF2F6BFF;
    private static final int ONLINE = 0xFF57D38C;

    private static OHealthFindBandPanel current;

    private final Context context;
    private final Dialog dialog;
    private final TextView connection;
    private final TextView status;
    private final TextView action;
    private final ImageView icon;

    private OHealthFindBandPanel(Context context) {
        this.context = context;
        dialog = new Dialog(context, android.R.style.Theme_DeviceDefault_NoActionBar);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(false);
        LinearLayout root = column();
        root.setBackgroundColor(BACKGROUND);
        int pad = dp(24);
        root.setPadding(pad, dp(12), pad, dp(24));

        LinearLayout top = row();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = text("←", 28, TEXT);
        back.setGravity(Gravity.CENTER);
        back.setPadding(dp(6), 0, dp(18), 0);
        back.setOnClickListener(v -> dialog.dismiss());
        top.addView(back, new LinearLayout.LayoutParams(-2, -2));
        TextView title = text("查找手环", 18, TEXT);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(top, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout card = column();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(rounded(CARD, 28));
        card.setPadding(dp(20), dp(36), dp(20), dp(30));
        LinearLayout.LayoutParams cardParams =
                new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(24);
        root.addView(card, cardParams);

        Bundle band = OHealthDeviceHook.registeredSnapshot();
        String name = band == null ? "" : band.getString("name", "");
        boolean connected = band != null && band.getBoolean("connected", false);
        TextView device = text(name == null || name.isBlank() ? "小米手环" : name, 24, TEXT);
        device.setTypeface(null, android.graphics.Typeface.BOLD);
        card.addView(device, new LinearLayout.LayoutParams(-2, -2));
        connection = text(connected ? "已连接" : "等待连接", 13,
                connected ? ONLINE : SECONDARY);
        connection.setPadding(0, dp(8), 0, dp(28));
        card.addView(connection, new LinearLayout.LayoutParams(-2, -2));

        icon = new ImageView(context);
        icon.setImageResource(findIcon(context));
        icon.setColorFilter(TEXT);
        icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        icon.setPadding(dp(36), dp(36), dp(36), dp(36));
        icon.setBackground(circle(0xFF17342C));
        card.addView(icon, new LinearLayout.LayoutParams(dp(160), dp(160)));

        status = text("点击“开始”后，手环会亮屏并响铃 60 秒", 13, SECONDARY);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(8), dp(28), dp(8), dp(20));
        card.addView(status, new LinearLayout.LayoutParams(-1, -2));

        action = text("开始", 17, Color.WHITE);
        action.setTypeface(null, android.graphics.Typeface.BOLD);
        action.setGravity(Gravity.CENTER);
        action.setBackground(rounded(ACCENT, 28));
        action.setClickable(true);
        action.setOnClickListener(v -> toggle());
        card.addView(action, new LinearLayout.LayoutParams(-1, dp(56)));

        dialog.setContentView(root);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(BACKGROUND));
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(BACKGROUND);
            window.setNavigationBarColor(BACKGROUND);
        }
        dialog.setOnDismissListener(d -> {
            OHealthFindPhoneHook.setFindWatchListener(null);
            OHealthFindPhoneHook.stopFindWatch(context, "panel-close");
            if (current == this) current = null;
        });
    }

    static boolean show(Context context) {
        if (context == null) return false;
        if (current != null) {
            current.refresh();
            return true;
        }
        OHealthFindBandPanel panel = new OHealthFindBandPanel(context);
        current = panel;
        OHealthFindPhoneHook.setFindWatchListener(panel::refresh);
        panel.refresh();
        try {
            panel.dialog.show();
        } catch (Throwable unavailable) {
            current = null;
            OHealthFindPhoneHook.setFindWatchListener(null);
            return false;
        }
        Window window = panel.dialog.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        return true;
    }

    private void toggle() {
        if (OHealthFindPhoneHook.isFindingWatch()) {
            OHealthFindPhoneHook.stopFindWatch(context, "panel");
        } else if (!OHealthFindPhoneHook.startFindWatch(context)) {
            status.setText("手环连接中，稍后再试");
        }
        refresh();
    }

    private void refresh() {
        boolean ringing = OHealthFindPhoneHook.isFindingWatch();
        if (ringing) {
            status.setText("手环正在响铃");
            action.setText("停止");
            action.setBackground(rounded(0xFF3A3A3A, 28));
            icon.setBackground(circle(0xFF17342C));
        } else {
            status.setText("点击“开始”后，手环会亮屏并响铃 60 秒");
            action.setText("开始");
            action.setBackground(rounded(ACCENT, 28));
            icon.setBackground(circle(0xFF202020));
        }
        Bundle band = OHealthDeviceHook.registeredSnapshot();
        boolean connected = band != null && band.getBoolean("connected", false);
        connection.setText(connected ? "已连接" : "等待连接");
        connection.setTextColor(connected ? ONLINE : SECONDARY);
    }

    private static int findIcon(Context context) {
        int icon = context.getResources().getIdentifier(
                "settings_ic_find_device", "drawable", "com.heytap.health");
        return icon == 0 ? android.R.drawable.ic_menu_search : icon;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        return layout;
    }

    private TextView text(String value, int sp, int color) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        return view;
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radiusDp));
        return drawable;
    }

    private GradientDrawable circle(int color) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.OVAL);
        drawable.setColor(color);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
