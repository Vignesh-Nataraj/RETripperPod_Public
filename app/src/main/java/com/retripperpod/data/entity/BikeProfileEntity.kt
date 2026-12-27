package com.retripperpod.data.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bike_profile")
data class BikeProfileEntity(
    @PrimaryKey val id: Int = 1,
    val ownerName: String = "Rider",
    val bikeModel: String = "Classic 350 Reborn Chrome Red",
    val purchaseDate: String = "",
    val customImageUri: String? = null
)
