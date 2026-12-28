// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.UserManager;
import android.util.Log;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.SppDiagnosticClient;

/** After boot, unlock, or a package replace, resume the live link while this module still owns the band. A locked user returns first. */
public final class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action) && !Intent.ACTION_USER_UNLOCKED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) return;
        if (!context.getSystemService(UserManager.class).isUserUnlocked()) return;
        // A reboot ends any external-app session; a package update keeps its handoff paused.
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_USER_UNLOCKED.equals(action)) {
            BandLiveService.clearExternalPause(context);
        }
        PendingResult pending = goAsync();
        Thread restore = new Thread(() -> {
            try {
                context.getContentResolver().notifyChange(
                        io.github.zhushao233.mibandoplusbridge.fly.integration.DeviceCardProvider.URI, null);
                OwnershipController owner = new OwnershipController(context);
                BandStateRepository repository = new BandStateRepository(context);
                if (repository.isRegistered() && owner.nativeReady()
                        && !BandLiveService.pausedForExternalApp(context)) {
                    BandLiveService.startBlocking(context);
                } else {
                    repository.markSessionClosed();
                    BandLiveService.stop(context);
                    SppDiagnosticClient.stopAllAndWait();
                }
            } catch (RuntimeException unavailable) {
                Log.i("OplusBandBridge", "BOOT_OWNERSHIP_RECOVERY_REQUIRED");
            } finally {
                pending.finish();
            }
        }, "OplusBandBootRecovery");
        restore.setDaemon(true);
        restore.start();
    }
}
