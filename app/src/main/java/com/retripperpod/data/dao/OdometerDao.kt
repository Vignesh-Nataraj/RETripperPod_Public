package com.retripperpod.data.dao

import androidx.room.*
import com.retripperpod.data.entity.OdometerEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface OdometerDao {

    @Query("SELECT * FROM odometer LIMIT 1")
    suspend fun getOdometer(): OdometerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOdometer(odometer: OdometerEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureOdometer(odometer: OdometerEntity)

    @Update
    suspend fun updateOdometer(odometer: OdometerEntity)

    @Query("UPDATE odometer SET totalDistanceKm = totalDistanceKm + :km, tripAKm = tripAKm + :km, tripBKm = tripBKm + :km, lastUpdated = :now")
    suspend fun addDistance(km: Double, now: Long)

    @Query("UPDATE odometer SET totalDistanceKm = :km, lastUpdated = :now WHERE id = 1")
    suspend fun calibrate(km: Double, now: Long)

    @Query("UPDATE odometer SET tripAKm = 0 WHERE :trip = 'A'")
    suspend fun resetA(trip: String)

    @Query("UPDATE odometer SET tripBKm = 0 WHERE :trip = 'B'")
    suspend fun resetB(trip: String)

    @Query("SELECT * FROM odometer LIMIT 1")
    fun watchOdometer(): Flow<OdometerEntity?>
}
