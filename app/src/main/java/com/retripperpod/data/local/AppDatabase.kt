package com.retripperpod.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.retripperpod.data.dao.BikeProfileDao
import com.retripperpod.data.dao.FuelEntryDao
import com.retripperpod.data.dao.OdometerDao
import com.retripperpod.data.entity.BikeProfileEntity
import com.retripperpod.data.entity.FuelEntryEntity
import com.retripperpod.data.entity.OdometerEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

@Database(
    entities = [OdometerEntity::class, FuelEntryEntity::class, BikeProfileEntity::class],
    version = 2,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun odometerDao(): OdometerDao
    abstract fun fuelEntryDao(): FuelEntryDao
    abstract fun bikeProfileDao(): BikeProfileDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "retripperpod_db"
                )
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

// Application scope coroutine context for Room
val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
