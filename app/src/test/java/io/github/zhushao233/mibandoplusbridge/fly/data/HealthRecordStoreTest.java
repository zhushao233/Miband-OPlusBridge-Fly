// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.data;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HealthRecordStoreTest {

    @Test public void schemaVersionIsFourAndIndexDdlCoversPageAndDeviceSleepQueries() {
        assertEquals(4, HealthRecordStore.SCHEMA_VERSION);
        assertEquals("CREATE TABLE ecg_outbox (account_hash TEXT NOT NULL, record_id TEXT NOT NULL, "
                + "revision INTEGER NOT NULL, device_id TEXT NOT NULL, start_ms INTEGER NOT NULL, "
                + "end_ms INTEGER NOT NULL, payload TEXT NOT NULL, byte_size INTEGER NOT NULL, "
                + "PRIMARY KEY(account_hash, record_id))", HealthRecordStore.ECG_OUTBOX_DDL);
        assertEquals("CREATE INDEX IF NOT EXISTS measurements_page ON measurements("
                + "account_hash, device_id, kind, record_id, start_ms, end_ms)",
                HealthRecordStore.INDEX_MEASUREMENTS_PAGE);
        assertEquals("CREATE INDEX IF NOT EXISTS measurements_device_sleep ON measurements("
                + "device_id, kind, record_id, start_ms, end_ms)",
                HealthRecordStore.INDEX_MEASUREMENTS_DEVICE_SLEEP);
    }

    @Test public void retentionCutoffMatchesEachMeasurementKind() {
        long now = 1_800_000_000_000L;
        for (String kind : List.of("heart_rate", "steps_interval", "spo2", "stress", "sleep_breath")) {
            assertEquals(now - HealthRecordStore.SHORT_RETENTION_MS,
                    HealthRecordStore.retentionCutoff(kind, now));
        }
        for (String kind : List.of("steps_day", "sleep_interval", "sleep_stage")) {
            assertEquals(now - HealthRecordStore.LONG_RETENTION_MS,
                    HealthRecordStore.retentionCutoff(kind, now));
        }
        assertEquals(now - HealthRecordStore.SPORT_RETENTION_MS,
                HealthRecordStore.retentionCutoff("sport_track", now));
        assertEquals(Long.MIN_VALUE, HealthRecordStore.retentionCutoff("sport_session", now));
    }

    @Test public void retentionLeavesRowsAfterTheCutoffAlone() {
        long now = 1_800_000_000_000L;
        long cutoff = HealthRecordStore.retentionCutoff("heart_rate", now);
        assertTrue(now - HealthRecordStore.SHORT_RETENTION_MS - 1 < cutoff);
        assertFalse(now - 1 < cutoff);
    }

    @Test public void pruningIsLimitedToOncePerDayAndSurvivesClockRollback() {
        long now = 1_800_000_000_000L;
        assertTrue(HealthRecordStore.shouldPrune(0, now));
        assertFalse(HealthRecordStore.shouldPrune(now - HealthRecordStore.PRUNE_INTERVAL_MS + 1, now));
        assertTrue(HealthRecordStore.shouldPrune(now - HealthRecordStore.PRUNE_INTERVAL_MS, now));
        assertTrue(HealthRecordStore.shouldPrune(now + 1, now));
        assertFalse(HealthRecordStore.shouldPrune(0, 0));
    }

    @Test public void capacityIncludesDatabaseGrowthBeyondTheOutbox() {
        assertTrue(HealthRecordStore.hasCapacity(0, 0, 0));
        assertTrue(HealthRecordStore.hasCapacity(HealthRecordStore.MAX_RECORDS - 1L,
                0, HealthRecordStore.MAX_DATABASE_BYTES - 1));
        assertFalse(HealthRecordStore.hasCapacity(0, 0, HealthRecordStore.MAX_DATABASE_BYTES));
        assertFalse(HealthRecordStore.hasCapacity(HealthRecordStore.MAX_RECORDS,
                0, 0));
    }

    @Test public void databaseBytesExcludeFreelistPages() {
        assertEquals(600L * 4096, HealthRecordStore.databaseBytes(1000, 400, 4096));
        assertEquals(0, HealthRecordStore.databaseBytes(100, 400, 4096));
        assertEquals(1000L * 4096, HealthRecordStore.databaseBytes(1000, -20, 4096));
        assertEquals(0, HealthRecordStore.databaseBytes(1000, 400, 0));
        assertEquals(0, HealthRecordStore.databaseBytes(0, 0, 4096));
    }

    @Test public void onlyTheExactConfirmedAccountHashMatches() {
        assertTrue(HealthRecordStore.accountHashMatches("abc", "abc"));
        assertFalse(HealthRecordStore.accountHashMatches("abc", "def"));
        assertFalse(HealthRecordStore.accountHashMatches(null, "abc"));
        assertFalse(HealthRecordStore.accountHashMatches("abc", null));
    }

    @Test public void adoptionOnlyBindsTheFirstAccountOrTheSameAccount() {
        String confirmed = "a".repeat(64);
        String other = "b".repeat(64);
        assertEquals("HEALTH_ACCOUNT_CONFIRMED", HealthRecordStore.adoptDecision(null, confirmed));
        assertEquals("HEALTH_ACCOUNT_CONFIRMED", HealthRecordStore.adoptDecision(confirmed, confirmed));
        assertEquals("ACCOUNT_PROPOSAL_REQUIRED", HealthRecordStore.adoptDecision(confirmed, other));
    }

    @Test public void accountProposalRequiresUserConfirmationAndAFreshFingerprint() {
        long now = 1_800_000_000_000L;
        String proposed = "a".repeat(64);
        assertNull(HealthRecordStore.proposalError(proposed, proposed, true, now, now));
        assertEquals("HEALTH_ACCOUNT_USER_CONFIRMATION_REQUIRED",
                HealthRecordStore.proposalError(proposed, proposed, false, now, now));
        assertEquals("HEALTH_ACCOUNT_PROPOSAL_CHANGED",
                HealthRecordStore.proposalError(proposed, "b".repeat(64), true, now, now));
        assertEquals("HEALTH_ACCOUNT_PROPOSAL_EXPIRED",
                HealthRecordStore.proposalError(proposed, proposed, true, now,
                        now + HealthRecordStore.ACCOUNT_PROPOSAL_TTL_MS + 1));
        assertEquals("HEALTH_ACCOUNT_PROPOSAL_EXPIRED",
                HealthRecordStore.proposalError(proposed, proposed, true, 0, now));
    }

    @Test public void upgradeV2ToV3CreatesOnlyNewIndexes() {
        AtomicInteger v1Runs = new AtomicInteger();
        List<String> sql = new ArrayList<>();
        HealthRecordStore.runUpgrade(2, 3, v1Runs::incrementAndGet, sql::add);
        assertEquals(0, v1Runs.get());
        assertEquals(List.of(
                HealthRecordStore.INDEX_MEASUREMENTS_PAGE,
                HealthRecordStore.INDEX_MEASUREMENTS_DEVICE_SLEEP), sql);
    }

    @Test public void upgradeV1ToV3RunsV1MigrationThenCreatesV3Indexes() {
        List<String> steps = new ArrayList<>();
        HealthRecordStore.runUpgrade(1, 3, () -> steps.add("v1->v2"), steps::add);
        assertEquals(List.of(
                "v1->v2",
                HealthRecordStore.INDEX_MEASUREMENTS_PAGE,
                HealthRecordStore.INDEX_MEASUREMENTS_DEVICE_SLEEP), steps);
    }

    @Test public void upgradeV3ToV4CreatesTheEcgOutbox() {
        List<String> sql = new ArrayList<>();
        HealthRecordStore.runUpgrade(3, 4, () -> {}, sql::add);
        assertEquals(List.of(HealthRecordStore.ECG_OUTBOX_DDL), sql);
    }

    @Test public void upgradeV1ToV4RunsV1MigrationIndexesThenEcgOutbox() {
        List<String> steps = new ArrayList<>();
        HealthRecordStore.runUpgrade(1, 4, () -> steps.add("v1->v2"), steps::add);
        assertEquals(List.of(
                "v1->v2",
                HealthRecordStore.INDEX_MEASUREMENTS_PAGE,
                HealthRecordStore.INDEX_MEASUREMENTS_DEVICE_SLEEP,
                HealthRecordStore.ECG_OUTBOX_DDL), steps);
    }

    @Test public void upgradeV1ToV2RunsOnlyV1Migration() {
        List<String> steps = new ArrayList<>();
        HealthRecordStore.runUpgrade(1, 2, () -> steps.add("v1->v2"), steps::add);
        assertEquals(List.of("v1->v2"), steps);
    }

    @Test public void invalidUpgradeTransitionsThrow() {
        for (int[] pair : new int[][]{{0, 4}, {4, 4}, {4, 3}, {3, 2}, {2, 1}, {1, 0}, {5, 6}}) {
            IllegalStateException error = assertThrows(
                    "Transition " + pair[0] + "->" + pair[1],
                    IllegalStateException.class,
                    () -> HealthRecordStore.runUpgrade(pair[0], pair[1], () -> {}, sql -> {}));
            assertEquals("HEALTH_OUTBOX_MIGRATION_REQUIRED", error.getMessage());
        }
    }

    @Test public void validateReceiptBatchEnforcesSameBoundsAsSingleReceipt() {
        HealthRecordStore.validateReceiptBatch(new String[0], new int[0]);

        String[] maxIds = new String[HealthRecordStore.PAGE_SIZE];
        int[] maxRevs = new int[HealthRecordStore.PAGE_SIZE];
        Arrays.fill(maxIds, "rec-1");
        Arrays.fill(maxRevs, 1);
        HealthRecordStore.validateReceiptBatch(maxIds, maxRevs);

        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(null, new int[0]));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[0], null));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[]{"a"}, new int[]{1, 2}));

        String[] tooManyIds = new String[HealthRecordStore.PAGE_SIZE + 1];
        int[] tooManyRevs = new int[HealthRecordStore.PAGE_SIZE + 1];
        Arrays.fill(tooManyIds, "rec");
        Arrays.fill(tooManyRevs, 1);
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(tooManyIds, tooManyRevs));

        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[]{"ok", null}, new int[]{1, 1}));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[]{"ok", "  "}, new int[]{1, 1}));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(
                new String[]{"ok", "x".repeat(257)}, new int[]{1, 1}));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[]{"ok", "ok2"}, new int[]{1, 0}));
        assertInvalidReceipt(() -> HealthRecordStore.validateReceiptBatch(new String[]{"ok", "ok2"}, new int[]{1, -3}));
    }

    @Test public void deleteReceiptBatchSumsTotalRemovedAcrossEntries() {
        List<String> deleted = new ArrayList<>();
        int removed = HealthRecordStore.deleteReceiptBatch(
                "hash-1",
                new String[]{"r1", "r2", "r3"},
                new int[]{1, 2, 3},
                (hash, id, rev) -> {
                    deleted.add(hash + ":" + id + ":" + rev);
                    return "r2".equals(id) ? 0 : 1;
                });
        assertEquals(2, removed);
        assertEquals(List.of("hash-1:r1:1", "hash-1:r2:2", "hash-1:r3:3"), deleted);
    }

    @Test public void readOnlyQueryMethodsDoNotHoldCoarseInstanceMonitor() throws Exception {
        Method[] readMethods = {
                HealthRecordStore.class.getMethod("records", String.class, String.class, String.class,
                        long.class, long.class, String.class),
                HealthRecordStore.class.getMethod("pending", String.class),
                HealthRecordStore.class.getMethod("localMeasurements", String.class, String.class,
                        long.class, long.class, String.class),
                HealthRecordStore.class.getMethod("storedSteps", String.class, long.class, long.class),
                HealthRecordStore.class.getMethod("storedRecords", String.class, String.class,
                        long.class, long.class),
                HealthRecordStore.class.getMethod("hasCapacity"),
                HealthRecordStore.class.getMethod("count"),
                HealthRecordStore.class.getMethod("accountState"),
                HealthRecordStore.class.getMethod("confirmedAccountHash"),
                HealthRecordStore.class.getMethod("authorizedAccount", String.class),
                HealthRecordStore.class.getMethod("ownsDeviceArchive", String.class),
        };
        for (Method method : readMethods) {
            assertFalse(method.getName() + " should not be synchronized",
                    Modifier.isSynchronized(method.getModifiers()));
        }
    }

    private static void assertInvalidReceipt(Runnable action) {
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, action::run);
        assertEquals("INVALID_HEALTH_RECEIPT", error.getMessage());
    }
}
