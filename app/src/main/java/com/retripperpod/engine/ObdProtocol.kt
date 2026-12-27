package com.retripperpod.engine

import kotlin.math.abs

object ObdProtocol {
    /** ELM327 with headers disabled, standard SAE Mode 01 PID 0C. */
    fun rpm(response: String): Int? {
        val compact = response.uppercase().filter { it in '0'..'9' || it in 'A'..'F' }
        val marker = compact.indexOf("410C")
        if (marker < 0 || compact.length < marker + 8) return null
        val a = compact.substring(marker + 4, marker + 6).toIntOrNull(16) ?: return null
        val b = compact.substring(marker + 6, marker + 8).toIntOrNull(16) ?: return null
        return (a * 256 + b) / 4
    }

    /** Ratios are measured RPM per km/h in each gear, in ascending gear order. */
    fun estimateGear(rpm: Int?, speedKmh: Float?, ratios: List<Float>): Int? {
        if (rpm == null || rpm < 1200 || speedKmh == null || speedKmh < 8f ||
            !speedKmh.isFinite() || ratios.size != 5 || ratios.any { !it.isFinite() || it <= 0f } ||
            ratios.zipWithNext().any { (a, b) -> a <= b }) return null
        val measured = rpm / speedKmh
        val errors = ratios.mapIndexed { index, ratio -> (index + 1) to abs(measured - ratio) / ratio }.sortedBy { it.second }
        if (errors[0].second > .08f || errors[1].second - errors[0].second < .04f) return null
        return errors[0].first
    }
}
