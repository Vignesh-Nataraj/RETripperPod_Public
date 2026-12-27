package com.retripperpod.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "fuel_entry")
data class FuelEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val liters: Double = 0.0,
    val cost: Double = 0.0,
    val odometerReading: Double = 0.0,
    val timestamp: Long = System.currentTimeMillis()
)
