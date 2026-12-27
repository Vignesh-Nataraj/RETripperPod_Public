package com.retripperpod.data.repository

import android.content.Context
import com.retripperpod.data.dao.OdometerDao
import com.retripperpod.data.entity.OdometerEntity
import com.retripperpod.data.local.AppDatabase
import kotlinx.coroutines.flow.Flow

class OdometerRepository(private val odometerDao: OdometerDao) {

    suspend fun getOdometer(): OdometerEntity? = odometerDao.getOdometer()

    fun watchOdometer(): Flow<OdometerEntity?> = odometerDao.watchOdometer()

    suspend fun initOdometerIfEmpty() {
        val existing = odometerDao.getOdometer()
        if (existing == null) {
            odometerDao.ensureOdometer(OdometerEntity(id = 1))
        }
    }

    suspend fun updateDistance(distanceKm: Double, tripA: Double, tripB: Double) {
        val existing = odometerDao.getOdometer() ?: OdometerEntity()
        val updated = existing.copy(
            totalDistanceKm = existing.totalDistanceKm + distanceKm,
            tripAKm = existing.tripAKm + tripA,
            tripBKm = existing.tripBKm + tripB,
            lastUpdated = System.currentTimeMillis()
        )
        odometerDao.updateOdometer(updated)
    }

    suspend fun setOdometerValues(total: Double, tripA: Double, tripB: Double) {
        val existing = odometerDao.getOdometer() ?: OdometerEntity()
        val updated = existing.copy(
            totalDistanceKm = total,
            tripAKm = tripA,
            tripBKm = tripB,
            lastUpdated = System.currentTimeMillis()
        )
        odometerDao.updateOdometer(updated)
    }

    suspend fun resetTrip(trip: String) {
        val existing = odometerDao.getOdometer() ?: OdometerEntity()
        val updated = when (trip) {
            "A" -> existing.copy(tripAKm = 0.0, lastUpdated = System.currentTimeMillis())
            "B" -> existing.copy(tripBKm = 0.0, lastUpdated = System.currentTimeMillis())
            else -> existing.copy(tripAKm = 0.0, tripBKm = 0.0, lastUpdated = System.currentTimeMillis())
        }
        odometerDao.updateOdometer(updated)
    }

    companion object {
        fun create(context: Context): OdometerRepository {
            val db = AppDatabase.getDatabase(context)
            return OdometerRepository(db.odometerDao())
        }
    }
}
