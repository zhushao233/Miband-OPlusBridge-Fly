// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly;

import android.Manifest;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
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
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.BackEventCompat;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.core.content.ContextCompat;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.hchen.himiuix.MiuixBasicView;
import com.itos.coui.host.CouiConfirmDialog;
import com.itos.coui.host.CouiDeviceSwitcherDialog;
import com.itos.coui.host.CouiLoadingDialog;
import com.itos.coui.host.CouiMenuRowView;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandCatalog;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.data.BetaPolicy;
import io.github.zhushao233.mibandoplusbridge.fly.data.BindingStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.HealthRecordStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.LocalPrefs;
import io.github.zhushao233.mibandoplusbridge.fly.data.OnboardingState;
import io.github.zhushao233.mibandoplusbridge.fly.data.TransportObservation;
import io.github.zhushao233.mibandoplusbridge.fly.data.UpdatePreferences;
import io.github.zhushao233.mibandoplusbridge.fly.integration.CredentialProvider;
import io.github.zhushao233.mibandoplusbridge.fly.integration.DeviceCardProvider;
import io.github.zhushao233.mibandoplusbridge.fly.integration.HealthQueueProvider;
import io.github.zhushao233.mibandoplusbridge.fly.notify.BandLockedOnly;
import io.github.zhushao233.mibandoplusbridge.fly.notify.BandNotificationListener;
import io.github.zhushao233.mibandoplusbridge.fly.notify.LiveNotificationSettings;
import io.github.zhushao233.mibandoplusbridge.fly.notify.LiveNoticeTemplate;
import io.github.zhushao233.mibandoplusbridge.fly.notify.SleepMusic;
import io.github.zhushao233.mibandoplusbridge.fly.notify.SleepProtectionSchedule;
import io.github.zhushao233.mibandoplusbridge.fly.protocol.SppDiagnosticClient;
import io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService;
import io.github.zhushao233.mibandoplusbridge.fly.service.HealthConnectPolicy;
import io.github.zhushao233.mibandoplusbridge.fly.service.HealthConnectSync;
import io.github.zhushao233.mibandoplusbridge.fly.service.WatchEcgSync;
import io.github.zhushao233.mibandoplusbridge.fly.service.OwnershipController;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BetaExpiryUi;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen.PageTransition;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen.StepState;
import io.github.zhushao233.mibandoplusbridge.fly.ui.BridgeScreen.Tone;
import io.github.zhushao233.mibandoplusbridge.fly.ui.Copy;
import io.github.zhushao233.mibandoplusbridge.fly.ui.OnboardingActivity;
import io.github.zhushao233.mibandoplusbridge.fly.ui.SetupProgress;
import io.github.zhushao233.mibandoplusbridge.fly.ui.SleepWindowSlider;
import io.github.zhushao233.mibandoplusbridge.fly.ui.UiStyle;
import io.github.zhushao233.mibandoplusbridge.fly.ui.UiFont;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Three-tab module home. Device keeps binding and connection state, Tools keeps shortcuts and
 * habits, Settings keeps preferences and secondary advanced pages. No foreground service status
 * is rendered on the home surface.
 */
public final class MainActivity extends AppCompatActivity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private static final int BLUETOOTH_PERMISSION = 1;
    private static final int CALL_PERMISSIONS = 2;
    private static final int LOCATION_PERMISSION = 3;
    private static final int HEALTH_CONNECT_PERMISSIONS = 4;
    private static final String UPSTREAM_PACKAGE = "io.github.miam1ku.mibandoplusbridge";
    private static final String NOTICE_PREFS = "notices";
    private static final String UPSTREAM_DISMISSED = "upstreamDuplicateDismissed";

    enum Change { ADD, RECONNECT, REMOVE, RESTORE }

    private BridgeScreen screen;
    private BridgeScreen devicePage;
    private BridgeScreen toolsPage;
    private BridgeScreen settingsPage;
    private BridgeScreen setupPage;
    private BridgeScreen bindingPage;
    private BridgeScreen debugPage;
    private BridgeScreen permissionsPage;
    private BridgeScreen appearancePage;
    private BridgeScreen notificationPage;
    private BridgeScreen sleepProtectionPage;
    private BridgeScreen voiceAssistantPage;
    private BridgeScreen aboutPage;
    private BridgeScreen donationPage;
    private int currentTabId = R.id.tab_device;
    private boolean secondaryPage;
    private boolean secondaryClosing;
    private BridgeScreen secondaryScreen;
    private String secondaryTitle;
    private Runnable secondaryAfterBack;
    private OnBackPressedCallback backCallback;

    private final List<View> boundViews = new ArrayList<>();
    private final List<View> unboundViews = new ArrayList<>();

    private TextView deviceName;
    private TextView connectionStatus;
    private TextView connectionArrow;
    private TextView deviceSub;
    private TextView bandRuleLine;
    private ImageView heroStatusIcon;
    private TextView batteryValue;
    private TextView lastSyncValue;
    private TextView unboundTitle;
    private TextView unboundSub;
    private TextView unboundCta;
    private BridgeScreen.ActionRow syncButton;
    private TextView statusNoticeText;
    private TextView unboundStatusText;

    private TextView setupTitle;
    private TextView stepRoot;
    private TextView stepImport;
    private TextView stepAdd;
    private TextView primaryHint;
    private BridgeScreen.ActionRow setupPrimary;
    private BridgeScreen.ActionRow openKsu;

    private LinearLayout nearbyNotice;
    private LinearLayout notifyNotice;
    private LinearLayout healthAccessNotice;
    private LinearLayout upstreamNotice;

    private BridgeScreen.ToggleRow sleepPause;
    private MiuixBasicView deviceDetailRow;
    private MiuixBasicView appearanceRow;
    private MiuixBasicView permissionRow;
    private MiuixBasicView sleepProtectionRow;
    private SleepWindowSlider sleepProtectionSlider;
    private AppCompatEditText sleepStartInput;
    private AppCompatEditText sleepEndInput;
    private TextView sleepProtectionInputHint;
    private boolean syncingSleepInputs;
    private MiuixBasicView notificationRow;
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
    private MiuixBasicView voiceAssistantRow;
    private BridgeScreen.ToggleRow voiceAssistantEnabled;
    private BridgeScreen.ToggleRow voiceAssistantCaptureRaw;
    private CouiMenuRowView voiceProviderRow;
    private io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset voicePreset =
            io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset.OPENAI;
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

    private TextView debugStatus;
    private BridgeScreen.ToggleRow gpsRelayRow;
    private BridgeScreen.ToggleRow healthConnectRow;
    private TextView healthConnectStatus;
    private TextView healthConnectNote;
    private BridgeScreen.ActionRow healthConnectSyncButton;
    private BridgeScreen.ToggleRow miEcgRow;
    private TextView miEcgStatus;
    private TextView miEcgNote;
    private BridgeScreen.ActionRow miEcgSyncButton;
    private MiuixBasicView nearbyRow;
    private MiuixBasicView autoStartRow;

    private String selectedAddress = "";
    private String databaseImportNote = "";
    private boolean hostSupported;
    private boolean callPermissionsAsked;
    private boolean changingOwnership;
    private CouiLoadingDialog addToHealthDialog;
    private CouiLoadingDialog addDeviceLoading;
    private CouiDeviceSwitcherDialog deviceSwitcher;
    private CouiDeviceSwitcherDialog devicePicker;
    private boolean versionPromptShown;
    private boolean launchHostAfterOpen;
    private boolean profileAfterRestore;
    private boolean rootGranted;
    private boolean probingRoot;
    private boolean manualSyncAwaitingCompletion;
    private boolean syncReceiverRegistered;
    private String manualSyncRequestId = "";
    private Change pendingPermission;
    private boolean pendingGpsRelayEnable;
    private boolean pendingHealthConnectEnable;
    private boolean betaExpiryShown;
    private boolean autoUpdateCheckPending;
    private boolean autoUpdatePromptShowing;
    private String appliedFont;

    static boolean openProfileAfterRestore(Change change, boolean restored) {
        return restored && change == Change.RESTORE;
    }

    private final ContentObserver deviceObserver = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) { refreshDevice(); }
    };
    private final ContentObserver observer = new ContentObserver(main) {
        @Override public void onChange(boolean selfChange) {
            refresh();
            refreshDevice();
        }
    };
    private final Runnable expireRefresh = this::refresh;
    private final Runnable manualSyncConnectTimeout = () -> {
        if (!manualSyncAwaitingCompletion) return;
        finishManualSyncFeedback();
        showStatus("连接仍在进行，稍后可在设备页查看同步结果。");
    };
    private final BroadcastReceiver manualSyncReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!manualSyncAwaitingCompletion) return;
            String requestId = intent.getStringExtra(BandLiveService.EXTRA_SYNC_REQUEST_ID);
            if (requestId == null || !requestId.equals(manualSyncRequestId)) return;
            if (BandLiveService.ACTION_SYNC_ROUND_STARTED.equals(intent.getAction())) {
                return;
            }
            if (BandLiveService.ACTION_SYNC_COMPLETED.equals(intent.getAction())) {
                finishManualSyncFeedback();
                showStatus("已与设备同步数据");
                Toast.makeText(MainActivity.this, "已与设备同步数据", Toast.LENGTH_SHORT).show();
                refreshDevice();
                return;
            }
            if (BandLiveService.ACTION_SYNC_FAILED.equals(intent.getAction())) {
                finishManualSyncFeedback();
                String detail = Copy.healthCollection(
                        intent.getStringExtra(BandLiveService.EXTRA_SYNC_ERROR));
                showStatus(detail.isBlank() ? "同步中断，再试一次。" : detail);
            }
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        continueCreate(state);
    }

    private void continueCreate(Bundle state) {
        betaExpiryShown = BetaExpiryUi.block(this);
        if (betaExpiryShown) return;
        if (OnboardingState.shouldShow(this)) {
            startActivity(new Intent(this, OnboardingActivity.class));
            finish();
            return;
        }
        screen = BridgeScreen.attachTabs(this, "主页", R.menu.main_bottom,
                R.id.tab_device, this::selectTab);
        screen.setSyncAction(this::syncNow);
        devicePage = screen.page(true);
        toolsPage = screen.page(true);
        settingsPage = screen.page(true);
        setupPage = screen.page();

        buildDeviceTab();
        buildToolsTab();
        buildSettingsTab();
        buildSetupPage();
        UiFont.applyAll(getWindow().getDecorView());
        appliedFont = UiStyle.font(this);
        if (getIntent() != null && getIntent().getBooleanExtra("hostMap", false)) {
            getWindow().getDecorView().post(this::exportHostMap);
        }

        if (state != null) {
            int restored = state.getInt("currentTab", R.id.tab_device);
            if (restored == R.id.tab_tools || restored == R.id.tab_settings) currentTabId = restored;
        }
        backCallback = new OnBackPressedCallback(false) {
            @Override public void handleOnBackStarted(BackEventCompat event) {
                if (addToHealthDialog != null || !secondaryPage || secondaryClosing) return;
                startSecondaryBackPreview();
            }

            @Override public void handleOnBackProgressed(BackEventCompat event) {
                if (addToHealthDialog == null && secondaryPage && event.getProgress() > 0f) {
                    screen.updatePredictiveBack(event.getProgress());
                }
            }

            @Override public void handleOnBackCancelled() {
                if (addToHealthDialog == null && secondaryPage) screen.cancelPredictiveBack();
            }

            @Override public void handleOnBackPressed() {
                if (addToHealthDialog != null) return;
                if (secondaryPage) {
                    if (secondaryClosing) return;
                    if (screen.hasPredictiveBack()) {
                        secondaryClosing = true;
                        screen.finishPredictiveBack(MainActivity.this::completeSecondaryBack);
                    } else {
                        closeSecondaryPage();
                    }
                    return;
                }
                setEnabled(false);
                getOnBackPressedDispatcher().onBackPressed();
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backCallback);
        showPrimaryTab(currentTabId, false, PageTransition.NONE);

        getContentResolver().registerContentObserver(CredentialProvider.URI, false, observer);
        getContentResolver().registerContentObserver(DeviceCardProvider.URI, false, deviceObserver);
        getContentResolver().registerContentObserver(HealthQueueProvider.URI, false, deviceObserver);
        IntentFilter syncEvents = new IntentFilter();
        syncEvents.addAction(BandLiveService.ACTION_SYNC_ROUND_STARTED);
        syncEvents.addAction(BandLiveService.ACTION_SYNC_COMPLETED);
        syncEvents.addAction(BandLiveService.ACTION_SYNC_FAILED);
        registerReceiver(manualSyncReceiver, syncEvents, Context.RECEIVER_NOT_EXPORTED);
        syncReceiverRegistered = true;
        refreshDevice();
        requestRoot();
        if (state == null) checkForUpdatesAutomatically();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        checkForUpdatesAutomatically();
    }

    // ---- tabs and pages ----

    private void selectTab(int itemId) {
        if (itemId == R.id.tab_device || itemId == R.id.tab_tools || itemId == R.id.tab_settings) {
            showPrimaryTab(itemId, true, PageTransition.TAB);
        }
    }

    private void showPrimaryTab(int itemId, boolean scrollTop) {
        showPrimaryTab(itemId, scrollTop, PageTransition.TAB);
    }

    private void showPrimaryTab(int itemId, boolean scrollTop, PageTransition transition) {
        currentTabId = itemId;
        secondaryPage = false;
        secondaryClosing = false;
        secondaryScreen = null;
        secondaryTitle = null;
        secondaryAfterBack = null;
        BridgeScreen target = primaryPage(itemId);
        if (target == null) return;
        screen.setPageChrome(primaryTitle(itemId), false, null);
        screen.setTabBarVisible(true);
        screen.checkTab(itemId);
        if (scrollTop) screen.scrollToTop();
        screen.showPage(target.body, transition, transition != PageTransition.NONE);
        if (itemId == R.id.tab_tools) refreshTools();
        if (itemId == R.id.tab_settings) refreshSettingsRows();
        if (backCallback != null) backCallback.setEnabled(false);
    }

    private String primaryTitle(int itemId) {
        return itemId == R.id.tab_tools ? "工具"
                : itemId == R.id.tab_settings ? "设置" : "主页";
    }

    private BridgeScreen primaryPage(int itemId) {
        return itemId == R.id.tab_tools ? toolsPage
                : itemId == R.id.tab_settings ? settingsPage : devicePage;
    }

    private void showSecondaryPage(BridgeScreen page, String title, Runnable onBack) {
        secondaryPage = true;
        secondaryClosing = false;
        secondaryScreen = page;
        secondaryTitle = title;
        secondaryAfterBack = onBack;
        applySecondaryChrome();
        screen.showPage(page.body, PageTransition.FORWARD, true);
        screen.setTabBarVisible(false);
        screen.scrollToTop();
        if (backCallback != null) backCallback.setEnabled(true);
    }

    private void applySecondaryChrome() {
        if (secondaryTitle == null) return;
        screen.setPageChrome(secondaryTitle, true, this::closeSecondaryPage);
    }

    private boolean startSecondaryBackPreview() {
        BridgeScreen target = primaryPage(currentTabId);
        if (target == null) return false;
        return screen.beginPredictiveBack(target.body,
                () -> preparePrimaryPreview(target),
                this::restoreSecondaryPreview);
    }

    private void preparePrimaryPreview(BridgeScreen target) {
        if (target == null) return;
        screen.setPageChrome(primaryTitle(currentTabId), false, null);
        screen.setTabBarVisible(true);
        screen.checkTab(currentTabId);
        screen.scrollToTop();
        screen.preparePredictiveTarget(target.body);
    }

    private void restoreSecondaryPreview() {
        if (!secondaryPage || secondaryScreen == null) return;
        secondaryClosing = false;
        applySecondaryChrome();
        screen.setTabBarVisible(false);
        screen.scrollToTop();
        screen.preparePredictiveTarget(secondaryScreen.body);
        if (backCallback != null) backCallback.setEnabled(true);
    }

    private void closeSecondaryPage() {
        if (!secondaryPage || secondaryScreen == null || secondaryClosing) return;
        if (!startSecondaryBackPreview()) {
            showPrimaryTab(currentTabId, true, PageTransition.BACK);
            return;
        }
        secondaryClosing = true;
        screen.finishPredictiveBack(this::completeSecondaryBack, 320);
    }

    private void completeSecondaryBack() {
        Runnable afterBack = secondaryAfterBack;
        showPrimaryTab(currentTabId, true, PageTransition.NONE);
        if (afterBack != null) afterBack.run();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        outState.putInt("currentTab", currentTabId);
        super.onSaveInstanceState(outState);
    }

    // ---- device tab ----

    private void buildDeviceTab() {
        buildUpstreamNotice();
        buildHero();
        buildNotices();
        buildUnbound();
    }

    private void buildUpstreamNotice() {
        upstreamNotice = devicePage.noticeCard(Tone.ATTENTION);
        TextView heading = devicePage.bodyText(upstreamNotice, "检测到另一版本实例");
        heading.setTextSize(15);
        UiFont.apply(heading, UiFont.MEDIUM);
        devicePage.caption(upstreamNotice,
                "上游版本与本应用会同时处理同一只手环，连接和健康数据可能出现重复。"
                        + "长期使用建议只保留一个实例，避免相互干扰。");
        devicePage.textButton(upstreamNotice, "忽略", this::dismissUpstreamNotice);
        setShown(upstreamNotice, false);
    }

    private void dismissUpstreamNotice() {
        LocalPrefs.open(this, NOTICE_PREFS).edit()
                .putBoolean(UPSTREAM_DISMISSED, true)
                .apply();
        setShown(upstreamNotice, false);
    }

    private void buildHero() {
        LinearLayout card = devicePage.card();
        boundViews.add(card);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        addWithMargins(card, top, 16, 12, 12, 4);

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        top.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        statusRow.setOnClickListener(view -> showDeviceSwitcher());
        copy.addView(statusRow, textParams(0, 0, 0, 4));

        connectionStatus = text(14, R.color.accent, true);
        connectionStatus.setText("● 等待连接");
        statusRow.addView(connectionStatus, new LinearLayout.LayoutParams(-2, -2));

        connectionArrow = text(14, R.color.on_surface_variant, true);
        connectionArrow.setText("▾");
        connectionArrow.setPadding(dp(4), 0, 0, 0);
        statusRow.addView(connectionArrow, new LinearLayout.LayoutParams(-2, -2));

        deviceName = text(29, R.color.on_surface, true);
        deviceName.setText("小米手环");
        deviceName.setLetterSpacing(-0.03f);
        deviceName.setOnClickListener(view -> showDeviceSwitcher());
        copy.addView(deviceName, textParams(0, 0, 0, 4));

        deviceSub = text(13, R.color.on_surface_variant, false);
        copy.addView(deviceSub, textParams(0, 0, 0, 0));

        bandRuleLine = text(12, R.color.on_surface_variant, false);
        copy.addView(bandRuleLine, textParams(0, 0, 0, 0));
        bandRuleLine.setVisibility(View.GONE);

        FrameLayout artStack = new FrameLayout(this);
        LinearLayout.LayoutParams artParams = new LinearLayout.LayoutParams(dp(82), dp(100));
        artParams.leftMargin = dp(8);
        top.addView(artStack, artParams);

        ImageView artBackground = new ImageView(this);
        artBackground.setImageResource(R.drawable.ic_band_hero);
        artBackground.setContentDescription(null);
        artStack.addView(artBackground, new FrameLayout.LayoutParams(-1, -1));

        heroStatusIcon = new ImageView(this);
        heroStatusIcon.setImageResource(R.drawable.ic_band_hero_waiting);
        heroStatusIcon.setContentDescription(null);
        artStack.addView(heroStatusIcon, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout meta = new LinearLayout(this);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        addWithMargins(card, meta, 16, 8, 16, 10);
        batteryValue = metric(meta, "电量");
        lastSyncValue = metric(meta, "上次同步");

        statusNoticeText = text(13, R.color.on_surface_variant, false);
        statusNoticeText.setLineSpacing(0, 1.2f);
        statusNoticeText.setText("设备登记已保留，连接稍后继续。");
        addWithMargins(card, statusNoticeText, 16, 0, 16, 10);
        statusNoticeText.setVisibility(View.GONE);

        syncButton = devicePage.filled(card, "同步剩余项目", this::syncNow);
    }

    private TextView metric(LinearLayout parent, String label) {
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.rightMargin = dp(18);
        parent.addView(column, params);
        TextView caption = text(12, R.color.on_surface_variant, false);
        caption.setText(label);
        column.addView(caption, textParams(0, 0, 0, 3));
        TextView value = text(18, R.color.on_surface, true);
        value.setText("—");
        column.addView(value, textParams(0, 0, 0, 0));
        return value;
    }

    private void buildNotices() {
        nearbyNotice = devicePage.noticeCard(Tone.ATTENTION);
        devicePage.bodyText(nearbyNotice, "授权附近设备后即可连接手环。");
        devicePage.filled(nearbyNotice, "授权附近设备", () -> {
            pendingPermission = null;
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_PERMISSION);
        });

        notifyNotice = devicePage.noticeCard(Tone.NEUTRAL);
        devicePage.bodyText(notifyNotice, "开启通知后，可在通知栏看到手环连接状态。");
        devicePage.outlined(notifyNotice, "开启通知", this::openAppNotificationSettings);

        healthAccessNotice = devicePage.noticeCard(Tone.ACTIVE);
        devicePage.bodyText(healthAccessNotice,
                "在系统设置里把 OPPO 健康的通知使用权关掉再打开一次，手机通知就能转到手环。");
        devicePage.outlined(healthAccessNotice, "打开通知使用权", this::openHealthListenerSettings);
        setShown(nearbyNotice, false);
        setShown(notifyNotice, false);
        setShown(healthAccessNotice, false);
    }

    private void buildUnbound() {
        LinearLayout card = devicePage.card();
        unboundViews.add(card);
        card.setOnClickListener(view -> showSecondaryPage(setupPage, "首次设置", this::refreshDevice));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_tab_device);
        icon.setContentDescription(null);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        iconParams.leftMargin = dp(16);
        iconParams.topMargin = dp(16);
        iconParams.bottomMargin = dp(10);
        iconParams.rightMargin = dp(16);
        card.addView(icon, iconParams);

        unboundTitle = devicePage.title(card, "还没有绑定手环");
        unboundTitle.setTextSize(22);
        unboundSub = devicePage.caption(card,
                "从小米运动健康的本地数据库导入绑定。密钥和健康历史只保存在本机。");
        unboundSub.setTextSize(14);

        unboundStatusText = text(13, R.color.on_surface_variant, false);
        unboundStatusText.setLineSpacing(0, 1.2f);
        addWithMargins(card, unboundStatusText, 16, 0, 16, 10);
        unboundStatusText.setVisibility(View.GONE);

        unboundCta = text(14, R.color.accent, true);
        unboundCta.setText("开始首次设置  ›");
        unboundCta.setGravity(Gravity.CENTER_VERTICAL);
        unboundCta.setPadding(dp(14), dp(11), dp(14), dp(11));
        unboundCta.setBackground(BridgeScreen.roundedRect(
                color(R.color.accent_soft), dp(14), 0, 0));
        addWithMargins(card, unboundCta, 16, 12, 16, 12);

        TextView prepHeading = devicePage.heading("开始前准备");
        unboundViews.add(prepHeading);
        LinearLayout prep = devicePage.card();
        unboundViews.add(prep);
        MiuixBasicView pair = devicePage.navRow(prep, "在系统蓝牙中配对手环", this::openBluetoothSettings);
        pair.setSummary("配对后再导入本地绑定");
        MiuixBasicView scope = devicePage.navRow(prep, "启用模块作用域", this::showSetupGuide);
        scope.setSummary("小米运动健康、OPPO 健康、设备空间");
    }

    private void showDeviceSwitcher() {
        if (!isUnlocked()) {
            showStatus("解锁手机后再切换设备。");
            return;
        }
        if (!hasBluetoothPermission()) {
            showStatus("授权附近设备后再切换手环。");
            return;
        }
        BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null) {
            showStatus("这台手机需要蓝牙才能切换设备。");
            return;
        }
        java.util.Set<BluetoothDevice> devices;
        try {
            devices = adapter.getBondedDevices();
        } catch (SecurityException denied) {
            showStatus("授权附近设备后再切换手环。");
            return;
        }
        List<BluetoothDevice> bands = new ArrayList<>();
        if (devices != null) {
            for (BluetoothDevice device : devices) {
                if (BandCatalog.looksLikeBand(device.getName())) bands.add(device);
            }
        }
        if (bands.isEmpty()) {
            showStatus("先在系统蓝牙中配对手环，再回来切换。");
            return;
        }
        String foundAddress = "";
        String foundModel = "";
        try {
            JSONObject binding = new BindingStore(this).read();
            if (binding != null) {
                foundAddress = binding.optString("address", "");
                foundModel = binding.optString("model", "");
            }
        } catch (Exception ignored) { }
        final String boundAddress = foundAddress;
        final String boundModel = foundModel;
        bands.sort(Comparator.comparing(
                device -> BandCatalog.bondedDisplayName(
                        boundAddress, boundModel, device.getAddress(), device.getName()),
                String.CASE_INSENSITIVE_ORDER));
        String[] labels = new String[bands.size()];
        String[] macs = new String[bands.size()];
        String[] addresses = new String[bands.size()];
        int currentIndex = -1;
        for (int index = 0; index < bands.size(); index++) {
            BluetoothDevice device = bands.get(index);
            String mac = device.getAddress() == null ? "" : device.getAddress().toUpperCase(Locale.ROOT);
            String label = BandCatalog.bondedDisplayName(
                    boundAddress, boundModel, mac, device.getName());
            labels[index] = label;
            macs[index] = mac;
            addresses[index] = mac;
            if (!mac.isBlank() && mac.equalsIgnoreCase(boundAddress)) currentIndex = index;
        }
        final int selectedIndex = currentIndex;
        deviceSwitcher = CouiDeviceSwitcherDialog.show(
                this,
                "切换设备",
                "",
                "＋ 添加设备",
                true,
                labels,
                macs,
                selectedIndex,
                color(R.color.surface_container_low),
                color(R.color.on_surface),
                color(R.color.on_surface_variant),
                color(R.color.outline),
                color(R.color.outline_variant),
                color(R.color.accent),
                color(R.color.accent_soft),
                index -> {
                    dismissDeviceSwitcher();
                    if (index == selectedIndex) {
                        showStatus("当前已是 " + labels[index] + "。");
                    } else {
                        switchDevice(addresses[index]);
                    }
                },
                this::addDeviceFromDatabase,
                () -> deviceSwitcher = null);
    }

    private void dismissDeviceSwitcher() {
        CouiDeviceSwitcherDialog dialog = deviceSwitcher;
        deviceSwitcher = null;
        if (dialog != null) dialog.dismiss();
    }

    private void switchDevice(String address) {
        if (changingOwnership || worker.isShutdown()) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked() || !hasBluetoothPermission()) {
            showStatus("解锁手机并授权附近设备后再切换。");
            return;
        }
        changingOwnership = true;
        updateControls();
        showStatus("正在切换设备…");
        worker.execute(() -> {
            String message;
            boolean paused = false;
            try {
                BandLiveService.pauseForDiagnostic(this);
                paused = true;
                Bundle selected = new Bundle();
                selected.putString("address", address);
                Bundle response = getContentResolver().call(
                        CredentialProvider.URI, "importFromDatabase", null, selected);
                String status = response == null ? "" : response.getString("status", "");
                if (!"BINDING_SAVED".equals(status) && !"BINDING_INCOMPLETE".equals(status)) {
                    throw new IllegalStateException("BINDING_IMPORT_" + status);
                }
                BandStateRepository repository = new BandStateRepository(this);
                OwnershipController owner = new OwnershipController(this);
                repository.resetForSwitch();
                repository.registerDevice();
                if (!owner.nativeReady()) owner.takeOver();
                OwnershipController.invalidateHosts();
                message = "已切换到 " + BandCatalog.displayName(response.getString("model", ""), "")
                        + "，请重新打开 OPPO 健康查看设备。";
            } catch (Exception failure) {
                message = "切换待重试：" + Copy.ownershipFailure(failureCode(failure));
            } finally {
                if (paused) BandLiveService.resumeAfterDiagnostic(this);
            }
            String visible = message;
            main.post(() -> {
                if (isDestroyed()) return;
                changingOwnership = false;
                showStatus(visible);
                updateControls();
                refreshDevice();
                refreshBindingStatus();
            });
        });
    }

    private void syncNow() {
        if (changingOwnership || probingRoot || manualSyncAwaitingCompletion) return;
        if (!new BandStateRepository(this).isRegistered()) {
            showSecondaryPage(setupPage, "首次设置", this::refreshDevice);
            return;
        }
        if (!rootGranted) {
            requestRoot();
            return;
        }
        requestNative(Change.RECONNECT);
    }

    private void refreshDevice() {
        if (isDestroyed() || worker.isShutdown()) return;
        if (screen != null) screen.notifyContentChanged();
        updateControls();
        refreshNotices();
        refreshPermissionRows();
        refreshSettingsRows();
        setOptional(bandRuleLine, BandLockedOnly.enabled(this)
                ? "手环已开启「仅锁屏时通知」，亮屏时的通知会留在手机上。" : "");

        var state = LocalPrefs.open(this, "band-state");
        boolean registered = new BandStateRepository(this).isRegistered();
        boolean connected = false;
        if (registered) {
            deviceName.setText(safeIdentity(
                    BandCatalog.displayName(state.getString("modelId", ""), state.getString("name", "")),
                    "已登记手环"));
            connected = state.getBoolean("connected", false);
            connectionStatus.setText(connected ? "● 已连接" : "● 等待连接");
            connectionStatus.setTextColor(color(connected ? R.color.accent : R.color.on_surface_variant));
            String firmware = firmware(state);
            setOptional(deviceSub, firmware.isEmpty() ? "连接后读取固件与设备信息" : "固件 " + firmware);
            int battery = state.getInt("battery", -1);
            batteryValue.setText(battery >= 0 && battery <= 100 ? battery + "%" : "—");
            lastSyncValue.setText(syncLabel(state.getLong("lastSyncAtMs", 0)));
        }
        updateHeroStatus(connected);

        boolean hasBinding = false;
        try {
            hasBinding = new BindingStore(this).read() != null;
        } catch (Exception ignored) { }
        unboundTitle.setText(hasBinding ? "绑定已导入" : "还没有绑定手环");
        unboundSub.setText(hasBinding
                ? "添加到健康后即可连接手环。继续完成首次设置。"
                : "从小米运动健康的本地数据库导入绑定。密钥和健康历史只保存在本机。");
        unboundCta.setText(hasBinding ? "继续首次设置  ›" : "开始首次设置  ›");
    }

    private void updateHeroStatus(boolean connected) {
        if (heroStatusIcon == null) return;
        heroStatusIcon.setImageResource(connected
                ? R.drawable.ic_band_hero_check
                : R.drawable.ic_band_hero_waiting);
    }

    private static String firmware(LocalPrefs state) {
        String value = state.getString("verifiedFirmware", "");
        if (value.isBlank()) value = state.getString("firmware", "");
        return value == null ? "" : value.trim();
    }

    private String syncLabel(long value) {
        if (value <= 0) return "—";
        java.util.Calendar sync = java.util.Calendar.getInstance();
        sync.setTimeInMillis(value);
        java.util.Calendar now = java.util.Calendar.getInstance();
        boolean today = sync.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
                && sync.get(java.util.Calendar.DAY_OF_YEAR) == now.get(java.util.Calendar.DAY_OF_YEAR);
        return new java.text.SimpleDateFormat(today ? "HH:mm" : "MM-dd HH:mm", Locale.getDefault())
                .format(new Date(value));
    }

    private void showStatus(String message) {
        boolean visible = message != null && !message.isBlank();
        if (statusNoticeText != null) {
            statusNoticeText.setVisibility(visible ? View.VISIBLE : View.GONE);
            statusNoticeText.setText(visible ? message : "");
        }
        if (unboundStatusText != null) {
            unboundStatusText.setVisibility(visible ? View.VISIBLE : View.GONE);
            unboundStatusText.setText(visible ? message : "");
        }
        if (screen != null) screen.notifyContentChanged();
    }

    private void hideStatus() {
        showStatus("");
    }

    // ---- tools tab ----

    private void buildToolsTab() {
        LinearLayout links = toolsPage.card();
        deviceDetailRow = toolsPage.navRow(links, "设备详情",
                () -> startActivity(new Intent().setClassName(this,
                        "io.github.zhushao233.mibandoplusbridge.fly.integration.BandDetailsInternalActivity")));
        deviceDetailRow.setSummary("已保存历史、日汇总核对");
        deviceDetailRow.setIcon(rowIcon(R.drawable.ic_band_top_view));
        MiuixBasicView weather = toolsPage.navRow(links, "天气同步",
                () -> startActivity(new Intent(this, WeatherActivity.class)));
        weather.setSummary("位置天气、城市关联");
        weather.setIcon(rowIcon(R.drawable.ic_weather));

        toolsPage.heading("桥接兼容修复");
        LinearLayout compatibility = toolsPage.card();
        gpsRelayRow = toolsPage.switchRow(compatibility, "GPS 中继",
                "手环进入运动就绪页后把手机定位发送给手环，恢复 GNSS、实时配速和距离。");
        gpsRelayRow.setChecked(BandLiveService.gpsRelayEnabled(this)
                && hasPreciseLocation());
        gpsRelayRow.setOnStateChangeListener(checked -> {
            if (!checked) {
                BandLiveService.setGpsRelayEnabled(this, false);
                showStatus("GPS 中继已关闭。");
                return true;
            }
            if (!hasPreciseLocation()) {
                pendingGpsRelayEnable = true;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION}, LOCATION_PERMISSION);
                return false;
            }
            BandLiveService.ensureProcess(this);
            BandLiveService.setGpsRelayEnabled(this, true);
            showStatus("GPS 中继已开启，手表运动会使用手机定位。");
            return true;
        });
        MiuixBasicView deviceCenter = toolsPage.navRow(compatibility, "融合设备中心",
                () -> startActivity(SecondaryActivity.intent(this,
                        SecondaryActivity.PAGE_DEVICE_CENTER)));
        deviceCenter.setSummary("手机媒体控制、播放设备切换和媒体音量");
        deviceCenter.setIcon(rowIcon(R.drawable.ic_device_center));

        voiceAssistantRow = toolsPage.navRow(compatibility, "语音助手",
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_VOICE)));
        voiceAssistantRow.setSummary("手环小爱语音转自定义大模型");
        voiceAssistantRow.setIcon(rowIcon(R.drawable.ic_voice_assistant));

        toolsPage.heading("使用习惯");
        LinearLayout habit = toolsPage.card();
        if (BandLiveService.sleepStateUnsupportedForCurrentDevice(this)) {
            toolsPage.bodyText(habit, "当前手环会在下次同步时更新睡眠状态。");
        } else {
            sleepPause = toolsPage.switchRow(habit, "入睡后暂停音乐",
                    "手环报告入睡时暂停正在播放的音乐，醒来后保持暂停。");
            sleepPause.setChecked(SleepMusic.enabled(this));
            sleepPause.setOnStateChangeListener(checked -> {
                if (SleepMusic.setEnabled(this, checked)) {
                    BandLiveService.sleepPauseChanged(this);
                    return true;
                }
                showStatus("开关状态保存中断，再拨一次即可。");
                return false;
            });
        }
        buildHealthConnectExtension();
        buildMiEcgExtension();
    }

    private void buildHealthConnectExtension() {
        toolsPage.heading(Copy.TOOLS_EXTENSIONS);
        LinearLayout extension = toolsPage.card();
        healthConnectRow = toolsPage.switchRow(extension, Copy.HEALTH_CONNECT_TITLE,
                Copy.HEALTH_CONNECT_SWITCH_SUMMARY);
        healthConnectRow.setOnStateChangeListener(checked -> checked
                ? enableHealthConnect()
                : disableHealthConnect());
        healthConnectStatus = toolsPage.caption(extension, "");
        healthConnectSyncButton = toolsPage.outlined(extension, Copy.HEALTH_CONNECT_SYNC,
                () -> syncHealthConnect(true));
        healthConnectNote = toolsPage.caption(extension, Copy.HEALTH_CONNECT_NOTE);
        refreshHealthConnectRows();
    }

    private void buildMiEcgExtension() {
        toolsPage.heading(Copy.MI_ECG_SECTION);
        LinearLayout extension = toolsPage.card();
        miEcgRow = toolsPage.switchRow(extension, Copy.MI_ECG_TITLE, Copy.MI_ECG_SWITCH_SUMMARY);
        miEcgRow.setChecked(WatchEcgSync.enabled(this));
        miEcgRow.setOnStateChangeListener(checked -> {
            if (!WatchEcgSync.setEnabled(this, checked)) {
                showStatus(Copy.MI_ECG_SAVE_INTERRUPTED);
                return false;
            }
            refreshMiEcgRows();
            if (checked) syncMiEcg(false);
            return true;
        });
        miEcgStatus = toolsPage.caption(extension, "");
        miEcgSyncButton = toolsPage.outlined(extension, Copy.MI_ECG_SYNC, () -> syncMiEcg(true));
        miEcgNote = toolsPage.caption(extension, Copy.MI_ECG_NOTE);
        refreshMiEcgRows();
    }

    private void refreshMiEcgRows() {
        if (miEcgRow == null) return;
        boolean enabled = WatchEcgSync.enabled(this);
        boolean running = WatchEcgSync.running();
        miEcgRow.setChecked(enabled);
        String summary = Copy.miEcgSummary(enabled, running, WatchEcgSync.lastSuccessMs(this),
                WatchEcgSync.lastCount(this), WatchEcgSync.lastError(this));
        miEcgStatus.setText(summary);
        miEcgStatus.setVisibility(summary.isEmpty() ? View.GONE : View.VISIBLE);
        boolean actionable = enabled && !running;
        miEcgSyncButton.setEnabled(actionable);
        miEcgSyncButton.setAlpha(actionable ? 1f : 0.45f);
        if (screen != null) screen.notifyContentChanged();
    }

    private void syncMiEcg(boolean showResult) {
        if (!WatchEcgSync.enabled(this)) {
            showStatus(Copy.MI_ECG_DISABLED);
            refreshMiEcgRows();
            return;
        }
        WatchEcgSync.request(this, true, result -> {
            refreshMiEcgRows();
            if (showResult) showStatus(Copy.miEcgResult(result.ok(), result.records(), result.code()));
        });
        refreshMiEcgRows();
    }

    private void refreshTools() {
        if (voiceAssistantRow != null) {
            var voice = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                    .load(this);
            voiceAssistantRow.setSummary(voice.enabled()
                    ? (voice.keyState() == io.github.zhushao233.mibandoplusbridge.fly.voice
                            .VoiceAssistantSettings.KeyState.UNREADABLE
                            ? "已开启 · 密钥已失效"
                            : voice.complete()
                            ? voice.preset().displayName() + " · 已开启"
                            : "已开启 · 请补齐转写与对话设置")
                    : "手环小爱语音转自定义大模型");
        }
        if (gpsRelayRow != null) {
            gpsRelayRow.setChecked(BandLiveService.gpsRelayEnabled(this) && hasPreciseLocation());
        }
        refreshHealthConnectRows();
        refreshMiEcgRows();
        if (deviceDetailRow == null) return;
        if (screen != null) screen.notifyContentChanged();
        deviceDetailRow.setVisibility(new BandStateRepository(this).isRegistered()
                ? View.VISIBLE : View.GONE);
    }

    private void refreshHealthConnectRows() {
        if (healthConnectRow == null || healthConnectStatus == null) return;
        boolean available = HealthConnectSync.available(this);
        boolean enabled = HealthConnectSync.enabled(this);
        boolean granted = HealthConnectSync.permissionsGranted(this);
        boolean running = HealthConnectSync.running();
        boolean official = HealthConnectPolicy.officialAvailable(this);
        boolean mirror = HealthConnectPolicy.shouldMirror(enabled, official);
        if (official) {
            healthConnectRow.setVisibility(View.GONE);
            if (healthConnectSyncButton != null) {
                healthConnectSyncButton.setVisibility(View.GONE);
            }
            if (healthConnectNote != null) healthConnectNote.setVisibility(View.GONE);
            healthConnectStatus.setText(Copy.HEALTH_CONNECT_OFFICIAL_TAKEOVER);
            healthConnectStatus.setVisibility(View.VISIBLE);
            return;
        }
        healthConnectRow.setVisibility(View.VISIBLE);
        if (healthConnectSyncButton != null) {
            healthConnectSyncButton.setVisibility(View.VISIBLE);
        }
        if (healthConnectNote != null) healthConnectNote.setVisibility(View.VISIBLE);
        healthConnectRow.setChecked(mirror && granted);
        String summary = Copy.healthConnectSummary(available, enabled, granted,
                running, HealthConnectSync.lastSuccessMs(this),
                HealthConnectSync.lastCount(this), HealthConnectSync.lastError(this));
        healthConnectStatus.setText(summary);
        healthConnectStatus.setVisibility(summary.isEmpty() ? View.GONE : View.VISIBLE);
        boolean actionable = available && enabled && granted && !running;
        if (healthConnectSyncButton != null) {
            healthConnectSyncButton.setEnabled(actionable);
            healthConnectSyncButton.setAlpha(actionable ? 1f : 0.45f);
        }
    }

    private boolean enableHealthConnect() {
        if (!HealthConnectPolicy.shouldMirror(this, true)) {
            showStatus(Copy.HEALTH_CONNECT_OFFICIAL_TAKEOVER);
            refreshHealthConnectRows();
            return false;
        }
        if (!HealthConnectSync.available(this)) {
            showStatus(Copy.HEALTH_CONNECT_UNAVAILABLE);
            return false;
        }
        if (!HealthConnectSync.permissionsGranted(this)) {
            pendingHealthConnectEnable = true;
            requestPermissions(HealthConnectSync.PERMISSIONS, HEALTH_CONNECT_PERMISSIONS);
            return false;
        }
        if (!HealthConnectSync.setEnabled(this, true)) {
            showStatus(Copy.HEALTH_CONNECT_SAVE_INTERRUPTED);
            return false;
        }
        showStatus(Copy.HEALTH_CONNECT_ENABLED);
        refreshHealthConnectRows();
        syncHealthConnect(false);
        return true;
    }

    private boolean disableHealthConnect() {
        pendingHealthConnectEnable = false;
        if (!HealthConnectSync.setEnabled(this, false)) {
            showStatus(Copy.HEALTH_CONNECT_SAVE_INTERRUPTED);
            return false;
        }
        showStatus(Copy.HEALTH_CONNECT_DISABLED);
        refreshHealthConnectRows();
        return true;
    }

    private void syncHealthConnect(boolean showResult) {
        if (!HealthConnectPolicy.shouldMirror(this, true)) {
            if (showResult) showStatus(Copy.HEALTH_CONNECT_OFFICIAL_TAKEOVER);
            refreshHealthConnectRows();
            return;
        }
        if (!HealthConnectSync.enabled(this) || !HealthConnectSync.permissionsGranted(this)) {
            if (showResult) {
                showStatus(Copy.healthConnectError(
                        HealthConnectSync.permissionsGranted(this)
                                ? "HEALTH_CONNECT_DISABLED"
                                : "HEALTH_CONNECT_PERMISSION_REQUIRED"));
            }
            refreshHealthConnectRows();
            return;
        }
        refreshHealthConnectRows();
        HealthConnectSync.request(this, showResult, result -> {
            refreshHealthConnectRows();
            if (showResult) {
                showStatus(Copy.healthConnectResult(result.ok(), result.records(), result.code()));
            }
        });
    }

    // ---- settings tab ----

    private void buildSettingsTab() {
        settingsPage.heading(Copy.SETTINGS_NOTIFICATION_APPEARANCE);
        LinearLayout personalization = settingsPage.cardCompact();
        appearanceRow = settingsPage.navRow(personalization, Copy.SETTINGS_THEME,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_APPEARANCE)));
        appearanceRow.setIcon(rowIcon(R.drawable.ic_appearance));
        appearanceRow.setSummary(Copy.SETTINGS_THEME_SUMMARY);
        notificationRow = settingsPage.navRow(personalization, Copy.SETTINGS_NOTIFICATION_ROW,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_NOTIFICATION)));
        notificationRow.setIcon(rowIcon(R.drawable.ic_notification));

        settingsPage.heading(Copy.SETTINGS_SLEEP_SYNC);
        LinearLayout sleepProtection = settingsPage.cardCompact();
        sleepProtectionRow = settingsPage.navRow(sleepProtection, Copy.SLEEP_PROTECTION,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_SLEEP)));
        sleepProtectionRow.setIcon(rowIcon(R.drawable.ic_sleep));

        settingsPage.heading(Copy.SETTINGS_PERMISSIONS);
        LinearLayout permissions = settingsPage.cardCompact();
        permissionRow = settingsPage.navRow(permissions, Copy.SETTINGS_PERMISSION_ROW,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_PERMISSIONS)));
        permissionRow.setSummary(Copy.SETTINGS_PERMISSION_SUMMARY);
        permissionRow.setIcon(rowIcon(R.drawable.ic_permissions));

        settingsPage.heading(Copy.SETTINGS_ADVANCED);
        LinearLayout advanced = settingsPage.cardCompact();
        MiuixBasicView binding = settingsPage.navRow(advanced, Copy.SETTINGS_BINDING, () -> {
            Intent intent = SecondaryActivity.intent(this, SecondaryActivity.PAGE_BINDING);
            String address = getIntent().getStringExtra("deviceAddress");
            if (address != null) intent.putExtra("deviceAddress", address);
            startActivity(intent);
        });
        binding.setSummary(Copy.SETTINGS_BINDING_SUMMARY);
        binding.setIcon(rowIcon(R.drawable.ic_band_top_view));
        MiuixBasicView debug = settingsPage.navRow(advanced, Copy.SETTINGS_DEBUG,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_DEBUG)));
        debug.setSummary(Copy.SETTINGS_DEBUG_SUMMARY);
        debug.setIcon(rowIcon(R.drawable.ic_debug));

        LinearLayout auxiliary = settingsPage.cardCompact();
        MiuixBasicView auxiliaryRow = settingsPage.navRow(auxiliary, Copy.SETTINGS_AUXILIARY,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_AUXILIARY)));
        auxiliaryRow.setIcon(rowIcon(R.drawable.ic_auxiliary));

        settingsPage.heading(Copy.SETTINGS_HELP);
        LinearLayout about = settingsPage.cardCompact();
        MiuixBasicView guide = settingsPage.navRow(about, Copy.SETTINGS_GUIDE, this::openGuide);
        guide.setSummary(Copy.SETTINGS_GUIDE_SUMMARY);
        MiuixBasicView onboarding = settingsPage.navRow(about,
                Copy.SETTINGS_ONBOARDING, this::replayOnboarding);
        onboarding.setSummary(Copy.SETTINGS_ONBOARDING_SUMMARY);
        onboarding.setIcon(rowIcon(R.drawable.ic_startup));
        MiuixBasicView aboutEntry = settingsPage.navRow(about, Copy.SETTINGS_ABOUT,
                () -> startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_ABOUT)));
        aboutEntry.setSummary(Copy.VERSION_PREFIX + BuildConfig.VERSION_NAME);
        aboutEntry.setIcon(ContextCompat.getDrawable(this, R.mipmap.ic_launcher));
        refreshSettingsRows();
    }

    private void refreshSettingsRows() {
        if (appearanceRow == null) return;
        if (screen != null) screen.notifyContentChanged();
        appearanceRow.setSummary(Copy.SETTINGS_THEME_SUMMARY);
        if (notificationRow != null) {
            notificationRow.setSummary(liveNoticeSummary(LiveNotificationSettings.load(this)));
        }
        if (sleepProtectionRow != null) {
            sleepProtectionRow.setSummary(Copy.sleepProtectionSummary(
                    SleepProtectionSchedule.load(this)));
        }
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
                () -> changeOwnership(Change.RESTORE));
    }

    // ---- setup page ----

    private void buildSetupPage() {
        LinearLayout card = setupPage.card();
        setupTitle = setupPage.overline(card, "首次设置 · 第 1 步，共 3 步");
        stepRoot = setupPage.stepRow(card, 1, "授权 Root", StepState.CURRENT);
        stepImport = setupPage.stepRow(card, 2, "导入绑定", StepState.LATER);
        stepAdd = setupPage.stepRow(card, 3, "添加到健康", StepState.LATER);
        primaryHint = setupPage.caption(card, "");
        setupPrimary = setupPage.filled(card, Copy.setupLabel(SetupProgress.Step.ROOT), this::runHomePrimary);
        openKsu = setupPage.outlined(card, "打开 Root 管理器", this::openKernelSu);
        setupPage.textButton(card, "打开小米运动健康", () -> launchMiHealth(null));

        setupPage.heading("开始前准备");
        LinearLayout prep = setupPage.card();
        setupPage.caption(prep, Copy.SETUP_PREREQ);
        setupPage.caption("完成三步后，设备页会显示连接、电量与上次同步。");
    }

    private void bindChecklist(SetupProgress progress) {
        setupTitle.setText("首次设置 · 第 " + progress.visibleIndex() + " 步，共 3 步");
        int current = progress.visibleIndex();
        setupPage.setStep(stepRoot, 1, "授权 Root", stepState(1, current));
        setupPage.setStep(stepImport, 2, "导入绑定", stepState(2, current));
        setupPage.setStep(stepAdd, 3, "添加到健康", stepState(3, current));
        String hint = progress.primaryHint();
        primaryHint.setText(hint);
        primaryHint.setVisibility(hint.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private static StepState stepState(int index, int current) {
        if (index < current) return StepState.DONE;
        return index == current ? StepState.CURRENT : StepState.LATER;
    }

    private void runHomePrimary() {
        if (changingOwnership || probingRoot) return;
        switch (readProgress().current()) {
            case ROOT -> requestRoot();
            case IMPORT -> startActivity(
                    SecondaryActivity.intent(this, SecondaryActivity.PAGE_BINDING));
            case PROFILE -> startProfileCapture();
            case ADD -> requestNative(Change.ADD);
            case DONE -> requestNative(Change.RECONNECT);
        }
    }

    // ---- binding page ----

    private void buildBindingPage() {
        LinearLayout statusCard = bindingPage.card();
        bindingStatus = bindingPage.bodyText(statusCard, Copy.BINDING_STATUS_LOADING);

        bindingPage.heading(Copy.DEVICE_MANAGEMENT);
        LinearLayout manage = bindingPage.card();
        bindingRestore = bindingPage.outlined(manage, Copy.RESTORE_MI_HEALTH, this::confirmRestore);
        bindingRemove = bindingPage.dangerOutlined(manage, Copy.REMOVE_FROM_HEALTH, () ->
                CouiConfirmDialog.show(this,
                        Copy.REMOVE_FROM_HEALTH_CONFIRM,
                        Copy.REMOVE_FROM_HEALTH_MESSAGE,
                        Copy.ACTION_CANCEL,
                        Copy.ACTION_REMOVE,
                        color(R.color.error),
                        UiStyle.contourGlow(this),
                        null,
                        () -> changeOwnership(Change.REMOVE)));
        bindingPage.caption(manage, Copy.BINDING_MANAGEMENT_CAPTION);

        bindingPage.heading(Copy.BINDING_IMPORT_TITLE);
        LinearLayout importCard = bindingPage.card();
        bindingPage.caption(importCard, Copy.BINDING_IMPORT_CAPTION);
        bonded = new LinearLayout(this);
        bonded.setOrientation(LinearLayout.VERTICAL);
        importCard.addView(bonded, new LinearLayout.LayoutParams(-1, -2));
        String preselected = getIntent().getStringExtra("deviceAddress");
        if (preselected != null && preselected.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) {
            selectedAddress = preselected;
        }
        openWindow = bindingPage.filled(importCard, Copy.BINDING_IMPORT_OPEN, () -> {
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
        bindingPage.outlined(importCard, Copy.BINDING_IMPORT_FROM_DB,
                () -> startBindingImport(bindingStatus));
        bindingPage.textButton(importCard, Copy.BINDING_IMPORT_CLOSE,
                () -> action("closeWindow", null, bindingStatus));
        bindingPage.navRow(importCard, Copy.BINDING_OPEN_MI_HEALTH,
                () -> launchMiHealth(bindingStatus));
    }

    private void refreshBindingStatus() {
        if (bindingStatus == null) return;
        boolean registered = new BandStateRepository(this).isRegistered();
        boolean hasBinding = false;
        String model = "";
        try {
            JSONObject binding = new BindingStore(this).read();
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
        openWindow.setEnabled(hostSupported && rootGranted);
        bindingRemove.setVisibility(registered ? View.VISIBLE : View.GONE);
        bindingRemove.setEnabled(!changingOwnership);
        bindingRestore.setEnabled(!changingOwnership && rootGranted);
    }

    // ---- debug and permissions ----

    private void buildDebugPage() {
        debugPage.heading("协议与诊断");
        LinearLayout protocol = debugPage.card();
        debugPage.navRow(protocol, "发送桥接调试日志", this::shareDebugLog);
        debugPage.navRow(protocol, "拉取设备日志",
                () -> startActivity(new Intent(this, DeviceLogActivity.class)));
        debugPage.navRow(protocol, "协议测试", () -> startActivity(new Intent(this, LabActivity.class)));
        debugPage.navRow(protocol, "宿主映射", this::exportHostMap);
        if (BuildConfig.DEBUG) {
            debugPage.navRow(protocol, "独立连接诊断",
                    () -> startActivity(new Intent(this, DiagnosticActivity.class)));
            debugPage.outlined(protocol, "采集连接参数（120 秒）", this::startProfileCapture);
            debugPage.outlined(protocol, "采集协议消息（120 秒）", () -> new MaterialAlertDialogBuilder(this)
                    .setTitle("采集所选手环的协议消息")
                    .setMessage("消息可能包含通知和健康数据。原始内容保存在本机私有目录，用于本次协议分析。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("开始采集", (dialog, which) -> action("openCapture", null, debugStatus))
                    .show());
            if (BetaPolicy.hasDeadline()) {
                debugPage.caption("当前公测版本有效期至北京时间 " + BetaPolicy.EXPIRES_TEXT + "。");
            }
        }

        debugPage.heading("状态");
        LinearLayout statusCard = debugPage.card();
        debugStatus = debugPage.bodyText(statusCard, "调试工具只在本机执行。");
    }

    private void refreshDebugStatus() {
        if (debugStatus == null) return;
        debugStatus.setText(hostSupported
                ? "小米运动健康已安装，可以采集连接参数或协议消息。"
                : "安装小米运动健康并配对手环后，即可使用采集工具。");
    }

    private void exportHostMap() {
        if (!HostIdentity.installed(this, HostIdentity.HEALTH_PACKAGE)) {
            Toast.makeText(this, "安装 OPPO 健康后可用", Toast.LENGTH_SHORT).show();
            return;
        }
        startActivity(new Intent(this, HostMapActivity.class));
    }

    private void buildPermissionsPage() {
        LinearLayout hero = permissionsPage.noticeCard(Tone.ACTIVE);
        permissionsPage.title(hero, "保持手环稳定连接");
        permissionsPage.bodyText(hero,
                "附近设备权限用于连接已配对的手环；自启动与关联启动用于 ColorOS 在后台恢复桥接服务。");

        permissionsPage.heading("权限状态");
        LinearLayout card = permissionsPage.card();
        nearbyRow = permissionsPage.navRow(card, "附近设备", () -> requestPermissions(
                new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_PERMISSION));
        nearbyRow.setSummary("连接已配对的蓝牙手环");
        nearbyRow.setIcon(rowIcon(R.drawable.ic_nearby));
        autoStartRow = permissionsPage.navRow(card, "自启动与关联启动", this::openAutoStartSettings);
        autoStartRow.setSummary("ColorOS 后台运行");
        autoStartRow.setIcon(rowIcon(R.drawable.ic_startup));
        permissionsPage.caption("修改系统权限后返回本页即可重新检查。权限变化时，设备页会继续显示当前连接状态。");
        refreshPermissionRows();
    }

    private void refreshPermissionRows() {
        if (nearbyRow == null) return;
        nearbyRow.setTip(hasBluetoothPermission() ? "已授权" : "待授权");
        autoStartRow.setTip("系统设置");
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

    // ---- appearance page ----

    private void buildAppearancePage() {
        LinearLayout effects = appearancePage.card();
        appearancePage.title(effects, Copy.EFFECTS_TITLE);
        appearancePage.caption(effects, Copy.EFFECTS_CAPTION);
        BridgeScreen.ToggleRow contour = appearancePage.switchRow(effects, Copy.CONTOUR_TITLE,
                Copy.CONTOUR_CAPTION);
        contour.setChecked(UiStyle.contourGlow(this));
        contour.setOnStateChangeListener(checked -> {
            if (!UiStyle.setContourGlow(this, checked)) {
                Toast.makeText(this, Copy.CONTOUR_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            screen.setContourGlowEnabled(checked);
            refreshSettingsRows();
            return true;
        });
        appearancePage.caption(effects, Copy.EFFECTS_APPLIED);
        LinearLayout dock = appearancePage.card();
        appearancePage.title(dock, Copy.DOCK_TITLE);
        BridgeScreen.ToggleRow sync = appearancePage.switchRow(dock, Copy.SYNC_ACTION_TITLE,
                Copy.SYNC_ACTION_CAPTION);
        sync.setChecked(UiStyle.syncActionVisible(this));
        sync.setOnStateChangeListener(checked -> {
            if (!UiStyle.setSyncActionVisible(this, checked)) {
                Toast.makeText(this, Copy.DOCK_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            screen.setSyncActionVisible(checked);
            refreshSettingsRows();
            return true;
        });
        LinearLayout font = appearancePage.card();
        appearancePage.title(font, Copy.FONT_TITLE);
        appearancePage.caption(font, Copy.FONT_CAPTION);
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
        appearancePage.caption(font, Copy.FONT_APPLIED);
    }

    // ---- live notification page ----

    private void buildNotificationPage() {
        LinearLayout intro = notificationPage.noticeCard(Tone.NEUTRAL);
        notificationPage.title(intro, Copy.LIVE_NOTICE_TITLE);
        notificationPage.bodyText(intro, Copy.LIVE_NOTICE_CAPTION);

        LinearLayout controls = notificationPage.card();
        liveNoticeEnabled = notificationPage.switchRow(controls, Copy.LIVE_NOTICE_ENABLE,
                Copy.LIVE_NOTICE_ENABLE_CAPTION);
        liveNoticeEnabled.setOnStateChangeListener(checked -> {
            if (loadingLiveNoticeControls) return true;
            updateLiveNoticeEditorState();
            refreshLiveNoticePreview();
            return true;
        });

        notificationPage.heading(Copy.LIVE_NOTICE_PREVIEW);
        LinearLayout preview = notificationPage.card();
        View previewBody = getLayoutInflater().inflate(R.layout.notice_band_live, preview, false);
        liveNoticePreviewTitle = previewBody.findViewById(R.id.notice_title);
        liveNoticePreviewLine = previewBody.findViewById(R.id.notice_line);
        liveNoticePreviewChip = previewBody.findViewById(R.id.notice_countdown);
        addWithMargins(preview, previewBody, 16, 14, 16, 6);
        notificationPage.caption(preview, Copy.LIVE_NOTICE_PREVIEW_CAPTION);

        LinearLayout templates = notificationPage.card();
        notificationPage.title(templates, Copy.LIVE_NOTICE_TEMPLATE);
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
        TextWatcher watcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                if (!loadingLiveNoticeControls) refreshLiveNoticePreview();
            }
        };
        liveNoticeTitleInput.addTextChangedListener(watcher);
        liveNoticeBodyInput.addTextChangedListener(watcher);

        notificationPage.overline(templates, Copy.LIVE_NOTICE_VARIABLES);
        notificationPage.caption(templates, Copy.LIVE_NOTICE_VARIABLE_HINT);
        HorizontalScrollView scroller = new HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        LinearLayout variables = new LinearLayout(this);
        variables.setOrientation(LinearLayout.HORIZONTAL);
        for (String token : new String[]{LiveNoticeTemplate.DEVICE, LiveNoticeTemplate.STATE,
                LiveNoticeTemplate.STEPS, LiveNoticeTemplate.HEART_RATE,
                LiveNoticeTemplate.BATTERY,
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

        liveNoticeHint = notificationPage.caption(templates, "");
        notificationPage.filled(templates, Copy.LIVE_NOTICE_SAVE, this::saveLiveNoticeSettings);
        notificationPage.outlined(templates, Copy.LIVE_NOTICE_RESTORE,
                this::restoreDefaultLiveNoticeTemplate);
        notificationPage.caption(templates,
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
        return chip;
    }

    private void insertLiveNoticeVariable(String token) {
        if (liveNoticeTitleInput == null || liveNoticeBodyInput == null) return;
        AppCompatEditText target = liveNoticeEditTarget == null
                ? liveNoticeTitleInput : liveNoticeEditTarget;
        if (!target.isEnabled()) return;
        Editable editable = target.getText();
        if (editable == null) editable = target.getEditableText();
        int start = Math.max(0, Math.min(target.getSelectionStart(), editable.length()));
        int end = Math.max(start, Math.min(target.getSelectionEnd(), editable.length()));
        int limit = target == liveNoticeTitleInput
                ? LiveNoticeTemplate.TITLE_LIMIT : LiveNoticeTemplate.BODY_LIMIT;
        int left = Character.codePointCount(editable, 0, editable.length())
                - Character.codePointCount(editable, start, end);
        if (left + token.codePointCount(0, token.length()) > limit) return;
        editable.replace(start, end, token);
        target.setSelection(start + token.length());
        refreshLiveNoticePreview();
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
                "已连接", "小米手环9 NFC", 12345L, 82, 72, sampleLastSyncMs(), "12:05");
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
        String title = io.github.zhushao233.mibandoplusbridge.fly.notify.NotificationRelay
                .sanitize(liveNoticeTitleInput.getText());
        String body = io.github.zhushao233.mibandoplusbridge.fly.notify.NotificationRelay
                .sanitize(liveNoticeBodyInput.getText());
        boolean enabled = liveNoticeEnabled.isChecked();
        if (enabled) {
            LiveNoticeTemplate.Validation validation = LiveNoticeTemplate.validate(title, body);
            if (!validation.ok()) {
                setLiveNoticeHint(liveNoticeValidationCopy(validation), true);
                return;
            }
        }
        LiveNotificationSettings.Snapshot settings = new LiveNotificationSettings.Snapshot(
                enabled, title, body, liveNoticeCountdownMode());
        if (!LiveNotificationSettings.save(this, settings)) {
            setLiveNoticeHint(Copy.LIVE_NOTICE_SAVE_INTERRUPTED, true);
            return;
        }
        setLiveNoticeHint(Copy.LIVE_NOTICE_SAVED, false);
        refreshLiveNoticePreview();
        refreshSettingsRows();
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
        notificationPage.setTone(liveNoticeHint, attention ? Tone.ATTENTION : Tone.ACTIVE);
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

    private static String liveNoticeSummary(LiveNotificationSettings.Snapshot settings) {
        if (!settings.enabled()) return Copy.SETTINGS_NOTIFICATION_SIMPLE;
        return switch (settings.countdownMode()) {
            case CHIP -> Copy.SETTINGS_NOTIFICATION_CHIP;
            case INLINE -> Copy.SETTINGS_NOTIFICATION_INLINE;
            case HIDDEN -> Copy.SETTINGS_NOTIFICATION_HIDDEN;
        };
    }

    // ---- sleep protection page ----

    private void buildSleepProtectionPage() {
        LinearLayout intro = sleepProtectionPage.noticeCard(Tone.ACTIVE);
        sleepProtectionPage.title(intro, Copy.SLEEP_PROTECTION);
        sleepProtectionPage.bodyText(intro, Copy.SLEEP_PROTECTION_CAPTION);

        sleepProtectionPage.heading(Copy.SLEEP_PROTECTION_RANGE);
        LinearLayout windowCard = sleepProtectionPage.card();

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

        sleepProtectionInputHint = sleepProtectionPage.caption(windowCard, "");
        sleepProtectionPage.filled(windowCard, Copy.SLEEP_PROTECTION_SAVE,
                this::saveSleepProtection);
        sleepProtectionPage.caption(
                "开始时刻可以晚于结束时刻，跨午夜时段会按同一段睡眠计算。");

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

    // ---- voice assistant page ----

    private void buildVoiceAssistantPage() {
        LinearLayout warning = voiceAssistantPage.noticeCard(Tone.NEUTRAL);
        voiceAssistantPage.title(warning, "功能说明");
        voiceAssistantPage.bodyText(warning,
                "手环打开语音页后，桥接会接收麦克风 Opus 音频，转写并请求所选服务的大模型。"
                        + "回答会通过桥接直接回到小爱语音页，全程使用现有 SPP 会话。");
        voiceAssistantPage.caption(warning,
                "语音对话与转写已稳定支持；手环指令仍为实验功能，"
                        + "可直接说：设置明早七点的闹钟、计时十分钟、查看闹钟、取消最近一个闹钟、找手机。");

        LinearLayout controls = voiceAssistantPage.card();
        voiceAssistantEnabled = voiceAssistantPage.switchRow(controls, "启用手环语音接管",
                "关闭后暂停音频上传，并保持现有 SPP 帧原样。");
        voiceAssistantEnabled.setOnStateChangeListener(checked -> true);

        voiceAssistantPage.overline(controls, "对话服务商");
        voiceProviderRow = new CouiMenuRowView(this);
        voiceProviderRow.setTitle("服务商");
        voiceProviderRow.setSummary("选择对话模型接口，语音转写可单独配置。");
        voiceProviderRow.setItems(voiceProviderIds(), voiceProviderLabels());
        voiceProviderRow.setSelectedValue(voicePreset.id());
        voiceProviderRow.setContourGlowEnabled(UiStyle.contourGlow(this));
        voiceProviderRow.setOnValueSelectedListener(id -> {
            applyVoiceAssistantPreset(
                    io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset
                            .fromId(id));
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

        voiceAssistantPage.overline(controls, "语音转写");
        voiceAsrUrlInput = configInput("https://api.openai.com/v1/audio/transcriptions",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addConfigField(controls, "转写接口 URL", voiceAsrUrlInput);
        voiceAsrApiKeyInput = configInput("留空则保留已保存的转写密钥",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        addConfigField(controls, "转写 API Key", voiceAsrApiKeyInput);
        voiceTranscriptionModelInput = configInput(
                "留空则使用服务商默认模型", InputType.TYPE_CLASS_TEXT);
        addConfigField(controls, "转写模型", voiceTranscriptionModelInput);
        voiceAssistantPage.caption(controls,
                "Kimi、Qwen、OpenRouter 使用各自的对话接口；转写可继续使用 OpenAI、"
                        + "DeepSeek 或兼容的语音识别服务。");

        voiceAssistantCaptureRaw = voiceAssistantPage.switchRow(controls, "保存原始语音帧",
                "仅用于排查通道格式，单个文件最多 64 KB；开启时保留最近 5 个、合计 256 KB。");
        voiceAssistantCaptureRaw.setOnStateChangeListener(checked -> true);
        voiceAssistantPage.outlined(controls, "清理语音样本", this::confirmClearVoiceSamples);
        voiceAssistantPage.filled(controls, "保存语音助手设置", this::saveVoiceAssistantSettings);
        voiceAssistantPage.caption(controls,
                "对话与转写地址均需以 https:// 开头。两处 API Key 使用 Android Keystore"
                        + " 加密，桥接日志会隐藏密钥内容。录音仅在手环主动启动语音页时接收。");
        buildVoiceHistorySection();
        loadVoiceAssistantControls();
    }

    private void buildVoiceHistorySection() {
        voiceAssistantPage.heading("对话记录");
        LinearLayout summary = voiceAssistantPage.card();
        voiceHistorySummary = voiceAssistantPage.bodyText(summary, "正在读取本机记录…");
        voiceAssistantPage.caption(summary,
                "记录只包含用户原话、助手回复、类型和时间，最多保留最近 200 条；"
                        + "音频与 API Key 留在各自的服务或加密存储中。");
        voiceAssistantPage.caption(summary,
                "历史仅供查看；对话请求继续使用固定系统提示词，缓存前缀保持一致。");

        LinearLayout historyBody = voiceAssistantPage.expander(
                voiceAssistantPage.body, "查看历史对话", this::refreshVoiceHistory);
        LinearLayout actions = voiceAssistantPage.card(historyBody);
        voiceAssistantPage.outlined(actions, "刷新记录", this::refreshVoiceHistory);
        voiceAssistantPage.dangerOutlined(actions, "清空对话记录", this::confirmClearVoiceHistory);

        voiceHistoryList = new LinearLayout(this);
        voiceHistoryList.setOrientation(LinearLayout.VERTICAL);
        historyBody.addView(voiceHistoryList, new LinearLayout.LayoutParams(-1, -2));
        refreshVoiceHistory();
    }

    private void refreshVoiceHistory() {
        if (voiceHistoryList == null || voiceHistorySummary == null) return;
        int request = ++voiceHistoryRequest;
        worker.execute(() -> {
            List<io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory.Entry> entries =
                    new io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory(this)
                            .recent();
            main.post(() -> renderVoiceHistory(entries, request));
        });
    }

    private void renderVoiceHistory(
            List<io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory.Entry> entries,
            int request) {
        if (request != voiceHistoryRequest
                || voiceHistoryList == null || voiceHistorySummary == null) return;
        voiceHistoryList.removeAllViews();
        if (entries.isEmpty()) {
            voiceHistorySummary.setText("本机对话记录为空。");
            LinearLayout empty = voiceAssistantPage.card(voiceHistoryList);
            voiceAssistantPage.bodyText(empty, "手环完成一次语音问答后，用户原话和助手回复会出现在这里。");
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
                group = voiceAssistantPage.card(voiceHistoryList);
                voiceAssistantPage.overline(group, historyDate(groupDate));
            }
            if (group == null) continue;
            voiceAssistantPage.overline(group, "你 · " + time.format(
                    java.time.format.DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)));
            voiceAssistantPage.bodyText(group, entry.user());
            voiceAssistantPage.overline(group, "助手 · " + historyKind(entry.kind()));
            voiceAssistantPage.bodyText(group, entry.reply());
        }
    }

    private static String historyDate(java.time.LocalDate date) {
        java.time.LocalDate today = java.time.LocalDate.now();
        if (date.equals(today)) return "今天";
        if (date.equals(today.minusDays(1))) return "昨天";
        return date.format(java.time.format.DateTimeFormatter.ofPattern(
                "M月d日 EEEE", Locale.CHINA));
    }

    private static String historyKind(
            io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory.Kind kind) {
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
                    boolean cleared =
                            new io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceConversationHistory(
                                    this).clear();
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
                    int removed = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceSampleStore
                            .clear(io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceSampleStore
                                    .directory(this));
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
        var voice = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings.load(this);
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
            if (voice.keyState() == io.github.zhushao233.mibandoplusbridge.fly.voice
                    .VoiceAssistantSettings.KeyState.UNREADABLE) {
                voiceApiKeyInput.setHint("密钥已失效，请重新填写");
            } else {
                voiceApiKeyInput.setHint(io.github.zhushao233.mibandoplusbridge.fly.voice
                        .VoiceAssistantSettings.maskedApiKey(this).isBlank()
                        ? "填写 API Key"
                        : io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                                .maskedApiKey(this));
            }
        }
        if (voiceChatModelInput != null) voiceChatModelInput.setText(voice.chatModel());
        if (voiceSystemPromptInput != null) {
            voiceSystemPromptInput.setText(voice.systemPrompt());
        }
        if (voiceAsrUrlInput != null) voiceAsrUrlInput.setText(voice.asrUrl());
        if (voiceAsrApiKeyInput != null) {
            voiceAsrApiKeyInput.setText("");
            voiceAsrApiKeyInput.setHint(io.github.zhushao233.mibandoplusbridge.fly.voice
                    .VoiceAssistantSettings.maskedAsrApiKey(this).isBlank()
                    ? "填写转写 API Key"
                    : io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                            .maskedAsrApiKey(this));
        }
        if (voiceTranscriptionModelInput != null) {
            voiceTranscriptionModelInput.setText(voice.transcriptionModel());
            voiceTranscriptionModelInput.setHint("留空则使用服务商默认模型");
        }
    }

    private void applyVoiceAssistantPreset(
            io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset preset) {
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
        if (voicePreset == io.github.zhushao233.mibandoplusbridge.fly.voice
                .VoiceAssistantPreset.OTHER) {
            summary = "手动填写对话接口与模型";
        } else if (voicePreset.supportsTranscription()) {
            summary = voicePreset.displayName() + " · 同时提供转写预设";
        } else {
            summary = voicePreset.displayName() + " · 转写沿用下方配置";
        }
        voiceProviderRow.setSummary(summary);
    }

    private static String[] voiceProviderIds() {
        var presets = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset.values();
        String[] values = new String[presets.length];
        for (int index = 0; index < presets.length; index++) {
            values[index] = presets[index].id();
        }
        return values;
    }

    private static String[] voiceProviderLabels() {
        var presets = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantPreset.values();
        String[] labels = new String[presets.length];
        for (int index = 0; index < presets.length; index++) {
            labels[index] = presets[index].displayName();
        }
        return labels;
    }

    private void saveVoiceAssistantSettings() {
        String baseUrl = textOf(voiceBaseUrlInput);
        if (!io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                .validHttpsUrl(baseUrl.trim())) {
            Toast.makeText(this, "对话接口地址必须是有效的 HTTPS URL", Toast.LENGTH_LONG).show();
            return;
        }
        String asrUrl = textOf(voiceAsrUrlInput);
        if (!io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                .validHttpsUrl(asrUrl.trim())) {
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
            boolean saved = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                    .save(this, presetId, enabled, baseUrl, transcriptionModel, chatModel,
                            systemPrompt, apiKey, captureRaw, asrUrl, asrApiKey);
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
                refreshTools();
                Toast.makeText(this, "语音助手设置已保存", Toast.LENGTH_SHORT).show();
            });
        });
    }

    private static String textOf(AppCompatEditText input) {
        return input == null || input.getText() == null ? "" : input.getText().toString();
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
        refreshSettingsRows();
        BandLiveService.sleepProtectionChanged(this);
        Toast.makeText(this, Copy.SLEEP_PROTECTION_SAVED, Toast.LENGTH_SHORT).show();
    }

    private void showSleepProtectionHint(String message, boolean attention) {
        if (sleepProtectionInputHint == null) return;
        sleepProtectionInputHint.setText(message);
        sleepProtectionPage.setTone(sleepProtectionInputHint,
                attention ? Tone.ATTENTION : Tone.ACTIVE);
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

        addWithMargins(aboutPage.body, header, 16, 16, 16, 8);

        LinearLayout versionCard = aboutPage.card();
        MiuixBasicView updateRow = aboutPage.navRow(versionCard, Copy.ABOUT_VERSION_TITLE, () -> { });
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
        BridgeScreen.ToggleRow autoUpdate = aboutPage.switchRow(
                versionCard, Copy.ABOUT_AUTO_UPDATE, Copy.ABOUT_AUTO_UPDATE_SUMMARY);
        autoUpdate.setChecked(UpdatePreferences.autoCheckEnabled(this));
        autoUpdate.setOnStateChangeListener(checked -> {
            if (!UpdatePreferences.setAutoCheckEnabled(this, checked)) {
                Toast.makeText(this, Copy.ABOUT_UPDATE_SAVE_INTERRUPTED, Toast.LENGTH_SHORT).show();
                return false;
            }
            return true;
        });

        aboutPage.heading(Copy.ABOUT_COMMUNITY);
        LinearLayout community = aboutPage.card();
        MiuixBasicView telegram = aboutPage.navRow(community, Copy.TELEGRAM_CHANNEL,
                this::openTelegramChannel);
        telegram.setSummary(Copy.TELEGRAM_CHANNEL_SUMMARY);

        aboutPage.heading(Copy.ABOUT_SUPPORT);
        LinearLayout support = aboutPage.card();
        MiuixBasicView donation = aboutPage.navRow(support, Copy.ABOUT_DONATION,
                () -> showSecondaryPage(donationPage, Copy.ABOUT_DONATION_PAGE, null));
        donation.setSummary(Copy.ABOUT_DONATION_SUMMARY);
        donation.setIcon(rowIcon(R.drawable.ic_donation));
    }

    private void buildDonationPage() {
        LinearLayout entryCard = donationPage.card();
        MiuixBasicView afdian = donationPage.navRow(
                entryCard, Copy.ABOUT_DONATION_AFDIAN, this::openAfdianDonation);
        afdian.setIcon(rowIcon(R.drawable.ic_afdian));

        LinearLayout card = donationPage.card();
        ImageView qr = new ImageView(this);
        qr.setImageResource(R.drawable.donation_qr);
        qr.setScaleType(ImageView.ScaleType.FIT_CENTER);
        qr.setAdjustViewBounds(true);
        qr.setContentDescription(Copy.ABOUT_DONATION_PAGE);
        qr.setBackground(BridgeScreen.roundedRect(color(R.color.surface_variant), dp(16), 0, 0));
        qr.setClipToOutline(true);
        addWithMargins(card, qr, 16, 16, 16, 8);
        donationPage.caption(card, getString(R.string.donation_notice));
    }

    private void checkForUpdatesAutomatically() {
        if (betaExpiryShown || autoUpdateCheckPending || autoUpdatePromptShowing
                || worker.isShutdown() || !UpdatePreferences.autoCheckEnabled(this)) return;
        autoUpdateCheckPending = true;
        worker.execute(() -> {
            UpdateChecker.Result latest = null;
            try {
                latest = UpdateChecker.check(
                        BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME,
                        UpdatePreferences.githubToken(this));
            } catch (Exception ignored) { }
            UpdateChecker.Result found = latest;
            main.post(() -> {
                autoUpdateCheckPending = false;
                if (isFinishing() || isDestroyed() || found == null || !found.newer()
                        || autoUpdatePromptShowing || !UpdatePreferences.autoCheckEnabled(this)) {
                    return;
                }
                showUpdateAvailableDialog(found);
            });
        });
    }

    private void showUpdateAvailableDialog(UpdateChecker.Result latest) {
        String message = "新版本 " + latest.versionName() + "（" + latest.versionCode() + "）\n"
                + "当前版本 " + BuildConfig.VERSION_NAME + "（" + BuildConfig.VERSION_CODE + "）";
        if (!latest.notes().isBlank()) message += "\n\n" + latest.notes();
        autoUpdatePromptShowing = true;
        CouiConfirmDialog.show(
                this,
                Copy.ABOUT_UPDATE_FOUND,
                message,
                Copy.ABOUT_UPDATE_LATER,
                Copy.ABOUT_UPDATE_VIEW,
                color(R.color.accent),
                UiStyle.contourGlow(this),
                () -> autoUpdatePromptShowing = false,
                () -> {
                    autoUpdatePromptShowing = false;
                    openUpdatePage(latest.htmlUrl());
                });
    }

    private void openUpdatePage(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (RuntimeException ignored) { }
    }

    private void checkUpdate(MiuixBasicView row) {
        if (isDestroyed() || worker.isShutdown() || !row.isEnabled()) return;
        row.setEnabled(false);
        TextView tip = row.getTipView();
        tip.setText(Copy.ABOUT_CHECKING);
        worker.execute(() -> {
            String message;
            String url = null;
            try {
                UpdateChecker.Result latest = UpdateChecker.check(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME);
                if (latest.newer()) {
                    message = "有新版本 " + latest.versionName() + "（" + latest.versionCode() + "）。当前 "
                            + BuildConfig.VERSION_NAME + "。";
                    if (!latest.notes().isBlank()) message += "\n" + latest.notes();
                    url = latest.htmlUrl();
                } else {
                    message = "已是最新：" + BuildConfig.VERSION_NAME + "（" + BuildConfig.VERSION_CODE + "）。";
                }
            } catch (Exception failure) {
                message = "检查更新中断：" + failure.getClass().getSimpleName() + "。联网后再点一次。";
            }
            String open = url;
            String text = message;
            main.post(() -> {
                if (isDestroyed()) return;
                row.setEnabled(true);
                tip.setText(Copy.ABOUT_CHECK_UPDATE);
                Toast.makeText(this, text, Toast.LENGTH_LONG).show();
                if (open != null) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(open)));
                    } catch (RuntimeException ignored) { }
                }
            });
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

    private void openGuide() {
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(Copy.GUIDE_URL));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException missing) {
            Toast.makeText(this, Copy.GUIDE_FALLBACK, Toast.LENGTH_SHORT).show();
        }
    }

    // ---- lifecycle ----

    @Override protected void onResume() {
        super.onResume();
        refreshResumed();
    }

    private void refreshResumed() {
        if (betaExpiryShown) return;
        if (BetaExpiryUi.block(this)) {
            betaExpiryShown = true;
            return;
        }
        String font = UiStyle.font(this);
        if (!font.equals(appliedFont)) {
            appliedFont = font;
            recreate();
            return;
        }
        if (BandLiveService.pausedForExternalApp(this)) {
            BandLiveService.resumeAfterExternalApp(this);
        }
        if (screen != null) {
            screen.setContourGlowEnabled(UiStyle.contourGlow(this));
            screen.setSyncActionVisible(UiStyle.syncActionVisible(this));
        }
        BandLiveService.refreshGpsRelayForeground(this);
        refreshNotices();
        refreshTools();
        if (HealthConnectPolicy.migrateIfNeeded(this)) {
            Toast.makeText(this, Copy.HEALTH_CONNECT_OFFICIAL_TAKEOVER, Toast.LENGTH_LONG).show();
        }
        HealthConnectSync.requestIfDue(this, result -> refreshHealthConnectRows());
        refreshHealthConnectRows();
        WatchEcgSync.requestIfDue(this, result -> refreshMiEcgRows());
        refreshMiEcgRows();
        refreshPermissionRows();
        refreshSettingsRows();
        promptHostVersions();
        if (!rootGranted) requestRoot();
        else continueInit();
    }

    private void continueInit() {
        refreshOwnership();
        refreshDevice();
        refreshBonded();
        refreshBindingStatus();
        if (hostSupported) refresh();
        else worker.execute(() -> {
            boolean supported = HostIdentity.installed(this, HostIdentity.MI_PACKAGE);
            main.post(() -> {
                if (isDestroyed()) return;
                hostSupported = supported;
                if (openWindow != null) openWindow.setEnabled(supported && rootGranted);
                refreshDebugStatus();
                refreshBindingStatus();
                if (supported) refresh();
            });
        });
        ensureCallPermissions();
    }

    @Override protected void onDestroy() {
        dismissAddDeviceLoading();
        dismissDevicePicker();
        dismissDeviceSwitcher();
        dismissAddToHealthLoading();
        finishManualSyncFeedback();
        if (syncReceiverRegistered) {
            unregisterReceiver(manualSyncReceiver);
            syncReceiverRegistered = false;
        }
        getContentResolver().unregisterContentObserver(observer);
        getContentResolver().unregisterContentObserver(deviceObserver);
        main.removeCallbacks(expireRefresh);
        worker.shutdown();
        super.onDestroy();
    }

    // ---- notices ----

    private void refreshNotices() {
        if (nearbyNotice == null) return;
        LocalPrefs notices = LocalPrefs.open(this, NOTICE_PREFS);
        boolean upstreamInstalled = HostIdentity.installed(this, UPSTREAM_PACKAGE);
        if (!upstreamInstalled && notices.has(UPSTREAM_DISMISSED)) {
            notices.edit().remove(UPSTREAM_DISMISSED).apply();
        }
        setShown(upstreamNotice,
                upstreamInstalled && !notices.getBoolean(UPSTREAM_DISMISSED, false));
        setShown(nearbyNotice, !hasBluetoothPermission());
        setShown(notifyNotice, !getSystemService(NotificationManager.class).areNotificationsEnabled());
        LocalPrefs prefs = LocalPrefs.open(this, BandNotificationListener.SETTINGS);
        boolean healthAccess = prefs.getBoolean("healthSecure", false)
                && !prefs.getBoolean("healthApproved", true)
                && prefs.getBoolean("healthGrantFailed", false);
        setShown(healthAccessNotice, healthAccess);
    }

    private void openAppNotificationSettings() {
        Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        try {
            startActivity(intent);
        } catch (RuntimeException fallback) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private void openHealthListenerSettings() {
        Intent detail = new Intent("android.settings.NOTIFICATION_LISTENER_DETAIL_SETTINGS");
        detail.putExtra("android.provider.extra.NOTIFICATION_LISTENER_COMPONENT_NAME",
                "com.heytap.health/com.heytap.health.watch.commonnotification.HeytapNotificationListenerService");
        try {
            startActivity(detail);
        } catch (RuntimeException failure) {
            try {
                startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
            } catch (RuntimeException ignored) {
                showStatus("在系统设置 → 通知 → 通知使用权中找到 OPPO 健康。");
            }
        }
    }

    private void openBluetoothSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        } catch (RuntimeException unavailable) {
            showSetupGuide();
        }
    }

    // ---- help ----

    private void showSetupGuide() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(Copy.SETTINGS_GUIDE)
                .setMessage(Copy.GUIDE)
                .setPositiveButton("好的", null)
                .show();
    }

    private void replayOnboarding() {
        Intent intent = new Intent(this, OnboardingActivity.class);
        intent.putExtra(OnboardingActivity.EXTRA_REPLAY, true);
        startActivity(intent);
    }

    private void shareDebugLog() {
        boolean rawCapture = io.github.zhushao233.mibandoplusbridge.fly.voice.VoiceAssistantSettings
                .load(this).captureRaw();
        io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.SampleSummary samples =
                io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog.voiceSampleSummary(this);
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
        return String.format(java.util.Locale.ROOT, "%.1f KB", bytes / 1024.0);
    }

    private void exportDebugLog(boolean includeVoiceSamples) {
        worker.execute(() -> {
            try {
                java.io.File file = io.github.zhushao233.mibandoplusbridge.fly.data.SessionLog
                        .export(this, includeVoiceSamples);
                Uri uri = androidx.core.content.FileProvider.getUriForFile(this,
                        "io.github.zhushao233.mibandoplusbridge.fly.debuglog", file);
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

    private void promptHostVersions() {
        if (isDestroyed() || versionPromptShown) return;
        ArrayList<HostVersionNotice.Installed> installed = new ArrayList<>();
        for (HostVersionNotice.Expectation expect : HostVersionNotice.EXPECTATIONS) {
            try {
                var info = getPackageManager().getPackageInfo(expect.packageName(), 0);
                installed.add(new HostVersionNotice.Installed(expect.packageName(), info.versionName,
                        info.getLongVersionCode(), true));
            } catch (PackageManager.NameNotFoundException missing) {
                installed.add(new HostVersionNotice.Installed(expect.packageName(), "", 0, false));
            }
        }
        String finger = HostVersionNotice.fingerprint(installed);
        if (finger.isEmpty()) return;
        SharedPreferences prefs = getSharedPreferences("host-version-notice", MODE_PRIVATE);
        if (finger.equals(prefs.getString("dismissed", ""))) return;
        versionPromptShown = true;
        Runnable dismissNotice = () -> prefs.edit().putString("dismissed", finger).apply();
        CouiConfirmDialog.show(this,
                "建议使用实测版本",
                HostVersionNotice.message(installed),
                null,
                "好的",
                color(R.color.accent),
                UiStyle.contourGlow(this),
                dismissNotice,
                dismissNotice);
    }

    // ---- root ----

    private void requestRoot() {
        if (worker.isShutdown() || probingRoot || changingOwnership) return;
        probingRoot = true;
        showStatus("正在检查 Root 授权…");
        worker.execute(() -> {
            boolean granted = new OwnershipController(this).probeRoot();
            main.post(() -> {
                if (isDestroyed()) return;
                probingRoot = false;
                rootGranted = granted;
                if (granted) hideStatus();
                else showStatus(Copy.setupHint(SetupProgress.Step.ROOT));
                updateControls();
                refreshDevice();
                if (granted) continueInit();
            });
        });
    }

    private void openKernelSu() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("me.weishu.kernelsu");
        if (launch == null) {
            showStatus("安装 Root 管理器后，为本应用打开超级用户。");
            return;
        }
        startActivity(launch);
    }

    // ---- ownership ----

    private void refreshOwnership() {
        if (worker.isShutdown() || changingOwnership || !rootGranted) return;
        worker.execute(() -> {
            if (!isUnlocked()) return;
            OwnershipController owner = new OwnershipController(this);
            BandStateRepository repository = new BandStateRepository(this);
            String message = "";
            try {
                boolean registered = repository.isRegistered();
                boolean ready = owner.nativeReady();
                if (!registered) {
                    BandLiveService.stop(this);
                    if (!SppDiagnosticClient.stopAllAndWait()) {
                        throw new OwnershipController.Failure("DIAGNOSTIC_SOCKET_STILL_ACTIVE");
                    }
                    repository.disconnected();
                }
                if (registered && ready && hasBluetoothPermission()) {
                    BandLiveService.start(this);
                }
                if (!registered && needsOfficialRestore()) {
                    message = "小米运动健康仍在暂停。可以添加设备，或在「绑定与设备信息」中恢复。";
                } else if (registered && !"NATIVE".equals(owner.mode())) {
                    message = "当前由小米运动健康管理，点「同步剩余项目」重新接管。";
                }
            } catch (Exception failure) {
                message = repository.isRegistered()
                        ? "设备登记已保留。点「同步剩余项目」再连接一次，或恢复官方管理。"
                        : Copy.RESTORE_MI_HEALTH_RETRY;
            }
            String idle = message;
            main.post(() -> {
                if (isDestroyed()) return;
                if (idle.isEmpty()) hideStatus();
                else showStatus(idle);
                updateControls();
            });
        });
    }

    private void changeOwnership(Change change) {
        changeOwnership(change, false, false);
    }

    private void changeOwnership(Change change, boolean manualSync) {
        changeOwnership(change, manualSync, false);
    }

    private void changeOwnership(Change change, boolean manualSync, boolean queuedSyncNotice) {
        if (worker.isShutdown() || changingOwnership) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked()) {
            showStatus("解锁手机后再管理设备。");
            return;
        }
        String requestId = manualSync ? beginManualSyncFeedback() : "";
        changingOwnership = true;
        updateControls();
        showStatus(manualSync ? "正在连接并同步…" : "正在处理，请稍候…");
        if (change == Change.ADD) showAddToHealthLoading();
        worker.execute(() -> {
            OwnershipController owner = new OwnershipController(this);
            BandStateRepository repository = new BandStateRepository(this);
            String message;
            boolean registrationSaved = false;
            boolean removalSaved = false;
            boolean officialRestored = false;
            boolean[] syncAccepted = {false};
            try {
                if (change == Change.ADD || change == Change.RECONNECT) {
                    if (!isUnlocked()) throw new IllegalStateException("USER_LOCKED");
                    if (!owner.probeRoot()) throw new OwnershipController.Failure("ROOT_REQUIRED");
                    if (!hasBluetoothPermission()) throw new IllegalStateException("NEARBY_PERMISSION_REQUIRED");
                    if (change == Change.ADD) {
                        repository.registerDevice();
                        registrationSaved = true;
                    }
                    if (!repository.isRegistered()) throw new IllegalStateException("DEVICE_NOT_REGISTERED");
                    if (!owner.nativeReady()) owner.takeOver();
                    if (!repository.isRegistered() || !owner.nativeReady()) {
                        throw new IllegalStateException("NATIVE_OWNERSHIP_REQUIRED");
                    }
                    BandLiveService.start(this);
                    String accepted = manualSync
                            ? BandLiveService.requestManualSync(this, requestId)
                            : BandLiveService.requestSync(this);
                    if (!"ACCEPTED".equals(accepted)) throw new IllegalStateException(accepted);
                    syncAccepted[0] = true;
                    message = manualSync ? "正在连接并同步。" : "设备已登记，正在连接。";
                } else {
                    if (change == Change.REMOVE) {
                        repository.unregisterDevice();
                        removalSaved = true;
                        main.post(this::refreshDevice);
                    }
                    BandLiveService.stop(this);
                    if (!SppDiagnosticClient.stopAllAndWait()) {
                        throw new OwnershipController.Failure("DIAGNOSTIC_SOCKET_STILL_ACTIVE");
                    }
                    repository.disconnected();
                    owner.restoreOfficial();
                    officialRestored = change == Change.RESTORE;
                    message = change == Change.REMOVE
                            ? "已移除，小米运动健康已恢复。绑定和健康历史都已保留。"
                            : "小米运动健康已恢复。绑定和健康历史都已保留。";
                }
            } catch (Exception failure) {
                String hint = Copy.ownershipFailure(failureCode(failure));
                if (removalSaved || (change == Change.RESTORE && !repository.isRegistered())) {
                    message = "已移除，小米运动健康待恢复。" + hint;
                } else if (change == Change.REMOVE) {
                    message = "设备仍在登记中，再点一次「从健康移除」。";
                } else if (registrationSaved || (change == Change.RECONNECT && repository.isRegistered())) {
                    message = "设备登记已保留，连接稍后继续。" + hint;
                } else {
                    message = hint;
                }
            }
            String visible = queuedSyncNotice && syncAccepted[0]
                    ? "当前同步已排队，睡眠保护解除后继续。" : message;
            boolean followProfile = openProfileAfterRestore(change, officialRestored);
            main.post(() -> {
                if (change == Change.ADD) dismissAddToHealthLoading();
                if (isDestroyed()) return;
                changingOwnership = false;
                if (manualSync && !syncAccepted[0]) finishManualSyncFeedback();
                showStatus(visible);
                updateControls();
                refreshDevice();
                refreshBindingStatus();
                if (change == Change.ADD && repository.isRegistered() && secondaryPage) {
                    showPrimaryTab(R.id.tab_device, true, PageTransition.BACK);
                }
                if (profileAfterRestore && followProfile) {
                    profileAfterRestore = false;
                    startProfileWindow();
                }
            });
        });
    }

    private void showAddToHealthLoading() {
        if (isFinishing() || isDestroyed()) return;
        addToHealthDialog = CouiLoadingDialog.show(
                this, "正在添加到健康…", UiStyle.contourGlow(this));
        if (backCallback != null) backCallback.setEnabled(true);
    }

    private void dismissAddToHealthLoading() {
        CouiLoadingDialog dialog = addToHealthDialog;
        addToHealthDialog = null;
        if (dialog != null) dialog.dismiss();
        if (backCallback != null) backCallback.setEnabled(secondaryPage);
    }

    private static String failureCode(Exception failure) {
        return failure instanceof OwnershipController.Failure
                ? ((OwnershipController.Failure) failure).code : failure.getMessage();
    }

    private void requestNative(Change change) {
        if (changingOwnership) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked()) {
            showStatus("解锁手机后再管理设备。");
            return;
        }
        if (!hasBluetoothPermission()) {
            pendingPermission = change;
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, BLUETOOTH_PERMISSION);
            return;
        }
        if (change == Change.RECONNECT) {
            confirmManualSync();
            return;
        }
        CouiConfirmDialog.show(this,
                "添加到健康并接管？",
                "小米运动健康会暂停，由桥接接管手环。开始前请结束表盘安装、OTA 升级和 NFC 操作。"
                        + "绑定和健康历史都会保留。",
                Copy.ACTION_CANCEL,
                "添加并接管",
                color(R.color.accent),
                UiStyle.contourGlow(this),
                null,
                () -> changeOwnership(change));
    }

    private void confirmManualSync() {
        java.time.LocalTime now = java.time.LocalTime.now();
        int minuteOfDay = now.getHour() * 60 + now.getMinute();
        if (!BandLiveService.isSleepProtectionWindow(this, minuteOfDay)) {
            changeOwnership(Change.RECONNECT, true);
            return;
        }
        CouiConfirmDialog.show(this,
                "立即同步健康记录？",
                "当前处于自定义睡眠保护时段。立即同步可能结束手环当前的睡眠文件，"
                        + "导致睡眠图出现短暂清醒。是否仍要同步？",
                "等待自动同步",
                "仍然同步",
                color(R.color.accent),
                UiStyle.contourGlow(this),
                null,
                () -> changeOwnership(Change.RECONNECT, true));
    }

    private String beginManualSyncFeedback() {
        manualSyncAwaitingCompletion = true;
        manualSyncRequestId = UUID.randomUUID().toString();
        if (screen != null) screen.setSyncActionSpinning(true);
        main.removeCallbacks(manualSyncConnectTimeout);
        main.postDelayed(manualSyncConnectTimeout, 120_000L);
        return manualSyncRequestId;
    }

    private void finishManualSyncFeedback() {
        manualSyncAwaitingCompletion = false;
        manualSyncRequestId = "";
        main.removeCallbacks(manualSyncConnectTimeout);
        if (screen != null) screen.setSyncActionSpinning(false);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == HEALTH_CONNECT_PERMISSIONS) {
            boolean pending = pendingHealthConnectEnable;
            pendingHealthConnectEnable = false;
            if (pending && HealthConnectSync.permissionsGranted(this)) {
                enableHealthConnect();
            } else {
                HealthConnectSync.setEnabled(this, false);
                refreshHealthConnectRows();
                if (pending) showStatus(Copy.HEALTH_CONNECT_PERMISSION_HINT);
            }
            return;
        }
        if (requestCode == LOCATION_PERMISSION) {
            boolean pending = pendingGpsRelayEnable;
            pendingGpsRelayEnable = false;
            boolean granted = hasPreciseLocation();
            if (gpsRelayRow != null) gpsRelayRow.setChecked(granted && pending);
            if (granted && pending) {
                BandLiveService.ensureProcess(this);
                BandLiveService.setGpsRelayEnabled(this, true);
                showStatus("GPS 中继已开启，手表运动会使用手机定位。");
            } else if (pending) {
                BandLiveService.setGpsRelayEnabled(this, false);
                showStatus("选择精确位置后才能发送定位。");
            }
            return;
        }
        if (requestCode == CALL_PERMISSIONS) {
            BandLiveService.refreshNotificationSettings(this);
            return;
        }
        if (requestCode != BLUETOOTH_PERMISSION) return;
        Change requested = pendingPermission;
        pendingPermission = null;
        refreshNotices();
        refreshPermissionRows();
        refreshDevice();
        refreshBonded();
        if (hasBluetoothPermission()) {
            if (requested != null) requestNative(requested);
            else refreshOwnership();
        } else {
            showStatus("授权附近设备后即可添加和连接，已有登记保持原样。");
        }
    }

    private void ensureCallPermissions() {
        if (callPermissionsAsked || !isUnlocked() || !new BandStateRepository(this).isRegistered()) return;
        boolean phone = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        boolean hangup = checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED;
        if (phone && hangup) return;
        callPermissionsAsked = true;
        if (!phone && !hangup) {
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE,
                    Manifest.permission.ANSWER_PHONE_CALLS}, CALL_PERMISSIONS);
        } else if (!phone) {
            requestPermissions(new String[]{Manifest.permission.READ_PHONE_STATE}, CALL_PERMISSIONS);
        } else {
            requestPermissions(new String[]{Manifest.permission.ANSWER_PHONE_CALLS}, CALL_PERMISSIONS);
        }
    }

    private boolean isUnlocked() {
        return getSystemService(UserManager.class).isUserUnlocked()
                && !getSystemService(KeyguardManager.class).isDeviceLocked();
    }

    private boolean hasBluetoothPermission() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasPreciseLocation() {
        return checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean needsOfficialRestore() {
        var ownership = LocalPrefs.open(this, "ownership");
        return ownership.getBoolean("ownsDisable", false) || ownership.getBoolean("transitionPending", false);
    }

    // ---- controls ----

    private void updateControls() {
        boolean registered = new BandStateRepository(this).isRegistered();
        SetupProgress progress = readProgress();
        for (View view : boundViews) view.setVisibility(registered ? View.VISIBLE : View.GONE);
        for (View view : unboundViews) view.setVisibility(registered ? View.GONE : View.VISIBLE);
        if (setupPrimary != null) {
            setupPrimary.setText(progress.primaryLabel());
            setupPrimary.setEnabled(!changingOwnership && !probingRoot);
            bindChecklist(progress);
        }
        if (openKsu != null) {
            openKsu.setVisibility(rootGranted ? View.GONE : View.VISIBLE);
            openKsu.setEnabled(!probingRoot);
        }
        if (syncButton != null) syncButton.setEnabled(!changingOwnership && !probingRoot);
        if (deviceDetailRow != null) {
            deviceDetailRow.setVisibility(registered ? View.VISIBLE : View.GONE);
        }
        if (bindingRemove != null) {
            bindingRemove.setVisibility(registered ? View.VISIBLE : View.GONE);
            bindingRemove.setEnabled(!changingOwnership);
        }
        if (bindingRestore != null) bindingRestore.setEnabled(!changingOwnership && rootGranted);
        if (openWindow != null) {
            openWindow.setEnabled(!changingOwnership && rootGranted && hostSupported);
        }
    }

    private SetupProgress readProgress() {
        boolean registered = new BandStateRepository(this).isRegistered();
        boolean hasBinding = false;
        String model = "";
        try {
            JSONObject binding = new BindingStore(this).read();
            hasBinding = binding != null;
            if (binding != null) model = binding.optString("model", "");
        } catch (Exception ignored) { }
        boolean hasProfile = hasBinding && TransportObservation.supportsLive(
                TransportObservation.liveProfile(this, model), model);
        boolean nativeOwned = false;
        try {
            nativeOwned = new OwnershipController(this).nativeReady();
        } catch (RuntimeException ignored) { }
        boolean accountConfirmed = false;
        try (HealthRecordStore store = new HealthRecordStore(this)) {
            accountConfirmed = store.confirmedAccountHash() != null;
        } catch (Exception ignored) { }
        return new SetupProgress(rootGranted, hasBinding, hasProfile, registered, nativeOwned, accountConfirmed);
    }

    // ---- credential provider ----

    private void action(String method, Bundle arguments, TextView target) {
        if (isDestroyed() || worker.isShutdown()) return;
        worker.execute(() -> {
            try {
                Bundle response = getContentResolver().call(CredentialProvider.URI, method, null, arguments);
                main.post(() -> {
                    if (isDestroyed()) return;
                    show(response, target);
                    if ("openWindow".equals(method) || "openDiagnostics".equals(method)
                            || "openCapture".equals(method)) {
                        main.removeCallbacks(expireRefresh);
                        main.postDelayed(expireRefresh, 120_100);
                    }
                });
            } catch (RuntimeException rejected) {
                main.post(() -> {
                    if (!isDestroyed() && target != null) {
                        target.setText("解锁手机、核对所选设备后再点一次。");
                        if (screen != null) screen.notifyContentChanged();
                    }
                });
            }
        });
    }

    private void refresh() { action("status", null, bindingStatus); }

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
            showStatus(text);
            if (launchHostAfterOpen) {
                launchHostAfterOpen = false;
                if (hostSupported) launchMiHealth(target);
            }
        }
    }

    private void launchMiHealth(TextView target) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(HostIdentity.MI_PACKAGE);
        if (launch == null) {
            String text = "在桌面打开小米运动健康，确认它已安装并启用。";
            if (target != null) target.setText(text);
            showStatus(text);
            return;
        }
        startActivity(launch);
    }

    // ---- bonded devices ----

    private void refreshBonded() {
        if (bonded == null) return;
        bonded.removeAllViews();
        if (!hasBluetoothPermission()) {
            bindingPage.caption(bonded, "授权附近设备后，这里会列出已配对设备。");
            return;
        }
        BluetoothAdapter adapter = getSystemService(BluetoothManager.class).getAdapter();
        if (adapter == null) {
            bindingPage.caption(bonded, "这台手机需要蓝牙才能连接手环。");
            return;
        }
        java.util.Set<BluetoothDevice> devices;
        try {
            devices = adapter.getBondedDevices();
        } catch (SecurityException denied) {
            bindingPage.caption(bonded, "授权附近设备后，这里会列出已配对设备。");
            return;
        }
        if (devices == null || devices.isEmpty()) {
            bindingPage.caption(bonded, "在系统蓝牙设置中配对手环后，它会出现在这里。");
            return;
        }
        bindingPage.caption(bonded, "选择已配对设备");
        String boundAddress = "";
        String boundModel = "";
        try {
            JSONObject binding = new BindingStore(this).read();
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
            BridgeScreen.ActionRow choice = bindingPage.outlined(bonded,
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
        listed.sort(Comparator.comparing((BluetoothDevice device) -> !BandCatalog.looksLikeBand(device.getName()))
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

    // ---- database import ----

    private void startBindingImport() {
        if (changingOwnership) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked()) {
            showStatus("解锁手机后再导入绑定。");
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("导入绑定？")
                .setMessage("用 root 读取小米运动健康本地数据库中的手环密钥。全程在本机完成，密钥保存在本应用的私有目录里。")
                .setNegativeButton("取消", null)
                .setPositiveButton("读取", (dialog, which) -> importFromDatabase(selectedAddress))
                .show();
    }

    private void startBindingImport(TextView target) {
        startBindingImport();
    }

    private void importFromDatabase(String address) {
        if (worker.isShutdown()) return;
        databaseImportNote = "";
        showStatus("正在读取本地数据库…");
        worker.execute(() -> {
            Bundle selected = new Bundle();
            if (address != null && !address.isBlank()) selected.putString("address", address);
            Bundle response;
            try {
                response = getContentResolver().call(CredentialProvider.URI, "importFromDatabase", null, selected);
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
                databaseImportNote = bindingStatus.getText().toString();
                showStatus(databaseImportNote);
                updateControls();
                refreshDevice();
            });
        });
    }

    private void chooseDatabaseBand(String[] choices) {
        if (choices == null || choices.length == 0) {
            bindingStatus.setText(Copy.importResult("NO_BAND_KEY", "", "", ""));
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

    private void addDeviceFromDatabase() {
        if (changingOwnership || worker.isShutdown() || addDeviceLoading != null) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked()) {
            showStatus("解锁手机后再添加设备。");
            return;
        }
        addDeviceLoading = CouiLoadingDialog.show(
                this, "正在寻找新设备…", UiStyle.contourGlow(this));
        worker.execute(() -> {
            List<String[]> fresh = new ArrayList<>();
            try {
                Bundle response = getContentResolver().call(
                        CredentialProvider.URI, "listFromDatabase", null, null);
                String status = response == null ? "" : response.getString("status", "");
                if ("DATABASE_BANDS".equals(status)) {
                    String active = "";
                    JSONObject binding = new BindingStore(this).read();
                    if (binding != null) active = binding.optString("address", "");
                    String[] choices = response.getStringArray("choices");
                    if (choices != null) {
                        for (String choice : choices) {
                            String[] parts = choice.split("\t", 3);
                            String address = parts.length > 0
                                    ? parts[0].trim().toUpperCase(Locale.ROOT) : "";
                            if (address.isEmpty() || address.equalsIgnoreCase(active)) continue;
                            String model = parts.length > 1 ? parts[1] : "";
                            String name = parts.length > 2 ? parts[2] : "";
                            fresh.add(new String[]{address, model, name});
                        }
                    }
                }
            } catch (Exception ignored) { }
            if (fresh.isEmpty()) {
                main.post(() -> {
                    if (isDestroyed()) return;
                    dismissAddDeviceLoading();
                    showManualImportPrompt();
                });
            } else if (fresh.size() == 1) {
                String address = fresh.get(0)[0];
                main.post(() -> {
                    if (isDestroyed()) return;
                    dismissAddDeviceLoading();
                    dismissDeviceSwitcher();
                    switchDevice(address);
                });
            } else {
                String[][] choices = fresh.toArray(new String[0][]);
                main.post(() -> {
                    if (isDestroyed()) return;
                    dismissAddDeviceLoading();
                    dismissDeviceSwitcher();
                    showNewDevicePicker(choices);
                });
            }
        });
    }

    private void dismissAddDeviceLoading() {
        CouiLoadingDialog dialog = addDeviceLoading;
        addDeviceLoading = null;
        if (dialog != null) dialog.dismiss();
    }

    private void showNewDevicePicker(String[][] choices) {
        String[] labels = new String[choices.length];
        String[] addresses = new String[choices.length];
        String[] macs = new String[choices.length];
        for (int index = 0; index < choices.length; index++) {
            addresses[index] = choices[index][0];
            macs[index] = choices[index][0];
            labels[index] = BandCatalog.displayName(choices[index][1], choices[index][2]);
        }
        devicePicker = CouiDeviceSwitcherDialog.show(
                this,
                "选择要添加的手环",
                "选择后会导入该手环的绑定并切换过去。",
                "取消",
                false,
                labels,
                macs,
                -1,
                color(R.color.surface_container_low),
                color(R.color.on_surface),
                color(R.color.on_surface_variant),
                color(R.color.outline),
                color(R.color.outline_variant),
                color(R.color.accent),
                color(R.color.accent_soft),
                index -> {
                    dismissDevicePicker();
                    switchDevice(addresses[index]);
                },
                this::dismissDevicePicker,
                () -> devicePicker = null);
    }

    private void dismissDevicePicker() {
        CouiDeviceSwitcherDialog dialog = devicePicker;
        devicePicker = null;
        if (dialog != null) dialog.dismiss();
    }

    private void showManualImportPrompt() {
        CouiConfirmDialog.show(
                this,
                "没寻找到新设备",
                "是否手动导入？",
                "取消",
                "手动导入",
                color(R.color.accent),
                UiStyle.contourGlow(this),
                null,
                () -> {
                    dismissDeviceSwitcher();
                    startActivity(SecondaryActivity.intent(this, SecondaryActivity.PAGE_BINDING));
                });
    }

    // ---- connection profile capture ----

    private void startProfileCapture() {
        if (changingOwnership) return;
        if (!rootGranted) {
            requestRoot();
            return;
        }
        if (!isUnlocked()) {
            showStatus("解锁手机后再采集连接参数。");
            return;
        }
        if (!hostSupported) {
            showStatus("安装小米运动健康并配对手环后，即可采集连接参数。");
            return;
        }
        if (needsOfficialRestore()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("先恢复官方管理")
                    .setMessage("采集连接参数时要用到小米运动健康。先恢复官方管理，随后会打开采集窗口。")
                    .setNegativeButton("取消", null)
                    .setPositiveButton("恢复", (dialog, which) -> {
                        profileAfterRestore = true;
                        changeOwnership(Change.RESTORE);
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

    private LinearLayout.LayoutParams textParams(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.leftMargin = dp(left);
        params.topMargin = dp(top);
        params.rightMargin = dp(right);
        params.bottomMargin = dp(bottom);
        return params;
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

    private static void setOptional(TextView view, String value) {
        boolean show = value != null && !value.isBlank();
        view.setVisibility(show ? View.VISIBLE : View.GONE);
        view.setText(show ? value : "");
    }

    private static String safeIdentity(String value, String fallback) {
        String clean = value == null ? "" : value.replaceAll("[\\p{Cntrl}\\p{Cf}]", "").trim();
        return clean.isEmpty() || clean.length() > 80 ? fallback : clean;
    }

    private static void setShown(LinearLayout cardInner, boolean shown) {
        cardInner.setVisibility(shown ? View.VISIBLE : View.GONE);
    }

    private int color(int resource) {
        return ContextCompat.getColor(this, resource);
    }

    private int dp(int value) {
        return BridgeScreen.dp(this, value);
    }
}
