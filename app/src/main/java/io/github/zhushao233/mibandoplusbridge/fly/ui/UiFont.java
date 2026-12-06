// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.fonts.Font;
import android.graphics.fonts.FontFamily;
import android.graphics.fonts.FontStyle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import io.github.zhushao233.mibandoplusbridge.fly.R;
import java.io.IOException;

/** Applies the optional bundled Latin typeface while keeping system CJK fallback. */
public final class UiFont {
    public static final int LIGHT = 300;
    public static final int MEDIUM = 500;
    public static final int BOLD = 700;

    private static final Typeface[] JOST = new Typeface[3];

    private UiFont() {}

    public static Typeface typeface(Context context, int weight) {
        return UiStyle.jost(context) ? jost(context, weight) : system(weight);
    }

    /** Returns null when the system font is selected, allowing COUI to keep its defaults. */
    public static Typeface couiTypeface(Context context) {
        return UiStyle.jost(context) ? jost(context, LIGHT) : null;
    }

    public static void apply(TextView view, int weight) {
        if (view == null) return;
        view.setTypeface(typeface(view.getContext(), weight));
    }

    /** Applies the bundled font to a view tree that was built with platform widgets. */
    public static void applyAll(View root) {
        if (root == null || !UiStyle.jost(root.getContext())) return;
        applyRecursive(root);
    }

    private static void applyRecursive(View view) {
        if (view instanceof TextView text) {
            text.setTypeface(jost(text.getContext(), weightOf(text.getTypeface())));
        }
        if (!(view instanceof ViewGroup group)) return;
        for (int index = 0; index < group.getChildCount(); index++) {
            applyRecursive(group.getChildAt(index));
        }
    }

    private static int weightOf(Typeface typeface) {
        if (typeface == null) return LIGHT;
        int weight = typeface.getWeight();
        if (weight >= 600) return BOLD;
        if (weight >= 450) return MEDIUM;
        return LIGHT;
    }

    private static Typeface system(int weight) {
        if (weight >= 600) return Typeface.create("sans-serif", Typeface.BOLD);
        if (weight >= 450) return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    private static Typeface jost(Context context, int weight) {
        int slot = slot(weight);
        synchronized (JOST) {
            if (JOST[slot] == null) JOST[slot] = createJost(context, weightFor(slot));
            return JOST[slot];
        }
    }

    private static Typeface createJost(Context context, int weight) {
        try {
            Font font = new Font.Builder(context.getResources(), R.font.jost)
                    .setWeight(weight)
                    .setFontVariationSettings("'wght' " + weight)
                    .build();
            FontFamily family = new FontFamily.Builder(font).build();
            return new Typeface.CustomFallbackBuilder(family)
                    .setSystemFallback("sans-serif")
                    .setStyle(new FontStyle(weight, FontStyle.FONT_SLANT_UPRIGHT))
                    .build();
        } catch (IOException | RuntimeException error) {
            return system(weight);
        }
    }

    private static int slot(int weight) {
        if (weight >= 600) return 2;
        if (weight >= 450) return 1;
        return 0;
    }

    private static int weightFor(int slot) {
        return slot == 2 ? BOLD : slot == 1 ? MEDIUM : LIGHT;
    }
}
