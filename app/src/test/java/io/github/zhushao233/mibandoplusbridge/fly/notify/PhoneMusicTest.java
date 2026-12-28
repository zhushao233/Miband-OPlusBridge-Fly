// SPDX-License-Identifier: AGPL-3.0-or-later
package io.github.zhushao233.mibandoplusbridge.fly.notify;

import android.media.session.PlaybackState;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PhoneMusicTest {
    @Test public void playingPausedAndIdleUseTheBandCodes() {
        assertEquals(1, PhoneMusic.bandState(PlaybackState.STATE_PLAYING));
        assertEquals(2, PhoneMusic.bandState(PlaybackState.STATE_PAUSED));
        assertEquals(2, PhoneMusic.bandState(PlaybackState.STATE_BUFFERING));
        assertEquals(0, PhoneMusic.bandState(PlaybackState.STATE_STOPPED));
        assertEquals(0, PhoneMusic.bandState(PlaybackState.STATE_NONE));
    }

    @Test public void metadataChangesAreNotSuppressedAsDuplicates() {
        assertFalse(PhoneMusic.sameOutput(1, 30, "com.spotify.music", "Next", "Artist", 220,
                1, 30, "com.spotify.music", "Previous", "Artist", 220));
        assertFalse(PhoneMusic.sameOutput(1, 30, "com.spotify.music", "Title", "Artist", 220,
                1, 30, "com.spotify.music", "Title", "Other", 220));
        assertFalse(PhoneMusic.sameOutput(1, 30, "com.spotify.music", "Title", "Artist", 220,
                1, 30, "com.spotify.music", "Title", "Artist", 0));
        assertTrue(PhoneMusic.sameOutput(1, 30, "com.spotify.music", "Title", "Artist", 220,
                1, 30, "com.spotify.music", "Title", "Artist", 220));
    }
}
