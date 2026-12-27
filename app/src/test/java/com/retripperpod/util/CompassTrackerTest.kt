package com.retripperpod.util

import org.junit.Assert.assertEquals
import org.junit.Test

class CompassTrackerTest {
    @Test fun directionsFollowClockwiseSectors() {
        assertEquals("N", CompassTracker.direction(0f))
        assertEquals("NE", CompassTracker.direction(45f))
        assertEquals("E", CompassTracker.direction(90f))
        assertEquals("S", CompassTracker.direction(180f))
        assertEquals("W", CompassTracker.direction(270f))
        assertEquals("NW", CompassTracker.direction(315f))
        assertEquals("N", CompassTracker.direction(359f))
    }
}
