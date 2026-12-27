package com.retripperpod.util

import android.Manifest
import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.*
import com.retripperpod.R
import com.retripperpod.data.entity.OdometerEntity
import com.retripperpod.data.local.AppDatabase
import com.retripperpod.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class RideFix(val location: Location? = null, val speedKmh: Float? = null, val running: Boolean = false,
    val error: String? = null, val startedElapsedMs: Long = 0, val maxSpeedKmh: Float? = null)

object RideRuntime {
    internal val mutable = MutableStateFlow(RideFix())
    val fix: StateFlow<RideFix> = mutable
    fun start(context: Context) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            mutable.value = RideFix(error = "Precise location is required for ride tracking.")
            return
        }
        try {
            ContextCompat.startForegroundService(context, Intent(context, LocationForegroundService::class.java))
        } catch (e: Exception) { mutable.value = RideFix(error = e.message ?: "Unable to start ride tracking") }
    }
    fun stop(context: Context) { context.stopService(Intent(context, LocationForegroundService::class.java)) }
}

@SuppressLint("MissingPermission")
class LocationForegroundService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val distances = Channel<Double>(Channel.UNLIMITED)
    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }
    private val nativeLocation by lazy { getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager }
    private var nativeStarted = false
    private val nativeListener = object : android.location.LocationListener {
        override fun onLocationChanged(location: Location) { acceptFix(location) }
        @Deprecated("Legacy callback")
        override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) {
            if (started) { RideRuntime.mutable.value = RideFix(error = "GPS was turned off."); stopSelf() }
        }
    }
    private var anchor: Location? = null
    private var previousFix: Location? = null
    private var startedElapsedMs = 0L
    private var maxSpeed: Float? = null
    private val mainHandler = android.os.Handler(Looper.getMainLooper())
    private val gpsWatchdog = Runnable {
        if (started && (previousFix?.accuracy ?: Float.MAX_VALUE) > 40f) {
            try { fused.removeLocationUpdates(callback) } catch (_: Exception) {}
            startNativeGps()
        }
    }
    private val freshnessCheck = object : Runnable {
        override fun run() {
            if (!started) return
            val last = previousFix
            if (last != null && android.os.SystemClock.elapsedRealtimeNanos() - last.elapsedRealtimeNanos > 15000000000L) {
                previousFix = null
                anchor = null
                RideRuntime.mutable.value = RideFix(running = true, startedElapsedMs = startedElapsedMs, maxSpeedKmh = maxSpeed)
                if (!nativeStarted) {
                    try { fused.removeLocationUpdates(callback) } catch (_: Exception) {}
                    startNativeGps()
                }
            }
            mainHandler.postDelayed(this, 5000)
        }
    }
    private var started = false
    private var voice: com.retripperpod.tts.TtsManager? = null
    private var spokenWaypoint: String? = null
    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            for (fix in result.locations) acceptFix(fix)
        }
    }

    private fun acceptFix(location: Location) {
        if (!started || !location.hasAccuracy() || location.accuracy > 100f) return
        val age = android.os.SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos
        if (age < 0 || age > 15000000000L) return
        com.retripperpod.extras.WeatherRepository.update(this, location, rideActive = true)
        val prior = previousFix
        previousFix = Location(location)
        val previous = anchor
        var speed = if (location.hasSpeed() && location.speed in 0f..70f) location.speed * 3.6f else null
        if (speed == null && prior != null) {
            val seconds = (location.elapsedRealtimeNanos - prior.elapsedRealtimeNanos) / 1e9
            if (seconds in 0.5..15.0) {
                val meters = prior.distanceTo(location)
                val noise = maxOf(3f, minOf(15f, (prior.accuracy + location.accuracy) * 0.25f))
                speed = if (meters < noise) 0f else (meters / seconds * 3.6).toFloat().takeIf { it <= 252f }
            }
        }
        if (speed != null) maxSpeed = maxOf(maxSpeed ?: 0f, speed)
        if (location.accuracy > 40f) {
            RideRuntime.mutable.value = RideFix(Location(location), speed, true, startedElapsedMs = startedElapsedMs, maxSpeedKmh = maxSpeed)
            return
        }
        if (previous == null) anchor = Location(location)
        else {
            val seconds = (location.elapsedRealtimeNanos - previous.elapsedRealtimeNanos) / 1e9
            val meters = previous.distanceTo(location)
            if (seconds > 0 && speed == null) speed = (meters / seconds * 3.6).toFloat().takeIf { it <= 252f }
            val threshold = maxOf(3f, minOf(12f, (location.accuracy + previous.accuracy) * 0.25f))
            if (seconds > 0 && seconds <= 60 && meters >= threshold && meters / seconds <= 70 &&
                (speed == null || speed >= 2f)) {
                distances.trySend(meters / 1000.0)
                anchor = Location(location)
            } else if (seconds > 60 || seconds <= 0 || meters / seconds > 70) anchor = Location(location)
        }
        val routes = com.retripperpod.route.RouteStore.get(this)
        routes.onFix(location)
        val settings = com.retripperpod.data.pref.AppPreferences.getInstance(this).settings.value
        val next = routes.state.value.next
        if (settings.voiceGuidance && next != null && next.id != spokenWaypoint) {
            val speaker = voice ?: com.retripperpod.tts.TtsManager(applicationContext).also { voice = it }
            if (speaker.isInitialized) {
                speaker.speak(next.instruction.ifBlank { "${next.maneuver.name.lowercase().replace('_', ' ')} at ${next.name}" })
                spokenWaypoint = next.id
            }
        } else if (!settings.voiceGuidance || next == null) {
            voice?.stop()
            spokenWaypoint = null
        }
        RideRuntime.mutable.value = RideFix(Location(location), speed, true, startedElapsedMs = startedElapsedMs, maxSpeedKmh = maxSpeed)
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            val dao = AppDatabase.getDatabase(applicationContext).odometerDao()
            dao.ensureOdometer(OdometerEntity(id = 1))
            for (km in distances) dao.addDistance(km, System.currentTimeMillis())
            scope.cancel()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (started) return START_NOT_STICKY
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val manager = getSystemService(NotificationManager::class.java)
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Ride tracking", NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val stop = PendingIntent.getService(this, 2, Intent(this, LocationForegroundService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_ride_notification).setContentTitle("RETripperPod ride")
                .setContentText("GPS tracking is active").setContentIntent(open).setOngoing(true)
                .addAction(0, "Stop ride", stop).build()
            startForeground(1001, notification)
            if (!nativeLocation.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
                RideRuntime.mutable.value = RideFix(error = "Enable device location / GPS to track a ride.")
                stopSelf()
                return START_NOT_STICKY
            }
            started = true
            startedElapsedMs = android.os.SystemClock.elapsedRealtime()
            RideRuntime.mutable.value = RideFix(running = true, startedElapsedMs = startedElapsedMs)
            mainHandler.postDelayed(freshnessCheck, 5000)
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                .setMinUpdateIntervalMillis(1000L).setMaxUpdateDelayMillis(2000L).build()
            try {
                fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
                    .addOnFailureListener { if (started) startNativeGps() }
                mainHandler.postDelayed(gpsWatchdog, 12000)
            } catch (_: Exception) { startNativeGps() }
        } catch (e: Exception) {
            RideRuntime.mutable.value = RideFix(error = e.message ?: "Unable to start tracking")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startNativeGps() {
        if (!started || nativeStarted) return
        try {
            if (!nativeLocation.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER)) {
                RideRuntime.mutable.value = RideFix(error = "Enable GPS to track your ride.")
                stopSelf()
                return
            }
            nativeLocation.requestLocationUpdates(android.location.LocationManager.GPS_PROVIDER, 2000L, 0f, nativeListener, Looper.getMainLooper())
            nativeStarted = true
        } catch (e: Exception) {
            RideRuntime.mutable.value = RideFix(error = e.message ?: "GPS unavailable")
            stopSelf()
        }
    }

    override fun onDestroy() {
        started = false
        mainHandler.removeCallbacks(gpsWatchdog)
        mainHandler.removeCallbacks(freshnessCheck)
        com.retripperpod.route.RouteStore.get(this).stop()
        try { fused.removeLocationUpdates(callback) } catch (_: Exception) {}
        if (nativeStarted) try { nativeLocation.removeUpdates(nativeListener) } catch (_: Exception) {}
        distances.close()
        voice?.shutdown()
        voice = null
        // Drain recorded distance before releasing the IO scope.
        if (RideRuntime.mutable.value.error == null) RideRuntime.mutable.value = RideFix()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        private const val CHANNEL = "ride_tracking"
        private const val ACTION_STOP = "com.retripperpod.STOP_RIDE"
    }
}
