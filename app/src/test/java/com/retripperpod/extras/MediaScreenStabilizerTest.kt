package com.retripperpod.extras

import org.junit.Assert.*
import org.junit.Test

class MediaScreenStabilizerTest {
    private val playing = MediaInfo("Track", "Artist", "", true, 120000, 30000, 1000, 1f)

    @Test fun transientLossKeepsTimeUntilGraceExpires() {
        val screen = MediaScreenStabilizer()
        assertEquals(90000L, screen.remainingMs(playing, 1000))
        assertEquals(88000L, screen.remainingMs(null, 3000))
        assertNull(screen.remainingMs(null, 5001))
    }

    @Test fun endOfTrackStaysOnTimeScreenWhilePlaying() {
        val screen = MediaScreenStabilizer()
        assertEquals(0L, screen.remainingMs(playing, 100000))
        assertNotNull(com.retripperpod.route.PodNavigation.mediaTimeFrame(0, false))
        screen.reset()
        assertNull(screen.remainingMs(null, 100001))
    }
}
