package com.retripperpod.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.*
import android.content.pm.PackageManager
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.retripperpod.data.pref.RiderSettings
import com.retripperpod.extras.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.text.DateFormat
import java.util.Date

@SuppressLint("MissingPermission")
private suspend fun weatherLocation(context: Context): Location? = withTimeoutOrNull(15000) {
    suspendCancellableCoroutine { continuation ->
        val token = CancellationTokenSource()
        continuation.invokeOnCancellation { token.cancel() }
        try {
            LocationServices.getFusedLocationProviderClient(context)
                .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, token.token)
                .addOnSuccessListener { if (continuation.isActive) continuation.resume(it) }
                .addOnFailureListener { if (continuation.isActive) continuation.resume(null) }
        } catch (_: Exception) { if (continuation.isActive) continuation.resume(null) }
    }
}

@Composable
internal fun WeatherWidget(settings: RiderSettings, onSettings: () -> Unit) {
    val context = LocalContext.current
    val started = screenStarted()
    val snapshot by WeatherRepository.state.collectAsState()
    val status by WeatherRepository.status.collectAsState()
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    var permission by remember(started) { mutableStateOf(permitted()) }
    var refresh by remember { mutableIntStateOf(0) }
    var locationMessage by remember { mutableStateOf("") }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
        if (it) refresh++ else locationMessage = "Location permission is required for local weather."
    }
    LaunchedEffect(settings.weatherEnabled, started, permission, refresh) {
        if (settings.weatherEnabled && started && permission) {
            while (true) {
                val location = weatherLocation(context)
                if (location != null) {
                    locationMessage = ""
                    WeatherRepository.update(context, location,
                        rideActive = com.retripperpod.util.RideRuntime.fix.value.running, refresh = refresh > 0)
                } else locationMessage = "Location unavailable. Enable location and try outdoors."
                delay(15 * 60 * 1000L)
            }
        }
    }
    Panel {
        Text("Weather & rain", style = MaterialTheme.typography.titleLarge)
        if (!settings.weatherEnabled) {
            Text("Enable local forecasts in Settings.")
            OutlinedButton(onClick = onSettings) { Text("Weather settings") }
        } else {
            snapshot?.let {
                Text("%.1f °C · Rain %.1f mm".format(it.temperatureC, it.rainMm), style = MaterialTheme.typography.titleMedium)
                Text(if (it.rainChance >= 0) "Up to ${it.rainChance}% precipitation chance in the next 3 forecast hours"
                    else "Precipitation probability unavailable")
                Text("Updated ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.updatedAt))}",
                    style = MaterialTheme.typography.bodySmall)
            }
            Text(locationMessage.ifBlank { status }, style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = {
                if (!permitted()) request.launch(Manifest.permission.ACCESS_COARSE_LOCATION) else { permission = true; refresh++ }
            }) { Text("Refresh forecast") }
        }
    }
}

@Composable
internal fun MediaWidget(settings: RiderSettings, onSettings: () -> Unit) {
    val media by MediaMonitor.state.collectAsState()
    Panel {
        Text("Now playing", style = MaterialTheme.typography.titleLarge)
        if (!settings.mediaEnabled) {
            Text("Enable media information and notification access in Settings.")
            OutlinedButton(onClick = onSettings) { Text("Media settings") }
        } else {
            val info = media
            if (info == null) Text("No active media session. Check notification access and start playback.")
            else {
                Text(info.title, style = MaterialTheme.typography.titleMedium)
                if (info.artist.isNotBlank()) Text(info.artist)
                if (info.album.isNotBlank()) Text(info.album, style = MaterialTheme.typography.bodySmall)
                Text(if (info.playing) "Playing" else "Paused", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@SuppressLint("MissingPermission")
@Composable
internal fun DeviceWidget() {
    val context = LocalContext.current.applicationContext
    val started = screenStarted()
    var battery by remember { mutableStateOf<Int?>(null) }
    var charging by remember { mutableStateOf(false) }
    var audio by remember { mutableStateOf("Bluetooth permission needed") }
    fun allowed() = Build.VERSION.SDK_INT < 31 || ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
    var permission by remember(started) { mutableStateOf(allowed()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission = it }
    DisposableEffect(context, started, permission) {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        val proxies = mutableMapOf<Int, BluetoothProfile>()
        var active = started
        fun updateAudio() {
            audio = if (!permission) "Bluetooth permission needed" else try {
                val names = proxies.values.flatMap { it.connectedDevices }.map { it.name ?: "Bluetooth audio device" }.distinct()
                if (names.isEmpty()) "No connected headset detected" else names.joinToString(", ")
            } catch (_: SecurityException) { "Bluetooth permission needed" }
        }
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (!active) { adapter?.closeProfileProxy(profile, proxy); return }
                proxies[profile] = proxy
                updateAudio()
            }
            override fun onServiceDisconnected(profile: Int) { proxies.remove(profile); updateAudio() }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                if (intent?.action == Intent.ACTION_BATTERY_CHANGED) {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                    battery = if (level >= 0 && scale > 0) level * 100 / scale else null
                    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
                } else updateAudio()
            }
        }
        if (started) {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED).apply {
                addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            if (permission && adapter != null) try {
                if (!adapter.isEnabled) audio = "Bluetooth is off"
                else {
                    audio = "Checking Bluetooth audio…"
                    adapter.getProfileProxy(context, listener, BluetoothProfile.HEADSET)
                    adapter.getProfileProxy(context, listener, BluetoothProfile.A2DP)
                }
            } catch (_: SecurityException) { audio = "Bluetooth permission needed" }
            else audio = if (!permission) "Bluetooth permission needed" else "Bluetooth unavailable"
        }
        onDispose {
            active = false
            if (started) {
                try { context.unregisterReceiver(receiver) } catch (_: Exception) {}
                proxies.forEach { (profile, proxy) -> try { adapter?.closeProfileProxy(profile, proxy) } catch (_: Exception) {} }
            }
        }
    }
    Panel {
        Text("Battery & headset", style = MaterialTheme.typography.titleLarge)
        Text("Phone battery · ${battery?.let { "$it%" } ?: "Unavailable"}${if (charging) " · Charging" else ""}")
        Text("Bluetooth audio · $audio")
        Text("Audio profile connection only. Intercom calls and headset battery are not reported.",
            style = MaterialTheme.typography.bodySmall)
        if (!permission && Build.VERSION.SDK_INT >= 31) OutlinedButton(onClick = {
            request.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }) { Text("Allow Bluetooth status") }
    }
}

@Composable
internal fun ExtrasSettings(settings: RiderSettings, onSave: (RiderSettings) -> Unit) {
    val context = LocalContext.current
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onSave(settings.copy(rainAlerts = true))
    }
    Panel {
        Text("Weather & media", style = MaterialTheme.typography.titleLarge)
        Row {
            Text("Enable weather forecasts", Modifier.weight(1f))
            Switch(settings.weatherEnabled, { onSave(settings.copy(weatherEnabled = it, rainAlerts = if (it) settings.rainAlerts else false)) })
        }
        Text("Weather sends your location rounded to 0.01° to Open-Meteo. Updates occur while the weather card is visible or a GPS ride is active.",
            style = MaterialTheme.typography.bodySmall)
        if (settings.weatherEnabled) {
            Row {
                Text("Rain alert notifications", Modifier.weight(1f))
                Switch(settings.rainAlerts, { enabled ->
                    if (enabled && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                            Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                        notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else onSave(settings.copy(rainAlerts = enabled))
                })
            }
            Text("Alerts during GPS rides use forecast rain or a 70% precipitation threshold.", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://open-meteo.com/"))) } catch (_: Exception) {}
        }) { Text("Weather data · Open-Meteo") }
        Row {
            Text("Show media information", Modifier.weight(1f))
            Switch(settings.mediaEnabled, { onSave(settings.copy(mediaEnabled = it)) })
        }
        Text("Media titles require Android notification access. Metadata stays on the phone.",
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = {
            try { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
        }) { Text("Notification access") }
        Text("The pod currently supports navigation, compass and firmware-controlled idle screens. Weather and media text are shown on the phone.",
            style = MaterialTheme.typography.bodySmall)
    }
}
