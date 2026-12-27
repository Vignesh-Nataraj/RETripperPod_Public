package com.retripperpod.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "odometer")
data class OdometerEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val totalDistanceKm: Double = 0.0,
    val tripAKm: Double = 0.0,
    val tripBKm: Double = 0.0,
    val lastUpdated: Long = System.currentTimeMillis()
)
