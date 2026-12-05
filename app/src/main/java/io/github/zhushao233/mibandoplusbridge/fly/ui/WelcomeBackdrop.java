// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.content.Context;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.interpolator.view.animation.FastOutSlowInInterpolator;

import io.github.zhushao233.mibandoplusbridge.fly.R;

/**
 * Plays the original ColorOS phone content animation immediately.
 */
final class WelcomeBackdrop extends FrameLayout {
    private final WelcomeVideoView content;
    private final FrameLayout stage;
    private boolean welcomeActive;
    private boolean revealPending;
    private int videoWidth;
    private int videoHeight;

    WelcomeBackdrop(Context context, int stageHeight) {
        super(context);
        setBackgroundColor(context.getColor(R.color.onboarding_welcome_backdrop));

        ImageView poster = new ImageView(context);
        poster.setImageResource(pickBackground(context));
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        addView(poster, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        stage = new FrameLayout(context);
        stage.setClipChildren(true);
        stage.setClipToPadding(true);
        addView(stage, new LayoutParams(
                LayoutParams.MATCH_PARENT, Math.max(1, stageHeight), Gravity.TOP));

        content = new WelcomeVideoView(context);
        content.setAlpha(0f);
        content.setSource(R.raw.guide_page_content_animation, true);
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
        return R.drawable.guide_page_image_background;
    }

    static int pickFireworks(Context context) {
        return R.raw.complete_page_fireworks;
    }
}
