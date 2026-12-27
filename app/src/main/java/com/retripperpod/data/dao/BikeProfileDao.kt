package com.retripperpod.data.dao

import androidx.room.*
import com.retripperpod.data.entity.BikeProfileEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BikeProfileDao {

    @Query("SELECT * FROM bike_profile WHERE id = 1")
    suspend fun getBikeProfile(): BikeProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBikeProfile(profile: BikeProfileEntity)

    @Update
    suspend fun updateBikeProfile(profile: BikeProfileEntity)

    @Query("SELECT * FROM bike_profile WHERE id = 1")
    fun watchBikeProfile(): Flow<BikeProfileEntity?>
}
