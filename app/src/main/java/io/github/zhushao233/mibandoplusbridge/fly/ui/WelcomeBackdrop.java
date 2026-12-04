// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import io.github.zhushao233.mibandoplusbridge.fly.R;

/**
 * Plays the original ColorOS content animation immediately. The phone, fold and tablet reels
 * are separate assets; the matching one is selected from the current screen geometry.
 */
final class WelcomeBackdrop extends FrameLayout {
    private static final int DEVICE_PHONE = 0;
    private static final int DEVICE_FOLD = 1;
    private static final int DEVICE_TABLET = 2;

    private final WelcomeVideoView content;
    private final FrameLayout stage;
    private boolean welcomeActive;
    private boolean revealPending;
    private int videoWidth;
    private int videoHeight;

    WelcomeBackdrop(Context context, int stageHeight) {
        super(context);
        setBackgroundColor(context.getColor(R.color.onboarding_welcome_backdrop));
        int device = pickDevice(context);

        ImageView poster = new ImageView(context);
        poster.setImageResource(pickBackground(context));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(poster, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        stage = new FrameLayout(context);
        stage.setClipChildren(true);
        stage.setClipToPadding(true);
        LayoutParams stageParams = device == DEVICE_FOLD
                ? new LayoutParams(dp(context, 480), Math.max(1, stageHeight),
                        Gravity.TOP | Gravity.CENTER_HORIZONTAL)
                : new LayoutParams(LayoutParams.MATCH_PARENT, Math.max(1, stageHeight), Gravity.TOP);
        addView(stage, stageParams);

        content = new WelcomeVideoView(context);
        content.setAlpha(0f);
        content.setSource(pickContent(context), true);
        content.pause();
        content.setOnVideoSizeChanged(this::applyVideoBounds);
        stage.addView(content, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT, Gravity.CENTER));
    }

    void startWelcome() {
        welcomeActive = true;
        revealPending = true;
        content.animate().cancel();
        content.setAlpha(0f);
        content.playFromStart();
        if (videoWidth > 0 && videoHeight > 0) reveal();
    }

    void leaveWelcome() {
        welcomeActive = false;
        revealPending = false;
        content.animate().cancel();
        content.pause();
        content.setAlpha(0f);
    }

    void resume() {
        if (welcomeActive) content.resume();
    }

    void pause() {
        content.pause();
    }

    void release() {
        content.release();
    }

    @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (videoWidth > 0 && videoHeight > 0) applyVideoBounds(videoWidth, videoHeight);
    }

    private void applyVideoBounds(int width, int height) {
        if (width <= 0 || height <= 0) return;
        videoWidth = width;
        videoHeight = height;
        int stageWidth = stage.getWidth();
        int stageHeight = stage.getHeight();
        if (stageWidth <= 0 || stageHeight <= 0) {
            post(() -> applyVideoBounds(width, height));
            return;
        }
        float scale = Math.max(stageWidth / (float) width, stageHeight / (float) height);
        ViewGroup.LayoutParams params = content.getLayoutParams();
        params.width = Math.round(width * scale);
        params.height = Math.round(height * scale);
        content.setLayoutParams(params);
        if (welcomeActive) reveal();
    }

    private void reveal() {
        if (!revealPending) return;
        revealPending = false;
        content.animate().alpha(1f).setDuration(220L)
                .setInterpolator(new FastOutSlowInInterpolator()).start();
    }

    static int pickBackground(Context context) {
        int device = pickDevice(context);
        if (device == DEVICE_TABLET) return R.drawable.guide_page_image_background_tablet;
        if (device == DEVICE_FOLD) return R.drawable.guide_page_image_background_fold;
        return R.drawable.guide_page_image_background;
    }

    static int pickContent(Context context) {
        int device = pickDevice(context);
        if (device == DEVICE_TABLET) return R.raw.guide_page_content_animation_tablet;
        if (device == DEVICE_FOLD) return R.raw.guide_page_content_animation_fold;
        return R.raw.guide_page_content_animation;
    }

    static int pickFireworks(Context context) {
        int device = pickDevice(context);
        return device == DEVICE_PHONE
                ? R.raw.complete_page_fireworks
                : R.raw.complete_page_fireworks_large;
    }

    private static int pickDevice(Context context) {
        Configuration configuration = context.getResources().getConfiguration();
        DisplayMetrics metrics = context.getResources().getDisplayMetrics();
        float ratio = metrics.widthPixels / (float) metrics.heightPixels;
        if (configuration.smallestScreenWidthDp >= 600 && ratio > 1.15f) {
            return DEVICE_TABLET;
        }
        if (configuration.smallestScreenWidthDp >= 600
                || (metrics.widthPixels >= 1200 && ratio > 0.8f && ratio < 1.25f)) {
            return DEVICE_FOLD;
        }
        return DEVICE_PHONE;
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
