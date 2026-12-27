package com.retripperpod.data.repository

import android.content.Context
import com.retripperpod.data.dao.FuelEntryDao
import com.retripperpod.data.entity.FuelEntryEntity
import com.retripperpod.data.local.AppDatabase

class FuelRepository(private val fuelEntryDao: FuelEntryDao) {

    suspend fun getAllFuelEntries(): List<FuelEntryEntity> =
        fuelEntryDao.getAllFuelEntries()

    suspend fun insertFuelEntry(entry: FuelEntryEntity): Long =
        fuelEntryDao.insertFuelEntry(entry)

    suspend fun deleteFuelEntry(entry: FuelEntryEntity) =
        fuelEntryDao.deleteFuelEntry(entry)

    suspend fun getFuelEntryCount(): Int = fuelEntryDao.getFuelEntryCount()

    suspend fun calculateAverageEconomy(totalDistanceKm: Double): Double {
        val entries = fuelEntryDao.getAllFuelEntries()
        if (entries.isEmpty() || totalDistanceKm <= 0) return 0.0

        val totalLiters = entries.sumOf { it.liters }
        if (totalLiters <= 0) return 0.0

        return totalDistanceKm / totalLiters // km per liter
    }

    suspend fun calculateDistanceToEmpty(
        currentFuelLiters: Double,
        avgKmpl: Double
    ): Double {
        if (avgKmpl <= 0) return 0.0
        return currentFuelLiters * avgKmpl
    }

    companion object {
        fun create(context: Context): FuelRepository {
            val db = AppDatabase.getDatabase(context)
            return FuelRepository(db.fuelEntryDao())
        }
    }
}
