// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.hook;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SystemUiNoticeHookTest {
    private static final String SELF = SystemUiNoticeHook.MODULE_PACKAGE;

    @Test public void theLiveNoticeIsTheModuleNoticeOnTheBandChannel() {
        assertTrue(SystemUiNoticeHook.isLiveNotice(
                SELF, SystemUiNoticeHook.LIVE_ID, SystemUiNoticeHook.LIVE_CHANNEL));
    }

    /** The light clone SystemUI keeps may have lost the channel, so the id alone has to match. */
    @Test public void theLiveIdIsEnoughWhenTheChannelIsGone() {
        assertTrue(SystemUiNoticeHook.isLiveNotice(SELF, SystemUiNoticeHook.LIVE_ID, null));
    }

    @Test public void theLiveChannelIsEnoughWhenTheIdMoved() {
        assertTrue(SystemUiNoticeHook.isLiveNotice(SELF, 12345, SystemUiNoticeHook.LIVE_CHANNEL));
    }

    @Test public void theVoiceAssistantNoticeStaysDismissable() {
        assertFalse(SystemUiNoticeHook.isLiveNotice(SELF, 2147483647, "band-voice-ai"));
        assertFalse(SystemUiNoticeHook.isLiveNotice(SELF, 0, "band-voice-ai"));
    }

    @Test public void everyOtherAppKeepsItsNormalSwipes() {
        assertFalse(SystemUiNoticeHook.isLiveNotice(
                "com.mi.health", SystemUiNoticeHook.LIVE_ID, SystemUiNoticeHook.LIVE_CHANNEL));
        assertFalse(SystemUiNoticeHook.isLiveNotice(SELF, 0, null));
        assertFalse(SystemUiNoticeHook.isLiveNotice(null, SystemUiNoticeHook.LIVE_ID, null));
    }

    /** {@code userId|package|id|tag|uid}, as built by {@code StatusBarNotification#key()}. */
    @Test public void theCacheKeyIsReadByPositionNotBySubstring() {
        assertTrue(SystemUiNoticeHook.isLiveNoticeKey("0|" + SELF + "|7|null|10234"));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey("0|" + SELF + "|77|null|10234"));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey("0|com.mi.health|7|null|10234"));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey("0|com.example." + SELF + "|7|null|1"));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey(SELF));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey("0|" + SELF));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey("0|" + SELF + "|notanid|null|1"));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey(""));
        assertFalse(SystemUiNoticeHook.isLiveNoticeKey(null));
    }
}