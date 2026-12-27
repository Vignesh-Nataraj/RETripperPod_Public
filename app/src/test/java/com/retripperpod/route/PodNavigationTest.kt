package com.retripperpod.route

import com.retripperpod.bluetooth.TripperBleManager
import com.retripperpod.data.pref.PodDetail
import org.junit.Assert.*
import org.junit.Test

class PodNavigationTest {
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02X".format(it.toInt() and 255) }

    @Test fun experimentalTextProbeScrollsFourAsciiBytesAndChecksums() {
        val frame = PodNavigation.mediaTextProbeFrame("Hello", "Artist", 4, false)!!
        assertEquals("Hell", String(frame.copyOfRange(14, 18), Charsets.US_ASCII))
        val next = PodNavigation.mediaTextProbeFrame("Hello", "Artist", 5, false)!!
        assertEquals("ello", String(next.copyOfRange(14, 18), Charsets.US_ASCII))
        assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
            ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
        assertNull(PodNavigation.mediaTextProbeFrame("", "", 0, false))
    }

    @Test fun experimentalMediaTimeUsesBlankIconAndRemainingTime() {
        val frame = PodNavigation.mediaTimeFrame(3720000L, true)!!
        assertEquals(0xff, frame[2].toInt() and 255)
        assertEquals(1, frame[11].toInt() and 255)
        assertEquals(2, frame[12].toInt() and 255)
        assertEquals(0, frame[13].toInt() and 255)
        assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
            ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
        assertNull(PodNavigation.mediaTimeFrame(-1, false))
    }

    @Test fun statusPreviewsUseDistinctScreenCommands() {
        val frames = listOf(PodNavigation.compassFrame(0f, false)!!,
            PodNavigation.lowBatteryFrame(false), PodNavigation.noMobileDataFrame(false))
        assertEquals(listOf(0x41, 0x44, 0x42), frames.map { it[2].toInt() and 255 })
        frames.forEach { frame ->
            assertEquals(0x10, frame[0].toInt() and 255)
            assertEquals(0x11, frame[1].toInt() and 255)
            assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
                ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
        }
    }

    @Test fun referenceCommandsHaveExpectedChecksums() {
        assertEquals("21010000000000000000000000000000000050A7", hex(TripperBleManager.frame(0x21, 0x01)))
        assertEquals("2100000000000000000000000000000000004045", hex(TripperBleManager.frame(0x21, 0x00)))
        assertEquals("03000000000000000000000000000000000045D9", hex(TripperBleManager.frame(0x03)))
    }

    @Test fun leftTurnEncodesDistanceThemeAndArrival() {
        val frame = PodNavigation.frame(Maneuver.LEFT, 250f, true, 14 * 60 + 32)!!
        assertEquals(20, frame.size)
        assertEquals(20, frame[2].toInt() and 255)
        assertEquals(250, frame[4].toInt() and 255)
        assertEquals(1, frame[5].toInt() and 255)
        assertEquals(1, frame[6].toInt() and 255)
        assertEquals(14, frame[11].toInt() and 255)
        assertEquals(32, frame[12].toInt() and 255)
        assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
            ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
    }

    @Test fun unsupportedManeuversDoNotInventPodIcons() {
        assertNull(PodNavigation.frame(Maneuver.ROUNDABOUT, 50f, false))
        assertNull(PodNavigation.frame(Maneuver.LEFT, Float.NaN, false))
    }

    @Test fun compassEncodesEightDirectionsAndNightMode() {
        val expected = listOf(16, 80, 32, 112, 64, 128, 48, 96)
        expected.forEachIndexed { index, code ->
            val frame = PodNavigation.compassFrame(index * 45f, true)!!
            assertEquals(0x41, frame[2].toInt() and 255)
            assertEquals(1, frame[6].toInt() and 255)
            assertEquals(code, frame[14].toInt() and 255)
            assertEquals(TripperBleManager.crc16(frame.copyOfRange(0, 18)),
                ((frame[18].toInt() and 255) shl 8) or (frame[19].toInt() and 255))
        }
        assertNull(PodNavigation.compassFrame(Float.NaN, false))
        assertEquals(16, PodNavigation.compassFrame(360f, false)!![14].toInt() and 255)
    }

    @Test fun routeDetailsEncodeNextTurnAndRemainingDistanceOrTime() {
        val base = PodNavigation.frame(Maneuver.LEFT, 250f, false)!!
        val distance = PodNavigation.routeDetails(base, Maneuver.RIGHT, PodDetail.DISTANCE, 12500f, 30f, 0L)
        assertEquals(0x15, distance[7].toInt() and 255)
        assertEquals(125, distance[12].toInt() and 255)
        assertEquals(2, distance[13].toInt() and 255)
        val time = PodNavigation.routeDetails(base, null, PodDetail.TIME, 30000f, 30f, 0L)
        assertEquals(1, time[11].toInt() and 255)
        assertEquals(0, time[12].toInt() and 255)
        assertEquals(0, time[13].toInt() and 255)
        assertEquals(TripperBleManager.crc16(time.copyOfRange(0, 18)),
            ((time[18].toInt() and 255) shl 8) or (time[19].toInt() and 255))
    }
}
