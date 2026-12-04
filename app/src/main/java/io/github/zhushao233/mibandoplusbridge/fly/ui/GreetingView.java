// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.View;

/**
 * Locale greeting loop used under the original ColorOS content reel: 你好, Hello, Bonjour,
 * Hola, 안녕하세요, こんにちは. Each word is typed, held, then replaced.
 */
final class GreetingView extends View {
    private static final CharSequence[] GREETINGS = {
            "你好", "Hello", "Bonjour", "Hola", "안녕하세요", "こんにちは"
    };
    private static final long SLOT_MS = 5_200L;
    private static final long HOLD_MS = 2_500L;
    private static final long TICK_MS = 32L;

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caretPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final float density;
    private int index;
    private long startedAt;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (SystemClock.uptimeMillis() - startedAt >= SLOT_MS) {
                index = (index + 1) % GREETINGS.length;
                startedAt = SystemClock.uptimeMillis();
            }
            invalidate();
            handler.postDelayed(this, TICK_MS);
        }
    };

    GreetingView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        textPaint.setColor(0xFF121317);
        textPaint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 36,
                getResources().getDisplayMetrics()));
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        caretPaint.setColor(0xFF121317);
        caretPaint.setStrokeWidth(2.2f * density);
        caretPaint.setStrokeCap(Paint.Cap.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void start() {
        if (running) return;
        running = true;
        startedAt = SystemClock.uptimeMillis();
        handler.postDelayed(tick, TICK_MS);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        start();
    }

    @Override protected void onDetachedFromWindow() {
        stop();
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        CharSequence word = GREETINGS[index];
        long elapsed = SystemClock.uptimeMillis() - startedAt;
        long typeMs = Math.min(1_900L, Math.max(650L, word.length() * 140L));
        int visible = elapsed >= typeMs
                ? word.length()
                : Math.max(0, (int) Math.ceil(word.length() * (elapsed / (float) typeMs)));
        float fade = 1f;
        if (elapsed > HOLD_MS + typeMs) {
            fade = 1f - Math.min(1f, (elapsed - HOLD_MS - typeMs) / 650f);
        }
        String shown = word.subSequence(0, visible).toString();
        float fullWidth = textPaint.measureText(word.toString());
        float x = (getWidth() - fullWidth) / 2f;
        float baseline = getHeight() / 2f
                - (textPaint.ascent() + textPaint.descent()) / 2f;
        int alpha = (int) (255 * Math.max(0f, fade));
        textPaint.setAlpha(alpha);
        canvas.drawText(shown, x, baseline, textPaint);
        if ((elapsed / 520L) % 2 == 0 && fade > 0.05f) {
            caretPaint.setAlpha(alpha);
            float caretX = x + textPaint.measureText(shown) + 3f * density;
            canvas.drawLine(caretX, baseline + textPaint.ascent() * 0.94f,
                    caretX, baseline + textPaint.descent() * 0.94f, caretPaint);
        }
    }
}
