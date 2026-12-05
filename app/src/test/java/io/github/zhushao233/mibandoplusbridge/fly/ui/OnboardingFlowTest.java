// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class OnboardingFlowTest {
    @Test public void startsAtWelcome() {
        OnboardingFlow flow = new OnboardingFlow();
        assertEquals(OnboardingFlow.Step.WELCOME, flow.current());
        assertEquals(0, flow.page());
    }

    @Test public void nextWalksEveryStepAndStopsAtDone() {
        OnboardingFlow flow = new OnboardingFlow();
        OnboardingFlow.Step[] expected = {
                OnboardingFlow.Step.TIPS,
                OnboardingFlow.Step.TERMS,
                OnboardingFlow.Step.ENVIRONMENT,
                OnboardingFlow.Step.IMPORT,
                OnboardingFlow.Step.ADD,
                OnboardingFlow.Step.DONE,
        };
        for (OnboardingFlow.Step step : expected) {
            assertTrue(flow.next());
            assertEquals(step, flow.current());
        }
        assertFalse(flow.next());
        assertEquals(OnboardingFlow.Step.DONE, flow.current());
    }

    @Test public void backFromWelcomeLeavesTheFlow() {
        assertTrue(new OnboardingFlow().back());
    }

    @Test public void backFromTipsReturnsToWelcome() {
        OnboardingFlow flow = new OnboardingFlow();
        flow.next();
        assertFalse(flow.back());
        assertEquals(OnboardingFlow.Step.WELCOME, flow.current());
    }

    @Test public void backFromDoneStaysForFirstRun() {
        OnboardingFlow flow = new OnboardingFlow();
        flow.goTo(OnboardingFlow.Step.DONE.ordinal());
        assertFalse(flow.back());
        assertEquals(OnboardingFlow.Step.DONE, flow.current());
    }

    @Test public void backFromDoneLeavesReplay() {
        OnboardingFlow flow = new OnboardingFlow();
        flow.goTo(OnboardingFlow.Step.DONE.ordinal());
        assertTrue(flow.back(true));
        assertEquals(OnboardingFlow.Step.DONE, flow.current());
    }

    @Test public void continueRequiresRootForFirstRun() {
        OnboardingFlow flow = new OnboardingFlow();
        assertFalse(flow.canContinue(false, false));
        assertTrue(flow.canContinue(true, false));
    }

    @Test public void replayCanContinueWithoutRoot() {
        assertTrue(new OnboardingFlow().canContinue(false, true));
    }

    @Test public void closeIsReplayOnly() {
        OnboardingFlow flow = new OnboardingFlow();
        assertTrue(flow.shouldShowClose(true));
        assertFalse(flow.shouldShowClose(false));
    }

    @Test public void finishMarksDoneOnlyForFirstRun() {
        OnboardingFlow flow = new OnboardingFlow();
        assertTrue(flow.marksDoneOnFinish(false));
        assertFalse(flow.marksDoneOnFinish(true));
    }

    @Test public void restoreClampsOutOfRangePages() {
        OnboardingFlow flow = new OnboardingFlow();
        flow.restore(-3);
        assertEquals(OnboardingFlow.Step.WELCOME, flow.current());
        flow.restore(99);
        assertEquals(OnboardingFlow.Step.DONE, flow.current());
        flow.restore(OnboardingFlow.Step.IMPORT.ordinal());
        assertEquals(OnboardingFlow.Step.IMPORT, flow.current());
    }

    @Test public void chromeAndLightSurfaceFollowTheStep() {
        OnboardingFlow flow = new OnboardingFlow();
        assertFalse(flow.isChromeVisible());
        assertTrue(flow.isLightSurface());
        flow.goTo(OnboardingFlow.Step.ENVIRONMENT.ordinal());
        assertTrue(flow.isChromeVisible());
        assertFalse(flow.isLightSurface());
        flow.goTo(OnboardingFlow.Step.DONE.ordinal());
        assertFalse(flow.isChromeVisible());
        assertTrue(flow.isLightSurface());
    }
}
