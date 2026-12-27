package com.retripperpod.bluetooth

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.telephony.TelephonyManager
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.retripperpod.R
import com.retripperpod.data.pref.AppPreferences
import com.retripperpod.data.pref.PodDisplayMode
import com.retripperpod.data.pref.PodDetail
import com.retripperpod.notifications.ExternalNavigation
import com.retripperpod.route.PodNavigation
import com.retripperpod.route.RouteStore
import com.retripperpod.route.directionTo
import com.retripperpod.ui.MainActivity
import com.retripperpod.util.RideRuntime
import com.retripperpod.util.CompassTracker
import com.retripperpod.extras.MediaMonitor
import com.retripperpod.extras.MediaScreenStabilizer
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow

/** The service owns the live GATT link even when the activity is in the background. */
object PodSession {
    @Volatile private var instance: TripperBleManager? = null
    fun manager(context: Context): TripperBleManager = instance ?: synchronized(this) {
        instance ?: TripperBleManager(context.applicationContext).also { instance = it }
    }
    fun connect(context: Context, address: String) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, PodConnectionService::class.java)
                .putExtra(PodConnectionService.EXTRA_ADDRESS, address))
        } catch (e: Exception) { manager(context).reportError(e.message ?: "Unable to start pod service") }
    }
    fun disconnect(context: Context) {
        manager(context).disconnect()
        context.stopService(Intent(context, PodConnectionService::class.java))
    }
}

class PodConnectionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val pod get() = PodSession.manager(this)
    private var connectionStarted = false
    private var podAddress: String? = null
    private var retryJob: Job? = null
    private var stableJob: Job? = null
    private var retryCount = 0
    private val phoneBattery = MutableStateFlow<Int?>(null)
    private val ringing = MutableStateFlow(false)
    private val phoneReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            ringing.value = intent.getStringExtra(TelephonyManager.EXTRA_STATE) == TelephonyManager.EXTRA_STATE_RINGING
        }
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            phoneBattery.value = if (level >= 0 && scale > 0) level * 100 / scale else null
        }
    }

    private fun scheduleRetry(watchdogDrop: Boolean) {
        val address = podAddress ?: return
        if (retryJob?.isActive == true) return
        if (retryCount >= 6) { stopSelf(); return }
        val seconds = if (watchdogDrop && retryCount == 0) 1L else minOf(30L, 2L shl retryCount)
        retryCount++
        pod.waitingToReconnect(seconds)
        retryJob = scope.launch {
            delay(seconds * 1000)
            retryJob = null
            if (pod.state.value.phase != PodPhase.RECONNECTING) return@launch
            try {
                val manager = getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
                pod.connect(manager.adapter.getRemoteDevice(address))
            } catch (e: Exception) {
                pod.reportError(e.message ?: "Unable to reconnect to pod")
            }
        }
    }
    override fun onCreate() {
        super.onCreate()
        val routes = RouteStore.get(this)
        val prefs = AppPreferences.getInstance(this)
        val compass = CompassTracker.get(this)
        compass.acquire()
        ContextCompat.registerReceiver(this, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        ContextCompat.registerReceiver(this, phoneReceiver, IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED)
        scope.launch {
            combine(ringing, prefs.settings, pod.state) { isRinging, settings, state ->
                isRinging && settings.callAlerts && state.phase == PodPhase.CONNECTED &&
                    ContextCompat.checkSelfPermission(this@PodConnectionService, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
            }.collect { active -> pod.setCallAlert(active) }
        }
        scope.launch {
            val mediaScreen = MediaScreenStabilizer()
            val sensors = combine(RideRuntime.fix, compass.heading, phoneBattery, MediaMonitor.state) { fix, heading, battery, media ->
                Triple(fix, heading, battery) to media
            }
            combine(sensors, routes.state, pod.state, prefs.settings, ExternalNavigation.turn) { sensor, route, connection, settings, external ->
                val (sensorValues, media) = sensor
                val (fix, heading, battery) = sensorValues
                val location = fix.location
                val externalFrame = if (settings.externalNavigation && external != null &&
                    System.currentTimeMillis() - external.updated < 120000L)
                    PodNavigation.frame(external.maneuver, external.meters, settings.nightPod) else null
                val next = route.next.takeIf { fix.running && location != null }
                val meters = if (next != null && location != null) directionTo(location, next).first else null
                val routeFrame = if (next != null && meters != null && location != null) {
                    val base = PodNavigation.frame(next.maneuver, meters, settings.nightPod)
                    val following = route.points.getOrNull(route.activeIndex + 1)
                    var remaining = meters
                    var previous: com.retripperpod.route.Waypoint = next
                    if (settings.podDetail != PodDetail.NONE) {
                        for (point in route.points.drop(route.activeIndex + 1)) {
                            val distance = FloatArray(1)
                            android.location.Location.distanceBetween(previous.latitude, previous.longitude,
                                point.latitude, point.longitude, distance)
                            remaining += distance[0]
                            previous = point
                        }
                    }
                    base?.let { PodNavigation.routeDetails(it, following?.maneuver.takeIf { settings.podNextTurn },
                        settings.podDetail, remaining, settings.plannedSpeedKmh, System.currentTimeMillis()) }
                } else null
                val navigation = externalFrame ?: routeFrame
                val compassFrame = heading?.let { PodNavigation.compassFrame(it, settings.nightPod) }
                val mediaRemaining = if (settings.podDisplayMode == PodDisplayMode.MEDIA && settings.mediaEnabled)
                    mediaScreen.remainingMs(media, SystemClock.elapsedRealtime())
                else { mediaScreen.reset(); null }
                val mediaFrame = mediaRemaining?.let { PodNavigation.mediaTimeFrame(it, settings.nightPod) }
                val selection: Pair<String, ByteArray?> = if (connection.phase != PodPhase.CONNECTED) "disconnected" to null
                else when (settings.podDisplayMode) {
                    PodDisplayMode.AUTO -> if (navigation != null) "navigation" to navigation else "compass" to compassFrame
                    PodDisplayMode.COMPASS -> "compass" to compassFrame
                    PodDisplayMode.NAVIGATION -> if (navigation != null) "navigation" to navigation else "compass" to compassFrame
                    PodDisplayMode.CLOCK -> "clock" to null
                    PodDisplayMode.PHONE_BATTERY -> if (battery != null && battery <= 20)
                        "battery" to PodNavigation.lowBatteryFrame(settings.nightPod) else "compass" to compassFrame
                    PodDisplayMode.MEDIA -> when {
                        navigation != null -> "navigation" to navigation
                        mediaFrame != null -> "media-time" to mediaFrame
                        else -> "compass" to compassFrame
                    }
                }
                Triple(settings.podDisplayMode.name, selection.first, selection.second)
            }.collect { (mode, source, frame) -> pod.applyDisplay(frame, mode, source) }
        }
        scope.launch {
            pod.state.collect {
                if (it.phase == PodPhase.CONNECTED) {
                    stableJob?.cancel()
                    stableJob = scope.launch { delay(60000); retryCount = 0 }
                } else {
                    stableJob?.cancel()
                    stableJob = null
                }
                if (connectionStarted && it.phase == PodPhase.ERROR) {
                    if (it.retryable) scheduleRetry(it.message.contains("status 19")) else stopSelf()
                }
            }
        }
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                getSystemService(NotificationManager::class.java)
                    .createNotificationChannel(NotificationChannel(CHANNEL, "Tripper connection", NotificationManager.IMPORTANCE_LOW))
            }
            val open = PendingIntent.getActivity(this, 31, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val stop = PendingIntent.getService(this, 32, Intent(this, PodConnectionService::class.java).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(1002, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_ride_notification).setContentTitle("Tripper Pod")
                .setContentText("Bluetooth connection active").setContentIntent(open).setOngoing(true)
                .addAction(0, "Disconnect", stop).build())
            val address = intent?.getStringExtra(EXTRA_ADDRESS)
            if (address == null) { stopSelf(); return START_NOT_STICKY }
            val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)?.adapter
            if (adapter == null) { pod.reportError("Bluetooth unavailable"); stopSelf() }
            else {
                retryJob?.cancel()
                retryJob = null
                stableJob?.cancel()
                retryCount = 0
                podAddress = address
                connectionStarted = true
                pod.connect(adapter.getRemoteDevice(address))
            }
        } catch (e: Exception) {
            pod.reportError(e.message ?: "Unable to start pod connection")
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        scope.cancel()
        CompassTracker.get(this).release()
        try { unregisterReceiver(batteryReceiver) } catch (_: Exception) {}
        try { unregisterReceiver(phoneReceiver) } catch (_: Exception) {}
        if (pod.state.value.phase != PodPhase.ERROR) pod.disconnect()
        stopForeground(true)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        const val EXTRA_ADDRESS = "pod_address"
        private const val ACTION_STOP = "com.retripperpod.DISCONNECT_POD"
        private const val CHANNEL = "pod_connection"
    }
}
