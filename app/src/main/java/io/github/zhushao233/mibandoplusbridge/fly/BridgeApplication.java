// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly;

import android.app.Application;
import android.content.Context;
import io.github.zhushao233.mibandoplusbridge.fly.data.LegacyPrefsMigration;

public final class BridgeApplication extends Application {
    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        // Content providers open preferences before Application.onCreate runs.
        LegacyPrefsMigration.run(base);
    }
}
