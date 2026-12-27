package com.retripperpod.data.model

data class TripStats(
    val totalDistanceKm: Double,
    val tripAKm: Double,
    val tripBKm: Double,
    val currentSpeedKmh: Double,
    val avgEconomyKmpl: Double,
    val distanceToEmptyKm: Double,
    val lastUpdated: Long
)

data class FuelEconomyStats(
    val avgKmpl: Double,
    val totalLiters: Double,
    val totalCost: Double,
    val entryCount: Int,
    val distanceToEmptyKm: Double
)
