package com.retripperpod

import android.app.Application
import com.retripperpod.data.local.AppDatabase
import com.retripperpod.data.repository.BikeProfileRepository
import com.retripperpod.data.repository.FuelRepository
import com.retripperpod.data.repository.OdometerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class RETripperPodApp : Application() {

    lateinit var odometerRepository: OdometerRepository
    lateinit var fuelRepository: FuelRepository
    lateinit var bikeProfileRepository: BikeProfileRepository

    override fun onCreate() {
        super.onCreate()

        val db = AppDatabase.getDatabase(this)
        odometerRepository = OdometerRepository(db.odometerDao())
        fuelRepository = FuelRepository(db.fuelEntryDao())
        bikeProfileRepository = BikeProfileRepository(db.bikeProfileDao())

        // Initialize default data on first launch
        CoroutineScope(Dispatchers.IO).launch {
            bikeProfileRepository.initDefaultProfile()
            odometerRepository.initOdometerIfEmpty()
        }
    }
}
