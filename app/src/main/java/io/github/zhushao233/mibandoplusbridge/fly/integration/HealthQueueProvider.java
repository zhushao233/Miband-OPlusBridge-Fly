// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.Process;
import android.os.UserManager;
import io.github.zhushao233.mibandoplusbridge.fly.HostIdentity;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandHistoryParser.Measurement;
import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecordStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateAuditStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateAuditStore.Request;
import io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateReview;
import org.json.JSONArray;
import org.json.JSONObject;

/** Pending writes in credential-encrypted storage. Callers are checked by package name and read only the confirmed account. */
public final class HealthQueueProvider extends ContentProvider {
    public static final String AUTHORITY = "io.github.zhushao233.mibandoplusbridge.fly.health";
    public static final Uri URI = Uri.parse("content://" + AUTHORITY + "/pending");
    public static final Uri RECORDS_URI = Uri.parse("content://" + AUTHORITY + "/records");
    public static final Uri ECG_URI = Uri.parse("content://" + AUTHORITY + "/ecg-pending");
    public static final Uri STEP_AUDITS_URI = Uri.parse("content://" + AUTHORITY + "/step-audits");
    public static final Uri STEP_REVIEWS_URI = Uri.parse("content://" + AUTHORITY + "/step-reviews");
    public static final Uri STEP_REPAIRED_URI = Uri.parse("content://" + AUTHORITY + "/step-repaired");
    private static final String HOST = "com.heytap.health";
    private static final String[] COLUMNS = {"recordId", "revision", "record"};
    private volatile HealthRecordStore store;
    private String proposedFingerprint;
    private long proposedAtMs;

    /** Pure-Java helpers kept in a nested class so JVM unit tests do not initialize Android Uri statics. */
    static final class Operations {
        @FunctionalInterface
        interface BatchAckStore {
            int acknowledgeBatch(String account, String[] recordIds, int[] revisions);
        }

        static int handleAckBatch(boolean self, java.util.Set<String> keys, String account,
                String[] recordIds, int[] revisions, BatchAckStore ackStore, Runnable onChanged) {
            if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
            if (keys == null || !keys.equals(java.util.Set.of("account", "recordIds", "revisions"))) {
                throw new IllegalArgumentException("HEALTH_RECEIPT_REQUIRED");
            }
            if (recordIds == null || revisions == null || recordIds.length != revisions.length
                    || recordIds.length > HealthRecordStore.PAGE_SIZE) {
                throw new IllegalArgumentException("INVALID_HEALTH_RECEIPT");
            }
            int removed = ackStore.acknowledgeBatch(account, recordIds, revisions);
            if (removed > 0) onChanged.run();
            return removed;
        }

        static void requireStepRequestIdentity(Request request, String account, String device, String address) {
            if (account == null || !account.equals(request.accountHash())
                    || device == null || !device.equals(request.queuedDevice())
                    || address == null || !address.equals(request.nativeDevice())) {
                throw new SecurityException("STEP_AUDIT_IDENTITY_CHANGED");
            }
        }

        static void validateStepRequests(java.util.List<Request> requests, String account, String device,
                String address, Runnable checkCollectionReady) {
            if (requests.isEmpty()) return;
            for (Request request : requests) {
                requireStepRequestIdentity(request, account, device, address);
            }
            checkCollectionReady.run();
        }
    }

    @Override public boolean onCreate() {
        store = new HealthRecordStore(getContext());
        return true;
    }

    private void requireUnlocked() {
        if (!getContext().getSystemService(UserManager.class).isUserUnlocked()) {
            throw new SecurityException("HEALTH_USER_LOCKED");
        }
    }

    private boolean requireCaller() {
        int uid = Binder.getCallingUid();
        if (uid == Process.myUid()) return true;
        if (!io.github.zhushao233.mibandoplusbridge.fly.HostIdentity.uidHas(getContext(), uid, HOST)) {
            throw new SecurityException("HEALTH_CALLER_NOT_AUTHORIZED");
        }
        return false;
    }

    private static void requireSelf(boolean self) {
        if (!self) throw new SecurityException("HEALTH_SELF_REQUIRED");
    }

    private static boolean recordsUri(Uri uri) {
        if (URI.equals(uri)) return false;
        if (uri == null || !RECORDS_URI.equals(uri.buildUpon().clearQuery().build())
                || !java.util.Set.of("after").containsAll(uri.getQueryParameterNames())
                || uri.getQueryParameters("after").size() > 1) {
            throw new IllegalArgumentException("UNSUPPORTED_HEALTH_URI");
        }
        return true;
    }

    private void requireCollectionReady(String deviceId) {
        if (!store.ownsDeviceArchive(deviceId)) {
            throw new SecurityException("HEALTH_ARCHIVE_OWNERSHIP_REQUIRED");
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) {
        requireCaller();
        requireUnlocked();
        boolean ecg = ECG_URI.equals(uri);
        boolean history = !ecg && recordsUri(uri);
        if (sortOrder != null || projection != null && !java.util.Arrays.equals(projection, COLUMNS)) {
            throw new IllegalArgumentException("UNSUPPORTED_HEALTH_PROJECTION");
        }
        Cursor cursor;
        if (ecg) {
            if (!"account=?".equals(selection) || selectionArgs == null || selectionArgs.length != 1) {
                throw new IllegalArgumentException("HEALTH_ACCOUNT_SELECTION_REQUIRED");
            }
            cursor = store.pendingEcg(selectionArgs[0]);
        } else if (history) {
            if (!"account=? AND deviceId=? AND kind=? AND startMs<? AND endMs>?".equals(selection)
                    || selectionArgs == null || selectionArgs.length != 5) {
                throw new IllegalArgumentException("HEALTH_RECORD_SELECTION_REQUIRED");
            }
            if ("steps_day".equals(selectionArgs[2]) || "steps_interval".equals(selectionArgs[2])) {
                new io.github.zhushao233.mibandoplusbridge.fly.data.RawFitnessFileStore(getContext()).refreshStepMetrics();
            }
            if ("sleep_interval".equals(selectionArgs[2]) || "sleep_stage".equals(selectionArgs[2])
                    || "sleep_breath".equals(selectionArgs[2])) {
                new io.github.zhushao233.mibandoplusbridge.fly.data.RawFitnessFileStore(getContext()).refreshSleepBreathMetrics();
            }
            cursor = store.records(selectionArgs[0], selectionArgs[1], selectionArgs[2],
                    Long.parseLong(selectionArgs[4]), Long.parseLong(selectionArgs[3]), uri.getQueryParameter("after"));
        } else {
            if (!"account=?".equals(selection) || selectionArgs == null || selectionArgs.length != 1) {
                throw new IllegalArgumentException("HEALTH_ACCOUNT_SELECTION_REQUIRED");
            }
            cursor = store.pending(selectionArgs[0]);
        }
        cursor.setNotificationUri(getContext().getContentResolver(),
                ecg ? ECG_URI : history ? RECORDS_URI : URI);
        return cursor;
    }

    @Override public synchronized Bundle call(String method, String arg, Bundle extras) {
        boolean self = requireCaller();
        requireUnlocked();
        if (method == null) throw new IllegalArgumentException("UNSUPPORTED_HEALTH_OPERATION");
        switch (method) {
            case "scheduleStepAudits":
            case "stepAudits":
            case "reportStepAudit":
            case "completeStepAudit":
            case "approveStepAudit":
                return stepAudit(method, self, extras);
            case "adoptAccount": {
                if (self || extras == null) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                String account = extras.getString("account");
                if (account == null || account.isBlank() || account.length() > 512
                        || "com.heytap.health".equals(account)) {
                    return status(store.accountState());
                }
                String adopted = store.adoptAccount(account);
                if ("ACCOUNT_PROPOSAL_REQUIRED".equals(adopted)) {
                    proposedFingerprint = HealthRecordStore.hashAccount(account);
                    proposedAtMs = SystemClock.elapsedRealtime();
                    return proposalStatus();
                }
                notifyRecordsChanged();
                return status(adopted);
            }
            case "proposeAccount": {
                if (self || extras == null) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                String account = extras.getString("account");
                if (account == null || account.isBlank() || account.length() > 512
                        || "com.heytap.health".equals(account)) {
                    return status(store.accountState());
                }
                proposedFingerprint = HealthRecordStore.proposeAccount(account);
                proposedAtMs = SystemClock.elapsedRealtime();
                return status("ACCOUNT_PROPOSED");
            }
            case "confirmProposedAccount": {
                requireSelf(self);
                long now = SystemClock.elapsedRealtime();
                String error = HealthRecordStore.proposalError(proposedFingerprint,
                        extras == null ? null : extras.getString("expectedFingerprint"),
                        extras != null && extras.getBoolean("userConfirmed", false), proposedAtMs, now);
                if (error != null) {
                    if ("HEALTH_ACCOUNT_PROPOSAL_EXPIRED".equals(error)) {
                        throw new IllegalStateException(error);
                    }
                    throw new SecurityException(error);
                }
                store.confirmAccountHash(proposedFingerprint);
                proposedFingerprint = null;
                notifyRecordsChanged();
                return status("HEALTH_ACCOUNT_CONFIRMED");
            }
            case "enqueueMeasurement": {
                requireSelf(self);
                if (extras == null || extras.getString("measurement") == null) {
                    throw new IllegalArgumentException("HEALTH_MEASUREMENT_REQUIRED");
                }
                try {
                    Measurement measurement = Measurement.fromJson(
                            new JSONObject(extras.getString("measurement")));
                    requireCollectionReady(measurement.deviceId);
                    HealthRecordStore.EnqueueResult queued = store.enqueueMeasurement(measurement);
                    if (queued.added()) notifyRecordsChanged();
                    Bundle result = status(queued.added() ? "HEALTH_QUEUED" : "HEALTH_ALREADY_QUEUED");
                    result.putInt("revision", queued.revision());
                    return result;
                } catch (org.json.JSONException malformed) {
                    throw new IllegalArgumentException("INVALID_HEALTH_MEASUREMENT", malformed);
                }
            }
            case "status": {
                requireSelf(self);
                Bundle result = status(store.accountState());
                appendProposal(result, store.confirmedAccountHash(), SystemClock.elapsedRealtime());
                return result;
            }
            case "ack": {
                if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                if (extras == null || !extras.keySet().equals(java.util.Set.of("account", "recordId", "revision"))) {
                    throw new IllegalArgumentException("HEALTH_RECEIPT_REQUIRED");
                }
                int removed = store.acknowledge(extras.getString("account"), extras.getString("recordId"),
                        extras.getInt("revision", 0));
                if (removed != 0) notifyRecordsChanged();
                Bundle result = status("HEALTH_ACKNOWLEDGED");
                result.putInt("acknowledged", removed);
                return result;
            }
            case "ackBatch": {
                int removed = Operations.handleAckBatch(self, extras == null ? null : extras.keySet(),
                        extras == null ? null : extras.getString("account"),
                        extras == null ? null : extras.getStringArray("recordIds"),
                        extras == null ? null : extras.getIntArray("revisions"),
                        store::acknowledgeBatch, this::notifyRecordsChanged);
                Bundle result = status("HEALTH_ACKNOWLEDGED");
                result.putInt("acknowledged", removed);
                return result;
            }
            case "ackEcg": {
                if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                if (extras == null || !extras.keySet().equals(java.util.Set.of("account", "recordId", "revision"))) {
                    throw new IllegalArgumentException("HEALTH_RECEIPT_REQUIRED");
                }
                int removed = store.acknowledgeEcg(extras.getString("account"),
                        extras.getString("recordId"), extras.getInt("revision", 0));
                if (removed != 0) notifyEcgChanged();
                Bundle result = status("HEALTH_ACKNOWLEDGED");
                result.putInt("acknowledged", removed);
                return result;
            }
            case "ackEcgBatch": {
                int removed = Operations.handleAckBatch(self, extras == null ? null : extras.keySet(),
                        extras == null ? null : extras.getString("account"),
                        extras == null ? null : extras.getStringArray("recordIds"),
                        extras == null ? null : extras.getIntArray("revisions"),
                        store::acknowledgeEcgBatch, this::notifyEcgChanged);
                Bundle result = status("HEALTH_ACKNOWLEDGED");
                result.putInt("acknowledged", removed);
                return result;
            }
            case "releaseUnsupported": {
                if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                if (extras == null || !extras.keySet().equals(java.util.Set.of("account", "recordId", "revision"))) {
                    throw new IllegalArgumentException("HEALTH_RECEIPT_REQUIRED");
                }
                int removed;
                try {
                    removed = store.releaseUnsupported(extras.getString("account"), extras.getString("recordId"),
                            extras.getInt("revision", 0));
                } catch (org.json.JSONException malformed) {
                    throw new IllegalArgumentException("INVALID_HEALTH_RECORD", malformed);
                }
                if (removed != 0) notifyRecordsChanged();
                Bundle result = status("HEALTH_HOST_UNSUPPORTED");
                result.putInt("released", removed);
                return result;
            }
            case "unmeasuredStress": {
                if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                String account = account(extras);
                var gaps = store.unmeasuredStress(account);
                long[] starts = new long[gaps.size()];
                long[] ends = new long[gaps.size()];
                String[] devices = new String[gaps.size()];
                for (int i = 0; i < gaps.size(); i++) {
                    starts[i] = gaps.get(i).startMs();
                    ends[i] = gaps.get(i).endMs();
                    devices[i] = gaps.get(i).deviceId();
                }
                Bundle result = status("STRESS_GAPS");
                result.putLongArray("starts", starts);
                result.putLongArray("ends", ends);
                result.putStringArray("devices", devices);
                return result;
            }
            case "forgetUnmeasuredStress": {
                if (self) throw new SecurityException("OHEALTH_CALLER_REQUIRED");
                int removed = store.forgetUnmeasuredStress(account(extras));
                if (removed != 0) notifyRecordsChanged();
                Bundle result = status("STRESS_ZEROS_FORGOTTEN");
                result.putInt("removed", removed);
                return result;
            }
            default:
                throw new IllegalArgumentException("UNSUPPORTED_HEALTH_OPERATION");
        }
    }

    private Bundle stepAudit(String method, boolean self, Bundle extras) {
        if (self != "approveStepAudit".equals(method)) throw new SecurityException("STEP_AUDIT_CALLER_REQUIRED");
        BandStateRepository band = new BandStateRepository(getContext());
        String device = LocalPrefs.open(getContext(), "band-state").getString("deviceId", "");
        String account = store.confirmedAccountHash();
        if (!band.isRegistered() || device.isBlank() || account == null) {
            throw new SecurityException("STEP_AUDIT_COLLECTION_REQUIRED");
        }
        String address = "approveStepAudit".equals(method) ? null : band.address();
        StepAggregateAuditStore audits = new StepAggregateAuditStore(getContext());
        try {
            if ("stepAudits".equals(method)) {
                var list = audits.entries(account, device);
                java.util.List<Request> requests = new java.util.ArrayList<>(list.size());
                for (StepAggregateAuditStore.Entry entry : list) requests.add(entry.request());
                Operations.validateStepRequests(requests, account, device, address,
                        () -> requireCollectionReady(device));
                JSONArray entries = new JSONArray();
                for (StepAggregateAuditStore.Entry entry : list) {
                    JSONObject item = new JSONObject().put("request", entry.request().toJson())
                            .put("approved", entry.approved());
                    if (entry.review() != null) item.put("review", entry.review().toJson());
                    entries.put(item);
                }
                Bundle result = new Bundle();
                result.putString("entries", entries.toString());
                return result;
            }
            if (extras == null) throw new IllegalArgumentException("STEP_AUDIT_PAYLOAD_REQUIRED");
            if ("approveStepAudit".equals(method)) {
                if (!extras.keySet().equals(java.util.Set.of("fingerprint"))) {
                    throw new IllegalArgumentException("STEP_AUDIT_PAYLOAD_REQUIRED");
                }
                audits.approve(account, device, extras.getString("fingerprint", ""));
                getContext().getContentResolver().notifyChange(STEP_REVIEWS_URI, null);
                getContext().getContentResolver().notifyChange(STEP_AUDITS_URI, null);
                return status("STEP_AUDIT_APPROVED");
            }
            if ("scheduleStepAudits".equals(method)) {
                if (!extras.keySet().equals(java.util.Set.of("requests"))) {
                    throw new IllegalArgumentException("STEP_AUDIT_PAYLOAD_REQUIRED");
                }
                JSONArray encoded = new JSONArray(extras.getString("requests", "[]"));
                if (encoded.length() > 31) throw new IllegalArgumentException("STEP_AUDIT_LIMIT");
                java.util.List<Request> requests = new java.util.ArrayList<>(encoded.length());
                for (int i = 0; i < encoded.length(); i++) {
                    requests.add(Request.fromJson(encoded.getJSONObject(i)));
                }
                Operations.validateStepRequests(requests, account, device, address,
                        () -> requireCollectionReady(device));
                if (audits.schedule(requests)) {
                    getContext().getContentResolver().notifyChange(STEP_AUDITS_URI, null);
                    getContext().getContentResolver().notifyChange(STEP_REVIEWS_URI, null);
                }
                return status("STEP_AUDIT_SCHEDULED");
            }
            java.util.Set<String> allowed = java.util.Set.of("request", "review");
            if (!allowed.containsAll(extras.keySet()) || !extras.containsKey("request")) {
                throw new IllegalArgumentException("STEP_AUDIT_PAYLOAD_REQUIRED");
            }
            Request request = Request.fromJson(new JSONObject(extras.getString("request", "")));
            Operations.requireStepRequestIdentity(request, account, device, address);
            requireCollectionReady(device);
            StepAggregateReview review = extras.containsKey("review")
                    ? StepAggregateReview.fromJson(new JSONObject(extras.getString("review", ""))) : null;
            if ("completeStepAudit".equals(method)) {
                if (review == null || !audits.complete(request, review)) {
                    throw new IllegalStateException("STEP_AUDIT_CHANGED");
                }
                getContext().getContentResolver().notifyChange(STEP_REVIEWS_URI, null);
                getContext().getContentResolver().notifyChange(STEP_REPAIRED_URI, null);
                return status("STEP_AUDIT_COMPLETED");
            }
            StepAggregateAuditStore.ReportResult outcome = audits.report(request, review);
            if (outcome.changed()) getContext().getContentResolver().notifyChange(STEP_REVIEWS_URI, null);
            Bundle result = status("STEP_AUDIT_REPORTED");
            result.putBoolean("approved", outcome.approved());
            return result;
        } catch (org.json.JSONException invalid) {
            throw new IllegalArgumentException("STEP_AUDIT_PAYLOAD_INVALID", invalid);
        }
    }

    private void notifyRecordsChanged() {
        getContext().getContentResolver().notifyChange(URI, null);
        getContext().getContentResolver().notifyChange(RECORDS_URI, null);
        getContext().getContentResolver().notifyChange(ECG_URI, null);
    }

    private void notifyEcgChanged() {
        getContext().getContentResolver().notifyChange(ECG_URI, null);
    }

    private Bundle status(String code) {
        Bundle result = new Bundle();
        result.putString("status", code);
        result.putInt("pendingCount", store.count());
        return result;
    }

    private Bundle proposalStatus() {
        Bundle result = status("ACCOUNT_PROPOSAL_REQUIRED");
        appendProposal(result, store.confirmedAccountHash(), SystemClock.elapsedRealtime());
        return result;
    }

    private void appendProposal(Bundle result, String confirmed, long now) {
        if (proposedFingerprint == null || proposedFingerprint.equals(confirmed)
                || proposedAtMs <= 0 || now < proposedAtMs
                || now - proposedAtMs > HealthRecordStore.ACCOUNT_PROPOSAL_TTL_MS) {
            return;
        }
        result.putString("proposedFingerprintFull", proposedFingerprint);
        result.putString("proposedFingerprint", proposedFingerprint.substring(0, 12));
        result.putLong("proposedRemainingMs", HealthRecordStore.ACCOUNT_PROPOSAL_TTL_MS - (now - proposedAtMs));
    }

    private static String account(Bundle extras) {
        if (extras == null || !extras.keySet().equals(java.util.Set.of("account"))) {
            throw new IllegalArgumentException("HEALTH_ACCOUNT_REQUIRED");
        }
        return extras.getString("account");
    }

    @Override public String getType(Uri uri) {
        requireCaller();
        return "vnd.android.cursor.dir/vnd." + AUTHORITY + (recordsUri(uri) ? ".records" : ".pending");
    }

    @Override public Uri insert(Uri uri, ContentValues values) {
        requireCaller();
        throw new SecurityException("HEALTH_CALL_ONLY");
    }

    @Override public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        requireCaller();
        throw new SecurityException("HEALTH_CALL_ONLY");
    }

    @Override public int delete(Uri uri, String selection, String[] selectionArgs) {
        requireCaller();
        throw new SecurityException("HEALTH_READBACK_REQUIRED");
    }
}
