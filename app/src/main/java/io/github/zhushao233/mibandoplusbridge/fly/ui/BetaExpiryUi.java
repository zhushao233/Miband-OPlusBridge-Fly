// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.app.Activity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import io.github.zhushao233.mibandoplusbridge.fly.data.BetaPolicy;
import java.util.WeakHashMap;

/** Shows one blocking dialog per activity after the public beta deadline. */
public final class BetaExpiryUi {
    private static final WeakHashMap<Activity, Boolean> SHOWN = new WeakHashMap<>();

    private BetaExpiryUi() { }

    public static boolean block(Activity activity) {
        if (!BetaPolicy.expired()) return false;
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return true;
        synchronized (SHOWN) {
            if (SHOWN.put(activity, Boolean.TRUE) != null) return true;
        }
        new MaterialAlertDialogBuilder(activity)
                .setTitle("公测版本已到期")
                .setMessage(BetaPolicy.expiredMessage())
                .setCancelable(false)
                .setPositiveButton("退出", (dialog, which) -> activity.finish())
                .show();
        return true;
    }
}
