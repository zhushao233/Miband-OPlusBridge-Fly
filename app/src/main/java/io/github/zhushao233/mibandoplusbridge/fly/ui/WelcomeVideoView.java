// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.content.res.AssetFileDescriptor;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import java.io.IOException;

/** Texture-backed video layer so alpha fades and screen overlays behave like normal views. */
final class WelcomeVideoView extends FrameLayout {
    interface OnVideoSizeChanged {
        void onSizeChanged(int width, int height);
    }

    private final TextureView texture;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int rawResource;
    private boolean looping;
    private boolean playWhenReady = true;
    private boolean prepared;
    private boolean completed;
    private boolean released;
    private Surface surface;
    private MediaPlayer player;
    @Nullable private Runnable completion;
    @Nullable private OnVideoSizeChanged sizeChanged;

    WelcomeVideoView(android.content.Context context) {
        super(context);
        texture = new TextureView(context);
        addView(texture, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(
                    SurfaceTexture surfaceTexture, int width, int height) {
                if (released) return;
                surface = new Surface(surfaceTexture);
                open();
            }

            @Override public void onSurfaceTextureSizeChanged(
                    SurfaceTexture surfaceTexture, int width, int height) {
            }

            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                releasePlayer();
                return true;
            }

            @Override public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {
            }
        });
    }

    void setSource(int rawResource, boolean looping) {
        this.rawResource = rawResource;
        this.looping = looping;
        completed = false;
        open();
    }

    void setOnCompletion(@Nullable Runnable completion) {
        this.completion = completion;
    }

    void setOnVideoSizeChanged(@Nullable OnVideoSizeChanged listener) {
        sizeChanged = listener;
    }

    void playFromStart() {
        playWhenReady = true;
        completed = false;
        if (prepared && player != null) {
            player.seekTo(0);
            player.start();
        } else {
            open();
        }
    }

    void resume() {
        if (completed) return;
        playWhenReady = true;
        if (prepared && player != null && !player.isPlaying()) player.start();
    }

    void pause() {
        playWhenReady = false;
        if (prepared && player != null && player.isPlaying()) player.pause();
    }

    void release() {
        released = true;
        completion = null;
        main.removeCallbacksAndMessages(null);
        releasePlayer();
    }

    private void open() {
        if (released || player != null || rawResource == 0 || surface == null) return;
        MediaPlayer next = new MediaPlayer();
        try (AssetFileDescriptor descriptor =
                     getResources().openRawResourceFd(rawResource)) {
            next.setDataSource(descriptor.getFileDescriptor(),
                    descriptor.getStartOffset(), descriptor.getLength());
        } catch (IOException | RuntimeException error) {
            next.release();
            return;
        }
        player = next;
        next.setSurface(surface);
        next.setLooping(looping);
        next.setVolume(0f, 0f);
        next.setOnPreparedListener(mediaPlayer -> {
            if (released) return;
            prepared = true;
            if (playWhenReady) mediaPlayer.start();
        });
        next.setOnCompletionListener(mediaPlayer -> {
            if (looping || released) return;
            completed = true;
            Runnable callback = completion;
            if (callback != null) main.post(callback);
        });
        next.setOnVideoSizeChangedListener((mediaPlayer, width, height) -> {
            OnVideoSizeChanged listener = sizeChanged;
            if (listener != null) main.post(() -> listener.onSizeChanged(width, height));
        });
        next.prepareAsync();
    }

    private void releasePlayer() {
        prepared = false;
        if (player != null) {
            try {
                player.stop();
            } catch (IllegalStateException ignored) {
            }
            player.reset();
            player.release();
            player = null;
        }
        if (surface != null) {
            surface.release();
            surface = null;
        }
    }
}
