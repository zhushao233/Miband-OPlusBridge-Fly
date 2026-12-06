// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.os.Bundle;
import android.widget.LinearLayout;
import androidx.appcompat.app.AppCompatActivity;

/** Privacy rationale page opened from the Health Connect permission screen. */
public final class HealthPermissionRationaleActivity extends AppCompatActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        BridgeScreen screen = BridgeScreen.attach(this, Copy.HEALTH_CONNECT_PRIVACY_TITLE, true);
        LinearLayout data = screen.section(Copy.HEALTH_CONNECT_PRIVACY_DATA_TITLE);
        screen.bodyText(data, Copy.HEALTH_CONNECT_PRIVACY_DATA);
        LinearLayout control = screen.section(Copy.HEALTH_CONNECT_PRIVACY_CONTROL_TITLE);
        screen.bodyText(control, Copy.HEALTH_CONNECT_PRIVACY_CONTROL);
        screen.textButton(control, Copy.BACK, this::finish);
    }
}
