package com.retripperpod.extras

import org.junit.Assert.*
import org.junit.Test

class MediaInfoTest {
    @Test fun remainingTimeFollowsPlaybackAndClampsAtEnd() {
        val media = MediaInfo("Track", "", "", true, 240000, 60000, 1000, 1f)
        assertEquals(150000L, media.remainingMs(31000))
        assertEquals(0L, media.remainingMs(999999))
        assertNull(media.copy(playing = false).remainingMs(31000))
        assertNull(media.copy(durationMs = 0).remainingMs(31000))
    }
}
