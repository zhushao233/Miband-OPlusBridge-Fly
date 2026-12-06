// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.KeyguardManager;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.UserManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.core.widget.NestedScrollView;
import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.itos.coui.host.CouiActionButtonView;
import com.itos.coui.host.CouiHostFont;
import com.itos.coui.host.CouiConfirmDialog;
import com.itos.coui.host.CouiIconButtonView;
import com.itos.coui.host.CouiLoadingDialog;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.github.zhushao233.mibandoplusbridge.fly.MainActivity;
import io.github.zhushao233.mibandoplusbridge.fly.R;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandCatalog;
import io.github.zhushao233.mibandoplusbridge.fly.data.BandStateRepository;
import io.github.zhushao233.mibandoplusbridge.fly.data.BindingStore;
import io.github.zhushao233.mibandoplusbridge.fly.data.OnboardingState;
import io.github.zhushao233.mibandoplusbridge.fly.integration.CredentialProvider;
import io.github.zhushao233.mibandoplusbridge.fly.service.BandLiveService;
import io.github.zhushao233.mibandoplusbridge.fly.service.LsposedEnvironment;
import io.github.zhushao233.mibandoplusbridge.fly.service.OwnershipController;

/**
 * First-run ColorOS-style welcome flow.
 *
 * <p>The welcome and completion pages use the original ColorOS guide assets. The remaining
 * pages follow the same guide layout: a compact top bar, seven progress segments, quiet cards and
 * full-width COUI-style pills.</p>
 */
public final class OnboardingActivity extends AppCompatActivity {
    public static final String EXTRA_REPLAY =
            "io.github.zhushao233.mibandoplusbridge.fly.extra.ONBOARDING_REPLAY";

    private static final int BLUETOOTH_PERMISSION = 41;

    private static final String APP_NAME = "米系穿戴桥接·飞跃版";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final OnboardingFlow flow = new OnboardingFlow();

    private boolean replay;
    private int insetTop;
    private int insetBottom;
    private WelcomeBackdrop welcome;
    private View veil;
    private FrameLayout stepHost;
    private LinearLayout topBar;
    private LinearLayout progressRow;
    private CouiIconButtonView backButton;
    private TextView closeButton;
    private GradientDrawable closeShape;
    private WindowInsetsControllerCompat windowBars;

    private boolean checkingEnvironment;
    private boolean rootReady;
    private LsposedEnvironment.Status lspStatus;
    private View environmentRootDot;
    private TextView environmentRootState;
    private View environmentModuleDot;
    private TextView environmentModuleState;
    private View environmentScopeDot;
    private TextView environmentScopeState;
    private TextView environmentHint;
    private CouiActionButtonView environmentPrimary;
    private ValueAnimator environmentPulse;

    private boolean importing;
    private boolean bindingReady;
    private String bindingModel = "";
    private TextView importState;
    private TextView importDetail;
    private TextView importHint;
    private View importDot;
    private CouiActionButtonView importPrimary;

    private boolean addingToHealth;
    private boolean healthAdded;
    private boolean betaExpiryShown;
    private View addDot;
    private TextView addState;
    private TextView addDetail;
    private TextView addHint;
    private CouiActionButtonView addPrimary;
    private CouiLoadingDialog addToHealthDialog;

    private WelcomeVideoView doneVideo;
    private FrameLayout doneHost;
    private CouiActionButtonView doneNext;

    @Override protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        CouiHostFont.set(UiFont.couiTypeface(this));
        replay = getIntent().getBooleanExtra(EXTRA_REPLAY, false);
        configureWindow();
        buildShell();
        if (state != null) {
            flow.restore(state.getInt("step", 0));
        }
        renderStep(flow.page(), false);
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {
                if (addToHealthDialog != null) return;
                goBack();
            }
        });
    }

    private void configureWindow() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        windowBars = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        windowBars.setAppearanceLightStatusBars(true);
        windowBars.setAppearanceLightNavigationBars(true);
        windowBars.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        windowBars.hide(WindowInsetsCompat.Type.systemBars());
    }

    private void buildShell() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(color(R.color.onboarding_surface));

        welcome = new WelcomeBackdrop(this, welcomeStageHeight());
        root.addView(welcome, new FrameLayout.LayoutParams(-1, -1));

        veil = new View(this);
        veil.setBackgroundColor(color(R.color.onboarding_surface));
        veil.setAlpha(0f);
        root.addView(veil, new FrameLayout.LayoutParams(-1, -1));

        stepHost = new FrameLayout(this);
        stepHost.setClipChildren(false);
        stepHost.setClipToPadding(false);
        root.addView(stepHost, new FrameLayout.LayoutParams(-1, -1));

        topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(dp(10), 0, dp(10), 0);
        topBar.setVisibility(View.GONE);

        backButton = new CouiIconButtonView(this);
        backButton.setDarkTheme(nightMode());
        backButton.setContentDescription("上一步");
        backButton.setOnAction(this::goBack);
        topBar.addView(backButton, new LinearLayout.LayoutParams(dp(44), dp(44)));
        topBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        progressRow = new LinearLayout(this);
        progressRow.setOrientation(LinearLayout.HORIZONTAL);
        progressRow.setGravity(Gravity.CENTER);
        topBar.addView(progressRow, new LinearLayout.LayoutParams(-2, -2));

        topBar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        topBar.addView(new View(this), new LinearLayout.LayoutParams(dp(44), dp(44)));

        FrameLayout.LayoutParams topParams =
                new FrameLayout.LayoutParams(-1, dp(56), Gravity.TOP);
        root.addView(topBar, topParams);

        closeButton = text("×", 23, R.color.onboarding_ink);
        closeButton.setGravity(Gravity.CENTER);
        closeButton.setContentDescription("关闭");
        closeShape = new GradientDrawable();
        closeShape.setShape(GradientDrawable.OVAL);
        closeShape.setColor(withAlpha(color(R.color.onboarding_light_card), 235));
        closeShape.setStroke(dp(1), withAlpha(color(R.color.onboarding_light_outline), 200));
        closeButton.setBackground(new RippleDrawable(
                ColorStateList.valueOf(withAlpha(color(R.color.onboarding_light_ink), 28)),
                closeShape, null));
        closeButton.setOnClickListener(view -> finish());
        closeButton.setVisibility(flow.shouldShowClose(replay) ? View.VISIBLE : View.GONE);
        closeButton.setElevation(dp(4));
        FrameLayout.LayoutParams closeParams =
                new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.TOP | Gravity.END);
        closeParams.rightMargin = dp(12);
        closeParams.topMargin = dp(8);
        root.addView(closeButton, closeParams);

        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            applyInsets(bars);
            return windowInsets;
        });
        setContentView(root);
        UiFont.applyAll(root);
    }

    private void applyInsets(Insets bars) {
        insetTop = bars.top;
        insetBottom = bars.bottom;
        FrameLayout.LayoutParams topParams =
                (FrameLayout.LayoutParams) topBar.getLayoutParams();
        topParams.topMargin = insetTop;
        topBar.setLayoutParams(topParams);
        FrameLayout.LayoutParams closeParams =
                (FrameLayout.LayoutParams) closeButton.getLayoutParams();
        closeParams.topMargin = insetTop + dp(8);
        closeButton.setLayoutParams(closeParams);
        for (int index = 0; index < stepHost.getChildCount(); index++) {
            applyContentInsets(stepHost.getChildAt(index));
        }
    }

    private void applyContentInsets(View content) {
        Object tag = content.getTag();
        if (!(tag instanceof OnboardingFlow.Step page)) return;
        if (page == OnboardingFlow.Step.WELCOME) {
            content.setPadding(0, insetTop, 0, insetBottom);
        } else if (page == OnboardingFlow.Step.DONE) {
            content.setPadding(0, 0, 0, 0);
            if (doneNext != null) {
                FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) doneNext.getLayoutParams();
                params.bottomMargin = dp(120) + insetBottom;
                doneNext.setLayoutParams(params);
            }
        } else {
            content.setPadding(0, insetTop + dp(56), 0, insetBottom);
        }
    }

    private void navigate(int page) {
        renderStep(page, true);
    }

    private void advance() {
        int next = flow.page() + 1;
        if (next >= OnboardingFlow.PAGE_COUNT) return;
        renderStep(next, true);
    }

    private void goBack() {
        int previous = flow.page();
        if (flow.back(replay)) {
            finish();
            return;
        }
        renderStepFrom(previous, flow.current(), true);
    }

    private void renderStep(int page, boolean animate) {
        int previous = flow.page();
        if (!flow.goTo(page)) return;
        renderStepFrom(previous, flow.current(), animate);
    }

    private void renderStepFrom(int previousPage, OnboardingFlow.Step next, boolean animate) {
        if (previousPage == OnboardingFlow.Step.WELCOME.ordinal()
                && next != OnboardingFlow.Step.WELCOME) {
            welcome.leaveWelcome();
        }
        updateChrome(animate);

        View old = stepHost.getChildAt(0);
        View content = buildStep(next);
        content.setTag(next);
        UiFont.applyAll(content);
        applyContentInsets(content);
        stepHost.addView(content, new FrameLayout.LayoutParams(-1, -1));
        if (animate) {
            int direction = next.ordinal() > previousPage ? 1 : -1;
            int distance = Math.max(dp(48), stepHost.getWidth());
            content.setTranslationX(direction * distance);
            content.animate().translationX(0f).setDuration(360L)
                    .setInterpolator(new FastOutSlowInInterpolator()).start();
            if (old != null) {
                old.animate().cancel();
                old.animate().translationX(-direction * distance)
                        .setDuration(360L)
                        .setInterpolator(new FastOutSlowInInterpolator())
                        .withEndAction(() -> stepHost.removeView(old)).start();
            }
        } else {
            content.setTranslationX(0f);
            if (old != null) stepHost.removeView(old);
        }
        onStepVisible(next);
    }

    private void updateChrome(boolean animate) {
        boolean chrome = flow.isChromeVisible();
        topBar.setVisibility(chrome ? View.VISIBLE : View.GONE);
        if (backButton != null) backButton.setDarkTheme(nightMode());
        closeButton.setVisibility(flow.shouldShowClose(replay) ? View.VISIBLE : View.GONE);
        updateCloseButtonStyle();
        updateSystemBarAppearance();
        float target = flow.is(OnboardingFlow.Step.WELCOME) ? 0f : 1f;
        veil.animate().cancel();
        if (animate) {
            veil.animate().alpha(target).setDuration(320L).start();
        } else {
            veil.setAlpha(target);
        }
        if (chrome) updateProgress();
    }

    private void updateProgress() {
        progressRow.removeAllViews();
        int page = flow.page();
        progressRow.setContentDescription("第 " + (page + 1) + " 步，共 "
                + OnboardingFlow.PAGE_COUNT + " 步");
        for (int index = 0; index < OnboardingFlow.PAGE_COUNT; index++) {
            View bar = new View(this);
            GradientDrawable shape = new GradientDrawable();
            shape.setCornerRadius(dp(3));
            shape.setColor(index == page ? color(R.color.onboarding_accent)
                    : index < page ? withAlpha(color(R.color.onboarding_accent), 130)
                    : withAlpha(color(R.color.onboarding_outline), 190));
            bar.setBackground(shape);
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(index == page ? dp(30) : dp(18), dp(5));
            params.leftMargin = dp(3);
            params.rightMargin = dp(3);
            progressRow.addView(bar, params);
        }
    }

    private void updateCloseButtonStyle() {
        if (closeButton == null || closeShape == null) return;
        boolean light = !nightMode() || flow.isLightSurface();
        int ink = color(light ? R.color.onboarding_light_ink : R.color.onboarding_ink);
        int card = color(light ? R.color.onboarding_light_card : R.color.onboarding_card);
        int outline = color(light
                ? R.color.onboarding_light_outline : R.color.onboarding_outline);
        closeButton.setTextColor(ink);
        closeShape.setColor(withAlpha(card, 235));
        closeShape.setStroke(dp(1), withAlpha(outline, 200));
        closeButton.setBackground(new RippleDrawable(
                ColorStateList.valueOf(withAlpha(ink, 28)), closeShape, null));
    }

    private void updateSystemBarAppearance() {
        if (windowBars == null) return;
        boolean darkBackground = nightMode() && !flow.isLightSurface();
        windowBars.setAppearanceLightStatusBars(!darkBackground);
        windowBars.setAppearanceLightNavigationBars(!darkBackground);
    }

    private boolean nightMode() {
        return (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    private View buildStep(OnboardingFlow.Step page) {
        switch (page) {
            case TIPS:
                return buildTipsStep();
            case TERMS:
                return buildTermsStep();
            case ENVIRONMENT:
                return buildEnvironmentStep();
            case IMPORT:
                return buildImportStep();
            case ADD:
                return buildAddStep();
            case DONE:
                return buildDoneStep();
            case WELCOME:
            default:
                return buildWelcomeStep();
        }
    }

    private void onStepVisible(OnboardingFlow.Step page) {
        switch (page) {
            case WELCOME:
                welcome.startWelcome();
                break;
            case ENVIRONMENT:
                runEnvironmentCheck();
                break;
            case IMPORT:
                refreshBindingState();
                break;
            case ADD:
                refreshAddState();
                break;
            case DONE:
                try {
                    healthAdded = new BandStateRepository(this).isRegistered();
                } catch (RuntimeException ignored) {
                    healthAdded = false;
                }
                if (doneVideo != null) doneVideo.playFromStart();
                break;
            default:
                break;
        }
    }

    // ---- welcome ----

    private View buildWelcomeStep() {
        FrameLayout frame = new FrameLayout(this);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        GreetingView greeting = new GreetingView(this);
        FrameLayout.LayoutParams greetingParams =
                new FrameLayout.LayoutParams(-1, dp(64), Gravity.TOP);
        greetingParams.topMargin = welcomeStageHeight() + dp(22);
        frame.addView(greeting, greetingParams);

        CouiActionButtonView next = arrowPill();
        next.setContentDescription("继续");
        next.setOnClickListener(view -> advance());
        FrameLayout.LayoutParams nextParams = new FrameLayout.LayoutParams(
                dp(160), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nextParams.bottomMargin = dp(120);
        frame.addView(next, nextParams);
        return frame;
    }

    private int welcomeStageHeight() {
        int screen = getResources().getDisplayMetrics().heightPixels;
        return Math.min(dp(480), Math.max(dp(300), Math.round(screen * 0.56f)));
    }

    // ---- warm tips ----

    private View buildTipsStep() {
        LinearLayout card = card();
        card.addView(cardIntro("开始使用此模块前，请留意以下事项"));
        card.addView(divider());
        card.addView(infoRow("需要 Root 与 LSPosed",
                "本模块通过 Hook 读取绑定并桥接设备，需要在 Root 管理器和 LSPosed 中授予权限。"));
        card.addView(divider());
        card.addView(infoRow("数据只在本机处理",
                "本模块以 AGPL-3.0 开源，导入的密钥只保存在应用私有目录，用于本机连接。"));
        card.addView(divider());
        card.addView(infoRow("修改系统应用的风险",
                "Hook 可能影响应用与系统的稳定性。请先备份，并确认可以自行恢复后再继续。"));

        TextView footer = hintText("以上事项确认无误后即可继续。");
        return page("温馨提示", "请先了解本模块的工作方式与风险", card, null, footer,
                action("继续", true, this::advance));
    }

    // ---- terms ----

    private View buildTermsStep() {
        LinearLayout card = card();
        card.addView(cardIntro("使用本模块前，请阅读并同意以下条款。"));
        card.addView(divider());
        TextView open = new TextView(this);
        open.setText("查看完整协议");
        open.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        open.setTextColor(color(R.color.onboarding_accent));
        open.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        open.setGravity(Gravity.CENTER_VERTICAL);
        open.setPadding(dp(22), dp(20), dp(22), dp(20));
        open.setBackground(ripple(withAlpha(color(R.color.onboarding_accent), 24)));
        open.setOnClickListener(view -> showTermsDialog());
        card.addView(open);

        TextView footer = hintText("点击「同意并继续」即表示你已阅读并同意以上协议。");
        LinearLayout choices = horizontalActions(
                action("退出", false, this::finish),
                action("同意并继续", true, this::advance));
        return page("用户协议", "了解此模块的相关信息和须知", card, null, footer, choices);
    }

    private void showTermsDialog() {
        TextView body = new TextView(this);
        body.setText(termsText());
        body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        body.setTextColor(color(R.color.onboarding_muted));
        UiFont.apply(body, UiFont.LIGHT);
        body.setLineSpacing(dp(4), 1.35f);
        body.setPadding(dp(22), dp(12), dp(22), dp(12));
        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setFillViewport(false);
        scroll.addView(body, new NestedScrollView.LayoutParams(-1, -2));

        FrameLayout host = new FrameLayout(this);
        int dialogHeight = Math.min(dp(460),
                Math.round(getResources().getDisplayMetrics().heightPixels * 0.50f));
        host.addView(scroll, new FrameLayout.LayoutParams(-1, dialogHeight));
        new MaterialAlertDialogBuilder(this)
                .setTitle("用户协议")
                .setView(host)
                .setNegativeButton("关闭", null)
                .setPositiveButton("同意并继续",
                        (dialog, which) -> advance())
                .show();
    }

    private String termsText() {
        try (Scanner scanner = new Scanner(getResources().openRawResource(R.raw.terms),
                StandardCharsets.UTF_8)) {
            scanner.useDelimiter("\\A");
            return scanner.hasNext() ? scanner.next() : "";
        } catch (RuntimeException unavailable) {
            return "使用本模块前，请阅读并同意开源许可与服务条款。";
        }
    }

    // ---- environment ----

    private View buildEnvironmentStep() {
        LinearLayout card = card();
        environmentRootDot = dot();
        environmentRootState = stateText("等待检查");
        card.addView(statusRow(environmentRootDot, "Root 权限",
                smallText("通过 KernelSU 或 Magisk 授权"), environmentRootState));
        card.addView(divider());

        environmentModuleDot = dot();
        environmentModuleState = stateText("等待检查");
        card.addView(statusRow(environmentModuleDot, "LSPosed 模块",
                smallText("启用开关以 LSPosed 管理器为准"), environmentModuleState));
        card.addView(divider());

        environmentScopeDot = dot();
        environmentScopeState = stateText("等待检查");
        card.addView(statusRow(environmentScopeDot, "模块作用域",
                smallText("在管理器中勾选小米运动健康、OPPO 健康与设备空间"), environmentScopeState));

        LinearLayout extra = new LinearLayout(this);
        extra.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams recheckParams = new LinearLayout.LayoutParams(-1, -2);
        recheckParams.topMargin = dp(14);
        extra.addView(action("重新检查", false, this::runEnvironmentCheck),
                recheckParams);

        environmentHint = hintText("正在读取运行环境…");
        environmentPrimary = action("继续", true, this::advance);
        environmentPrimary.setEnabled(flow.canContinue(false, replay));
        return page("运行环境", "Root 授权后即可继续；模块状态来自目标应用的加载回执",
                card, extra, environmentHint, environmentPrimary);
    }

    private void runEnvironmentCheck() {
        if (checkingEnvironment || !flow.is(OnboardingFlow.Step.ENVIRONMENT)) return;
        checkingEnvironment = true;
        rootReady = false;
        lspStatus = null;
        if (environmentRootState != null) {
            environmentRootState.setText("检查中…");
            environmentRootState.setTextColor(color(R.color.onboarding_accent));
            environmentModuleState.setText("检查中…");
            environmentModuleState.setTextColor(color(R.color.onboarding_muted));
            environmentScopeState.setText("读取本地回执…");
            environmentScopeState.setTextColor(color(R.color.onboarding_muted));
            tintDot(environmentRootDot, color(R.color.onboarding_accent));
            tintDot(environmentModuleDot, color(R.color.onboarding_outline));
            tintDot(environmentScopeDot, color(R.color.onboarding_outline));
            startPulse(environmentRootDot);
            environmentHint.setText("Root 授权可能需要几秒，请留意系统提示。");
        }

        worker.execute(() -> {
            boolean root = new OwnershipController(this).probeRoot();
            LsposedEnvironment.Status lsp = LsposedEnvironment.inspect(this);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                checkingEnvironment = false;
                stopPulse();
                if (!flow.is(OnboardingFlow.Step.ENVIRONMENT)) return;
                rootReady = root;
                lspStatus = lsp;
                renderEnvironment();
            });
        });
    }

    private void renderEnvironment() {
        if (environmentRootState == null) return;
        tintDot(environmentRootDot,
                rootReady ? color(R.color.onboarding_accent) : color(R.color.onboarding_error));
        environmentRootState.setText(rootReady ? "已授权" : "待授权");
        environmentRootState.setTextColor(rootReady
                ? color(R.color.onboarding_accent) : color(R.color.onboarding_error));

        if (lspStatus == null) {
            tintDot(environmentModuleDot, color(R.color.onboarding_outline));
            environmentModuleState.setText("等待检查");
            environmentModuleState.setTextColor(color(R.color.onboarding_muted));
            tintDot(environmentScopeDot, color(R.color.onboarding_outline));
            environmentScopeState.setText("等待检查");
            environmentScopeState.setTextColor(color(R.color.onboarding_muted));
        } else {
            renderModuleStatus(lspStatus);
        }

        int loaded = lspStatus == null ? 0 : lspStatus.loadedTargetCount();
        if (!rootReady) {
            environmentHint.setText("请先在 Root 管理器中允许本应用使用 Root。");
        } else if (lspStatus != null && lspStatus.moduleActive() && loaded > 0) {
            environmentHint.setText("模块已在目标应用中加载；重新检查只会刷新本地回执。");
        } else if (loaded > 0) {
            environmentHint.setText("已收到目标应用的加载回执；可在管理器中确认启用开关。");
        } else {
            environmentHint.setText("启动小米运动健康、OPPO 健康或设备空间后，"
                    + "这里会显示实际加载回执。");
        }
        environmentPrimary.setEnabled(flow.canContinue(rootReady, replay));
    }

    private void renderModuleStatus(LsposedEnvironment.Status status) {
        tintDot(environmentModuleDot, status.moduleActive()
                ? color(R.color.onboarding_accent)
                : status.moduleError()
                        ? color(R.color.onboarding_error)
                        : color(R.color.onboarding_outline));
        environmentModuleState.setText(status.moduleStateTitle());
        environmentModuleState.setTextColor(status.moduleActive()
                ? color(R.color.onboarding_accent)
                : status.moduleError()
                        ? color(R.color.onboarding_error)
                        : color(R.color.onboarding_muted));

        int loaded = status.loadedTargetCount();
        tintDot(environmentScopeDot, loaded > 0
                ? color(R.color.onboarding_accent) : color(R.color.onboarding_outline));
        environmentScopeState.setText(loaded > 0
                ? "已收到 " + loaded + " 个回执" : "以管理器为准");
        environmentScopeState.setTextColor(loaded > 0
                ? color(R.color.onboarding_accent) : color(R.color.onboarding_muted));
    }

    // ---- binding import ----

    private View buildImportStep() {
        LinearLayout card = card();
        importDot = dot();
        importState = stateText("待导入");
        importDetail = smallText("等待读取本机绑定");
        card.addView(statusRow(importDot, "本机绑定", importDetail, importState));

        TextView open = new TextView(this);
        open.setText("打开小米运动健康");
        open.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        open.setTextColor(color(R.color.onboarding_accent));
        open.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        open.setGravity(Gravity.CENTER);
        open.setPadding(dp(16), dp(14), dp(16), dp(14));
        open.setBackground(ripple(withAlpha(color(R.color.onboarding_accent), 24)));
        open.setOnClickListener(view -> openMiHealth());

        LinearLayout extra = new LinearLayout(this);
        extra.setOrientation(LinearLayout.VERTICAL);
        extra.addView(open, new LinearLayout.LayoutParams(-1, -2));

        importHint = hintText("需先在小米运动健康完成配对并登录。导入中断时可以重试。");
        importPrimary = action("导入绑定", true, this::confirmImport);
        LinearLayout choices = horizontalActions(
                action("稍后导入", false,
                        () -> navigate(OnboardingFlow.Step.DONE.ordinal())),
                importPrimary);
        return page("导入绑定", "从本机小米运动健康读取手环密钥", card, extra, importHint,
                choices);
    }

    private void refreshBindingState() {
        if (importState == null || importing) return;
        bindingReady = false;
        bindingModel = "";
        try {
            JSONObject binding = new BindingStore(this).read();
            if (binding != null) {
                bindingReady = true;
                bindingModel = BandCatalog.displayName(binding.optString("model"),
                        binding.optString("deviceName"));
            }
        } catch (Exception ignored) {
        }
        if (bindingReady) {
            importState.setText("已导入");
            importState.setTextColor(color(R.color.onboarding_accent));
            tintDot(importDot, color(R.color.onboarding_accent));
            importDetail.setText(bindingModel.isBlank() ? "本机密钥已保存" : bindingModel);
            if (importHint != null) importHint.setText("绑定已保存，可以继续。");
            importPrimary.setText("继续");
            importPrimary.setEnabled(true);
            importPrimary.setOnClickListener(view -> advance());
        } else {
            importState.setText("待导入");
            importState.setTextColor(color(R.color.onboarding_error));
            tintDot(importDot, color(R.color.onboarding_error));
            importDetail.setText("等待读取本机绑定");
            importPrimary.setText("导入绑定");
            importPrimary.setEnabled(!importing);
            importPrimary.setOnClickListener(view -> confirmImport());
            if (importHint != null) {
                importHint.setText("需先在小米运动健康完成配对并登录。导入中断时可以重试。");
            }
        }
    }

    private void confirmImport() {
        if (importing) return;
        if (bindingReady) {
            advance();
            return;
        }
        CouiConfirmDialog.show(this,
                "导入绑定？",
                "用 root 读取小米运动健康本地数据库中的手环密钥。全程在本机完成，"
                        + "密钥保存在本应用的私有目录里。",
                "取消",
                "读取",
                color(R.color.onboarding_accent),
                UiStyle.contourGlow(this),
                null,
                () -> importBinding(""));
    }

    private void importBinding(String address) {
        if (importing) return;
        importing = true;
        if (importState != null) {
            importState.setText("正在读取…");
            importState.setTextColor(color(R.color.onboarding_accent));
            tintDot(importDot, color(R.color.onboarding_accent));
            importPrimary.setEnabled(false);
        }
        worker.execute(() -> {
            Bundle selected = new Bundle();
            if (!address.isBlank()) selected.putString("address", address);
            Bundle response = null;
            try {
                response = getContentResolver().call(
                        CredentialProvider.URI, "importFromDatabase", null, selected);
            } catch (RuntimeException ignored) {
            }
            Bundle shown = response;
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                importing = false;
                handleImport(shown);
            });
        });
    }

    private void handleImport(@Nullable Bundle response) {
        if (importState == null) return;
        if (response == null) {
            importState.setText("导入待重试");
            importState.setTextColor(color(R.color.onboarding_error));
            tintDot(importDot, color(R.color.onboarding_error));
            importHint.setText("导入服务待响应，请重试。");
            importPrimary.setEnabled(true);
            return;
        }
        String status = response.getString("status", "");
        if ("MULTIPLE_BANDS".equals(status)) {
            chooseBand(response.getStringArray("choices"));
            return;
        }
        String message = Copy.importResult(status,
                response.getString("model", ""),
                response.getString("productId", ""),
                response.getString("firmware", ""));
        boolean saved = "BINDING_SAVED".equals(status) || "BINDING_INCOMPLETE".equals(status);
        if (saved) {
            refreshBindingState();
            importHint.setText("绑定已保存，正在进入添加到健康…");
            main.postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()
                        && flow.is(OnboardingFlow.Step.IMPORT)) {
                    advance();
                }
            }, 450L);
            return;
        }
        importState.setText("导入待重试");
        importState.setTextColor(color(R.color.onboarding_error));
        tintDot(importDot, color(R.color.onboarding_error));
        importHint.setText(message);
        importPrimary.setEnabled(true);
    }

    private void chooseBand(String[] choices) {
        if (choices == null || choices.length == 0) {
            importState.setText("手环待配对");
            importState.setTextColor(color(R.color.onboarding_error));
            tintDot(importDot, color(R.color.onboarding_error));
            importHint.setText("请先在小米运动健康完成手环配对，再导入。");
            importPrimary.setEnabled(true);
            return;
        }
        String[] labels = new String[choices.length];
        String[] addresses = new String[choices.length];
        for (int index = 0; index < choices.length; index++) {
            String[] parts = choices[index].split("\t", 3);
            addresses[index] = parts.length > 0 ? parts[0] : "";
            labels[index] = BandCatalog.displayName(parts.length > 1 ? parts[1] : "",
                    parts.length > 2 ? parts[2] : "");
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("选择要导入的手环")
                .setItems(labels, (dialog, which) -> importBinding(addresses[which]))
                .setNegativeButton("取消", (dialog, which) -> resetImportPrompt())
                .setOnCancelListener(dialog -> resetImportPrompt())
                .show();
    }

    private void resetImportPrompt() {
        if (importState == null) return;
        importState.setText("待导入");
        importState.setTextColor(color(R.color.onboarding_error));
        tintDot(importDot, color(R.color.onboarding_error));
        importPrimary.setEnabled(true);
    }

    private void openMiHealth() {
        Intent launch = getPackageManager().getLaunchIntentForPackage("com.mi.health");
        if (launch == null) {
            toast("请先安装小米运动健康");
            return;
        }
        startActivity(launch);
    }

    // ---- add to health ----

    private View buildAddStep() {
        LinearLayout card = card();
        addDot = dot();
        addState = stateText("待添加");
        addDetail = smallText(bindingModel.isBlank() ? "本机绑定已保存" : bindingModel);
        card.addView(statusRow(addDot, "添加本机手环", addDetail, addState));

        LinearLayout extra = new LinearLayout(this);
        extra.setOrientation(LinearLayout.VERTICAL);
        TextView note = hintText("添加后由桥接接管手环，小米运动健康会暂停。"
                + "绑定和健康历史都会保留。");
        note.setPadding(dp(4), dp(2), dp(4), dp(0));
        extra.addView(note, new LinearLayout.LayoutParams(-1, -2));

        addHint = hintText("添加后会出现在设备空间与 OPPO 健康，也可以稍后在主页完成。");
        addPrimary = action("添加并接管", true, this::startAddToHealth);
        LinearLayout choices = horizontalActions(
                action("跳过", false,
                        () -> navigate(OnboardingFlow.Step.DONE.ordinal())),
                addPrimary);
        return page("添加到健康", "绑定已保存，可以把这只手环交给桥接接管", card, extra, addHint,
                choices);
    }

    private void refreshAddState() {
        if (addState == null || addingToHealth) return;
        try {
            JSONObject binding = new BindingStore(this).read();
            bindingReady = binding != null;
            if (binding != null) {
                bindingModel = BandCatalog.displayName(binding.optString("model"),
                        binding.optString("deviceName"));
            }
        } catch (Exception ignored) {
            bindingReady = false;
        }
        try {
            healthAdded = new BandStateRepository(this).isRegistered();
        } catch (RuntimeException ignored) {
            healthAdded = false;
        }
        if (healthAdded) {
            addState.setText("已添加");
            addState.setTextColor(color(R.color.onboarding_accent));
            tintDot(addDot, color(R.color.onboarding_accent));
            addDetail.setText(bindingModel.isBlank() ? "本机手环" : bindingModel);
            addPrimary.setText("继续");
            addPrimary.setEnabled(true);
            addPrimary.setOnClickListener(view -> advance());
            addHint.setText("已添加到健康，可以继续。");
        } else {
            addState.setText("待添加");
            addState.setTextColor(color(R.color.onboarding_muted));
            tintDot(addDot, color(R.color.onboarding_outline));
            addDetail.setText(bindingModel.isBlank() ? "本机绑定已保存" : bindingModel);
            addPrimary.setText("添加并接管");
            addPrimary.setEnabled(true);
            addPrimary.setOnClickListener(view -> startAddToHealth());
            addHint.setText("添加后会出现在设备空间与 OPPO 健康，也可以稍后在主页完成。");
        }
    }

    private void startAddToHealth() {
        if (addingToHealth) return;
        if (healthAdded) {
            advance();
            return;
        }
        if (!bindingReady) {
            advance();
            return;
        }
        if (!isUnlocked()) {
            addHint.setText("解锁手机后再添加。");
            return;
        }
        if (!hasBluetoothPermission()) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},
                    BLUETOOTH_PERMISSION);
            return;
        }
        runAddToHealth();
    }

    private void runAddToHealth() {
        if (addingToHealth) return;
        addingToHealth = true;
        if (addState != null) {
            addState.setText("添加中…");
            addState.setTextColor(color(R.color.onboarding_accent));
            tintDot(addDot, color(R.color.onboarding_accent));
            addPrimary.setEnabled(false);
            addHint.setText("正在接管手环，请稍候…");
        }
        addToHealthDialog = CouiLoadingDialog.show(
                this, "正在添加到健康…", UiStyle.contourGlow(this));
        worker.execute(() -> {
            String problem = "";
            try {
                OwnershipController owner = new OwnershipController(this);
                BandStateRepository repository = new BandStateRepository(this);
                if (!owner.probeRoot()) throw new OwnershipController.Failure("ROOT_REQUIRED");
                repository.registerDevice();
                if (!owner.nativeReady()) owner.takeOver();
                if (!repository.isRegistered() || !owner.nativeReady()) {
                    throw new IllegalStateException("NATIVE_OWNERSHIP_REQUIRED");
                }
                BandLiveService.start(this);
                String accepted = BandLiveService.requestSync(this);
                if (!"ACCEPTED".equals(accepted)) throw new IllegalStateException(accepted);
            } catch (Exception failure) {
                problem = failureCode(failure);
            }
            String code = problem;
            main.post(() -> {
                dismissAddToHealthLoading();
                if (isFinishing() || isDestroyed()) return;
                addingToHealth = false;
                if (code.isBlank()) {
                    healthAdded = true;
                    addState.setText("已添加");
                    addState.setTextColor(color(R.color.onboarding_accent));
                    tintDot(addDot, color(R.color.onboarding_accent));
                    addDetail.setText(bindingModel.isBlank() ? "本机手环" : bindingModel);
                    addPrimary.setText("继续");
                    addPrimary.setEnabled(true);
                    addPrimary.setOnClickListener(view -> advance());
                    addHint.setText("已添加到健康，正在连接手环。");
                    main.postDelayed(() -> {
                        if (!isFinishing() && !isDestroyed()
                                && flow.is(OnboardingFlow.Step.ADD)) {
                            advance();
                        }
                    }, 700L);
                } else {
                    addState.setText("待添加");
                    addState.setTextColor(color(R.color.onboarding_error));
                    tintDot(addDot, color(R.color.onboarding_error));
                    addPrimary.setText("重试添加");
                    addPrimary.setEnabled(true);
                    addHint.setText(Copy.ownershipFailure(code));
                }
            });
        });
    }

    private void dismissAddToHealthLoading() {
        CouiLoadingDialog dialog = addToHealthDialog;
        addToHealthDialog = null;
        if (dialog != null) dialog.dismiss();
    }

    private boolean hasBluetoothPermission() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isUnlocked() {
        return getSystemService(UserManager.class).isUserUnlocked()
                && !getSystemService(KeyguardManager.class).isDeviceLocked();
    }

    private static String failureCode(Exception failure) {
        if (failure instanceof OwnershipController.Failure owned) return owned.code;
        String message = failure.getMessage();
        return message == null ? "" : message;
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                                    int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != BLUETOOTH_PERMISSION) return;
        if (hasBluetoothPermission()) {
            startAddToHealth();
        } else if (addHint != null) {
            addHint.setText("授权附近设备后即可添加。");
        }
    }

    // ---- done ----

    private View buildDoneStep() {
        FrameLayout frame = new FrameLayout(this);
        frame.setClipChildren(false);
        frame.setClipToPadding(false);
        doneHost = frame;

        ImageView poster = new ImageView(this);
        poster.setImageResource(WelcomeBackdrop.pickBackground(this));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        frame.addView(poster, new FrameLayout.LayoutParams(-1, -1));

        WelcomeVideoView fireworks = new WelcomeVideoView(this);
        doneVideo = fireworks;
        fireworks.setAlpha(0f);
        fireworks.setSource(WelcomeBackdrop.pickFireworks(this), false);
        fireworks.setOnVideoSizeChanged((width, height) ->
                fitVideo(frame, fireworks, width, height));
        frame.addView(fireworks,
                new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));

        int screen = getResources().getDisplayMetrics().heightPixels;

        TextView title = new TextView(this);
        title.setText(APP_NAME);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 32);
        title.setTextColor(color(R.color.onboarding_light_ink));
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(28), 0, dp(28), 0);
        FrameLayout.LayoutParams titleParams =
                new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        titleParams.topMargin = Math.round(screen * 0.25f);
        frame.addView(title, titleParams);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setGravity(Gravity.CENTER_HORIZONTAL);
        details.setPadding(dp(28), 0, dp(28), 0);

        TextView subtitle = new TextView(this);
        subtitle.setText("一切就绪");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 21);
        subtitle.setTextColor(color(R.color.onboarding_light_ink));
        subtitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(-1, -2);
        details.addView(subtitle, subtitleParams);

        TextView detail = new TextView(this);
        detail.setText(healthAdded
                ? "运行环境、绑定与健康接管都已就绪。"
                : bindingReady
                        ? "绑定已保存，打开主页后可在首次设置中添加。"
                        : "运行环境已就绪，绑定可以稍后在主页导入。");
        detail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        detail.setTextColor(color(R.color.onboarding_light_muted));
        detail.setGravity(Gravity.CENTER);
        detail.setLineSpacing(dp(3), 1.18f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(12);
        details.addView(detail, detailParams);

        FrameLayout.LayoutParams detailBlockParams =
                new FrameLayout.LayoutParams(-1, -2, Gravity.TOP);
        detailBlockParams.topMargin = Math.round(screen * 0.61f);
        frame.addView(details, detailBlockParams);

        doneNext = arrowPill();
        doneNext.setContentDescription("开始使用");
        doneNext.setOnClickListener(view -> finishOnboarding());
        FrameLayout.LayoutParams nextParams = new FrameLayout.LayoutParams(
                dp(160), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        nextParams.bottomMargin = dp(120) + insetBottom;
        frame.addView(doneNext, nextParams);

        title.setAlpha(0f);
        subtitle.setAlpha(0f);
        detail.setAlpha(0f);
        doneNext.setAlpha(0f);
        title.animate().alpha(1f).setDuration(600L).setStartDelay(260L).start();
        subtitle.animate().alpha(1f).setDuration(500L).setStartDelay(480L).start();
        detail.animate().alpha(1f).setDuration(500L).setStartDelay(620L).start();
        doneNext.animate().alpha(1f).setDuration(500L).setStartDelay(760L).start();
        return frame;
    }

    private void fitVideo(FrameLayout host, WelcomeVideoView video, int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (host.getWidth() <= 0 || host.getHeight() <= 0) {
            host.post(() -> fitVideo(host, video, width, height));
            return;
        }
        float scale = Math.max(host.getWidth() / (float) width,
                host.getHeight() / (float) height);
        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams(Math.round(width * scale),
                        Math.round(height * scale), Gravity.CENTER);
        video.setLayoutParams(params);
        video.animate().alpha(1f).setDuration(260L).start();
    }

    private void finishOnboarding() {
        if (!flow.marksDoneOnFinish(replay)) {
            finish();
            return;
        }
        OnboardingState.markDone(this);
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent);
        finish();
    }

    // ---- page scaffold ----

    private View page(String title, String intro, View card, @Nullable View extra,
                      @Nullable TextView footer, View... actions) {
        NestedScrollView scroll = new NestedScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setClipChildren(false);
        scroll.setBackgroundColor(color(R.color.onboarding_surface));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setClipChildren(false);
        column.setClipToPadding(false);
        int widthDp = getResources().getConfiguration().screenWidthDp;
        int sideDp = Math.max(24, (widthDp - 620) / 2);
        column.setPadding(dp(sideDp), dp(18), dp(sideDp), dp(32));

        TextView heading = text(title, 30, R.color.onboarding_ink);
        heading.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        column.addView(heading, new LinearLayout.LayoutParams(-1, -2));

        TextView body = text(intro, 14, R.color.onboarding_muted);
        body.setLineSpacing(dp(3), 1.18f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(-1, -2);
        bodyParams.topMargin = dp(8);
        column.addView(body, bodyParams);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(22);
        column.addView(card, cardParams);

        if (extra != null) {
            LinearLayout.LayoutParams extraParams = new LinearLayout.LayoutParams(-1, -2);
            extraParams.topMargin = dp(14);
            column.addView(extra, extraParams);
        }
        if (footer != null) {
            LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, -2);
            footerParams.topMargin = dp(14);
            footerParams.leftMargin = dp(4);
            footerParams.rightMargin = dp(4);
            column.addView(footer, footerParams);
        }

        for (int index = 0; index < actions.length; index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
            params.topMargin = dp(12);
            column.addView(actions[index], params);
        }

        scroll.addView(column, new NestedScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    // ---- rows ----

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color(R.color.onboarding_card));
        shape.setCornerRadius(dp(26));
        shape.setStroke(dp(1), withAlpha(color(R.color.onboarding_outline), 210));
        card.setBackground(shape);
        card.setPadding(dp(4), dp(6), dp(4), dp(6));
        card.setElevation(dp(2));
        return card;
    }

    private View cardIntro(String value) {
        TextView intro = new TextView(this);
        intro.setText(value);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        intro.setTextColor(color(R.color.onboarding_muted));
        intro.setLineSpacing(dp(2), 1.2f);
        intro.setPadding(dp(18), dp(16), dp(18), dp(16));
        return intro;
    }

    private View infoRow(String title, String body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(18), dp(17), dp(18), dp(17));

        TextView name = text(title, 17, R.color.onboarding_ink);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        row.addView(name, new LinearLayout.LayoutParams(-1, -2));

        TextView detail = text(body, 13, R.color.onboarding_muted);
        detail.setLineSpacing(dp(3), 1.2f);
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(5);
        row.addView(detail, detailParams);
        return row;
    }

    private View statusRow(View dot, String title, TextView detail, TextView state) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(15), dp(16), dp(16), dp(16));

        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(10), dp(10));
        dotParams.rightMargin = dp(13);
        row.addView(dot, dotParams);

        LinearLayout copy = new LinearLayout(this);
        copy.setOrientation(LinearLayout.VERTICAL);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView name = text(title, 16, R.color.onboarding_ink);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        copy.addView(name, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(-1, -2);
        detailParams.topMargin = dp(3);
        copy.addView(detail, detailParams);

        LinearLayout.LayoutParams stateParams = new LinearLayout.LayoutParams(-2, -2);
        stateParams.leftMargin = dp(10);
        row.addView(state, stateParams);
        return row;
    }

    private TextView smallText(String value) {
        return text(value, 13, R.color.onboarding_muted);
    }

    private TextView stateText(String value) {
        return text(value, 13, R.color.onboarding_muted);
    }

    private View divider() {
        View divider = new View(this);
        divider.setBackgroundColor(withAlpha(color(R.color.onboarding_outline), 150));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, 1);
        params.leftMargin = dp(16);
        params.rightMargin = dp(16);
        divider.setLayoutParams(params);
        return divider;
    }

    private TextView hintText(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        view.setTextColor(color(R.color.onboarding_muted));
        view.setLineSpacing(dp(3), 1.22f);
        return view;
    }

    private View dot() {
        View dot = new View(this);
        GradientDrawable shape = new GradientDrawable();
        shape.setShape(GradientDrawable.OVAL);
        shape.setColor(color(R.color.onboarding_outline));
        dot.setBackground(shape);
        return dot;
    }

    private void tintDot(View dot, int tint) {
        if (dot != null && dot.getBackground() instanceof GradientDrawable shape) {
            shape.setColor(tint);
        }
    }

    // ---- buttons ----

    private CouiActionButtonView arrowPill() {
        CouiActionButtonView pill = new CouiActionButtonView(this);
        pill.setText("→");
        pill.setTextSizeSp(30f);
        pill.setPrimary(false);
        pill.setDarkTheme(false);
        pill.setMinHeightDp(80f);
        pill.setAccentColor(color(R.color.onboarding_light_accent));
        pill.setContourGlowEnabled(UiStyle.contourGlow(this));
        return pill;
    }

    private CouiActionButtonView action(String title, boolean filled, Runnable click) {
        CouiActionButtonView button = new CouiActionButtonView(this);
        button.setText(title);
        button.setPrimary(filled);
        button.setDarkTheme(nightMode());
        button.setMinHeightDp(52f);
        button.setAccentColor(color(R.color.onboarding_accent));
        button.setContourGlowEnabled(UiStyle.contourGlow(this));
        button.setOnAction(click);
        return button;
    }

    private LinearLayout horizontalActions(View... views) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        for (int index = 0; index < views.length; index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            if (index > 0) params.leftMargin = dp(10);
            row.addView(views[index], params);
        }
        return row;
    }

    // ---- environment helpers ----

    private void startPulse(View view) {
        stopPulse();
        environmentPulse = ValueAnimator.ofFloat(0.35f, 1f);
        environmentPulse.setDuration(650L);
        environmentPulse.setRepeatMode(ValueAnimator.REVERSE);
        environmentPulse.setRepeatCount(ValueAnimator.INFINITE);
        environmentPulse.addUpdateListener(animation ->
                view.setAlpha((float) animation.getAnimatedValue()));
        environmentPulse.start();
    }

    private void stopPulse() {
        if (environmentPulse != null) {
            environmentPulse.cancel();
            environmentPulse = null;
        }
        if (environmentRootDot != null) environmentRootDot.setAlpha(1f);
        if (environmentModuleDot != null) environmentModuleDot.setAlpha(1f);
        if (environmentScopeDot != null) environmentScopeDot.setAlpha(1f);
    }

    // ---- small helpers ----

    private TextView text(String value, int sp, int resource) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color(resource));
        view.setIncludeFontPadding(false);
        return view;
    }

    private int color(int resource) {
        return ContextCompat.getColor(this, resource);
    }

    private int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private RippleDrawable ripple(int rippleColor) {
        return new RippleDrawable(ColorStateList.valueOf(rippleColor), null, null);
    }

    private void toast(String message) {
        if (!TextUtils.isEmpty(message)) {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (betaExpiryShown) return;
        if (BetaExpiryUi.block(this)) {
            betaExpiryShown = true;
            return;
        }
        if (flow.is(OnboardingFlow.Step.WELCOME)) welcome.resume();
        if (flow.is(OnboardingFlow.Step.ENVIRONMENT)) runEnvironmentCheck();
        if (flow.is(OnboardingFlow.Step.IMPORT)) refreshBindingState();
        if (flow.is(OnboardingFlow.Step.ADD)) refreshAddState();
        if (flow.is(OnboardingFlow.Step.DONE) && doneVideo != null) doneVideo.resume();
    }

    @Override protected void onPause() {
        welcome.pause();
        if (doneVideo != null) doneVideo.pause();
        super.onPause();
    }

    @Override protected void onDestroy() {
        dismissAddToHealthLoading();
        stopPulse();
        main.removeCallbacksAndMessages(null);
        worker.shutdownNow();
        welcome.release();
        if (doneVideo != null) doneVideo.release();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("step", flow.page());
    }
}
