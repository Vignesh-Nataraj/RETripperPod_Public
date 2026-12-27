package com.retripperpod.data.dao

import androidx.room.*
import com.retripperpod.data.entity.FuelEntryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface FuelEntryDao {

    @Query("SELECT * FROM fuel_entry ORDER BY timestamp DESC")
    suspend fun getAllFuelEntries(): List<FuelEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFuelEntry(entry: FuelEntryEntity): Long

    @Delete
    suspend fun deleteFuelEntry(entry: FuelEntryEntity)

    @Query("DELETE FROM fuel_entry")
    suspend fun deleteAllFuelEntries()

    @Query("SELECT * FROM fuel_entry ORDER BY timestamp DESC")
    fun watchFuelEntries(): Flow<List<FuelEntryEntity>>

    @Query("SELECT COUNT(*) FROM fuel_entry")
    suspend fun getFuelEntryCount(): Int

    @Query("SELECT AVG(liters) FROM fuel_entry")
    suspend fun getAverageLiters(): Double?
}
