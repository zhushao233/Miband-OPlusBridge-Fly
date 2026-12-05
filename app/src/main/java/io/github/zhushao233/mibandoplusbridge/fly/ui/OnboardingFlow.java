// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

/** Pure navigation state for the first-run and replay flow. */
public final class OnboardingFlow {
    public enum Step { WELCOME, TIPS, TERMS, ENVIRONMENT, IMPORT, ADD, DONE }

    public static final int PAGE_COUNT = Step.values().length;

    private Step current = Step.WELCOME;

    public Step current() {
        return current;
    }

    public int page() {
        return current.ordinal();
    }

    public boolean is(Step step) {
        return current == step;
    }

    public void restore(int page) {
        current = stepAt(page);
    }

    public boolean goTo(int page) {
        if (page < 0 || page >= PAGE_COUNT) return false;
        current = Step.values()[page];
        return true;
    }

    public boolean next() {
        if (current == Step.DONE) return false;
        current = Step.values()[current.ordinal() + 1];
        return true;
    }

    /** Returns true when back should leave the flow. */
    public boolean back() {
        return back(false);
    }

    /** Returns true when back should leave the flow. */
    public boolean back(boolean replay) {
        if (current == Step.DONE) return replay;
        if (current == Step.WELCOME) return true;
        current = Step.values()[current.ordinal() - 1];
        return false;
    }

    public boolean canContinue(boolean rootReady, boolean replay) {
        return replay || rootReady;
    }

    public boolean shouldShowClose(boolean replay) {
        return replay;
    }

    public boolean marksDoneOnFinish(boolean replay) {
        return !replay;
    }

    public boolean isChromeVisible() {
        return current != Step.WELCOME && current != Step.DONE;
    }

    public boolean isLightSurface() {
        return current == Step.WELCOME || current == Step.DONE;
    }

    static Step stepAt(int page) {
        if (page <= 0) return Step.WELCOME;
        if (page >= PAGE_COUNT) return Step.DONE;
        return Step.values()[page];
    }
}
