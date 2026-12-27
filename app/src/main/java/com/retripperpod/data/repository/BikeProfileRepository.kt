package com.retripperpod.data.repository

import android.content.Context
import com.retripperpod.data.dao.BikeProfileDao
import com.retripperpod.data.entity.BikeProfileEntity
import com.retripperpod.data.local.AppDatabase

class BikeProfileRepository(private val bikeProfileDao: BikeProfileDao) {

    suspend fun getBikeProfile(): BikeProfileEntity? = bikeProfileDao.getBikeProfile()

    suspend fun initDefaultProfile() {
        val existing = bikeProfileDao.getBikeProfile()
        if (existing == null) {
            bikeProfileDao.insertBikeProfile(
                BikeProfileEntity(
                    ownerName = "Rider",
                    bikeModel = "Classic 350 Reborn Chrome Red",
                    purchaseDate = ""
                )
            )
        }
    }

    suspend fun updateProfile(profile: BikeProfileEntity) {
        bikeProfileDao.updateBikeProfile(profile)
    }

    companion object {
        fun create(context: Context): BikeProfileRepository {
            val db = AppDatabase.getDatabase(context)
            return BikeProfileRepository(db.bikeProfileDao())
        }
    }
}
