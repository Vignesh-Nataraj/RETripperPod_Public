package com.retripperpod.bluetooth

import org.junit.Assert.*
import org.junit.Test

class CallProbeTest {
    @Test fun probeUsesOnlyCallCommandAndBoundedAsciiWithValidCrc() {
        val frame = TripperBleManager.callProbeFrame("rain 28°C this is a long message")
        assertEquals(20, frame.size)
        assertEquals(0x40, frame[0].toInt() and 255)
        assertEquals(0x05, frame[1].toInt() and 255)
        assertEquals("RAIN 28C THIS IS", String(frame.copyOfRange(2, 18), Charsets.US_ASCII))
        assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
            ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
        assertTrue(TripperBleManager.callProbeFrame("").copyOfRange(2, 18).all { it == 0.toByte() })
    }
}
