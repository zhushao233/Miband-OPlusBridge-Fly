// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import android.content.Context;
import android.os.UserManager;
import io.github.zhushao233.mibandoplusbridge.fly.integration.HealthQueueProvider;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandEcgParser;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Turns ECG files that the band pushed into its local history archive into OPPO Health queue
 * rows. Mi Fitness is not consulted; the archive is written by the live bridge session.
 */
public final class BandEcgImporter {
    private static final String FINGERPRINT_VERSION = "band-ecg-v1|";

    private BandEcgImporter() {}

    public static final class Failure extends Exception {
        public final String code;

        Failure(String code) {
            super(code);
            this.code = code;
        }

        Failure(String code, Throwable cause) {
            super(code, cause);
            this.code = code;
        }
    }

    public static int importArchived(Context context) throws Failure {
        Context app = context.getApplicationContext();
        if (app == null) app = context;
        UserManager users = app.getSystemService(UserManager.class);
        if (users != null && !users.isUserUnlocked()) {
            throw new Failure("BAND_ECG_USER_LOCKED");
        }
        BindingStore.Identity identity;
        try {
            identity = new BindingStore(app).readIdentity();
        } catch (Exception unavailable) {
            throw new Failure("BAND_ECG_NO_BINDING", unavailable);
        }
        String bridgeId = identity == null ? "" : identity.deviceId();
        String mac = mac(identity == null ? "" : identity.address());
        if (bridgeId.isBlank() || mac.isEmpty()) throw new Failure("BAND_ECG_NO_BINDING");

        RawFitnessFileStore raw = new RawFitnessFileStore(app);
        int queued = 0;
        int invalid = 0;
        try (HealthRecordStore store = new HealthRecordStore(app)) {
            if (store.confirmedAccountHash() == null) throw new Failure("BAND_ECG_NO_ACCOUNT");
            List<String> hashes = store.unparsedArchiveHashes(bridgeId);
            if (hashes.isEmpty()) return 0;
            for (String hash : hashes) {
                String recordId = "band-ecg-" + hash.substring(0, 16);
                String fingerprint = BandEcgParser.sha256(FINGERPRINT_VERSION + hash);
                if (fingerprint.equals(store.lastFingerprintForId(recordId))) continue;
                byte[] bytes;
                try {
                    bytes = raw.readFile(hash);
                } catch (Exception unreadable) {
                    continue;
                }
                try {
                    if (bytes.length < 12) continue;
                    int descriptor = bytes[6] & 0xff;
                    if (((descriptor & 0x7f) >>> 2) != BandEcgParser.DAILY_TYPE) continue;
                    BandEcgParser.Ecg ecg;
                    try {
                        ecg = BandEcgParser.parseFile(bytes);
                    } catch (IllegalArgumentException malformed) {
                        invalid++;
                        continue;
                    }
                    EcgPayload payload = new EcgPayload(recordId, mac, ecg.startMs(), ecg.endMs(),
                            ecg.avgHeartRate, ecg.resultId(), ecg.resultName(), ecg.data);
                    HealthRecordStore.EnqueueResult result = store.enqueueEcg(recordId, mac,
                            fingerprint, payload.toJson().toString());
                    if (result.added()) queued++;
                } catch (IllegalArgumentException malformed) {
                    invalid++;
                } finally {
                    Arrays.fill(bytes, (byte) 0);
                }
            }
        } catch (Failure noAccount) {
            throw noAccount;
        } catch (Exception failed) {
            throw new Failure("BAND_ECG_READ_INTERRUPTED", failed);
        } finally {
            if (queued > 0) {
                app.getContentResolver().notifyChange(HealthQueueProvider.ECG_URI, null);
            }
        }
        if (invalid > 0) SessionLog.line(app, "band ecg skipped malformed=" + invalid);
        return queued;
    }

    private static String mac(String value) {
        if (value == null) return "";
        String text = value.trim().toUpperCase(Locale.ROOT);
        return text.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}") ? text : "";
    }
}
