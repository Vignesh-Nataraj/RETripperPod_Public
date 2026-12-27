package com.retripperpod.route

import com.retripperpod.bluetooth.TripperBleManager
import com.retripperpod.data.pref.PodDetail
import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Tripper's 20-byte navigation frame. Only known maneuver IDs are emitted. */
object PodNavigation {
    /** Unverified text probe. Bytes 14–17 are reserved in the known screen format.
     * A pod may ignore them entirely. Keep the normal screen opcode and CRC. */
    fun mediaTextProbeFrame(title: String, artist: String, step: Int, night: Boolean): ByteArray? {
        val text = listOf(title.trim(), artist.trim()).filter { it.isNotEmpty() }.joinToString(" - ")
        val ascii = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD)
            .filter { it in ' '..'~' }.take(120)
        if (ascii.isBlank()) return null
        val cycle = "    $ascii    "
        val start = ((step % cycle.length) + cycle.length) % cycle.length
        val frame = statusFrame(0xff, night)
        for (i in 0 until 4) frame[14 + i] = cycle[(start + i) % cycle.length].code.toByte()
        val crc = TripperBleManager.crc16(frame.copyOfRange(0, 18))
        frame[18] = (crc shr 8).toByte(); frame[19] = crc.toByte()
        return frame
    }
    /** Experimental use of the pod's time-remaining field with a blank maneuver.
     * The firmware may ignore the blank screen or interpret the time differently. */
    fun mediaTimeFrame(remainingMs: Long, night: Boolean): ByteArray? {
        if (remainingMs < 0 || remainingMs > 99L * 60 * 60 * 1000) return null
        val minutes = ((remainingMs + 59999) / 60000).toInt()
        val frame = statusFrame(0xff, night)
        frame[11] = (minutes / 60).toByte()
        frame[12] = (minutes % 60).toByte()
        frame[13] = 0
        val crc = TripperBleManager.crc16(frame.copyOfRange(0, 18))
        frame[18] = (crc shr 8).toByte(); frame[19] = crc.toByte()
        return frame
    }
    /** The pod's low-battery glyph. Used only for an explicitly selected phone alert. */
    fun lowBatteryFrame(night: Boolean): ByteArray = statusFrame(0x44, night)
    /** The pod's built-in no-mobile-data glyph. */
    fun noMobileDataFrame(night: Boolean): ByteArray = statusFrame(0x42, night)
    private fun statusFrame(icon: Int, night: Boolean): ByteArray {
        val frame = TripperBleManager.frame(0x10, 0x11, icon)
        frame[6] = if (night) 1 else 0
        for (i in 7..9) frame[i] = 0xff.toByte()
        frame[10] = 0x41
        for (i in 11..13) frame[i] = 0xff.toByte()
        val crc = TripperBleManager.crc16(frame.copyOfRange(0, 18))
        frame[18] = (crc shr 8).toByte(); frame[19] = crc.toByte()
        return frame
    }
    private fun smallIcon(maneuver: Maneuver?): Int? = when (maneuver) {
        Maneuver.CONTINUE -> 0x09
        Maneuver.LEFT -> 0x14
        Maneuver.RIGHT -> 0x15
        Maneuver.U_TURN -> 0x3d
        Maneuver.SLIGHT_LEFT, Maneuver.KEEP_LEFT -> 0x2b
        Maneuver.SLIGHT_RIGHT, Maneuver.KEEP_RIGHT, Maneuver.EXIT -> 0x2c
        else -> null
    }

    /** Populate supported secondary fields for a locally planned route. */
    fun routeDetails(base: ByteArray, nextTurn: Maneuver?, detail: PodDetail,
        remainingMeters: Float?, speedKmh: Float, nowMillis: Long): ByteArray {
        require(base.size == 20)
        val result = base.copyOf()
        result[7] = (smallIcon(nextTurn) ?: 0xff).toByte()
        for (i in 11..13) result[i] = 0xff.toByte()
        if (remainingMeters != null && remainingMeters.isFinite() && remainingMeters >= 0) {
            when (detail) {
                PodDetail.DISTANCE -> {
                    val meters = remainingMeters.roundToInt()
                    val value = if (meters <= 999) meters else meters / 100
                    val bounded = value.coerceIn(0, 65535)
                    result[11] = (bounded shr 8).toByte()
                    result[12] = bounded.toByte()
                    result[13] = if (meters <= 999) 1 else 2
                }
                PodDetail.TIME, PodDetail.ARRIVAL -> if (speedKmh.isFinite() && speedKmh > 0) {
                    val minutes = ceil(remainingMeters / (speedKmh / 3.6f) / 60f).toInt().coerceIn(0, 5999)
                    if (detail == PodDetail.TIME) {
                        result[11] = (minutes / 60).toByte()
                        result[12] = (minutes % 60).toByte()
                    } else {
                        val clock = Calendar.getInstance().apply { timeInMillis = nowMillis + minutes * 60000L }
                        result[11] = clock.get(Calendar.HOUR_OF_DAY).toByte()
                        result[12] = clock.get(Calendar.MINUTE).toByte()
                    }
                    result[13] = 0
                }
                PodDetail.NONE -> Unit
            }
        }
        val crc = TripperBleManager.crc16(result.copyOfRange(0, 18))
        result[18] = (crc shr 8).toByte(); result[19] = crc.toByte()
        return result
    }
    /** Eight directions supported by the Tripper compass screen. */
    fun compassFrame(heading: Float, night: Boolean): ByteArray? {
        if (!heading.isFinite()) return null
        val normalized = ((heading % 360f) + 360f) % 360f
        val sector = ((normalized + 22.5f) % 360f / 45f).toInt()
        val codes = intArrayOf(16, 80, 32, 112, 64, 128, 48, 96)
        val frame = TripperBleManager.frame(0x10, 0x11, 0x41)
        frame[6] = if (night) 1 else 0
        for (i in listOf(7, 11, 12, 13)) frame[i] = (-1).toByte()
        frame[14] = codes[sector].toByte()
        val crc = TripperBleManager.crc16(frame.copyOfRange(0, 18))
        frame[18] = (crc shr 8).toByte()
        frame[19] = crc.toByte()
        return frame
    }
    fun frame(maneuver: Maneuver, distanceMeters: Float, night: Boolean, arrivalMinutes: Int? = null): ByteArray? {
        val icon = when (maneuver) {
            Maneuver.CONTINUE -> 0x3c
            Maneuver.LEFT -> 20
            Maneuver.RIGHT -> 21
            Maneuver.U_TURN -> 22
            Maneuver.SLIGHT_LEFT -> 24
            Maneuver.SLIGHT_RIGHT -> 25
            Maneuver.KEEP_RIGHT -> 30
            Maneuver.KEEP_LEFT -> 31
            Maneuver.EXIT -> 41
            Maneuver.ROUNDABOUT, Maneuver.DESTINATION -> return null
        }
        if (!distanceMeters.isFinite() || distanceMeters < 0f) return null
        val rounded = if (distanceMeters <= 100f) ((distanceMeters / 10f).roundToInt() * 10)
            else ((distanceMeters / 50f).roundToInt() * 50)
        val value = if (rounded <= 999) rounded else rounded / 100
        val unit = if (rounded <= 999) 1 else 2
        val frame = ByteArray(20)
        frame[0] = 0x10; frame[1] = 0x11; frame[2] = icon.toByte()
        frame[3] = (value.coerceIn(0, 65535) shr 8).toByte()
        frame[4] = value.toByte(); frame[5] = unit.toByte()
        val proximity = when {
            distanceMeters <= 10 -> 0x50
            distanceMeters <= 20 -> 0x40
            distanceMeters <= 45 -> 0x30
            distanceMeters <= 70 -> 0x20
            distanceMeters <= 95 -> 0x10
            else -> 0
        }
        frame[6] = (proximity + if (night) 1 else 0).toByte()
        frame[7] = (-1).toByte()
        frame[8] = (-1).toByte(); frame[9] = (-1).toByte(); frame[10] = 65
        if (arrivalMinutes != null) {
            val minutes = ((arrivalMinutes % 1440) + 1440) % 1440
            frame[11] = (minutes / 60).toByte(); frame[12] = (minutes % 60).toByte(); frame[13] = 0
        } else {
            frame[11] = (-1).toByte(); frame[12] = (-1).toByte(); frame[13] = (-1).toByte()
        }
        val crc = TripperBleManager.crc16(frame.copyOfRange(0, 18))
        frame[18] = (crc shr 8).toByte(); frame[19] = crc.toByte()
        return frame
    }
}
