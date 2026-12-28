// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.integration;

import androidx.appcompat.app.AppCompatActivity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.database.Cursor;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.itos.coui.host.CouiMenuRowView;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandDisplaySettings;
import io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen;
import io.github.zhushao233.mibandoplusbridge.fly.ui.UiStyle;
import java.text.DateFormat;
import java.util.Date;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandCatalog;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.data.BindingStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecord;
import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecordStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import io.github.zhushao233.mibandoplusbridge.fly.notify.FindPhone;
import io.github.zhushao233.mibandoplusbridge.fly.notify.FindWatch;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.BandSystemCommand;
import org.json.JSONObject;

/** Registered-device status and account-isolated saved history, including after removal. */
public final class BandDetailsActivity extends AppCompatActivity {
    private static final String OHEALTH = "com.heytap.health";
    private static final String KERNELSU = "me.weishu.kernelsu";
    private static final String DEVICE_SPACE = "com.heytap.mydevices";
    private static final String DEVICE_SPACE_UI = "com.android.systemui";
    private TextView name;
    private TextView connection;
    private TextView battery;
    private TextView updated;
    private TextView history;
    private TextView sleepFragments;
    private com.hchen.himiuix.MiuixBasicView accountProposalRow;
    private String proposedAccountFingerprint;
    private TextView saved;
    private BridgeScreen.ActionRow next;
    private com.hchen.himiuix.MiuixBasicView findWatchRow;
    private boolean findingWatch;
    private Runnable findWatchStop;
    private int findWatchGeneration;
    private LinearLayout stepReviews;
    private int reviewGeneration;
    private boolean approvingStepAudit;
    private final ContentObserver stepReviewObserver = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { loadStepReviews(); }
    };
    private int kindIndex;
    private BridgeScreen screen;
    private TextView statusChip;
    private String after;
    private int historyGeneration;
    private int sleepFragmentGeneration;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private static final String[] KINDS = {"sleep_interval", "sleep_stage", "heart_rate", "spo2", "stress", "steps_day", "steps_interval"};
    private final ContentObserver historyObserver = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            loadHistory(true);
            loadSleepFragments();
        }
    };
    private final ContentObserver observer = new ContentObserver(new Handler(Looper.getMainLooper())) {
        @Override public void onChange(boolean selfChange) { refresh(); }
    };
    private final BroadcastReceiver findWatchReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (intent == null || !FindWatch.ACTION_STATE.equals(intent.getAction())) return;
            if (!intent.getBooleanExtra(FindWatch.EXTRA_RINGING, true) && findingWatch) {
                stopFindWatch("band", false);
            }
        }
    };

    @Override public void onCreate(Bundle state) {
        boolean panelIntent = panelRequest(getIntent());
        if (!panelIntent) setTheme(io.github.zhushao233.mibandoplusbridge.fly.R.style.Theme_OplusBand);
        super.onCreate(state);
        String launchedFrom = getLaunchedFromPackage();
        String calling = getCallingPackage();
        boolean internalEntry = isInternalEntry(getIntent(), getPackageName());
        String caller = resolvedCaller(launchedFrom, calling);
        boolean verifiedHost = DEVICE_SPACE.equals(caller) || DEVICE_SPACE_UI.equals(caller);
        boolean allowed = launchAllowed(launchedFrom, calling, getPackageName(), internalEntry)
                || panelLaunchFallback(panelIntent, launchedFrom, calling);
        if (!allowed) {
            io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(this,
                    "BAND_DETAILS_CALLER_REJECTED launched=" + launchedFrom
                            + " calling=" + calling + " internal=" + internalEntry);
            finish();
            return;
        }
        String boundId = io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs.open(this, "band-state")
                .getString("deviceId", "");
        String requestedId = requestedDeviceId(getIntent());
        if (!deviceIdAllowed(requestedId, boundId, internalEntry, verifiedHost)) {
            io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(this,
                    "BAND_DETAILS_DEVICE_REJECTED");
            finish();
            return;
        }
        io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(this,
                "BAND_DETAILS_ENTRY caller=" + resolvedCaller(launchedFrom, calling)
                        + " internal=" + internalEntry + " host=" + verifiedHost
                        + " deviceIdPresent=" + (requestedId != null && !requestedId.isBlank()));
        if ((requestedId == null || requestedId.isBlank())
                && boundId != null && !boundId.isBlank()) {
            getIntent().putExtra("device_id", boundId);
        }
        if (openNativePanelIfRequested()) return;
        screen = BridgeScreen.attach(this, "设备详情", true);
        LinearLayout statusCard = screen.card();
        name = screen.title(statusCard, "小米手环");
        statusChip = screen.chip(statusCard, "正在读取", BridgeScreen.Tone.NEUTRAL);
        connection = screen.caption(statusCard, "");
        connection.setVisibility(View.GONE);
        battery = screen.bodyText(statusCard, "电量待读取");
        updated = screen.caption(statusCard, "");
        history = screen.caption(statusCard, "");
        sleepFragments = screen.caption(statusCard, "");
        sleepFragments.setVisibility(View.GONE);

        screen.heading("手环设置");
        LinearLayout display = screen.card();
        BridgeScreen.ToggleRow clockFormat = screen.switchRow(display, "12 小时制",
                "开启后手环以 12 小时制显示时间，关闭则使用 24 小时制。");
        clockFormat.setChecked(BandDisplaySettings.use12Hour(this));
        clockFormat.setOnStateChangeListener(enabled -> {
            if (!BandDisplaySettings.saveUse12Hour(this, enabled)) {
                Toast.makeText(this, "时间显示设置保存中断，再拨一次即可。", Toast.LENGTH_SHORT).show();
                return false;
            }
            reportBandSetting(BandLiveService.requestClockFormat(this, enabled),
                    enabled ? "手环已切换为 12 小时制" : "手环已切换为 24 小时制");
            return true;
        });
        CouiMenuRowView language = new CouiMenuRowView(this);
        language.setTitle("手环语言");
        language.setSummary("修改手环系统语言；国行固件通常支持简体中文、繁體中文和 English。");
        language.setItems(new String[]{BandDisplaySettings.CHINESE,
                        BandDisplaySettings.TRADITIONAL_CHINESE, BandDisplaySettings.ENGLISH},
                new String[]{"简体中文", "繁體中文", "English"});
        language.setSelectedValue(BandDisplaySettings.language(this));
        language.setContourGlowEnabled(UiStyle.contourGlow(this));
        language.setOnValueSelectedListener(locale -> {
            if (!BandDisplaySettings.saveLanguage(this, locale)) {
                Toast.makeText(this, "手环语言设置保存中断，再选一次即可。", Toast.LENGTH_SHORT).show();
                return false;
            }
            reportBandSetting(BandLiveService.requestLanguage(this, locale),
                    "手环语言已切换为" + BandDisplaySettings.languageLabel(locale));
            return true;
        });
        display.addView(language, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout links = screen.card();
        screen.navRow(links, "同步手环时间", () -> reportBandSetting(
                BandLiveService.requestClockFormat(this, BandDisplaySettings.use12Hour(this)),
                "手环时间已同步"));
        findWatchRow = screen.navRow(links, "查找手环", this::toggleFindWatch);
        findWatchRow.setSummary("OPPO 健康入口缺失时，从这里直接触发。手环响铃 60 秒后自动停止。");
        screen.navRow(links, "打开 OPPO 健康", () -> openPackage(OHEALTH));
        screen.navRow(links, "打开 KernelSU", () -> openPackage(KERNELSU));
        accountProposalRow = screen.navRow(links, "确认健康账号", this::confirmAccountProposal);
        accountProposalRow.setSummary("检测到新的 OHealth 账号，确认后健康记录才会写入该账号。");
        accountProposalRow.setVisibility(View.GONE);
        stepReviews = screen.card();
        stepReviews.setVisibility(View.GONE);
        screen.heading("已保存历史");
        screen.caption("当前 OHealth 账号下这只手环的记录。移除设备后记录照样保留。");
        int requested = getIntent() == null ? 0 : getIntent().getIntExtra("historyKind", 0);
        kindIndex = requested >= 0 && requested < KINDS.length ? requested : 0;
        android.widget.HorizontalScrollView chipScroll = new android.widget.HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        com.google.android.material.chip.ChipGroup kinds = new com.google.android.material.chip.ChipGroup(this);
        kinds.setSingleSelection(true);
        kinds.setSelectionRequired(true);
        kinds.setSingleLine(true);
        String[] labels = {"睡眠区间", "睡眠分期", "心率", "血氧", "压力", "每日步数", "步数区间"};
        for (int index = 0; index < labels.length; index++) {
            com.google.android.material.chip.Chip chip = new com.google.android.material.chip.Chip(this, null,
                    com.google.android.material.R.attr.chipStyle);
            chip.setText(labels[index]);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setId(View.generateViewId());
            chip.setTag(index);
            kinds.addView(chip);
            if (index == kindIndex) chip.setChecked(true);
        }
        kinds.setOnCheckedStateChangeListener((group, checked) -> {
            if (checked.isEmpty()) return;
            Object tag = group.findViewById(checked.get(0)).getTag();
            if (tag instanceof Integer chosen && chosen != kindIndex) {
                kindIndex = chosen;
                loadHistory(true);
            }
        });
        chipScroll.addView(kinds);
        LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(-1, -2);
        chipParams.bottomMargin = BridgeScreen.dp(this, 8);
        screen.body.addView(chipScroll, chipParams);
        LinearLayout historyCard = screen.card();
        saved = screen.bodyText(historyCard, "正在读取已保存历史…");
        next = screen.outlined(historyCard, "加载更多", () -> loadHistory(false));
        getContentResolver().registerContentObserver(DeviceCardProvider.URI, false, observer);
        getContentResolver().registerContentObserver(HealthQueueProvider.RECORDS_URI, true, historyObserver);
        getContentResolver().registerContentObserver(HealthQueueProvider.STEP_REVIEWS_URI, false, stepReviewObserver);
        registerReceiver(findWatchReceiver, new IntentFilter(FindWatch.ACTION_STATE),
                FindPhone.PERMISSION, main, Context.RECEIVER_NOT_EXPORTED);
        refresh();
    }

    private void reportBandSetting(CompletionStage<Void> delivery, String success) {
        delivery.whenComplete((ignored, error) -> main.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            Toast.makeText(this, error == null ? success : "设置已保存，连接手环后生效",
                    Toast.LENGTH_SHORT).show();
        }));
    }

    private void loadAccountProposal() {
        if (accountProposalRow == null || isFinishing() || isDestroyed()) return;
        reader.execute(() -> {
            String fingerprint = null;
            try {
                Bundle result = getContentResolver().call(HealthQueueProvider.URI, "status", null, null);
                if (result != null) fingerprint = result.getString("proposedFingerprintFull");
            } catch (RuntimeException ignored) {
            }
            String shown = fingerprint;
            main.post(() -> {
                if (isFinishing() || isDestroyed() || accountProposalRow == null) return;
                proposedAccountFingerprint = shown;
                accountProposalRow.setVisibility(shown == null ? View.GONE : View.VISIBLE);
            });
        });
    }

    private void confirmAccountProposal() {
        String fingerprint = proposedAccountFingerprint;
        if (fingerprint == null || fingerprint.isBlank()) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("切换到新账号？")
                .setMessage("确认后，健康记录会写入新账号。旧账号的排队记录和已保存测量仍保留在本机。")
                .setNegativeButton("稍后", null)
                .setPositiveButton("确认切换", (dialog, which) -> approveAccountProposal(fingerprint))
                .show();
    }

    private void approveAccountProposal(String fingerprint) {
        reader.execute(() -> {
            String message;
            try {
                Bundle extras = new Bundle();
                extras.putString("expectedFingerprint", fingerprint);
                extras.putBoolean("userConfirmed", true);
                Bundle result = getContentResolver().call(
                        HealthQueueProvider.URI, "confirmProposedAccount", null, extras);
                if (result == null || !"HEALTH_ACCOUNT_CONFIRMED".equals(result.getString("status"))) {
                    throw new IllegalStateException("ACCOUNT_CONFIRMATION_PENDING");
                }
                message = "账号已确认，健康记录将写入新账号。";
            } catch (RuntimeException changed) {
                message = "账号提议已更新，重新打开本页后再确认。";
            }
            String feedback = message;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(this, feedback, Toast.LENGTH_LONG).show();
                loadAccountProposal();
                refresh();
            });
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (connection == null) return;
        if (BandLiveService.pausedForExternalApp(this)) {
            BandLiveService.resumeAfterExternalApp(this);
        }
        refresh();
        reader.execute(() -> {
            io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository.refreshStoredSteps(this);
            main.post(() -> { if (!isFinishing() && !isDestroyed()) refresh(); });
        });
        loadHistory(true);
        loadSleepFragments();
        loadStepReviews();
        loadAccountProposal();
        Thread starter = new Thread(this::ensureLink, "OplusBandDetailsStart");
        starter.setDaemon(true);
        starter.start();
    }

    private void ensureLink() {
        try {
            if (new io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository(this).isRegistered()
                    && new io.github.zhushao233.mibandoplusbridge.fly.service.OwnershipController(this).nativeReady()) {
                io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService.start(this);
            }
        } catch (RuntimeException ignored) { }
    }

    @Override protected void onDestroy() {
        getContentResolver().unregisterContentObserver(observer);
        getContentResolver().unregisterContentObserver(historyObserver);
        if (stepReviews != null) getContentResolver().unregisterContentObserver(stepReviewObserver);
        try {
            unregisterReceiver(findWatchReceiver);
        } catch (IllegalArgumentException ignored) { }
        reviewGeneration++;
        historyGeneration++;
        sleepFragmentGeneration++;
        findWatchGeneration++;
        if (findWatchStop != null) main.removeCallbacks(findWatchStop);
        if (findingWatch) {
            SessionLog.line(this, "FIND_WATCH stop source=module reason=activity-close");
            BandLiveService.sendSessionCommand(BandSystemCommand.findWatch(false));
        }
        reader.shutdownNow();
        super.onDestroy();
    }

    private void toggleFindWatch() {
        if (findingWatch) {
            stopFindWatch("user");
            return;
        }
        if (!new BandStateRepository(this).isRegistered()) {
            Toast.makeText(this, "添加手环后再试。", Toast.LENGTH_SHORT).show();
            return;
        }
        findingWatch = true;
        int generation = ++findWatchGeneration;
        findWatchRow.setSummary("手环正在响铃，点此停止。");
        SessionLog.line(this, "FIND_WATCH start source=module");
        scheduleFindWatchStop();
        try {
            BandLiveService.start(this);
        } catch (RuntimeException unavailable) {
            stopFindWatch("start-pending");
            return;
        }
        BandLiveService.sendSessionCommand(BandSystemCommand.findWatch(true))
                .whenComplete((ignored, error) -> main.post(() -> {
                    if (generation != findWatchGeneration || isFinishing() || isDestroyed()) return;
                    if (error != null) {
                        stopFindWatch("send-pending");
                        Toast.makeText(this, "等待手环连接后再试。", Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(this, "手环响铃已发送。", Toast.LENGTH_SHORT).show();
                    }
                }));
    }

    private void stopFindWatch(String reason) {
        stopFindWatch(reason, true);
    }

    private void stopFindWatch(String reason, boolean sendStop) {
        findWatchGeneration++;
        findingWatch = false;
        if (findWatchStop != null) main.removeCallbacks(findWatchStop);
        findWatchStop = null;
        findWatchRow.setSummary("OPPO 健康入口缺失时，从这里直接触发。手环响铃 60 秒后自动停止。");
        SessionLog.line(this, "FIND_WATCH stop source=module reason=" + reason);
        if (sendStop) BandLiveService.sendSessionCommand(BandSystemCommand.findWatch(false));
    }

    private void scheduleFindWatchStop() {
        if (findWatchStop != null) main.removeCallbacks(findWatchStop);
        findWatchStop = () -> stopFindWatch("timeout");
        main.postDelayed(findWatchStop, 60_000L);
    }

    private void refresh() {
        var state = io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs.open(this, "band-state");
        String id = state.getString("deviceId", "");
        String deviceName = BandCatalog.displayName(state.getString("modelId", ""), state.getString("name", ""));
        name.setText(deviceName);
        if (id == null || id.isBlank()) {
            screen.setChip(statusChip, "待添加", BridgeScreen.Tone.NEUTRAL);
            battery.setText("添加手环后显示电量和同步信息。");
            updated.setVisibility(View.GONE);
            history.setVisibility(View.GONE);
            sleepFragments.setVisibility(View.GONE);
            return;
        }
        boolean connected = state.getBoolean("connected", false);
        screen.setChip(statusChip, connected ? "已连接" : "等待连接",
                connected ? BridgeScreen.Tone.POSITIVE : BridgeScreen.Tone.NEUTRAL);
        int level = state.getInt("battery", -1);
        battery.setText(level >= 0 && level <= 100
                ? "电量 " + level + "%" + (state.getBoolean("charging", false) ? " · 充电中" : "")
                : "电量待读取");
        long lastRead = state.getLong("lastUpdateMs", 0);
        updated.setVisibility(View.VISIBLE);
        updated.setText(lastRead > 0 && lastRead <= System.currentTimeMillis()
                ? "读取于 " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                        .format(new Date(lastRead))
                : "连上后显示读取时间");
        long sync = state.getLong("lastSyncAtMs", 0);
        long steps = state.getLong("stepsToday", -1);
        int heart = state.getInt("heartRate", -1);
        history.setVisibility(View.VISIBLE);
        history.setText((steps >= 0 ? "今日 " + steps + " 步" : "今日步数等待同步")
                + (heart > 0 && heart <= 250 ? " · 最近心率 " + heart + " 次/分" : "")
                + (sync > 0 ? "\n同步于 " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(sync)) : ""));
    }

    private void loadSleepFragments() {
        if (sleepFragments == null || reader.isShutdown() || isFinishing() || isDestroyed()) return;
        int generation = ++sleepFragmentGeneration;
        reader.execute(() -> {
            List<io.github.zhushao233.mibandoplusbridge.fly.hook.OHealthSleepPlan.Night> nights = List.of();
            try (HealthRecordStore records = new HealthRecordStore(this)) {
                String device = io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs.open(this, "band-state")
                        .getString("deviceId", "");
                if (!device.isBlank() && new BandStateRepository(this).isRegistered()) {
                    long end = System.currentTimeMillis() + 86_400_000L;
                    long start = end - 4L * 86_400_000L;
                    List<HealthRecord> intervals = records.storedRecords(
                            device, "sleep_interval", start, end);
                    nights = io.github.zhushao233.mibandoplusbridge.fly.hook.OHealthSleepPlan.nights(
                            intervals, java.time.ZoneId.systemDefault());
                }
            } catch (Exception unavailable) {
                io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.line(this,
                        "SLEEP_FRAGMENTS unavailable=" + unavailable.getClass().getSimpleName());
            }
            var loaded = nights;
            main.post(() -> {
                if (generation != sleepFragmentGeneration || isFinishing() || isDestroyed()) return;
                var latest = loaded.stream()
                        .max(java.util.Comparator.comparingLong(
                                io.github.zhushao233.mibandoplusbridge.fly.hook.OHealthSleepPlan.Night::wakeMs))
                        .orElse(null);
                if (latest == null) {
                    sleepFragments.setVisibility(View.GONE);
                    return;
                }
                sleepFragments.setVisibility(View.VISIBLE);
                sleepFragments.setText(latest.snapshots() <= 1
                        ? "本夜同步稳定，检测到 0 次打断"
                        : "本夜被同步打断 " + latest.snapshots() + " 次（手环固件行为）");
            });
        });
    }

    private void loadStepReviews() {
        if (stepReviews == null || reader.isShutdown() || isFinishing() || isDestroyed()) return;
        int generation = ++reviewGeneration;
        reader.execute(() -> {
            List<io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateAuditStore.Entry> entries = List.of();
            try (HealthRecordStore records = new HealthRecordStore(this)) {
                String account = records.confirmedAccountHash();
                String device = io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs.open(this, "band-state")
                        .getString("deviceId", "");
                if (account != null && new BandStateRepository(this).isRegistered()) {
                    entries = new io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateAuditStore(this)
                            .entries(account, device).stream().filter(entry -> entry.review() != null).toList();
                }
            } catch (Exception pending) { }
            var reviews = entries;
            main.post(() -> {
                if (generation != reviewGeneration || isFinishing() || isDestroyed()) return;
                stepReviews.removeAllViews();
                stepReviews.setVisibility(reviews.isEmpty() ? View.GONE : View.VISIBLE);
                if (reviews.isEmpty()) return;
                screen.title(stepReviews, "日汇总核对");
                screen.caption(stepReviews, "分钟记录与健康日汇总存在差异。确认当天实际步数后，按日期校正汇总。");
                for (var entry : reviews) {
                    var review = entry.review();
                    String date = stepDate(review.date());
                    screen.bodyText(stepReviews, date + " · 分钟和设备记录 " + review.expectedSteps()
                            + " 步\n健康合并 " + review.combinedSteps() + " 步 · 手机汇总 " + review.phoneSteps() + " 步");
                    BridgeScreen.ActionRow action = screen.outlined(stepReviews,
                            entry.approved() ? "已确认，等待健康校正" : "核对并校正",
                            () -> confirmStepReview(review));
                    action.setEnabled(!entry.approved() && !approvingStepAudit);
                }
            });
        });
    }

    private void confirmStepReview(io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateReview review) {
        if (approvingStepAudit) return;
        new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle("校正 " + stepDate(review.date()) + " 的日汇总")
                .setMessage("分钟记录和设备日总均为 " + review.expectedSteps() + " 步。"
                        + "本次会把该日偏大的健康合并日总和手机日总校正为这个值。"
                        + "确认当天实际步数后继续；另有真实手机计步时可选择保留现状。"
                        + "分钟记录、热量、距离及其他日期沿用原值。")
                .setNegativeButton("保留现状", null)
                .setPositiveButton("确认并校正", (dialog, which) -> approveStepReview(review))
                .show();
    }

    private void approveStepReview(io.github.zhushao233.mibandoplusbridge.fly.data.StepAggregateReview review) {
        if (approvingStepAudit || reader.isShutdown()) return;
        approvingStepAudit = true;
        loadStepReviews();
        reader.execute(() -> {
            String message;
            try {
                Bundle extras = new Bundle();
                extras.putString("fingerprint", review.fingerprint());
                Bundle result = getContentResolver().call(HealthQueueProvider.URI, "approveStepAudit", null, extras);
                if (result == null || !"STEP_AUDIT_APPROVED".equals(result.getString("status"))) {
                    throw new IllegalStateException("STEP_AUDIT_APPROVAL_PENDING");
                }
                message = "已确认，健康完成校正后会刷新核对记录。重新打开健康可查看日汇总。";
            } catch (Exception changed) {
                message = "核对记录已更新，查看最新记录后再试。";
            }
            String feedback = message;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                approvingStepAudit = false;
                Toast.makeText(this, feedback, Toast.LENGTH_LONG).show();
                loadStepReviews();
            });
        });
    }

    private static String stepDate(int date) {
        return String.format(java.util.Locale.ROOT, "%04d-%02d-%02d", date / 10_000, date / 100 % 100, date % 100);
    }

    private void loadHistory(boolean reset) {
        if (saved == null || isFinishing() || isDestroyed()) return;
        if (reset) after = null;
        String cursor = after;
        String kind = KINDS[kindIndex];
        int generation = ++historyGeneration;
        next.setEnabled(false);
        saved.setText("正在读取已保存历史…");
        reader.execute(() -> {
            String message;
            String last = cursor;
            boolean more = false;
            try (HealthRecordStore store = new HealthRecordStore(this)) {
                JSONObject binding = new BindingStore(this).read();
                if (binding == null) throw new IllegalStateException("BINDING_REQUIRED");
                String device = BandStateRepository.deviceId(binding);
                String account = store.confirmedAccountHash();
                if (account == null) {
                    message = "健康记录写入当前 OHealth 账号后会显示在这里。";
                } else {
                    List<HealthRecord> page = new ArrayList<>();
                    try (Cursor rows = store.localMeasurements(device, kind, 0, Long.MAX_VALUE, cursor)) {
                        while (rows.moveToNext()) {
                            HealthRecord record = HealthRecord.fromJson(new JSONObject(rows.getString(2)));
                            if (!device.equals(record.deviceId) || !kind.equals(record.kind)) throw new IllegalStateException("HISTORY_IDENTITY_MISMATCH");
                            page.add(record);
                            last = rows.getString(0);
                        }
                    }
                    if (!account.equals(store.confirmedAccountHash())) throw new IllegalStateException("ACCOUNT_CHANGED");
                    more = page.size() == HealthRecordStore.PAGE_SIZE;
                    StringBuilder text = new StringBuilder();
                    for (HealthRecord record : page) {
                        if (text.length() > 0) text.append("\n\n");
                        appendRecord(text, record);
                    }
                    message = page.isEmpty()
                            ? (cursor == null ? "这一类还在等待记录，手环同步后会出现在这里。" : "已显示全部记录。")
                            : text.toString();
                }
            } catch (Exception unavailable) {
                message = "解锁手机并导入绑定后即可查看历史。";
            }
            String result = message;
            String nextCursor = last;
            boolean hasMore = more;
            main.post(() -> {
                if (generation != historyGeneration || isFinishing() || isDestroyed()) return;
                saved.setText(result);
                after = nextCursor;
                next.setEnabled(hasMore);
                next.setText(hasMore ? "加载更多" : "已显示全部记录");
            });
        });
    }

    private static void appendRecord(StringBuilder text, HealthRecord record) {
        java.time.ZoneId zone = record.timezone == null ? java.time.ZoneId.systemDefault() : java.time.ZoneId.of(record.timezone);
        java.time.format.DateTimeFormatter date = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone);
        text.append(date.format(java.time.Instant.ofEpochMilli(record.startMs)));
        if (record.kind.startsWith("sleep_")) {
            text.append("–").append(date.format(java.time.Instant.ofEpochMilli(record.endMs)));
            text.append("\n区间 ").append((record.endMs - record.startMs) / 60_000).append(" 分钟");
            if (record.stage != null) text.append(" · ").append(io.github.zhushao233.mibandoplusbridge.fly.ui.Copy.stageName(record.stage));
            else {
                text.append(record.complete ? " · 完整区间" : " · 部分区间");
                text.append(record.value == null ? "\n总睡眠时长待同步"
                        : "\n已知总睡眠 " + record.value.longValue() / 60_000 + " 分钟");
            }
        } else {
            text.append("\n").append(record.value);
            text.append(switch (record.kind) { case "heart_rate" -> " 次/分"; case "spo2" -> "%"; case "stress" -> " 压力值"; default -> " 步"; });
            if ("manual".equals(record.measurementMode)) text.append(" · 手动测量");
            if ("sleep".equals(record.measurementMode)) text.append(" · 睡眠期间");
            if ("resting".equals(record.measurementMode)) text.append(" · 当日静息");
            if ("walking".equals(record.measurementMode)) text.append(" · 当日步行平均");
        }
        if (record.timezone != null) text.append("\n").append(record.timezone);
    }

    private static boolean panelRequest(Intent incoming) {
        return incoming != null && NativePanel.panelAction(incoming.getAction());
    }

    static boolean callerAllowed(String launchedFrom, String callingPackage, String selfPackage) {
        String caller = resolvedCaller(launchedFrom, callingPackage);
        return selfPackage != null && caller != null
                && (selfPackage.equals(caller) || DEVICE_SPACE.equals(caller)
                || DEVICE_SPACE_UI.equals(caller));
    }

    static String resolvedCaller(String launchedFrom, String callingPackage) {
        return launchedFrom != null && !launchedFrom.isBlank() ? launchedFrom : callingPackage;
    }

    static boolean launchAllowed(String launchedFrom, String callingPackage, String selfPackage,
            boolean internalEntry) {
        String caller = resolvedCaller(launchedFrom, callingPackage);
        if (caller == null || caller.isBlank()) return internalEntry;
        return callerAllowed(launchedFrom, callingPackage, selfPackage);
    }

    /**
     * ColorOS control center starts the panel intent from the systemui plugin in a new task.
     * On this build both caller getters return null inside the activity, so panel intents stay
     * gated by the bound device id check instead.
     */
    static boolean panelLaunchFallback(boolean panelIntent, String launchedFrom,
            String callingPackage) {
        return panelIntent && launchedFrom == null && callingPackage == null;
    }

    static boolean deviceIdAllowed(String requestedId, String boundId, boolean internalEntry,
            boolean verifiedHost) {
        if (requestedId == null || requestedId.isBlank()) {
            if (internalEntry) return true;
            return verifiedHost && boundId != null && !boundId.isBlank();
        }
        return boundId != null && !boundId.isBlank() && requestedId.equals(boundId);
    }

    static boolean isInternalEntry(Intent intent, String selfPackage) {
        if (intent == null || intent.getComponent() == null || selfPackage == null) return false;
        return (selfPackage + ".integration.BandDetailsInternalActivity")
                .equals(intent.getComponent().getClassName());
    }

    private static String requestedDeviceId(Intent intent) {
        if (intent == null) return null;
        String id = intent.getStringExtra("device_id");
        return id == null ? intent.getStringExtra("key_device_id") : id;
    }

    private boolean openNativePanelIfRequested() {
        Intent incoming = getIntent();
        if (!panelRequest(incoming)) return false;
        Intent panel = new Intent(incoming);
        if (!NativePanel.redirect(this, panel)) return false;
        try {
            startActivity(panel);
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
        finish();
        return true;
    }

    private void openPackage(String target) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(target);
        if (launch == null) {
            Toast.makeText(this, "安装对应应用后即可打开", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            startActivity(launch);
        } catch (ActivityNotFoundException unavailable) {
            Toast.makeText(this, "从手机桌面打开对应应用即可", Toast.LENGTH_SHORT).show();
        }
    }
}
