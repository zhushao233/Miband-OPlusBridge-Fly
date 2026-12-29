// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly;

import android.Manifest;
import android.app.KeyguardManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.FileProvider;
import androidx.core.content.ContextCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.hchen.himiuix.MiuixBasicView;
import com.itos.coui.host.CouiConfirmDialog;
import com.itos.coui.host.CouiInputDialog;
import com.itos.coui.host.CouiMenuRowView;
import io.github.zhushao233.mibandoplusbridge.fly.data.AppStorage;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandCatalog;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.data.BetaPolicy;
import io.github.zhushao233.mibandoplusbridge.fly.data.BindingStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecordStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog;
import io.github.zhushao233.mibandoplusbridge.fly.data.UpdatePreferences;
import io.github.zhushao233.mibandoplusbridge.fly.integration.CredentialProvider;
import io.github.zhushao233.mibandoplusbridge.fly.notify.LiveNotificationSettings;
import io.github.zhushao233.mibandoplusbridge.fly.notify.LiveNoticeTemplate;
import io.github.zhushao233.mibandoplusbridge.fly.notify.NotificationRelay;
import io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.SppDiagnosticClient;
import io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService;
import io.github.zhushao233.mibandoplusbridge.fly.service.OwnershipController;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen.Tone;
import io.github.zhushao233.mibandoplusbridge.fly.ui.Copy;
import io.github.zhushao233.mibandoplusbridge.fly.ui.SleepWindowSlider;
import io.github.zhushao233.mibandoplusbridge.fly.ui.UiFont;
import io.github.zhushao233.mibandoplusbridge.fly.ui.UiStyle;
import io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset;
import io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings;
import io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory;
import io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceSampleStore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Standalone settings pages that keep their own Android back stack entry. */
public final class SecondaryActivity extends AppCompatActivity {
    public static final String EXTRA_PAGE = "secondaryPage";
    public static final String PAGE_ABOUT = "about";
    public static final String PAGE_DONATION = "donation";
    public static final String PAGE_APPEARANCE = "appearance";
    public static final String PAGE_NOTIFICATION = "notification";
    public static final String PAGE_SLEEP = "sleep";
    public static final String PAGE_PERMISSIONS = "permissions";
    public static final String PAGE_VOICE = "voice";
    public static final String PAGE_DEVICE_CENTER = "deviceCenter";
    public static final String PAGE_BINDING = "binding";
    public static final String PAGE_DEBUG = "debug";
    public static final String PAGE_STORAGE = "storage";
    public static final String PAGE_AUXILIARY = "auxiliary";

    private static final int BLUETOOTH_PERMISSION = 1;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private BridgeScreen screen;
    private String page;

    private MiuixBasicView nearbyRow;
    private MiuixBasicView autoStartRow;

    private BridgeScreen.ToggleRow liveNoticeEnabled;
    private AppCompatEditText liveNoticeTitleInput;
    private AppCompatEditText liveNoticeBodyInput;
    private AppCompatEditText liveNoticeEditTarget;
    private CouiMenuRowView liveNoticeCountdownRow;
    private String liveNoticeCountdownValue = LiveNoticeTemplate.CountdownMode.CHIP.stored();
    private TextView liveNoticeHint;
    private TextView liveNoticePreviewTitle;
    private TextView liveNoticePreviewLine;
    private TextView liveNoticePreviewChip;
    private boolean loadingLiveNoticeControls;

    private SleepWindowSlider sleepProtectionSlider;
    private AppCompatEditText sleepStartInput;
    private AppCompatEditText sleepEndInput;
    private TextView sleepProtectionInputHint;
    private boolean syncingSleepInputs;

    private BridgeScreen.ToggleRow voiceAssistantEnabled;
    private BridgeScreen.ToggleRow voiceAssistantCaptureRaw;
    private BridgeScreen.ToggleRow deviceCenterEnabledRow;
    private CouiMenuRowView voiceProviderRow;
    private VoiceAssistantPreset voicePreset = VoiceAssistantPreset.OPENAI;
    private AppCompatEditText voiceBaseUrlInput;
    private AppCompatEditText voiceApiKeyInput;
    private AppCompatEditText voiceTranscriptionModelInput;
    private AppCompatEditText voiceChatModelInput;
    private AppCompatEditText voiceSystemPromptInput;
    private AppCompatEditText voiceAsrUrlInput;
    private AppCompatEditText voiceAsrApiKeyInput;
    private TextView voiceHistorySummary;
    private LinearLayout voiceHistoryList;
    private int voiceHistoryRequest;

    private LinearLayout bonded;
    private TextView bindingStatus;
    private BridgeScreen.ActionRow openWindow;
    private BridgeScreen.ActionRow bindingRemove;
    private BridgeScreen.ActionRow bindingRestore;
    private TextView updateStatus;
    private String selectedAddress = "";
    private String databaseImportNote = "";
    private boolean hostSupported;
    private boolean changingOwnership;
    private boolean rootGranted;
    private boolean probingRoot;

    private TextView debugStatus;
    private boolean launchHostAfterOpen;
    private boolean profileAfterRestore;
    private TextView auxiliaryStatus;
    private boolean handingOff;

    private TextView storageSummary;
    private TextView storageDetail;
    private TextView storageStatus;
    private boolean storageBusy;

    public static Intent intent(Context context, String page) {
        return new Intent(context, SecondaryActivity.class).putExtra(EXTRA_PAGE, page);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = getIntent().getStringExtra(EXTRA_PAGE);
        if (page == null) page = PAGE_ABOUT;
        hostSupported = HostIdentity.installed(this, HostIdentity.MI_PACKAGE);
        screen = BridgeScreen.attach(this, titleFor(page), true);
        switch (page) {
            case PAGE_DONATION -> buildDonationPage();
            case PAGE_APPEARANCE -> buildAppearancePage();
            case PAGE_NOTIFICATION -> buildNotificationPage();
            case PAGE_SLEEP -> buildSleepProtectionPage();
            case PAGE_PERMISSIONS -> buildPermissionsPage();
            case PAGE_VOICE -> buildVoiceAssistantPage();
            case PAGE_DEVICE_CENTER -> buildDeviceCenterPage();
            case PAGE_BINDING -> buildBindingPage();
            case PAGE_DEBUG -> buildDebugPage();
            case PAGE_STORAGE -> buildStoragePage();
            case PAGE_AUXILIARY -> buildAuxiliaryPage();
            default -> buildAboutPage();
        }
        UiFont.applyAll(getWindow().getDecorView());
    }

    @Override protected void onResume() {
        super.onResume();
        if (BandLiveService.pausedForExternalApp(this)) {
            BandLiveService.resumeAfterExternalApp(this);
            setAuxiliaryStatus(Copy.AUXILIARY_RESUMING);
        } else if (auxiliaryStatus != null) {
            setAuxiliaryStatus("");
        }
    }

    private static String titleFor(String page) {
        return switch (page) {
            case PAGE_DONATION -> Copy.ABOUT_DONATION_PAGE;
            case PAGE_APPEARANCE -> Copy.SETTINGS_THEME;
            case PAGE_NOTIFICATION -> Copy.SETTINGS_NOTIFICATION_ROW;
            case PAGE_SLEEP -> Copy.SLEEP_PROTECTION;
            case PAGE_PERMISSIONS -> Copy.SETTINGS_PERMISSION_ROW;
            case PAGE_VOICE -> "语音助手";
            case PAGE_DEVICE_CENTER -> "融合设备中心";
            case PAGE_BINDING -> Copy.SETTINGS_BINDING;
            case PAGE_DEBUG -> Copy.SETTINGS_DEBUG;
            case PAGE_STORAGE -> Copy.SETTINGS_STORAGE;
            case PAGE_AUXILIARY -> Copy.SETTINGS_AUXILIARY;
            default -> Copy.SETTINGS_ABOUT;
        };
    }

    // ---- auxiliary page ----

    private void buildAuxiliaryPage() {
        LinearLayout card = screen.card();
        MiuixBasicView astrobox = screen.navRow(card, Copy.AUXILIARY_OPEN_ASTROBOX, this::openAstroBox);
        auxiliaryStatus = screen.caption(card, "");
        setAuxiliaryStatus("");
    }

    private void setAuxiliaryStatus(String text) {
        if (auxiliaryStatus == null) return;
        boolean visible = text != null && !text.isEmpty();
        auxiliaryStatus.setText(visible ? text : "");
        auxiliaryStatus.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // ---- storage and cache page ----

    private void buildStoragePage() {
        screen.heading("存储占用");
        LinearLayout summary = screen.card();
        storageSummary = screen.bodyText(summary, "正在统计模块数据…");
        storageDetail = screen.caption(summary, "");
        storageStatus = screen.caption(summary, "");
        storageStatus.setVisibility(View.GONE);

        screen.heading("临时缓存");
        LinearLayout cache = screen.card();
        screen.bodyText(cache, "可随时删除并重新生成，包括调试日志包、图片缓存和临时文件。"
                + "绑定、设置、原始日志和健康记录会完整保留。");
        screen.outlined(cache, "清理临时缓存", this::confirmClearTemporary);

        screen.heading("健康归档");
        LinearLayout archive = screen.card();
        screen.bodyText(archive, "本机保存的测量记录会用于健康回放、睡眠页面和 Health Connect 补录。"
                + "清理后旧记录会从本机删除，后续需要时由手环或 OPPO 健康重新提供；"
                + "已经写入 OPPO 健康的记录会继续保留。");
        for (int keepDays : AppStorage.ARCHIVE_KEEP_DAYS) {
            screen.outlined(archive, "保留最近 " + keepDays + " 天，清理更早归档",
                    () -> confirmClearArchive(keepDays));
        }
        screen.caption(archive, "待同步到 OPPO 健康的记录会自动保留；清理完成后会压缩数据库。");
        refreshStorageUsage();
    }

    private void refreshStorageUsage() {
        if (storageSummary == null) return;
        storageSummary.setText("正在统计模块数据…");
        storageDetail.setText("");
        Context app = getApplicationContext();
        worker.execute(() -> {
            AppStorage.Usage usage = null;
            try {
                usage = AppStorage.measure(app);
            } catch (RuntimeException unavailable) {
                usage = null;
            }
            AppStorage.Usage value = usage;
            main.post(() -> {
                if (isDestroyed() || storageSummary == null) return;
                if (value == null) {
                    storageSummary.setText("存储占用统计稍后再试");
                    storageDetail.setText("存储信息读取中断，请稍后再试。");
                    return;
                }
                showStorageUsage(value);
            });
        });
    }

    private void showStorageUsage(AppStorage.Usage usage) {
        storageSummary.setText("模块数据约 " + AppStorage.formatBytes(usage.totalBytes()));
        storageDetail.setText("健康数据库 " + AppStorage.formatBytes(usage.databaseBytes())
                + " · 原始文件 " + AppStorage.formatBytes(usage.rawArchiveBytes())
                + "（" + usage.rawFiles() + " 份） · 临时缓存 "
                + AppStorage.formatBytes(usage.tempCacheBytes()) + " · 其他数据 "
                + AppStorage.formatBytes(usage.otherBytes()));
    }

    private void setStorageStatus(String text) {
        if (storageStatus == null) return;
        boolean visible = text != null && !text.isEmpty();
        storageStatus.setText(visible ? text : "");
        storageStatus.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void confirmClearTemporary() {
        if (storageBusy) return;
        CouiConfirmDialog.show(this,
                "清理临时缓存？",
                "将删除调试日志包、图片缓存和临时文件；绑定、设置、原始日志和健康记录会完整保留。",
                Copy.ACTION_CANCEL,
                "清理",
                color(R.color.error),
                UiStyle.contourGlow(this),
                null,
                this::clearTemporary);
    }

    private void clearTemporary() {
        if (storageBusy) return;
        storageBusy = true;
        setStorageStatus("正在清理临时缓存…");
        Context app = getApplicationContext();
        worker.execute(() -> {
            long removed = 0;
            AppStorage.Usage after = null;
            String failure = null;
            try {
                removed = AppStorage.clearTemporary(app);
                after = AppStorage.measure(app);
            } catch (RuntimeException unavailable) {
                failure = unavailable.getClass().getSimpleName();
            }
            long cleared = removed;
            AppStorage.Usage usage = after;
            String error = failure;
            main.post(() -> {
                storageBusy = false;
                if (isDestroyed() || storageSummary == null) return;
                if (usage != null) showStorageUsage(usage);
                String message;
                if (error != null) {
                    message = "临时缓存清理中断，请稍后再试。";
                } else if (cleared <= 0) {
                    message = "临时缓存已经是空的。";
                } else {
                    message = "已清理临时缓存 " + AppStorage.formatBytes(cleared) + "。";
                }
                setStorageStatus(message);
                Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void confirmClearArchive(int keepDays) {
        if (storageBusy) return;
        CouiConfirmDialog.show(this,
                "保留最近 " + keepDays + " 天？",
                "将删除本机健康归档中 " + keepDays + " 天前的测量记录，并压缩数据库。\n\n"
                        + "待同步到 OPPO 健康的记录会自动保留；已经写入 OPPO 健康的数据会继续保留。"
                        + "清理后旧记录会从本机删除，后续需要时由手环或 OPPO 健康重新提供。",
                Copy.ACTION_CANCEL,
                "清理",
                color(R.color.error),
                UiStyle.contourGlow(this),
                null,
                () -> clearArchive(keepDays),
                5_000L);
    }

    private void clearArchive(int keepDays) {
        if (storageBusy) return;
        storageBusy = true;
        setStorageStatus("正在清理旧健康归档…");
        long cutoff = AppStorage.archiveCutoff(System.currentTimeMillis(), keepDays);
        Context app = getApplicationContext();
        worker.execute(() -> {
            AppStorage.Usage before = null;
            HealthRecordStore.ArchiveCleanup cleanup = null;
            AppStorage.Usage after = null;
            String failure = null;
            try {
                before = AppStorage.measure(app);
                try (HealthRecordStore store = new HealthRecordStore(app)) {
                    cleanup = store.clearArchiveBefore(cutoff);
                }
                after = AppStorage.measure(app);
            } catch (RuntimeException unavailable) {
                failure = unavailable.getClass().getSimpleName();
            }
            HealthRecordStore.ArchiveCleanup result = cleanup;
            AppStorage.Usage previous = before;
            AppStorage.Usage usage = after;
            String error = failure;
            main.post(() -> {
                storageBusy = false;
                if (isDestroyed() || storageSummary == null) return;
                if (usage != null) showStorageUsage(usage);
                String message;
                if (error != null) {
                    message = "旧健康归档清理中断，请稍后再试。";
                } else if (result == null) {
                    message = "本机健康归档已符合当前保留设置。";
                } else if (result.measurements() == 0) {
                    message = result.compacted() ? "本机健康归档已保留在最近 " + keepDays + " 天内。"
                            : "本机健康归档已保留在最近 " + keepDays + " 天内；数据库空间回收稍后再试一次。";
                } else if (!result.compacted()) {
                    message = "已清理 " + result.measurements() + " 条旧记录，数据库空间回收稍后再试一次。";
                } else {
                    long released = previous == null || usage == null ? 0
                            : Math.max(0, previous.totalBytes() - usage.totalBytes());
                    message = "已清理 " + result.measurements() + " 条旧记录，释放 "
                            + AppStorage.formatBytes(released) + "。";
                }
                setStorageStatus(message);
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            });
        });
    }

    private void openAstroBox() {
        if (worker.isShutdown() || handingOff) return;
        Intent launch = getPackageManager().getLaunchIntentForPackage(HostIdentity.ASTROBOX_PACKAGE);
        if (launch == null) {
            Toast.makeText(this, Copy.AUXILIARY_ASTROBOX_MISSING, Toast.LENGTH_SHORT).show();
            return;
        }
        handingOff = true;
        setAuxiliaryStatus(Copy.AUXILIARY_DISCONNECTING);
        worker.execute(() -> {
            boolean released;
            try {
                released = BandLiveService.pauseForExternalApp(this);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                released = false;
            } catch (RuntimeException unavailable) {
                released = false;
            }
            boolean ready = released;
            main.post(() -> {
                handingOff = false;
                if (isFinishing() || isDestroyed()) {
                    if (ready) BandLiveService.resumeAfterExternalApp(getApplicationContext());
                    return;
                }
                if (!ready) {
                    setAuxiliaryStatus(Copy.AUXILIARY_DISCONNECT_INTERRUPTED);
                    Toast.makeText(this, Copy.AUXILIARY_DISCONNECT_INTERRUPTED, Toast.LENGTH_SHORT).show();
                    return;
                }
                setAuxiliaryStatus(Copy.AUXILIARY_OPENING);
                try {
                    startActivity(launch);
                } catch (RuntimeException unavailable) {
                    BandLiveService.resumeAfterExternalApp(this);
                    setAuxiliaryStatus(Copy.AUXILIARY_OPEN_INTERRUPTED);
                    Toast.makeText(this, Copy.AUXILIARY_OPEN_INTERRUPTED, Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    // ---- permissions page ----

    private void buildPermissionsPage() {
        LinearLayout hero = screen.noticeCard(Tone.ACTIVE);
        screen.title(hero, "保持手环稳定连接");
        screen.bodyText(hero,
                "附近设备权限用于连接已配对的手环；自启动与关联启动用于 ColorOS 在后台恢复桥接服务。");

        screen.heading("权限状态");
        LinearLayout card = screen.card();
        nearbyRow = screen.navRow(card, "附近设备", () -> requestPermissions(
                new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_PERMISSION));
        nearbyRow.setSummary("连接已配对的蓝牙手环");
        nearbyRow.setIcon(rowIcon(R.drawable.ic_nearby));
        autoStartRow = screen.navRow(card, "自启动与关联启动", this::openAutoStartSettings);
        autoStartRow.setSummary("ColorOS 后台运行");
        autoStartRow.setIcon(rowIcon(R.drawable.ic_startup));
        screen.caption("修改系统权限后返回本页即可重新检查。权限变化时，设备页会继续显示当前连接状态。");
        refreshPermissionRows();
    }

    private void refreshPermissionRows() {
        if (nearbyRow == null) return;
        nearbyRow.setTip(hasBluetoothPermission() ? "已授权" : "待授权");
        autoStartRow.setTip("系统设置");
    }

    private boolean hasBluetoothPermission() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void openAutoStartSettings() {
        String[][] candidates = {
                {"com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"},
                {"com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"},
                {"com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"},
                {"com.oplus.battery", "com.oplus.battery.startupapp.StartupAppListActivity"},
        };
        for (String[] candidate : candidates) {
            Intent intent = new Intent();
            intent.setClassName(candidate[0], candidate[1]);
            try {
                startActivity(intent);
                return;
            } catch (RuntimeException ignored) { }
        }
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException unavailable) {
            Toast.makeText(this, "在系统设置 → 应用 → 自启动中管理", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == BLUETOOTH_PERMISSION) refreshPermissionRows();
    }

    // ---- appearance page ----

    private void buildAppearancePage() {
        LinearLayout effects = screen.card();
        screen.title(effects, Copy.EFFECTS_TITLE);
        screen.caption(effects, Copy.EFFECTS_CAPTION);
        BridgeScreen.ToggleRow contour = screen.switchRow(effects, Copy.CONTOUR_TITLE,
                Copy.CONTOUR_CAPTION);
        contour.setChecked(UiStyle.contourGlow(this));
        contour.setOnStateChangeListener(checked -> {
            if (!UiStyle.setContourGlow(this, checked)) {
                Toast.makeText(this, Copy.CONTOUR_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            screen.setContourGlowEnabled(checked);
            return true;
        });
        screen.caption(effects, Copy.EFFECTS_APPLIED);
        LinearLayout dock = screen.card();
        screen.title(dock, Copy.DOCK_TITLE);
        BridgeScreen.ToggleRow sync = screen.switchRow(dock, Copy.SYNC_ACTION_TITLE,
                Copy.SYNC_ACTION_CAPTION);
        sync.setChecked(UiStyle.syncActionVisible(this));
        sync.setOnStateChangeListener(checked -> {
            if (!UiStyle.setSyncActionVisible(this, checked)) {
                Toast.makeText(this, Copy.DOCK_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            screen.setSyncActionVisible(checked);
            return true;
        });
        LinearLayout font = screen.card();
        screen.title(font, Copy.FONT_TITLE);
        screen.caption(font, Copy.FONT_CAPTION);
        CouiMenuRowView fontRow = new CouiMenuRowView(this);
        fontRow.setTitle(Copy.FONT_ROW_TITLE);
        fontRow.setSummary(Copy.FONT_ROW_SUMMARY);
        fontRow.setItems(new String[]{UiStyle.FONT_SYSTEM, UiStyle.FONT_JOST},
                new String[]{Copy.FONT_SYSTEM, Copy.FONT_JOST});
        fontRow.setSelectedValue(UiStyle.font(this));
        fontRow.setContourGlowEnabled(UiStyle.contourGlow(this));
        fontRow.setOnValueSelectedListener(value -> {
            if (!UiStyle.setFont(this, value)) {
                Toast.makeText(this, Copy.FONT_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            recreate();
            return true;
        });
        LinearLayout.LayoutParams fontParams = new LinearLayout.LayoutParams(-1, -2);
        fontParams.leftMargin = dp(8);
        fontParams.rightMargin = dp(8);
        font.addView(fontRow, fontParams);
        screen.caption(font, Copy.FONT_APPLIED);
    }

    // ---- live notification page ----

    private void buildNotificationPage() {
        LinearLayout intro = screen.noticeCard(Tone.NEUTRAL);
        screen.title(intro, Copy.LIVE_NOTICE_TITLE);
        screen.bodyText(intro, Copy.LIVE_NOTICE_CAPTION);

        LinearLayout controls = screen.card();
        liveNoticeEnabled = screen.switchRow(controls, Copy.LIVE_NOTICE_ENABLE,
                Copy.LIVE_NOTICE_ENABLE_CAPTION);
        liveNoticeEnabled.setOnStateChangeListener(checked -> {
            if (loadingLiveNoticeControls) return true;
            if (!LiveNotificationSettings.setEnabled(this, checked)) {
                Toast.makeText(this, Copy.LIVE_NOTICE_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            updateLiveNoticeEditorState();
            refreshLiveNoticePreview();
            setLiveNoticeHint("", false);
            BandLiveService.refreshLiveNotice(this);
            return true;
        });

        screen.heading(Copy.LIVE_NOTICE_PREVIEW);
        LinearLayout preview = screen.card();
        View previewBody = getLayoutInflater().inflate(R.layout.notice_band_live, preview, false);
        liveNoticePreviewTitle = previewBody.findViewById(R.id.notice_title);
        liveNoticePreviewLine = previewBody.findViewById(R.id.notice_line);
        liveNoticePreviewChip = previewBody.findViewById(R.id.notice_countdown);
        addWithMargins(preview, previewBody, 16, 14, 16, 6);
        screen.caption(preview, Copy.LIVE_NOTICE_PREVIEW_CAPTION);

        LinearLayout templates = screen.card();
        screen.title(templates, Copy.LIVE_NOTICE_TEMPLATE);
        liveNoticeTitleInput = configInput(LiveNoticeTemplate.DEFAULT_TITLE, InputType.TYPE_CLASS_TEXT);
        liveNoticeBodyInput = configInput(LiveNoticeTemplate.DEFAULT_BODY, InputType.TYPE_CLASS_TEXT);
        addConfigField(templates, Copy.LIVE_NOTICE_TITLE_LABEL, liveNoticeTitleInput);
        addConfigField(templates, Copy.LIVE_NOTICE_BODY_LABEL, liveNoticeBodyInput);
        liveNoticeTitleInput.setOnFocusChangeListener((view, focused) -> {
            if (focused) liveNoticeEditTarget = liveNoticeTitleInput;
        });
        liveNoticeBodyInput.setOnFocusChangeListener((view, focused) -> {
            if (focused) liveNoticeEditTarget = liveNoticeBodyInput;
        });
        installLiveNoticeDropTarget(liveNoticeTitleInput);
        installLiveNoticeDropTarget(liveNoticeBodyInput);
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (!loadingLiveNoticeControls) refreshLiveNoticePreview();
            }
        };
        liveNoticeTitleInput.addTextChangedListener(watcher);
        liveNoticeBodyInput.addTextChangedListener(watcher);

        screen.overline(templates, Copy.LIVE_NOTICE_VARIABLES);
        screen.caption(templates, Copy.LIVE_NOTICE_VARIABLE_HINT);
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout variables = new LinearLayout(this);
        variables.setOrientation(LinearLayout.HORIZONTAL);
        for (String token : new String[]{LiveNoticeTemplate.DEVICE, LiveNoticeTemplate.STATE,
                LiveNoticeTemplate.STEPS, LiveNoticeTemplate.HEART_RATE,
                LiveNoticeTemplate.SLEEP, LiveNoticeTemplate.STRESS, LiveNoticeTemplate.BATTERY,
                LiveNoticeTemplate.COUNTDOWN, LiveNoticeTemplate.LAST_SYNC}) {
            TextView chip = variableChip(token);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
            params.rightMargin = dp(8);
            variables.addView(chip, params);
        }
        scroller.addView(variables, new HorizontalScrollView.LayoutParams(-2, -2));
        addWithMargins(templates, scroller, 16, 2, 16, 10);

        liveNoticeCountdownRow = new CouiMenuRowView(this);
        liveNoticeCountdownRow.setTitle(Copy.LIVE_NOTICE_COUNTDOWN);
        liveNoticeCountdownRow.setSummary(Copy.LIVE_NOTICE_COUNTDOWN_SUMMARY);
        liveNoticeCountdownRow.setItems(
                new String[]{LiveNoticeTemplate.CountdownMode.CHIP.stored(),
                        LiveNoticeTemplate.CountdownMode.INLINE.stored(),
                        LiveNoticeTemplate.CountdownMode.HIDDEN.stored()},
                new String[]{Copy.LIVE_NOTICE_MODE_CHIP, Copy.LIVE_NOTICE_MODE_INLINE,
                        Copy.LIVE_NOTICE_MODE_HIDDEN});
        liveNoticeCountdownRow.setContourGlowEnabled(UiStyle.contourGlow(this));
        liveNoticeCountdownRow.setOnValueSelectedListener(value -> {
            if (liveNoticeEnabled == null || !liveNoticeEnabled.isChecked()) return false;
            liveNoticeCountdownValue = value;
            if (!loadingLiveNoticeControls) refreshLiveNoticePreview();
            return true;
        });
        LinearLayout.LayoutParams countdownParams = new LinearLayout.LayoutParams(-1, -2);
        countdownParams.leftMargin = dp(8);
        countdownParams.rightMargin = dp(8);
        templates.addView(liveNoticeCountdownRow, countdownParams);

        liveNoticeHint = screen.caption(templates, "");
        screen.filled(templates, Copy.LIVE_NOTICE_SAVE, this::saveLiveNoticeSettings);
        screen.outlined(templates, Copy.LIVE_NOTICE_RESTORE,
                this::restoreDefaultLiveNoticeTemplate);
        screen.caption(templates,
                "模板支持变量混排；变量暂无数据时会自动隐藏，留空的部分会一并整理。");

        loadLiveNoticeControls();
    }

    private TextView variableChip(String token) {
        TextView chip = text(13, R.color.accent, true);
        chip.setText(token);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(12), dp(8), dp(12), dp(8));
        chip.setBackground(BridgeScreen.roundedRect(
                color(R.color.accent_soft), dp(999), 0, 0));
        chip.setClickable(true);
        chip.setOnClickListener(view -> insertLiveNoticeVariable(token));
        chip.setOnLongClickListener(view -> {
            ClipData data = ClipData.newPlainText("live-notice-variable", token);
            view.startDragAndDrop(data, new View.DragShadowBuilder(view), token, 0);
            return true;
        });
        return chip;
    }

    private void insertLiveNoticeVariable(String token) {
        if (liveNoticeTitleInput == null || liveNoticeBodyInput == null) return;
        AppCompatEditText target = liveNoticeEditTarget == null
                ? liveNoticeTitleInput : liveNoticeEditTarget;
        insertLiveNoticeVariable(token, target, target.getSelectionStart(), target.getSelectionEnd());
    }

    private void insertLiveNoticeVariable(String token, AppCompatEditText target, int offset) {
        insertLiveNoticeVariable(token, target, offset, offset);
    }

    private void insertLiveNoticeVariable(String token, AppCompatEditText target, int start, int end) {
        if (!target.isEnabled()) return;
        Editable editable = target.getText();
        if (editable == null) editable = target.getEditableText();
        start = Math.max(0, Math.min(start, editable.length()));
        end = Math.max(start, Math.min(end, editable.length()));
        int limit = target == liveNoticeTitleInput
                ? LiveNoticeTemplate.TITLE_LIMIT : LiveNoticeTemplate.BODY_LIMIT;
        int left = Character.codePointCount(editable, 0, editable.length())
                - Character.codePointCount(editable, start, end);
        if (left + token.codePointCount(0, token.length()) > limit) return;
        editable.replace(start, end, token);
        target.setSelection(start + token.length());
        refreshLiveNoticePreview();
    }

    private void installLiveNoticeDropTarget(AppCompatEditText input) {
        input.setOnDragListener((view, event) -> {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return event.getClipDescription() != null
                            && event.getClipDescription().hasMimeType(
                                    ClipDescription.MIMETYPE_TEXT_PLAIN);
                case DragEvent.ACTION_DRAG_ENTERED:
                    if (input.isEnabled()) input.setAlpha(0.78f);
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                case DragEvent.ACTION_DRAG_ENDED:
                    input.setAlpha(input.isEnabled() ? 1f : 0.55f);
                    return true;
                case DragEvent.ACTION_DROP:
                    input.setAlpha(input.isEnabled() ? 1f : 0.55f);
                    if (!input.isEnabled() || event.getClipData() == null
                            || event.getClipData().getItemCount() == 0) return false;
                    CharSequence token = event.getClipData().getItemAt(0).getText();
                    if (token == null) return false;
                    insertLiveNoticeVariable(token.toString(), input,
                            input.getOffsetForPosition(event.getX(), event.getY()));
                    return true;
                default:
                    return true;
            }
        });
    }

    private void loadLiveNoticeControls() {
        if (liveNoticeTitleInput == null || liveNoticeBodyInput == null
                || liveNoticeCountdownRow == null || liveNoticeEnabled == null) return;
        LiveNotificationSettings.Snapshot settings = LiveNotificationSettings.load(this);
        loadingLiveNoticeControls = true;
        liveNoticeEnabled.setChecked(settings.enabled());
        liveNoticeTitleInput.setText(settings.titleTemplate());
        liveNoticeBodyInput.setText(settings.bodyTemplate());
        liveNoticeCountdownValue = settings.countdownMode().stored();
        liveNoticeCountdownRow.setSelectedValue(settings.countdownMode().stored());
        loadingLiveNoticeControls = false;
        liveNoticeEditTarget = liveNoticeTitleInput;
        updateLiveNoticeEditorState();
        refreshLiveNoticePreview();
    }

    private void updateLiveNoticeEditorState() {
        boolean enabled = liveNoticeEnabled != null && liveNoticeEnabled.isChecked();
        if (liveNoticeTitleInput != null) liveNoticeTitleInput.setEnabled(enabled);
        if (liveNoticeBodyInput != null) liveNoticeBodyInput.setEnabled(enabled);
        if (liveNoticeCountdownRow != null) liveNoticeCountdownRow.setEnabled(enabled);
        if (liveNoticeTitleInput != null) liveNoticeTitleInput.setAlpha(enabled ? 1f : 0.55f);
        if (liveNoticeBodyInput != null) liveNoticeBodyInput.setAlpha(enabled ? 1f : 0.55f);
        if (liveNoticeCountdownRow != null) liveNoticeCountdownRow.setAlpha(enabled ? 1f : 0.55f);
    }

    private void refreshLiveNoticePreview() {
        if (liveNoticePreviewTitle == null || liveNoticePreviewLine == null
                || liveNoticePreviewChip == null) return;
        String title = liveNoticeTitleInput == null || liveNoticeTitleInput.getText() == null
                ? LiveNoticeTemplate.DEFAULT_TITLE
                : liveNoticeTitleInput.getText().toString();
        String body = liveNoticeBodyInput == null || liveNoticeBodyInput.getText() == null
                ? LiveNoticeTemplate.DEFAULT_BODY
                : liveNoticeBodyInput.getText().toString();
        boolean enabled = liveNoticeEnabled != null && liveNoticeEnabled.isChecked();
        LiveNoticeTemplate.CountdownMode mode = liveNoticeCountdownMode();
        LiveNoticeTemplate.Snapshot sample = new LiveNoticeTemplate.Snapshot(
                "已连接", "小米手环9 NFC", 12345L, 82, 72, sampleLastSyncMs(), "12:05",
                7 * 60 + 26, 36);
        LiveNoticeTemplate.Rendered rendered = enabled
                ? LiveNoticeTemplate.render(title, body, mode, sample,
                        java.time.ZoneId.systemDefault(), System.currentTimeMillis())
                : LiveNoticeTemplate.simple(sample.status());
        liveNoticePreviewTitle.setText(rendered.title());
        liveNoticePreviewLine.setText(rendered.body());
        liveNoticePreviewLine.setVisibility(rendered.body().isEmpty() ? View.GONE : View.VISIBLE);
        String chip = rendered.chip();
        if (liveNoticePreviewChip instanceof android.widget.Chronometer chronometer) {
            chronometer.stop();
            if (chip.isEmpty()) {
                chronometer.setVisibility(View.GONE);
            } else {
                chronometer.setCountDown(true);
                chronometer.setBase(android.os.SystemClock.elapsedRealtime() + 12 * 60_000L + 5_000L);
                chronometer.start();
                chronometer.setVisibility(View.VISIBLE);
            }
        } else {
            liveNoticePreviewChip.setText(chip);
            liveNoticePreviewChip.setVisibility(chip.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private long sampleLastSyncMs() {
        return java.time.ZonedDateTime.of(java.time.LocalDate.now(), java.time.LocalTime.of(8, 30),
                        java.time.ZoneId.systemDefault())
                .toInstant().toEpochMilli();
    }

    private LiveNoticeTemplate.CountdownMode liveNoticeCountdownMode() {
        return LiveNoticeTemplate.CountdownMode.fromStored(liveNoticeCountdownValue);
    }

    private void saveLiveNoticeSettings() {
        if (liveNoticeTitleInput == null || liveNoticeBodyInput == null
                || liveNoticeCountdownRow == null || liveNoticeEnabled == null) return;
        String title = NotificationRelay.sanitize(liveNoticeTitleInput.getText());
        String body = NotificationRelay.sanitize(liveNoticeBodyInput.getText());
        boolean enabled = liveNoticeEnabled.isChecked();
        LiveNoticeTemplate.Validation validation = LiveNoticeTemplate.validate(title, body);
        if (!validation.ok()) {
            setLiveNoticeHint(liveNoticeValidationCopy(validation), true);
            return;
        }
        LiveNotificationSettings.Snapshot settings = new LiveNotificationSettings.Snapshot(
                enabled, title, body, liveNoticeCountdownMode());
        if (!LiveNotificationSettings.save(this, settings)) {
            setLiveNoticeHint(Copy.LIVE_NOTICE_SAVE_INTERRUPTED, true);
            return;
        }
        setLiveNoticeHint(Copy.LIVE_NOTICE_SAVED, false);
        refreshLiveNoticePreview();
        BandLiveService.refreshLiveNotice(this);
        Toast.makeText(this, Copy.LIVE_NOTICE_SAVED, Toast.LENGTH_SHORT).show();
    }

    private String liveNoticeValidationCopy(LiveNoticeTemplate.Validation validation) {
        return switch (validation.problem()) {
            case TITLE_TOO_LONG -> Copy.LIVE_NOTICE_TITLE_TOO_LONG;
            case BODY_TOO_LONG -> Copy.LIVE_NOTICE_BODY_TOO_LONG;
            case UNKNOWN_TOKEN -> Copy.LIVE_NOTICE_UNKNOWN_TOKEN;
            case NONE -> "";
        };
    }

    private void setLiveNoticeHint(String message, boolean attention) {
        if (liveNoticeHint == null) return;
        liveNoticeHint.setText(message);
        screen.setTone(liveNoticeHint, attention ? Tone.ATTENTION : Tone.ACTIVE);
    }

    private void restoreDefaultLiveNoticeTemplate() {
        if (liveNoticeTitleInput == null || liveNoticeBodyInput == null
                || liveNoticeCountdownRow == null) return;
        loadingLiveNoticeControls = true;
        liveNoticeTitleInput.setText(LiveNoticeTemplate.DEFAULT_TITLE);
        liveNoticeBodyInput.setText(LiveNoticeTemplate.DEFAULT_BODY);
        liveNoticeCountdownValue = LiveNoticeTemplate.CountdownMode.CHIP.stored();
        liveNoticeCountdownRow.setSelectedValue(LiveNoticeTemplate.CountdownMode.CHIP.stored());
        loadingLiveNoticeControls = false;
        setLiveNoticeHint(Copy.LIVE_NOTICE_RESTORED, false);
        refreshLiveNoticePreview();
    }

    // ---- sleep protection page ----

    private void buildSleepProtectionPage() {
        LinearLayout intro = screen.noticeCard(Tone.ACTIVE);
        screen.title(intro, Copy.SLEEP_PROTECTION);
        screen.bodyText(intro, Copy.SLEEP_PROTECTION_CAPTION);

        screen.heading(Copy.SLEEP_PROTECTION_RANGE);
        LinearLayout windowCard = screen.card();

        sleepProtectionSlider = new SleepWindowSlider(this);
        addWithMargins(windowCard, sleepProtectionSlider, 8, 4, 8, 0);
        sleepProtectionSlider.setOnRangeChangedListener((start, end, fromUser) -> {
            if (!fromUser) return;
            SleepProtectionSchedule.Window window = new SleepProtectionSchedule.Window(start, end);
            setSleepProtectionInputs(window);
            showSleepProtectionHint(Copy.sleepProtectionDuration(window), false);
        });

        LinearLayout inputs = new LinearLayout(this);
        inputs.setOrientation(LinearLayout.HORIZONTAL);
        addWithMargins(windowCard, inputs, 16, 2, 16, 8);

        sleepStartInput = sleepTimeInput();
        sleepEndInput = sleepTimeInput();
        addSleepTimeField(inputs, Copy.SLEEP_PROTECTION_START, sleepStartInput, 0, 6);
        addSleepTimeField(inputs, Copy.SLEEP_PROTECTION_END, sleepEndInput, 6, 0);

        sleepProtectionInputHint = screen.caption(windowCard, "");
        screen.filled(windowCard, Copy.SLEEP_PROTECTION_SAVE, this::saveSleepProtection);
        screen.caption("开始时刻可以晚于结束时刻，跨午夜时段会按同一段睡眠计算。");

        refreshSleepProtectionControls(SleepProtectionSchedule.load(this));
    }

    private AppCompatEditText sleepTimeInput() {
        AppCompatEditText input = new AppCompatEditText(this);
        input.setHint(Copy.SLEEP_PROTECTION_INPUT_HINT);
        input.setInputType(InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setSingleLine(true);
        input.setSelectAllOnFocus(true);
        input.setGravity(Gravity.CENTER);
        input.setTextSize(18);
        input.setTextColor(color(R.color.on_surface));
        input.setHintTextColor(color(R.color.on_surface_variant));
        input.setPadding(dp(10), dp(10), dp(10), dp(10));
        input.setBackground(BridgeScreen.roundedRect(
                color(R.color.surface_variant), dp(12), 0, 0));
        input.setOnFocusChangeListener((view, focused) -> {
            if (!focused) applySleepProtectionInputs();
        });
        input.setOnEditorActionListener((view, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            applySleepProtectionInputs();
            view.clearFocus();
            InputMethodManager keyboard = getSystemService(InputMethodManager.class);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(view.getWindowToken(), 0);
            return true;
        });
        return input;
    }

    private void addSleepTimeField(LinearLayout row, String label, AppCompatEditText input,
                                   int left, int right) {
        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(13, R.color.on_surface_variant, true);
        name.setText(label);
        field.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(-1, dp(48));
        inputParams.topMargin = dp(6);
        field.addView(input, inputParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.leftMargin = dp(left);
        params.rightMargin = dp(right);
        row.addView(field, params);
    }

    private void refreshSleepProtectionControls(SleepProtectionSchedule.Window window) {
        if (sleepProtectionSlider == null) return;
        sleepProtectionSlider.setRange(window.startMinute(), window.endMinute());
        setSleepProtectionInputs(window);
        showSleepProtectionHint(Copy.sleepProtectionDuration(window), false);
    }

    private void setSleepProtectionInputs(SleepProtectionSchedule.Window window) {
        syncingSleepInputs = true;
        try {
            if (sleepStartInput != null) sleepStartInput.setText(window.startLabel());
            if (sleepEndInput != null) sleepEndInput.setText(window.endLabel());
        } finally {
            syncingSleepInputs = false;
        }
    }

    private SleepProtectionSchedule.Window readSleepProtectionInputs() {
        if (syncingSleepInputs || sleepStartInput == null || sleepEndInput == null) return null;
        Integer start = SleepProtectionSchedule.parseHour(
                sleepStartInput.getText() == null ? "" : sleepStartInput.getText().toString());
        Integer end = SleepProtectionSchedule.parseHour(
                sleepEndInput.getText() == null ? "" : sleepEndInput.getText().toString());
        if (start == null || end == null) {
            showSleepProtectionHint(Copy.SLEEP_PROTECTION_INPUT_INVALID, true);
            return null;
        }
        SleepProtectionSchedule.Window window = new SleepProtectionSchedule.Window(start, end);
        if (window.durationMinutes() < SleepProtectionSchedule.MIN_DURATION_MINUTES) {
            showSleepProtectionHint(Copy.SLEEP_PROTECTION_TOO_SHORT, true);
            return null;
        }
        return window;
    }

    private void applySleepProtectionInputs() {
        SleepProtectionSchedule.Window window = readSleepProtectionInputs();
        if (window == null) return;
        sleepProtectionSlider.setRange(window.startMinute(), window.endMinute());
        setSleepProtectionInputs(window);
        showSleepProtectionHint(Copy.sleepProtectionDuration(window), false);
    }

    private void saveSleepProtection() {
        SleepProtectionSchedule.Window window = readSleepProtectionInputs();
        if (window == null) return;
        if (!SleepProtectionSchedule.save(this, window)) {
            showSleepProtectionHint(Copy.SLEEP_PROTECTION_SAVE_INTERRUPTED, true);
            return;
        }
        sleepProtectionSlider.setRange(window.startMinute(), window.endMinute());
        setSleepProtectionInputs(window);
        showSleepProtectionHint(Copy.SLEEP_PROTECTION_SAVED, false);
        BandLiveService.sleepProtectionChanged(this);
        Toast.makeText(this, Copy.SLEEP_PROTECTION_SAVED, Toast.LENGTH_SHORT).show();
    }

    private void showSleepProtectionHint(String message, boolean attention) {
        if (sleepProtectionInputHint == null) return;
        sleepProtectionInputHint.setText(message);
        screen.setTone(sleepProtectionInputHint, attention ? Tone.ATTENTION : Tone.ACTIVE);
    }

    // ---- device center page ----

    private void buildDeviceCenterPage() {
        LinearLayout intro = screen.noticeCard(Tone.NEUTRAL);
        screen.title(intro, "在手表上管理手机播放");
        screen.bodyText(intro,
                "开启后，手环的融合设备中心显示「我的手机」和耳机播放目标，"
                        + "同步媒体信息，并支持播放控制、播放设备切换和媒体音量调节。");

        screen.heading("功能开关");
        LinearLayout controls = screen.card();
        deviceCenterEnabledRow = screen.switchRow(controls, "启用融合设备中心",
                "默认关闭，开启后重新连接手环即可看到入口。");
        deviceCenterEnabledRow.setChecked(BandLiveService.deviceCenterEnabled(this));
        deviceCenterEnabledRow.setOnStateChangeListener(checked -> {
            if (!BandLiveService.setDeviceCenterEnabled(this, checked)) {
                Toast.makeText(this, "开关状态保存中断，再拨一次即可。",
                        Toast.LENGTH_SHORT).show();
                return false;
            }
            if (checked) BandLiveService.ensureProcess(this);
            return true;
        });
        screen.caption(controls, "关闭后重新连接手环，对应入口会随能力声明一起收起。");

        screen.heading("稳定范围");
        LinearLayout scope = screen.card();
        screen.bodyText(scope,
                "• 我的手机：歌曲、播放状态与播放控制\n"
                        + "• 播放设备：在手机与耳机之间切换\n"
                        + "• 媒体音量：手环显示手机音量并支持调节");
        screen.caption(scope, "当前聚焦手机媒体能力；耳机模式控制和智能家居设备留待后续专项验证。");
    }

    // ---- voice assistant page ----

    private void buildVoiceAssistantPage() {
        LinearLayout warning = screen.noticeCard(Tone.NEUTRAL);
        screen.title(warning, "功能说明");
        screen.bodyText(warning,
                "手环打开语音页后，桥接会接收麦克风 Opus 音频，转写并请求所选服务的大模型。"
                        + "回答会通过桥接直接回到小爱语音页，全程使用现有 SPP 会话。");
        screen.caption(warning,
                "语音对话与转写已稳定支持；手环指令仍为实验功能，"
                        + "可直接说：设置明早七点的闹钟、计时十分钟、查看闹钟、取消最近一个闹钟、找手机。");

        LinearLayout controls = screen.card();
        voiceAssistantEnabled = screen.switchRow(controls, "启用手环语音接管",
                "关闭后暂停音频上传，并保持现有 SPP 帧原样。");
        voiceAssistantEnabled.setOnStateChangeListener(checked -> true);

        screen.overline(controls, "对话服务商");
        voiceProviderRow = new CouiMenuRowView(this);
        voiceProviderRow.setTitle("服务商");
        voiceProviderRow.setSummary("选择对话模型接口，语音转写可单独配置。");
        voiceProviderRow.setItems(voiceProviderIds(), voiceProviderLabels());
        voiceProviderRow.setSelectedValue(voicePreset.id());
        voiceProviderRow.setContourGlowEnabled(UiStyle.contourGlow(this));
        voiceProviderRow.setOnValueSelectedListener(id -> {
            applyVoiceAssistantPreset(VoiceAssistantPreset.fromId(id));
            return true;
        });
        LinearLayout.LayoutParams providerParams = new LinearLayout.LayoutParams(-1, -2);
        providerParams.leftMargin = dp(8);
        providerParams.rightMargin = dp(8);
        controls.addView(voiceProviderRow, providerParams);

        voiceBaseUrlInput = configInput("https://api.openai.com/v1",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addConfigField(controls, "对话接口 Base URL", voiceBaseUrlInput);
        voiceApiKeyInput = configInput("留空则保留已保存的对话密钥",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addConfigField(controls, "对话 API Key", voiceApiKeyInput);
        voiceChatModelInput = configInput("gpt-4.1-mini", InputType.TYPE_CLASS_TEXT);
        addConfigField(controls, "对话模型", voiceChatModelInput);
        voiceSystemPromptInput = configInput("回答要简洁", InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        voiceSystemPromptInput.setSingleLine(false);
        voiceSystemPromptInput.setMinLines(3);
        voiceSystemPromptInput.setGravity(Gravity.START | Gravity.TOP);
        addConfigField(controls, "系统提示词", voiceSystemPromptInput);

        screen.overline(controls, "语音转写");
        voiceAsrUrlInput = configInput("https://api.openai.com/v1/audio/transcriptions",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addConfigField(controls, "转写接口 URL", voiceAsrUrlInput);
        voiceAsrApiKeyInput = configInput("留空则保留已保存的转写密钥",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addConfigField(controls, "转写 API Key", voiceAsrApiKeyInput);
        voiceTranscriptionModelInput = configInput(
                "留空则使用服务商默认模型", InputType.TYPE_CLASS_TEXT);
        addConfigField(controls, "转写模型", voiceTranscriptionModelInput);
        screen.caption(controls,
                "Kimi、Qwen、OpenRouter 使用各自的对话接口；转写可继续使用 OpenAI、"
                        + "DeepSeek 或兼容的语音识别服务。");

        voiceAssistantCaptureRaw = screen.switchRow(controls, "保存原始语音帧",
                "仅用于排查通道格式，单个文件最多 64 KB；开启时保留最近 5 个、合计 256 KB。");
        voiceAssistantCaptureRaw.setOnStateChangeListener(checked -> true);
        screen.outlined(controls, "清理语音样本", this::confirmClearVoiceSamples);
        screen.filled(controls, "保存语音助手设置", this::saveVoiceAssistantSettings);
        screen.caption(controls,
                "对话与转写地址均需以 https:// 开头。两处 API Key 使用 Android Keystore"
                        + " 加密，桥接日志会隐藏密钥内容。录音仅在手环主动启动语音页时接收。");
        buildVoiceHistorySection();
        loadVoiceAssistantControls();
    }

    private void buildVoiceHistorySection() {
        screen.heading("对话记录");
        LinearLayout summary = screen.card();
        voiceHistorySummary = screen.bodyText(summary, "正在读取本机记录…");
        screen.caption(summary,
                "记录只包含用户原话、助手回复、类型和时间，最多保留最近 200 条；"
                        + "音频与 API Key 留在各自的服务或加密存储中。");
        screen.caption(summary,
                "历史仅供查看；对话请求继续使用固定系统提示词，缓存前缀保持一致。");

        LinearLayout historyBody = screen.expander(
                screen.body, "查看历史对话", this::refreshVoiceHistory);
        LinearLayout actions = screen.card(historyBody);
        screen.outlined(actions, "刷新记录", this::refreshVoiceHistory);
        screen.dangerOutlined(actions, "清空对话记录", this::confirmClearVoiceHistory);

        voiceHistoryList = new LinearLayout(this);
        voiceHistoryList.setOrientation(LinearLayout.VERTICAL);
        historyBody.addView(voiceHistoryList, new LinearLayout.LayoutParams(-1, -2));
        refreshVoiceHistory();
    }

    private void refreshVoiceHistory() {
        if (voiceHistoryList == null || voiceHistorySummary == null) return;
        int request = ++voiceHistoryRequest;
        worker.execute(() -> {
            List<VoiceConversationHistory.Entry> entries =
                    new VoiceConversationHistory(this).recent();
            main.post(() -> renderVoiceHistory(entries, request));
        });
    }

    private void renderVoiceHistory(List<VoiceConversationHistory.Entry> entries, int request) {
        if (request != voiceHistoryRequest
                || voiceHistoryList == null || voiceHistorySummary == null) return;
        voiceHistoryList.removeAllViews();
        if (entries.isEmpty()) {
            voiceHistorySummary.setText("本机对话记录为空。");
            LinearLayout empty = screen.card(voiceHistoryList);
            screen.bodyText(empty, "手环完成一次语音问答后，用户原话和助手回复会出现在这里。");
            return;
        }
        var latest = java.time.Instant.ofEpochMilli(entries.get(0).timeMs())
                .atZone(java.time.ZoneId.systemDefault());
        voiceHistorySummary.setText("本机已保存 " + entries.size() + " 条，最新一条是 "
                + latest.format(java.time.format.DateTimeFormatter.ofPattern(
                "M月d日 HH:mm", Locale.CHINA)) + "。");

        java.time.LocalDate groupDate = null;
        LinearLayout group = null;
        for (var entry : entries) {
            var time = java.time.Instant.ofEpochMilli(entry.timeMs())
                    .atZone(java.time.ZoneId.systemDefault());
            if (!time.toLocalDate().equals(groupDate)) {
                groupDate = time.toLocalDate();
                group = screen.card(voiceHistoryList);
                screen.overline(group, historyDate(groupDate));
            }
            if (group == null) continue;
            screen.overline(group, "你 · " + time.format(
                    java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)));
            screen.bodyText(group, entry.user());
            screen.overline(group, "助手 · " + historyKind(entry.kind()));
            screen.bodyText(group, entry.reply());
        }
    }

    private static String historyDate(java.time.LocalDate date) {
        java.time.LocalDate today = java.time.LocalDate.now();
        if (date.equals(today)) return "今天";
        if (date.equals(today.minusDays(1))) return "昨天";
        return date.format(java.time.format.DateTimeFormatter.ofPattern(
                "M月d日 EEEE", Locale.CHINA));
    }

    private static String historyKind(VoiceConversationHistory.Kind kind) {
        return switch (kind) {
            case WATCH -> "手环指令";
            case WEATHER -> "天气问答";
            case LOCAL -> "本地问答";
            case MODEL -> "大模型";
        };
    }

    private void confirmClearVoiceHistory() {
        CouiConfirmDialog.show(this,
                "清空对话记录？",
                "将删除桥接保存的本机文字问答；手环设置与健康数据保持原样。",
                Copy.ACTION_CANCEL,
                "清空",
                color(R.color.error),
                UiStyle.contourGlow(this),
                null,
                () -> {
                    boolean cleared = new VoiceConversationHistory(this).clear();
                    refreshVoiceHistory();
                    Toast.makeText(this, cleared ? "对话记录已清空" : "记录清理中断，请稍后再试",
                            Toast.LENGTH_SHORT).show();
                });
    }

    private void confirmClearVoiceSamples() {
        CouiConfirmDialog.show(this,
                "清理语音样本？",
                "将删除本机保存的调试录音，设置与对话记录保持原样。",
                Copy.ACTION_CANCEL,
                "清理",
                color(R.color.error),
                UiStyle.contourGlow(this),
                null,
                () -> worker.execute(() -> {
                    int removed = VoiceSampleStore.clear(VoiceSampleStore.directory(this));
                    main.post(() -> Toast.makeText(this,
                            removed > 0 ? "语音样本已清理" : "语音样本目录已是空的",
                            Toast.LENGTH_SHORT).show());
                }));
    }

    private AppCompatEditText configInput(String hint, int inputType) {
        AppCompatEditText input = new AppCompatEditText(this);
        input.setHint(hint);
        input.setInputType(inputType);
        input.setSingleLine((inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
        input.setTextColor(color(R.color.on_surface));
        input.setHintTextColor(color(R.color.on_surface_variant));
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(BridgeScreen.roundedRect(
                color(R.color.surface_variant), dp(12), 0, 0));
        return input;
    }

    private void addConfigField(LinearLayout card, String label, AppCompatEditText input) {
        LinearLayout field = new LinearLayout(this);
        field.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(13, R.color.on_surface_variant, true);
        name.setText(label);
        field.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams inputParams =
                new LinearLayout.LayoutParams(-1, input.getMinLines() > 1 ? dp(96) : dp(50));
        inputParams.topMargin = dp(6);
        field.addView(input, inputParams);
        addWithMargins(card, field, 16, 7, 16, 7);
    }

    private void loadVoiceAssistantControls() {
        var voice = VoiceAssistantSettings.load(this);
        voicePreset = voice.preset();
        if (voiceAssistantEnabled != null) voiceAssistantEnabled.setChecked(voice.enabled());
        if (voiceAssistantCaptureRaw != null) {
            voiceAssistantCaptureRaw.setChecked(voice.captureRaw());
        }
        if (voiceProviderRow != null) {
            voiceProviderRow.setSelectedValue(voicePreset.id());
            updateVoiceProviderSummary();
        }
        if (voiceBaseUrlInput != null) voiceBaseUrlInput.setText(voice.baseUrl());
        if (voiceApiKeyInput != null) {
            voiceApiKeyInput.setText("");
            if (voice.keyState() == VoiceAssistantSettings.KeyState.UNREADABLE) {
                voiceApiKeyInput.setHint("密钥已失效，请重新填写");
            } else {
                voiceApiKeyInput.setHint(VoiceAssistantSettings.maskedApiKey(this).isBlank()
                        ? "填写 API Key"
                        : VoiceAssistantSettings.maskedApiKey(this));
            }
        }
        if (voiceChatModelInput != null) voiceChatModelInput.setText(voice.chatModel());
        if (voiceSystemPromptInput != null) {
            voiceSystemPromptInput.setText(voice.systemPrompt());
        }
        if (voiceAsrUrlInput != null) voiceAsrUrlInput.setText(voice.asrUrl());
        if (voiceAsrApiKeyInput != null) {
            voiceAsrApiKeyInput.setText("");
            voiceAsrApiKeyInput.setHint(VoiceAssistantSettings.maskedAsrApiKey(this).isBlank()
                    ? "填写转写 API Key"
                    : VoiceAssistantSettings.maskedAsrApiKey(this));
        }
        if (voiceTranscriptionModelInput != null) {
            voiceTranscriptionModelInput.setText(voice.transcriptionModel());
            voiceTranscriptionModelInput.setHint("留空则使用服务商默认模型");
        }
    }

    private void applyVoiceAssistantPreset(VoiceAssistantPreset preset) {
        voicePreset = preset;
        if (voiceProviderRow != null) voiceProviderRow.setSelectedValue(preset.id());
        if (voiceBaseUrlInput != null && !preset.baseUrl().isBlank()) {
            voiceBaseUrlInput.setText(preset.baseUrl());
        }
        if (voiceChatModelInput != null && !preset.chatModel().isBlank()) {
            voiceChatModelInput.setText(preset.chatModel());
        }
        if (preset.supportsTranscription()) {
            if (voiceAsrUrlInput != null) voiceAsrUrlInput.setText(preset.transcriptionUrl());
            if (voiceTranscriptionModelInput != null) {
                voiceTranscriptionModelInput.setText(preset.transcriptionModel());
            }
        }
        updateVoiceProviderSummary();
    }

    private void updateVoiceProviderSummary() {
        if (voiceProviderRow == null) return;
        String summary;
        if (voicePreset == VoiceAssistantPreset.OTHER) {
            summary = "手动填写对话接口与模型";
        } else if (voicePreset.supportsTranscription()) {
            summary = voicePreset.displayName() + " · 同时提供转写预设";
        } else {
            summary = voicePreset.displayName() + " · 转写沿用下方配置";
        }
        voiceProviderRow.setSummary(summary);
    }

    private static String[] voiceProviderIds() {
        var presets = VoiceAssistantPreset.values();
        String[] values = new String[presets.length];
        for (int index = 0; index < presets.length; index++) {
            values[index] = presets[index].id();
        }
        return values;
    }

    private static String[] voiceProviderLabels() {
        var presets = VoiceAssistantPreset.values();
        String[] labels = new String[presets.length];
        for (int index = 0; index < presets.length; index++) {
            labels[index] = presets[index].displayName();
        }
        return labels;
    }

    private void saveVoiceAssistantSettings() {
        String baseUrl = textOf(voiceBaseUrlInput);
        if (!VoiceAssistantSettings.validHttpsUrl(baseUrl.trim())) {
            Toast.makeText(this, "对话接口地址必须是有效的 HTTPS URL", Toast.LENGTH_LONG).show();
            return;
        }
        String asrUrl = textOf(voiceAsrUrlInput);
        if (!VoiceAssistantSettings.validHttpsUrl(asrUrl.trim())) {
            Toast.makeText(this, "转写接口地址必须是有效的 HTTPS URL", Toast.LENGTH_LONG).show();
            return;
        }
        String presetId = voicePreset.id();
        boolean enabled = voiceAssistantEnabled != null && voiceAssistantEnabled.isChecked();
        String transcriptionModel = textOf(voiceTranscriptionModelInput);
        String chatModel = textOf(voiceChatModelInput);
        String systemPrompt = textOf(voiceSystemPromptInput);
        String apiKey = textOf(voiceApiKeyInput);
        boolean captureRaw = voiceAssistantCaptureRaw != null
                && voiceAssistantCaptureRaw.isChecked();
        String asrApiKey = textOf(voiceAsrApiKeyInput);
        worker.execute(() -> {
            boolean saved = VoiceAssistantSettings.save(this, presetId, enabled, baseUrl,
                    transcriptionModel, chatModel, systemPrompt, apiKey, captureRaw,
                    asrUrl, asrApiKey);
            main.post(() -> {
                if (!saved) {
                    Toast.makeText(this,
                            "请检查设置后再保存；启用时需填写两处 HTTPS 地址和对应 API Key",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog
                        .setFrameTraceEnabled(captureRaw);
                loadVoiceAssistantControls();
                Toast.makeText(this, "语音助手设置已保存", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private static String textOf(AppCompatEditText input) {
        return input == null || input.getText() == null ? "" : input.getText().toString();
    }

    // ---- about page ----

    private void buildAboutPage() {
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(20), dp(20), dp(20), dp(20));
        header.setBackground(BridgeScreen.roundedRect(
                color(R.color.accent), dp(24), 0, 0));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(56), dp(56));
        iconParams.rightMargin = dp(16);
        header.addView(icon, iconParams);

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(20, R.color.on_primary, true);
        name.setText(Copy.APP_NAME);
        labels.addView(name);
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));

        addWithMargins(screen.body, header, 16, 16, 16, 8);

        LinearLayout versionCard = screen.card();
        MiuixBasicView updateRow = screen.navRow(versionCard, Copy.ABOUT_VERSION_TITLE, () -> { });
        updateRow.setSummary(BuildConfig.VERSION_NAME + "#b" + BuildConfig.VERSION_CODE);
        updateRow.setTip(Copy.ABOUT_CHECK_UPDATE);
        Drawable info = ContextCompat.getDrawable(this, R.drawable.ic_info);
        if (info != null) {
            info = info.mutate();
            info.setTint(color(R.color.on_surface));
        }
        updateRow.setIcon(info);
        Drawable refresh = ContextCompat.getDrawable(this, R.drawable.ic_sync);
        if (refresh != null) {
            refresh = refresh.mutate();
            refresh.setTint(color(R.color.accent));
        }
        updateRow.setIndicator(refresh);
        updateRow.getIndicatorView().setLayoutParams(
                new LinearLayout.LayoutParams(dp(18), dp(18)));
        updateRow.getTipView().setTextColor(color(R.color.accent));
        updateRow.getTipView().setTextSize(15);
        UiFont.apply(updateRow.getTipView(), UiFont.MEDIUM);
        updateRow.setOnClickListener(view -> checkUpdate(updateRow));
        updateStatus = screen.caption(versionCard, "");
        updateStatus.setVisibility(View.GONE);
        BridgeScreen.ToggleRow autoUpdate = screen.switchRow(
                versionCard, Copy.ABOUT_AUTO_UPDATE, Copy.ABOUT_AUTO_UPDATE_SUMMARY);
        autoUpdate.setChecked(UpdatePreferences.autoCheckEnabled(this));
        autoUpdate.setOnStateChangeListener(checked -> {
            if (!UpdatePreferences.setAutoCheckEnabled(this, checked)) {
                Toast.makeText(this, Copy.ABOUT_UPDATE_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        });

        screen.heading(Copy.ABOUT_COMMUNITY);
        LinearLayout community = screen.card();
        MiuixBasicView telegram = screen.navRow(community, Copy.TELEGRAM_CHANNEL,
                this::openTelegramChannel);
        telegram.setSummary(Copy.TELEGRAM_CHANNEL_SUMMARY);

        screen.heading(Copy.ABOUT_SUPPORT);
        LinearLayout support = screen.card();
        MiuixBasicView donation = screen.navRow(support, Copy.ABOUT_DONATION,
                () -> startActivity(intent(this, PAGE_DONATION)));
        donation.setSummary(Copy.ABOUT_DONATION_SUMMARY);
        donation.setIcon(rowIcon(R.drawable.ic_donation));

        screen.setMoreMenu(
                new String[]{"githubToken"},
                new String[]{Copy.ABOUT_GITHUB_TOKEN},
                key -> {
                    if ("githubToken".equals(key)) showGithubTokenDialog();
                });
        screen.setMoreMenuVisible(true);
    }

    private void buildDonationPage() {
        LinearLayout entryCard = screen.card();
        MiuixBasicView afdian = screen.navRow(
                entryCard, Copy.ABOUT_DONATION_AFDIAN, this::openAfdianDonation);
        afdian.setIcon(rowIcon(R.drawable.ic_afdian));

        LinearLayout card = screen.card();
        ImageView qr = new ImageView(this);
        qr.setImageResource(R.drawable.donation_qr);
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qr.setAdjustViewBounds(true);
        qr.setContentDescription(Copy.ABOUT_DONATION_PAGE);
        qr.setBackground(BridgeScreen.roundedRect(color(R.color.surface_variant), dp(16), 0, 0));
        qr.setClipToOutline(true);
        addWithMargins(card, qr, 16, 16, 16, 8);
        screen.caption(card, getString(R.string.donation_notice));
    }

    private void checkUpdate(MiuixBasicView row) {
        if (isDestroyed() || worker.isShutdown() || !row.isEnabled()) return;
        row.setEnabled(false);
        TextView tip = row.getTipView();
        tip.setText(Copy.ABOUT_CHECKING);
        showUpdateStatus("");
        worker.execute(() -> {
            String message;
            String url = null;
            try {
                UpdateChecker.Result latest = UpdateChecker.check(
                        BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME,
                        UpdatePreferences.githubToken(this));
                if (latest.newer()) {
                    message = "有新版本 " + latest.versionName() + "（" + latest.versionCode() + "）。当前 "
                            + BuildConfig.VERSION_NAME + "。";
                    if (!latest.notes().isBlank()) message += "\n" + latest.notes();
                    url = latest.htmlUrl();
                } else {
                    message = "已是最新：" + BuildConfig.VERSION_NAME
                            + "（" + BuildConfig.VERSION_CODE + "）。";
                }
            } catch (UpdateChecker.RateLimitException limited) {
                message = Copy.ABOUT_UPDATE_RATE_LIMIT;
            } catch (Exception failure) {
                message = Copy.ABOUT_UPDATE_INTERRUPTED;
            }
            String open = url;
            String text = message;
            main.post(() -> {
                if (isDestroyed()) return;
                row.setEnabled(true);
                tip.setText(Copy.ABOUT_CHECK_UPDATE);
                showUpdateStatus(text);
                if (open != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(open)));
                    } catch (RuntimeException ignored) { }
                }
            });
        });
    }

    private void showUpdateStatus(String message) {
        if (updateStatus == null) return;
        boolean visible = message != null && !message.isEmpty();
        updateStatus.setText(visible ? message : "");
        updateStatus.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private void showGithubTokenDialog() {
        CouiInputDialog.show(
                this,
                Copy.ABOUT_GITHUB_TOKEN_TITLE,
                Copy.ABOUT_GITHUB_TOKEN_MESSAGE,
                Copy.ABOUT_GITHUB_TOKEN_PLACEHOLDER,
                UpdatePreferences.githubToken(this),
                Copy.ACTION_CANCEL,
                Copy.ACTION_CONFIRM,
                color(R.color.accent),
                UiStyle.contourGlow(this),
                null,
                token -> {
                    boolean saved = UpdatePreferences.setGithubToken(this, token);
                    Toast.makeText(this,
                            saved ? Copy.ABOUT_GITHUB_TOKEN_SAVED
                                    : Copy.ABOUT_GITHUB_TOKEN_SAVE_INTERRUPTED,
                            Toast.LENGTH_SHORT).show();
                });
    }

    private void openAfdianDonation() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(Copy.ABOUT_DONATION_AFDIAN_URL));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(this, Copy.GUIDE_FALLBACK, Toast.LENGTH_SHORT).show();
        }
    }

    private void openTelegramChannel() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(Copy.TELEGRAM_CHANNEL_URL));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(this, Copy.TELEGRAM_CHANNEL_FALLBACK, Toast.LENGTH_SHORT).show();
        }
    }

    // ---- binding page ----

    private void buildBindingPage() {
        LinearLayout statusCard = screen.card();
        bindingStatus = screen.bodyText(statusCard, Copy.BINDING_STATUS_LOADING);

        screen.heading(Copy.DEVICE_MANAGEMENT);
        LinearLayout manage = screen.card();
        bindingRestore = screen.outlined(manage, Copy.RESTORE_MI_HEALTH, this::confirmRestore);
        bindingRemove = screen.dangerOutlined(manage, Copy.REMOVE_FROM_HEALTH, () ->
                CouiConfirmDialog.show(this,
                        Copy.REMOVE_FROM_HEALTH_CONFIRM,
                        Copy.REMOVE_FROM_HEALTH_MESSAGE,
                        Copy.ACTION_CANCEL,
                        Copy.ACTION_REMOVE,
                        color(R.color.error),
                        UiStyle.contourGlow(this),
                        null,
                        () -> changeOwnership(true)));
        screen.caption(manage, Copy.BINDING_MANAGEMENT_CAPTION);

        screen.heading(Copy.BINDING_IMPORT_TITLE);
        LinearLayout importCard = screen.card();
        screen.caption(importCard, Copy.BINDING_IMPORT_CAPTION);
        bonded = new LinearLayout(this);
        bonded.setOrientation(LinearLayout.VERTICAL);
        importCard.addView(bonded, new LinearLayout.LayoutParams(-1, -2));
        String preselected = getIntent().getStringExtra("deviceAddress");
        if (preselected != null && preselected.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) {
            selectedAddress = preselected;
        }
        openWindow = screen.filled(importCard, Copy.BINDING_IMPORT_OPEN, () -> {
            if (!hostSupported) return;
            if (selectedAddress.isBlank()) {
                bindingStatus.setText(Copy.BINDING_SELECT_FIRST);
                return;
            }
            Bundle selected = new Bundle();
            selected.putString("address", selectedAddress);
            action("openWindow", selected, bindingStatus);
        });
        openWindow.setEnabled(false);
        screen.outlined(importCard, Copy.BINDING_IMPORT_FROM_DB, this::startBindingImport);
        screen.textButton(importCard, Copy.BINDING_IMPORT_CLOSE,
                () -> action("closeWindow", null, bindingStatus));
        screen.navRow(importCard, Copy.BINDING_OPEN_MI_HEALTH,
                () -> launchMiHealth(bindingStatus));

        refreshBindingStatus();
        refreshBonded();
        probeRoot();
    }

    private void confirmRestore() {
        CouiConfirmDialog.show(this,
                Copy.RESTORE_MI_HEALTH_CONFIRM,
                Copy.RESTORE_MI_HEALTH_MESSAGE,
                Copy.ACTION_CANCEL,
                Copy.ACTION_RESTORE,
                color(R.color.accent),
                UiStyle.contourGlow(this),
                null,
                () -> changeOwnership(false));
    }

    private void refreshBindingStatus() {
        if (bindingStatus == null) return;
        boolean registered = new BandStateRepository(this).isRegistered();
        boolean hasBinding = false;
        String model = "";
        try {
            org.json.JSONObject binding = new BindingStore(this).read();
            hasBinding = binding != null;
            if (binding != null) model = binding.optString("model", "");
        } catch (Exception ignored) { }
        var state = LocalPrefs.open(this, "band-state");
        String name = BandCatalog.displayName(model, state.getString("name", ""));
        String text;
        if (registered) {
            text = "当前设备：" + name + "\n已由桥接接管，健康历史和绑定保存在本机。";
        } else if (hasBinding) {
            text = "绑定已导入，等待添加到健康。\n打开首次设置即可继续接管。";
        } else {
            text = "等待导入绑定。先配对手环，再从本机数据库读取。";
        }
        if (needsOfficialRestore()) text += "\n小米运动健康仍在暂停，可点「恢复官方管理」。";
        bindingStatus.setText(databaseImportNote.isEmpty() ? text : databaseImportNote);
        if (bindingRemove != null) bindingRemove.setVisibility(registered ? View.VISIBLE : View.GONE);
        updateBindingControls();
    }

    private void updateBindingControls() {
        if (openWindow != null) {
            openWindow.setEnabled(!changingOwnership && rootGranted && hostSupported);
        }
        if (bindingRemove != null) bindingRemove.setEnabled(!changingOwnership);
        if (bindingRestore != null) bindingRestore.setEnabled(!changingOwnership && rootGranted);
    }

    private void probeRoot() {
        probeRoot(null);
    }

    private void probeRoot(Runnable next) {
        if (worker.isShutdown() || probingRoot || changingOwnership) return;
        probingRoot = true;
        updateBindingControls();
        worker.execute(() -> {
            boolean granted = new OwnershipController(this).probeRoot();
            main.post(() -> {
                if (isDestroyed()) return;
                probingRoot = false;
                rootGranted = granted;
                refreshBindingStatus();
                if (!granted && bindingStatus != null) {
                    bindingStatus.setText("在 Root 管理器中为本应用开启超级用户。");
                }
                updateBindingControls();
                if (granted && next != null) next.run();
            });
        });
    }

    private void changeOwnership(boolean remove) {
        if (worker.isShutdown() || changingOwnership) return;
        if (!rootGranted) {
            probeRoot(() -> changeOwnership(remove));
            return;
        }
        if (!isUnlocked()) {
            if (bindingStatus != null) bindingStatus.setText("解锁手机后再管理设备。");
            return;
        }
        changingOwnership = true;
        updateBindingControls();
        if (bindingStatus != null) {
            bindingStatus.setText(remove ? "正在移除，请稍候…" : "正在恢复，请稍候…");
        }
        worker.execute(() -> {
            OwnershipController owner = new OwnershipController(this);
            BandStateRepository repository = new BandStateRepository(this);
            String message;
            try {
                if (remove) repository.unregisterDevice();
                BandLiveService.stop(this);
                if (!SppDiagnosticClient.stopAllAndWait()) {
                    throw new OwnershipController.Failure("DIAGNOSTIC_SOCKET_STILL_ACTIVE");
                }
                repository.disconnected();
                owner.restoreOfficial();
                message = remove
                        ? "已移除，小米运动健康已恢复。绑定和健康历史都已保留。"
                        : "小米运动健康已恢复。绑定和健康历史都已保留。";
            } catch (Exception failure) {
                String hint = Copy.ownershipFailure(failureCode(failure));
                message = remove ? "已移除，小米运动健康待恢复。" + hint : hint;
            }
            String visible = message;
            main.post(() -> {
                if (isDestroyed()) return;
                changingOwnership = false;
                refreshBindingStatus();
                refreshBonded();
                if (bindingStatus != null) bindingStatus.setText(visible);
                if (profileAfterRestore) {
                    profileAfterRestore = false;
                    startProfileWindow();
                }
            });
        });
    }

    private void startBindingImport() {
        if (changingOwnership) return;
        if (!rootGranted) {
            probeRoot(this::startBindingImport);
            return;
        }
        if (!isUnlocked()) {
            if (bindingStatus != null) bindingStatus.setText("解锁手机后再导入绑定。");
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("导入绑定？")
                .setMessage("用 root 读取小米运动健康本地数据库中的手环密钥。全程在本机完成，密钥保存在本应用的私有目录里。")
                .setNegativeButton("取消", null)
                .setPositiveButton("读取", (dialog, which) -> importFromDatabase(selectedAddress))
                .show();
    }

    private void importFromDatabase(String address) {
        if (worker.isShutdown()) return;
        databaseImportNote = "";
        if (bindingStatus != null) bindingStatus.setText("正在读取本地数据库…");
        worker.execute(() -> {
            Bundle selected = new Bundle();
            if (address != null && !address.isBlank()) selected.putString("address", address);
            Bundle response;
            try {
                response = getContentResolver().call(
                        CredentialProvider.URI, "importFromDatabase", null, selected);
            } catch (RuntimeException rejected) {
                response = null;
            }
            Bundle shown = response;
            main.post(() -> {
                if (isDestroyed()) return;
                if (shown != null && "MULTIPLE_BANDS".equals(shown.getString("status"))) {
                    chooseDatabaseBand(shown.getStringArray("choices"));
                    return;
                }
                show(shown, bindingStatus);
                if (bindingStatus != null) {
                    databaseImportNote = bindingStatus.getText().toString();
                }
                updateBindingControls();
                refreshBonded();
            });
        });
    }

    private void chooseDatabaseBand(String[] choices) {
        if (choices == null || choices.length == 0) {
            if (bindingStatus != null) {
                bindingStatus.setText(Copy.importResult("NO_BAND_KEY", "", "", ""));
            }
            return;
        }
        String[] labels = new String[choices.length];
        String[] addresses = new String[choices.length];
        for (int index = 0; index < choices.length; index++) {
            String[] parts = choices[index].split("\t", 3);
            addresses[index] = parts.length > 0 ? parts[0] : "";
            String model = parts.length > 1 ? parts[1] : "";
            String name = parts.length > 2 ? parts[2] : "";
            labels[index] = BandCatalog.displayName(model, name);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("选择要导入的手环")
                .setItems(labels, (dialog, which) -> importFromDatabase(addresses[which]))
                .show();
    }

    private void action(String method, Bundle arguments, TextView target) {
        if (isDestroyed() || worker.isShutdown()) return;
        worker.execute(() -> {
            try {
                Bundle response = getContentResolver().call(
                        CredentialProvider.URI, method, null, arguments);
                main.post(() -> {
                    if (isDestroyed()) return;
                    show(response, target);
                });
            } catch (RuntimeException rejected) {
                main.post(() -> {
                    if (isDestroyed() || target == null) return;
                    target.setText("解锁手机、核对所选设备后再点一次。");
                    if (screen != null) screen.notifyContentChanged();
                });
            }
        });
    }

    private void show(Bundle response, TextView target) {
        if (target == null) return;
        if (response == null) {
            target.setText("导入服务正在启动，稍后再点一次。");
            if (screen != null) screen.notifyContentChanged();
            return;
        }
        String code = response.getString("status", "CREDENTIAL_STORAGE_FAILED");
        String text = Copy.importResult(code, response.getString("model", ""),
                response.getString("productId", ""), response.getString("firmware", ""));
        String observation = response.getString("transportObservation", "");
        if (!observation.isBlank()) text += "\n连接参数（仅观察）：\n" + observation;
        if (response.getBoolean("diagnosticOpen", false)) text += "\n连接参数采集窗口开启中。";
        if (response.getBoolean("captureOpen", false)) text += "\n协议消息采集窗口开启中。";
        String captureFile = response.getString("captureFile", "");
        if (!captureFile.isBlank()) text += "\n采集记录：" + response.getInt("captureRecords")
                + "，字节：" + response.getLong("captureBytes") + "\n文件：" + captureFile;
        String captureError = response.getString("captureError", "");
        if (!captureError.isBlank()) text += "\n采集中断：" + captureError;
        target.setText(text);
        if (screen != null) screen.notifyContentChanged();
        if ("IMPORT_WINDOW_OPEN".equals(code) || "DIAGNOSTIC_WINDOW_OPEN".equals(code)) {
            if (launchHostAfterOpen) {
                launchHostAfterOpen = false;
                if (hostSupported) launchMiHealth(target);
            }
        }
    }

    private void launchMiHealth(TextView target) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(HostIdentity.MI_PACKAGE);
        if (launch == null) {
            if (target != null) target.setText("在桌面打开小米运动健康，确认它已安装并启用。");
            return;
        }
        startActivity(launch);
    }

    private void refreshBonded() {
        if (bonded == null) return;
        bonded.removeAllViews();
        if (!hasBluetoothPermission()) {
            screen.caption(bonded, "授权附近设备后，这里会列出已配对设备。");
            return;
        }
        BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null) {
            screen.caption(bonded, "这台手机需要蓝牙才能连接手环。");
            return;
        }
        java.util.Set<BluetoothDevice> devices;
        try {
            devices = adapter.getBondedDevices();
        } catch (SecurityException denied) {
            screen.caption(bonded, "授权附近设备后，这里会列出已配对设备。");
            return;
        }
        if (devices == null || devices.isEmpty()) {
            screen.caption(bonded, "在系统蓝牙设置中配对手环后，它会出现在这里。");
            return;
        }
        screen.caption(bonded, "选择已配对设备");
        String boundAddress = "";
        String boundModel = "";
        try {
            org.json.JSONObject binding = new BindingStore(this).read();
            if (binding != null) {
                boundAddress = binding.optString("address", "");
                boundModel = binding.optString("model", "");
            }
        } catch (Exception ignored) { }
        List<BluetoothDevice> listed = sortedBonded(devices, boundAddress, boundModel);
        preferXiaomiBand(listed);
        for (BluetoothDevice device : listed) {
            String mac = device.getAddress() == null ? ""
                    : device.getAddress().toUpperCase(Locale.ROOT);
            String name = BandCatalog.bondedDisplayName(
                    boundAddress, boundModel, mac, device.getName());
            boolean chosen = !mac.isBlank() && mac.equals(selectedAddress);
            BridgeScreen.ActionRow choice = screen.outlined(bonded,
                    (chosen ? "✓ " : "") + name, () -> {
                        selectedAddress = mac;
                        refreshBonded();
                    });
            choice.setEnabled(!chosen);
        }
    }

    private static List<BluetoothDevice> sortedBonded(java.util.Set<BluetoothDevice> devices,
                                                      String boundAddress, String boundModel) {
        ArrayList<BluetoothDevice> listed = new ArrayList<>(devices);
        listed.sort(Comparator.comparing(
                        (BluetoothDevice device) -> !BandCatalog.looksLikeBand(device.getName()))
                .thenComparing(device -> BandCatalog.bondedDisplayName(
                                boundAddress, boundModel, device.getAddress(), device.getName()),
                        String.CASE_INSENSITIVE_ORDER));
        return listed;
    }

    private void preferXiaomiBand(List<BluetoothDevice> devices) {
        if (!selectedAddress.isBlank()) return;
        String onlyBand = null;
        int bands = 0;
        for (BluetoothDevice device : devices) {
            if (!BandCatalog.looksLikeBand(device.getName())) continue;
            String mac = device.getAddress();
            if (mac == null || mac.isBlank()) continue;
            bands++;
            onlyBand = mac.toUpperCase(Locale.ROOT);
        }
        if (bands == 1) {
            selectedAddress = onlyBand;
            return;
        }
        if (devices.size() != 1) return;
        String only = devices.get(0).getAddress();
        if (only != null) selectedAddress = only.toUpperCase(Locale.ROOT);
    }

    private boolean isUnlocked() {
        return getSystemService(UserManager.class).isUserUnlocked()
                && !getSystemService(KeyguardManager.class).isDeviceLocked();
    }

    private boolean needsOfficialRestore() {
        var ownership = LocalPrefs.open(this, "ownership");
        return ownership.getBoolean("ownsDisable", false)
                || ownership.getBoolean("transitionPending", false);
    }

    private static String failureCode(Exception failure) {
        return failure instanceof OwnershipController.Failure
                ? ((OwnershipController.Failure) failure).code : failure.getMessage();
    }

    // ---- debug page ----

    private void buildDebugPage() {
        screen.heading("协议与诊断");
        LinearLayout protocol = screen.card();
        screen.navRow(protocol, "发送桥接调试日志", this::shareDebugLog);
        screen.navRow(protocol, "拉取设备日志",
                () -> startActivity(new Intent(this, DeviceLogActivity.class)));
        screen.navRow(protocol, "协议测试",
                () -> startActivity(new Intent(this, LabActivity.class)));
        screen.navRow(protocol, "宿主映射",
                () -> startActivity(new Intent(this, HostMapActivity.class)));
        if (BuildConfig.DEBUG) {
            screen.navRow(protocol, "独立连接诊断",
                    () -> startActivity(new Intent(this, DiagnosticActivity.class)));
            screen.outlined(protocol, "采集连接参数（120 秒）", this::startProfileCapture);
            screen.outlined(protocol, "采集协议消息（120 秒）", () -> new MaterialAlertDialogBuilder(this)
                    .setTitle("采集所选手环的协议消息")
                    .setMessage("消息可能包含通知和健康数据。原始内容保存在本机私有目录，用于本次协议分析。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("开始采集",
                            (dialog, which) -> action("openCapture", null, debugStatus))
                    .show());
            if (BetaPolicy.hasDeadline()) {
                screen.caption("当前公测版本有效期至北京时间 " + BetaPolicy.EXPIRES_TEXT + "。");
            }
        }

        screen.heading("状态");
        LinearLayout statusCard = screen.card();
        debugStatus = screen.bodyText(statusCard, "调试工具只在本机执行。");
        refreshDebugStatus();
    }

    private void refreshDebugStatus() {
        if (debugStatus == null) return;
        debugStatus.setText(hostSupported
                ? "小米运动健康已安装，可以采集连接参数或协议消息。"
                : "安装小米运动健康并配对手环后，即可使用采集工具。");
    }

    private void shareDebugLog() {
        boolean rawCapture = VoiceAssistantSettings.load(this).captureRaw();
        SessionLog.SampleSummary samples = SessionLog.voiceSampleSummary(this);
        StringBuilder message = new StringBuilder();
        if (rawCapture) {
            message.append("“保存原始语音帧”已开启，调试包将包含录音片段。\n");
            if (samples.present()) {
                message.append("检测到 ").append(samples.files()).append(" 个原始语音文件，共 ")
                        .append(debugSize(samples.bytes())).append("。\n");
            } else {
                message.append("原始语音文件会在本次会话开始录音后生成。\n");
            }
        } else {
            message.append("当前导出以日志为主；包含录音片段需要先在语音设置中开启“保存原始语音帧”。\n");
            if (samples.present()) {
                message.append("已忽略 ").append(samples.files()).append(" 个历史语音文件，共 ")
                        .append(debugSize(samples.bytes())).append("。\n");
            }
        }
        message.append("录音片段可能包含你或他人的真实说话内容，对外分享前请确认已获得本人同意。");
        if (rawCapture) {
            CouiConfirmDialog.show(this,
                    "导出调试日志",
                    message.toString(),
                    "取消",
                    "仅导出日志",
                    "包含录音片段一起导出",
                    color(R.color.accent),
                    UiStyle.contourGlow(this),
                    null,
                    () -> exportDebugLog(false),
                    () -> exportDebugLog(true));
        } else {
            CouiConfirmDialog.show(this,
                    "导出调试日志",
                    message.toString(),
                    "取消",
                    "导出日志",
                    color(R.color.accent),
                    UiStyle.contourGlow(this),
                    null,
                    () -> exportDebugLog(false));
        }
    }

    private static String debugSize(long bytes) {
        if (bytes < 1024) return bytes + " 字节";
        return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
    }

    private void exportDebugLog(boolean includeVoiceSamples) {
        worker.execute(() -> {
            try {
                java.io.File file = SessionLog.export(this, includeVoiceSamples);
                Uri uri = FileProvider.getUriForFile(this,
                        getPackageName() + ".debuglog", file);
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("application/zip");
                send.putExtra(Intent.EXTRA_STREAM, uri);
                send.putExtra(Intent.EXTRA_SUBJECT, Copy.DEBUG_LOG_SUBJECT);
                send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                main.post(() -> {
                    if (isDestroyed()) return;
                    startActivity(Intent.createChooser(send, "发送桥接调试日志"));
                });
            } catch (Exception failure) {
                main.post(() -> {
                    if (!isDestroyed()) Toast.makeText(this,
                            "调试日志生成中断，稍后再试一次", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void startProfileCapture() {
        if (changingOwnership) return;
        if (!rootGranted) {
            probeRoot(this::startProfileCapture);
            return;
        }
        if (!isUnlocked()) {
            if (debugStatus != null) debugStatus.setText("解锁手机后再采集连接参数。");
            return;
        }
        if (!hostSupported) {
            if (debugStatus != null) {
                debugStatus.setText("安装小米运动健康并配对手环后，即可采集连接参数。");
            }
            return;
        }
        if (needsOfficialRestore()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("先恢复官方管理")
                    .setMessage("采集连接参数时要用到小米运动健康。先恢复官方管理，随后会打开采集窗口。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复", (dialog, which) -> {
                        profileAfterRestore = true;
                        changeOwnership(false);
                    })
                    .show();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("采集连接参数？")
                .setMessage("将开启 120 秒采集窗口，随后打开小米运动健康。点开这只手环，让它重新连上。")
                .setNegativeButton("取消", null)
                .setPositiveButton("开始采集", (dialog, which) -> startProfileWindow())
                .show();
    }

    private void startProfileWindow() {
        launchHostAfterOpen = true;
        action("openDiagnostics", null, debugStatus);
    }

    // ---- small view helpers ----

    private TextView text(int sp, int colorResource, boolean medium) {
        TextView view = new TextView(this);
        view.setTextSize(sp);
        view.setTextColor(color(colorResource));
        UiFont.apply(view, medium ? UiFont.MEDIUM : UiFont.LIGHT);
        view.setIncludeFontPadding(false);
        return view;
    }

    private Drawable rowIcon(int resource) {
        Drawable icon = ContextCompat.getDrawable(this, resource);
        if (icon == null) return null;
        icon = icon.mutate();
        icon.setTint(color(R.color.on_surface_variant));
        return icon;
    }

    private void addWithMargins(LinearLayout parent, View child,
                                int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.leftMargin = dp(left);
        params.topMargin = dp(top);
        params.rightMargin = dp(right);
        params.bottomMargin = dp(bottom);
        parent.addView(child, params);
    }

    private int color(int resource) {
        return ContextCompat.getColor(this, resource);
    }

    private int dp(int value) {
        return BridgeScreen.dp(this, value);
    }

    @Override protected void onDestroy() {
        worker.shutdown();
        super.onDestroy();
    }
}
